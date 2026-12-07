package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueTypes;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Modal layers inside one live native screen. Borrowers render this child last and offer its real
 * input events before background dispatch; root.update() owns the single shared update turn.
 */
public final class ClientPopupHost extends NativePopupViewport implements AutoCloseable {
  private static final int MAXIMUM_LAYERS = 8;
  private final ClientUiMount root;
  private final Screen screen;
  private final List<Layer> layers = new ArrayList<>();
  private final BitSet heldKeys = new BitSet(512), blockedKeys = new BitSet(512);
  private final BitSet heldButtons = new BitSet(8), blockedButtons = new BitSet(8);
  private final UiScope.CloseHook retirement;
  private boolean closed, visible = true, authoring, updating, resumePending;
  private boolean reflowRequested, painting;
  private Opener restorePending;
  private Opener suspendedFocus;
  private Layer inputReflowLayer;
  private ValidationReport report = ValidationReport.VALID;
  private UiViewFailure lastFailure;

  ClientPopupHost(ClientUiMount root, Screen screen) {
    this.root = Objects.requireNonNull(root);
    this.screen = Objects.requireNonNull(screen);
    retirement = root.scope().onRetire(this::retireFromRoot);
  }

  public boolean isOpen() {
    return !closed && root.isOpen();
  }

  boolean belongsTo(Screen candidate) {
    return screen == candidate;
  }

  boolean isActiveMount(ClientUiMount candidate) {
    var active = top();
    return attached()
        && active != null
        && active.state == PopupHandle.State.ACTIVE
        && active.requested == null
        && active.mount == candidate
        && active.admission.allowed();
  }

  Screen nativeScreen() {
    return screen;
  }

  /** Native resize/font/theme measurement, without source polling or body construction. */
  void reflow() {
    ClientSettingsRuntime.requireClientThread();
    if (closed || !root.isOpen()) return;
    if (updating) {
      reflowRequested = true;
      return;
    }
    for (var layer : List.copyOf(layers)) {
      if (layer.mount == null || layer.state == PopupHandle.State.CLOSED) continue;
      try {
        PopupAnchor.Capture anchor = null;
        if (layer.options.presentation() instanceof PopupOptions.Popover popover)
          anchor =
              popover
                  .anchor()
                  .capture()
                  .orElseThrow(
                      () ->
                          new PolicyRefusal(
                              "popup.anchor_unavailable",
                              "The popup anchor is no longer visible."));
        layer.title =
            layer.scope.project(layer.titleSource.dependencies(), layer.titleSource::resolve);
        layer.arrange(anchor);
        layer.mount.reflow(layer.bodyBounds, root.mountedTheme());
      } catch (RuntimeException | Error failed) {
        layer.rememberFailure(
            "popup.layout_failed",
            "The popup placement is unavailable.",
            failed,
            layer.admission,
            UiViewFailure.Kind.PROJECTION);
        layer.requested = PopupCloseReason.PLACEMENT_UNAVAILABLE;
        layer.mount.inputEnabled(false);
      }
    }
  }

  public PopupHandle show(Component title, PopupBody body, PopupOptions options) {
    return show(UiText.of(title), body, options);
  }

  /** Construction inputs and text retain their declared cached-read admission. */
  public PopupHandle show(UiText title, PopupBody body, PopupOptions options) {
    Objects.requireNonNull(title);
    Objects.requireNonNull(body);
    Objects.requireNonNull(options);
    requireCurrent();
    Layer[] result = new Layer[1];
    root.scope().update(() -> result[0] = construct(title, body, options));
    return result[0];
  }

  private Layer construct(UiText title, PopupBody body, PopupOptions options) {
    if (authoring
        || layers.size() >= MAXIMUM_LAYERS
        || top() != null && (top().state == PopupHandle.State.PENDING || top().requested != null))
      throw new PolicyRefusal(
          "popup.admission_full", "Finish the pending popup or close a layer first.");
    var inputs = new ArrayList<UiRead<?>>(title.dependencies());
    inputs.addAll(List.copyOf(body.dependencies()));
    var admission = root.scope().captureDisclosure(inputs);
    if (top() != null)
      admission =
          UiDisclosure.all(List.of(admission, top().admission), root.scope().disclosureLimit());
    if (body.lifetime().isPresent()) {
      var lifetime = body.lifetime().orElseThrow();
      if (!root.scope().contains(lifetime) || !lifetime.isOpen())
        throw new PolicyRefusal(
            "popup.foreign_lifetime", "Use a live branch in this original presentation root.");
      admission =
          UiDisclosure.all(
              List.of(admission, lifetime.captureDisclosure(List.of())),
              root.scope().disclosureLimit());
    }
    if (!admission.allowed())
      throw new PolicyRefusal("popup.content_unavailable", "This popup's content is unavailable.");
    PopupAnchor.Capture anchor = null;
    if (options.presentation() instanceof PopupOptions.Popover popover) {
      anchor =
          popover
              .anchor()
              .capture()
              .orElseThrow(
                  () ->
                      new PolicyRefusal(
                          "popup.anchor_unavailable", "The popup anchor is no longer visible."));
      if (anchor.mount() != currentMount())
        throw new PolicyRefusal(
            "popup.anchor_not_current", "Use an anchor in the current active layer.");
      admission =
          UiDisclosure.all(List.of(admission, anchor.admission()), root.scope().disclosureLimit());
    }
    var capturedTitle = root.scope().project(title.dependencies(), title::resolve);
    var opener = captureOpener();
    authoring = true;
    Layer next = null;
    UiScope admittedScope = null;
    try {
      admittedScope = currentMount().scope().child();
      next = new Layer(admittedScope, title, capturedTitle, options, admission, opener);
      next.initialize();
      next.arrange(anchor);
      var owned = next;
      var content =
          Objects.requireNonNull(body.materialize(new PopupContext(next.scope, next.closeCommand)));
      var identities = new HashSet<FieldBinding.Identity<?, ?>>();
      for (var field : content.fields()) {
        if (!field.belongsTo(next.scope))
          throw new PolicyRefusal(
              "ui.foreign_field_part", "Create popup fields in their actual layer scope.");
        var identity = field.binding().identity();
        if (!identities.add(identity)
            || layers.stream().anyMatch(layer -> layer.fields.contains(identity)))
          throw new PolicyRefusal(
              "popup.field_already_mounted",
              "Close the popup using this field before mounting it again.");
      }
      next.fields = Set.copyOf(identities);
      for (var field : content.fields()) field.borrowNative(() -> isActiveMount(owned.mount));
      next.mount =
          ClientUiMount.child(
              root,
              next.scope,
              scope ->
                  Views.column(
                      "popup-content",
                      Views.status(
                          "feedback",
                          UiText.of(Component.empty()),
                          UiText.from(owned.feedbackView, Component::literal)),
                      Views.column("body", content.view())),
              next.bodyBounds,
              root.mountedTheme(),
              next.admission,
              Set.copyOf(content.fields()));
      next.arrange(anchor);
      next.mount.reflow(next.bodyBounds, root.mountedTheme());
      next.mount.statusAnnouncements(this);
      layers.add(next);
      blockTails();
      // Input withdrawal and focus replacement wait until this native dispatch has returned.
      // Native attachment/focus replacement occurs on the next host turn, after this dispatch.
      return next;
    } catch (RuntimeException | Error failed) {
      if (next != null) {
        try {
          next.dispose(PopupCloseReason.CONSTRUCTION_FAILED);
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
      } else if (admittedScope != null) {
        try {
          admittedScope.close();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
      }
      record(
          "popup.construction_failed", "The popup could not open; its parent remains available.");
      lastFailure =
          new UiViewFailure(
              new PolicyRefusal(
                      "popup.construction_failed",
                      "The popup could not open. Inspect its cause before retrying.")
                  .report(),
              failed,
              admission);
      throw failed;
    } finally {
      authoring = false;
    }
  }

  public boolean hasModalLayer() {
    return !closed && visible && (!layers.isEmpty() || resumePending);
  }

  public ValidationReport lifecycleReport() {
    return report;
  }

  public Optional<UiViewFailure> failure() {
    return Optional.ofNullable(lastFailure);
  }

  private void requireMutationPhase() {
    if (painting || root.rendering())
      throw new PolicyRefusal(
          "popup.write_in_render", "Open or close popup layers outside rendering.");
  }

  /** A soft native Close request affects only the current layer. */
  public UiActionResult requestClose(PopupCloseReason reason) {
    var active = top();
    return active == null
        ? new UiActionResult.Refused(
            new PolicyRefusal("popup.not_current", "There is no active popup layer.").report(),
            Optional.empty())
        : active.requestClose(reason);
  }

  private void requireCurrent() {
    ClientSettingsRuntime.requireClientThread();
    requireMutationPhase();
    root.scope().requireCurrent();
    if (!attached())
      throw new PolicyRefusal(
          "popup.host_not_current", "Use the popup host attached to the current screen.");
  }

  private boolean attached() {
    return !closed
        && visible
        && root.locallyVisible()
        && NativeScreens.current(Minecraft.getInstance()) == screen
        && screen.children().contains(root)
        && screen.children().contains(this);
  }

  private Layer top() {
    return layers.isEmpty() ? null : layers.getLast();
  }

  private ClientUiMount currentMount() {
    return top() == null ? root : top().mount;
  }

  private ClientUiMount currentMountBelow(Layer layer) {
    int index = layers.indexOf(layer);
    return index <= 0 ? root : layers.get(index - 1).mount;
  }

  private void record(String code, String text) {
    if (report.issues().size() < 16
        && report.issues().stream().noneMatch(issue -> issue.code().equals(code)))
      report = report.and(new PolicyRefusal(code, text).report());
  }

  private void blockTails() {
    blockedKeys.or(heldKeys);
    blockedButtons.or(heldButtons);
  }

  private static boolean keyIndex(int key) {
    return key >= 0 && key < 512;
  }

  private static boolean buttonIndex(int button) {
    return button >= 0 && button < 8;
  }

  private record Opener(
      Layer layer, String bodyFocus, boolean closeFocused, List<GuiEventListener> foreign) {}

  private Opener captureOpener() {
    var active = top();
    if (active != null)
      return new Opener(
          active, active.mount.focusBookmark(), getFocused() == active.closeButton, List.of());
    if (root.dispatchingInput() || screen.getFocused() == root)
      return new Opener(null, root.focusBookmark(), false, List.of());
    var path = new ArrayList<GuiEventListener>();
    ContainerEventHandler parent = screen;
    for (int depth = 0; depth < 64; depth++) {
      var child = parent.getFocused();
      if (child == null || !parent.children().contains(child)) break;
      path.add(child);
      if (!(child instanceof ContainerEventHandler nested)) break;
      parent = nested;
    }
    return new Opener(null, null, false, List.copyOf(path));
  }

  private void restore(Opener opener) {
    if (opener == null
        || !root.locallyVisible()
        || NativeScreens.current(Minecraft.getInstance()) != screen
        || !screen.children().contains(root)) return;
    if (opener.layer() != null) {
      var layer = opener.layer();
      if (top() != layer || layer.mount == null) return;
      screen.setFocused(this);
      if (opener.closeFocused()) setFocused(layer.closeButton);
      else {
        layer.mount.restoreInputFocus(opener.bodyFocus());
        if (layer.mount.getFocused() != null) setFocused(layer.mount);
        else setFocused(layer.closeButton);
      }
      return;
    }
    if (top() != null) return;
    setFocused((GuiEventListener) null);
    if (opener.bodyFocus() != null) {
      root.restoreInputFocus(opener.bodyFocus());
      if (root.getFocused() != null) screen.setFocused(root);
      return;
    }
    ContainerEventHandler parent = screen;
    for (var child : opener.foreign()) {
      if (!parent.children().contains(child)
          || child instanceof AbstractWidget widget && (!widget.active || !widget.visible)) return;
      if (child instanceof ContainerEventHandler nested) parent = nested;
      else if (child != opener.foreign().getLast()) return;
    }
    for (int index = opener.foreign().size() - 1; index >= 0; index--) {
      var child = opener.foreign().get(index);
      if (index == opener.foreign().size() - 1) child.setFocused(true);
      var host = index == 0 ? screen : (ContainerEventHandler) opener.foreign().get(index - 1);
      if (NativeScreens.current(Minecraft.getInstance()) != screen
          || !host.children().contains(child)) return;
      host.setFocused(child);
    }
  }

  /** Called by the original mount exactly once per caller-owned host turn. */
  void update() {
    ClientSettingsRuntime.requireClientThread();
    if (updating)
      throw new PolicyRefusal("popup.reentrant_update", "Do not recursively update popup layers.");
    if (closed || !visible || !root.isOpen()) {
      root.updateSharedCached();
      return;
    }
    updating = true;
    try {
      boolean forceReflow = reflowRequested;
      reflowRequested = false;
      var mounts = new ArrayList<ClientUiMount>();
      mounts.add(root);
      for (var layer : List.copyOf(layers))
        if (layer.mount != null && layer.mount.isOpen()) mounts.add(layer.mount);
      if (mounts.stream().anyMatch(ClientUiMount::needsLoadingPrepass))
        root.scope().refreshObservations();
      for (var mount : mounts) mount.prepareSharedRefresh();
      root.scope().refreshObservations();
      for (var mount : mounts) if (mount.isOpen()) mount.updateSharedCached();
      for (var layer : List.copyOf(layers)) {
        if (!layers.contains(layer)) continue;
        if (!layer.scope.isOpen()) {
          remove(layer, PopupCloseReason.BRANCH_RETIRED);
          continue;
        }
        if (layer.requested != null) {
          remove(layer, layer.requested);
          continue;
        }
        PopupAnchor.Capture anchor = null;
        if (layer.options.presentation() instanceof PopupOptions.Popover popover) {
          anchor = popover.anchor().capture().orElse(null);
          if (anchor == null || !anchor.admission().allowed()) {
            remove(layer, PopupCloseReason.ANCHOR_LOST);
            continue;
          }
        }
        if (!layer.admission.allowed()) {
          remove(layer, PopupCloseReason.BRANCH_RETIRED);
          continue;
        }
        try {
          layer.title =
              layer.scope.project(layer.titleSource.dependencies(), layer.titleSource::resolve);
          layer.arrange(anchor);
          if (forceReflow
              || !layer.bodyBounds.equals(layer.mount.mountedBounds())
              || layer.mount.mountedTheme() != root.mountedTheme())
            layer.mount.reflow(layer.bodyBounds, root.mountedTheme());
          boolean retryBefore = layer.feedbackFailure;
          layer.updateGuard();
          if (retryBefore != layer.feedbackFailure) {
            layer.arrange(anchor);
            if (!layer.bodyBounds.equals(layer.mount.mountedBounds()))
              layer.mount.reflow(layer.bodyBounds, root.mountedTheme());
          }
        } catch (RuntimeException | Error failed) {
          layer.rememberFailure(
              "popup.layout_failed",
              "The popup could not update its placement.",
              failed,
              layer.admission,
              UiViewFailure.Kind.PROJECTION);
          remove(layer, PopupCloseReason.PLACEMENT_UNAVAILABLE);
        }
      }
      activateTop();
      var returning = restorePending;
      restorePending = null;
      resumePending = false;
      if (returning != null) restore(returning);
    } finally {
      updating = false;
    }
  }

  private void activateTop() {
    // Every failed activation removes at least one layer; never leave a failed top covering a
    // usable parent. Cleanup attempts are recorded independently by remove/dispose.
    for (int attempt = 0; attempt < MAXIMUM_LAYERS && top() != null; attempt++) {
      var active = top();
      try {
        root.inputEnabled(false);
        for (var layer : List.copyOf(layers)) {
          if (layer == active) continue;
          layer.closeButton.active = false;
          if (layer.state == PopupHandle.State.ACTIVE)
            layer.epoch = Math.incrementExact(layer.epoch);
          layer.state = PopupHandle.State.COVERED;
          layer.setInteractive(false);
          layer.mount.inputEnabled(false);
        }
        boolean entering = active.state != PopupHandle.State.ACTIVE;
        active.state = PopupHandle.State.ACTIVE;
        active.setInteractive(true);
        active.mount.inputEnabled(true);
        if (entering) {
          active.epoch = Math.incrementExact(active.epoch);
          active.arrange(active.currentAnchor);
          active.mount.updateSharedCached();
          screen.setFocused(this);
          setFocused((GuiEventListener) null);
          setDragging(false);
          if (!NativePopupFocus.tab(this, true)) setFocused(active.closeButton);
        }
        break;
      } catch (RuntimeException | Error failed) {
        active.rememberFailure(
            "popup.activation_failed",
            "The popup could not accept input.",
            failed,
            active.admission,
            UiViewFailure.Kind.PROJECTION);
        remove(active, PopupCloseReason.PLACEMENT_UNAVAILABLE);
      }
    }
    if (layers.isEmpty()) root.inputEnabled(true);
    if (suspendedFocus != null && Minecraft.getInstance().isWindowActive()) {
      var focus = suspendedFocus;
      suspendedFocus = null;
      if (focus.layer() == top() && (getFocused() == null || screen.getFocused() == null))
        restore(focus);
    }
  }

  private void remove(Layer layer, PopupCloseReason reason) {
    int index = layers.indexOf(layer);
    if (index < 0) {
      layer.dispose(reason);
      return;
    }
    var opener = layer.opener;
    blockTails();
    for (int at = layers.size() - 1; at >= index; at--) {
      var removed = layers.remove(at);
      removed.dispose(at == index ? reason : PopupCloseReason.BRANCH_RETIRED);
    }
    setFocused((GuiEventListener) null);
    // Do not restore a different native target inside the closing dispatch.
    resumePending = true;
    restorePending = opener;
  }

  void visible(boolean value) {
    ClientSettingsRuntime.requireClientThread();
    if (closed || visible == value) return;
    if (!value && top() != null) suspendedFocus = captureOpener();
    visible = value;
    blockTails();
    setFocused((GuiEventListener) null);
    for (var layer : layers) {
      layer.epoch = Math.incrementExact(layer.epoch);
      layer.setInteractive(false);
      layer.mount.visibleShared(value);
      layer.state = value ? PopupHandle.State.PENDING : PopupHandle.State.SUSPENDED;
    }
  }

  private void retireFromRoot() {
    closed = true;
    restorePending = null;
    suspendedFocus = null;
    inputReflowLayer = null;
    resumePending = false;
    for (int index = layers.size() - 1; index >= 0; index--)
      layers.get(index).dispose(PopupCloseReason.HOST_CLOSED);
    layers.clear();
    setFocused((GuiEventListener) null);
    heldButtons.clear();
    blockedButtons.clear();
    heldKeys.clear();
    blockedKeys.clear();
  }

  @Override
  public void close() {
    if (closed) return;
    ClientSettingsRuntime.requireClientThread();
    requireMutationPhase();
    var opener = layers.isEmpty() ? null : layers.getFirst().opener;
    root.scope()
        .update(
            () -> {
              retireFromRoot();
              root.inputEnabled(true);
              retirement.close();
            });
    restore(opener);
  }

  @Override
  public List<? extends GuiEventListener> children() {
    var layer = top();
    return attached()
            && layer != null
            && layer.state == PopupHandle.State.ACTIVE
            && layer.requested == null
            && layer.admission.allowed()
            && layer.mount != null
        ? List.of(layer.mount, layer.closeButton)
        : List.of();
  }

  @Override
  public void setFocused(GuiEventListener listener) {
    if (listener != null && !children().contains(listener)) return;
    if (getFocused() != listener) super.setFocused(listener);
  }

  @Override
  public void setFocused(boolean focused) {
    if (focused || inputReflowLayer != null) return;
    if (top() != null && getFocused() != null) suspendedFocus = captureOpener();
    NativeInputCaptures.cancelFocused(this);
    setDragging(false);
    setFocused((GuiEventListener) null);
  }

  boolean beginInputReflow() {
    var active = top();
    if (inputReflowLayer != null
        || !isActiveMount(active == null ? null : active.mount)
        || getFocused() != active.mount
        || !active.mount.beginInputReflow()) return false;
    inputReflowLayer = active;
    return true;
  }

  boolean finishInputReflow(boolean keep) {
    var retained = inputReflowLayer;
    inputReflowLayer = null;
    if (retained == null) return false;
    boolean accepted =
        retained.mount != null
            && retained.mount.finishInputReflow(
                keep && top() == retained && isActiveMount(retained.mount));
    if (accepted) setFocused(retained.mount);
    else setFocused(false);
    return accepted;
  }

  @Override
  public boolean isMouseOver(double x, double y) {
    return attached() && hasModalLayer();
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    if (!attached()) return false;
    if (buttonIndex(button)) heldButtons.set(button);
    if (buttonIndex(button) && blockedButtons.get(button)) return true;
    var layer = top();
    if (layer == null) return resumePending;
    if (layer.state != PopupHandle.State.ACTIVE || !layer.admission.allowed()) return true;
    if (!layer.bounds.contains(x, y)) {
      if (button == InputConstants.MOUSE_BUTTON_LEFT && layer.options.dismissOnOutsideClick())
        layer.requestClose(PopupCloseReason.OUTSIDE_PRESS);
      if (buttonIndex(button)) blockedButtons.set(button);
      return true;
    }
    super.mouseClicked(x, y, button);
    screen.setFocused(this);
    return true;
  }

  @Override
  public boolean mouseReleased(double x, double y, int button) {
    if (!attached()) return false;
    if (buttonIndex(button)) heldButtons.clear(button);
    boolean blocked = buttonIndex(button) && blockedButtons.get(button);
    if (buttonIndex(button)) blockedButtons.clear(button);
    if (blocked) {
      setDragging(false);
      return true;
    }
    if (top() == null) return resumePending;
    if (top().state != PopupHandle.State.ACTIVE || !top().admission.allowed())
      NativeInputCaptures.cancelFocused(this);
    else if (!NativeInputCaptures.release(this, button)) super.mouseReleased(x, y, button);
    setDragging(false);
    return true;
  }

  @Override
  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    if (!attached()) return false;
    if (buttonIndex(button) && blockedButtons.get(button)) return true;
    if (top() == null) return resumePending;
    if (top().state != PopupHandle.State.ACTIVE || !top().admission.allowed()) {
      NativeInputCaptures.cancelFocused(this);
      return true;
    }
    if (!NativeInputCaptures.drag(this, x, y, button, dx, dy))
      super.mouseDragged(x, y, button, dx, dy);
    return true;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    if (!attached() || !hasModalLayer()) return false;
    if (top() != null
        && top().state == PopupHandle.State.ACTIVE
        && top().requested == null
        && top().admission.allowed()
        && top().bounds.contains(x, y)) super.mouseScrolled(x, y, horizontal, vertical);
    return true;
  }

  @Override
  public boolean keyPressed(int key, int scan, int modifiers) {
    if (!attached()) return false;
    if (keyIndex(key)) heldKeys.set(key);
    if (keyIndex(key) && blockedKeys.get(key)) return true;
    var layer = top();
    if (layer == null) return resumePending;
    if (layer.state != PopupHandle.State.ACTIVE || !layer.admission.allowed()) return true;
    if (key == InputConstants.KEY_ESCAPE && NativeInputCaptures.escapeFocused(this)) return true;
    if (forwardKey(key, scan, modifiers)) return true;
    if (key == InputConstants.KEY_TAB) {
      NativePopupFocus.tab(this, !shiftModifier(modifiers));
      return true;
    }
    if (key == InputConstants.KEY_ESCAPE && layer.options.dismissOnEscape())
      layer.requestClose(PopupCloseReason.ESCAPE);
    return true;
  }

  @Override
  public boolean keyReleased(int key, int scan, int modifiers) {
    if (!attached()) return false;
    if (keyIndex(key)) heldKeys.clear(key);
    boolean blocked = keyIndex(key) && blockedKeys.get(key);
    if (keyIndex(key)) blockedKeys.clear(key);
    if (blocked) return true;
    if (top() == null) return resumePending;
    if (top().state == PopupHandle.State.ACTIVE
        && top().requested == null
        && top().admission.allowed()) forwardKeyRelease(key, scan, modifiers);
    return true;
  }

  @Override
  public boolean charTyped(int codepoint, int modifiers) {
    if (!attached() || !hasModalLayer()) return false;
    var blocking = (BitSet) blockedKeys.clone();
    if (keyIndex(InputConstants.KEY_LSHIFT)) blocking.clear(InputConstants.KEY_LSHIFT);
    if (keyIndex(InputConstants.KEY_RSHIFT)) blocking.clear(InputConstants.KEY_RSHIFT);
    if (!blocking.isEmpty() || top() == null) return true;
    if (top().state == PopupHandle.State.ACTIVE && top().admission.allowed())
      forwardCharacter(codepoint, modifiers);
    return true;
  }

  public Component narrationMessage() {
    var layer = top();
    if (!attached()
        || layer == null
        || layer.mount == null
        || layer.requested != null
        || layer.state != PopupHandle.State.ACTIVE
        || !layer.admission.allowed()) return Component.empty();
    return layer.title.copy().append(". ").append(layer.mount.readingContent().narrationMessage());
  }

  @Override
  public NarrationPriority narrationPriority() {
    return attached()
            && top() != null
            && top().state == PopupHandle.State.ACTIVE
            && top().requested == null
            && top().admission.allowed()
        ? NarrationPriority.FOCUSED
        : NarrationPriority.NONE;
  }

  @Override
  public void updateNarration(NarrationElementOutput output) {
    if (!attached()
        || top() == null
        || top().mount == null
        || top().closeButton == null
        || top().requested != null
        || top().state != PopupHandle.State.ACTIVE
        || !top().admission.allowed()) return;
    output.add(NarratedElementType.TITLE, top().title);
    if (getFocused() == top().closeButton) top().closeButton.updateNarration(output);
    else top().mount.updateNarration(output);
  }

  @Override
  public void render(FormCanvas canvas, int x, int y, float delta) {
    if (!attached()) return;
    boolean previous = painting;
    painting = true;
    try {
      var theme = root.mountedTheme();
      for (var layer : layers) {
        if (layer.state == PopupHandle.State.PENDING
            || layer.state == PopupHandle.State.CLOSED
            || layer.state == PopupHandle.State.SUSPENDED
            || layer.requested != null
            || !layer.admission.allowed()
            || layer.mount == null) continue;
        var b = layer.bounds;
        canvas.fill(
            0,
            0,
            screen.width,
            screen.height,
            theme.values().value(ThemeValues.Role.SURFACE_SCRIM));
        canvas.fill(
            b.x(),
            b.y(),
            b.x() + b.width(),
            b.y() + b.height(),
            theme.values().value(ThemeValues.Role.SURFACE_POPUP));
        canvas.hLine(
            b.x(), b.x() + b.width() - 1, b.y(), theme.values().value(ThemeValues.Role.LINE));
        theme.wrap(
            canvas,
            Minecraft.getInstance().font,
            ClientTheme.TextRole.VALUE,
            layer.title,
            layer.titleBounds.x(),
            layer.titleBounds.y(),
            layer.titleBounds.width());
        layer.mount.render(canvas, x, y, delta);
        canvas.widget(
            layer.closeButton,
            layer.state == PopupHandle.State.ACTIVE ? x : Integer.MIN_VALUE,
            layer.state == PopupHandle.State.ACTIVE ? y : Integer.MIN_VALUE,
            delta);
      }
    } finally {
      painting = previous;
    }
  }

  private final class Layer implements PopupHandle {
    final UiScope scope;
    UiDisclosure admission;
    List<UiRead<?>> guardInputs = List.of();
    UiLocal<String> feedback;
    UiLocal<Boolean> interactive;
    List<UiRead<?>> closeReads = List.of();
    Set<FieldBinding.Identity<?, ?>> fields = Set.of();
    UiRead<String> feedbackView;
    UiCommand<Void> closeCommand;
    PopupOptions options;
    UiText titleSource;
    Component title;
    ClientUiMount mount;
    Button closeButton;
    FormGeometry.Placement bounds, bodyBounds, titleBounds;
    PopupAnchor.Capture currentAnchor;
    Opener opener;
    State state = State.PENDING;
    PopupCloseReason requested, reason;
    UiViewFailure failure;
    ValidationReport lifecycle = ValidationReport.VALID;
    UiDisclosure feedbackAdmission = UiDisclosure.OPEN;
    final UiDisclosure unavailableDetails =
        UiDisclosure.capture(
            () -> {
              throw new PolicyRefusal(
                  "popup.details_unavailable", "These popup details are unavailable.");
            });
    PopupCloseReason feedbackReason;
    boolean feedbackFailure, feedbackPrivate, guardNeedsRetry;
    List<Object> guardStamp;
    long epoch = 1, buttonEpoch;
    UiAvailability closeAvailability = UiAvailability.READY;

    Layer(
        UiScope admitted,
        UiText source,
        Component title,
        PopupOptions options,
        UiDisclosure admission,
        Opener opener) {
      scope = admitted;
      this.titleSource = source;
      this.title = title;
      this.options = options;
      this.admission = admission;
      this.opener = opener;
    }

    void initialize() {
      scope.onRetire(
          () -> {
            state = State.CLOSED;
            if (reason == null) reason = PopupCloseReason.BRANCH_RETIRED;
          });
      admission =
          UiDisclosure.all(
              List.of(admission, scope.captureDisclosure(List.of())), scope.disclosureLimit());
      guardInputs = List.copyOf(options.dismissGuard().dependencies());
      feedback = scope.local("popup-feedback", ValueTypes.text(4096), "");
      interactive = scope.local("popup-interactive", ValueTypes.bool(), false);
      var closeInputs = new ArrayList<UiRead<?>>(guardInputs);
      closeInputs.add(interactive);
      closeReads = List.copyOf(closeInputs);
      var inputs = new ArrayList<UiRead<?>>(List.of(feedback));
      inputs.addAll(guardInputs);
      feedbackView =
          scope.derive(
              new ViewStateKey<>(DocumentId.parse("reform:popup-feedback"), ValueTypes.text(4096)),
              inputs,
              values -> values.value(feedback));
      closeCommand =
          new UiCommand<>() {
            public List<UiRead<?>> dependencies() {
              return closeReads;
            }

            public UiAvailability availability() {
              return dismissalAvailability(PopupCloseReason.CLOSE_ACTION);
            }

            public UiActionResult invoke(Void ignored) {
              return requestClose(PopupCloseReason.CLOSE_ACTION);
            }
          };
    }

    void setInteractive(boolean value) {
      if (interactive != null && scope.isOpen() && interactive.snapshot().value() != value)
        interactive.replace(value);
    }

    void arrange(PopupAnchor.Capture anchor) {
      currentAnchor = anchor;
      var client = Minecraft.getInstance();
      var theme = root.mountedTheme();
      var values = theme.values();
      int padding = values.value(ThemeValues.Role.SPACE_CONTENT);
      int gap = values.value(ThemeValues.Role.SPACE_INLINE);
      int buttonHeight = values.value(ThemeValues.Role.CONTROL_HEIGHT);
      var closeText =
          feedbackFailure
              ? Component.translatableWithFallback("reform.popup.retry_close", "Retry close")
              : Component.translatableWithFallback("reform.popup.close", "Close");
      int closeWidth =
          Math.max(
              values.value(ThemeValues.Role.CONTROL_MINIMUM_WIDTH),
              Math.addExact(
                  client.font.width(closeText),
                  values.value(ThemeValues.Role.CONTROL_CAPTION_PADDING)));
      int minimumWidth =
          Math.max(options.minimumSize().width(), Math.addExact(2 * padding, closeWidth));
      int minimumHeight =
          Math.max(
              options.minimumSize().height(),
              Math.addExact(2 * padding + gap, buttonHeight * 2 + 16));
      var preferred =
          new FormGeometry.Size(
              Math.max(minimumWidth, options.preferredSize().width()),
              Math.max(minimumHeight, options.preferredSize().height()));
      var offer =
          new PopupLayout.Offer(
              new FormGeometry.Placement(0, 0, screen.width, screen.height),
              preferred,
              new FormGeometry.Size(minimumWidth, minimumHeight),
              values.value(ThemeValues.Role.SPACE_SCREEN),
              values.value(ThemeValues.Role.SPACE_RELATED));
      PopupLayout.Result result =
          options.presentation() instanceof PopupOptions.Popover popover
              ? PopupLayout.popover(
                  offer,
                  Objects.requireNonNull(anchor).geometry(),
                  popover.side(),
                  popover.alignment(),
                  client.font.isBidirectional())
              : PopupLayout.dialog(offer);
      if (result instanceof PopupLayout.Refused refused)
        throw new PolicyRefusal(refused.code(), refused.fallback());
      bounds = ((PopupLayout.Placed) result).bounds();
      int available = bounds.width() - 2 * padding;
      int titleWidth = Math.max(1, available - closeWidth - gap);
      boolean stacked = titleWidth < values.value(ThemeValues.Role.MEASURE_TEXT_MINIMUM);
      if (stacked) titleWidth = available;
      int titleHeight =
          Math.max(
              client.font.lineHeight,
              client.font.split(title, titleWidth).size() * client.font.lineHeight);
      int header = stacked ? titleHeight + gap + buttonHeight : Math.max(titleHeight, buttonHeight);
      int bodyHeight = bounds.height() - 2 * padding - header - gap;
      if (bodyHeight < buttonHeight + 8)
        throw new PolicyRefusal(
            "popup.no_space", "There is not enough room for popup content and its Close action.");
      titleBounds =
          new FormGeometry.Placement(
              bounds.x() + padding, bounds.y() + padding, titleWidth, titleHeight);
      bodyBounds =
          new FormGeometry.Placement(
              bounds.x() + padding, bounds.y() + padding + header + gap, available, bodyHeight);
      if (closeButton == null || buttonEpoch != epoch) {
        long captured = epoch;
        closeButton =
            theme.button(
                closeText,
                ignored -> {
                  if (epoch == captured
                      && state == State.ACTIVE
                      && attached()
                      && top() == this
                      && admission.allowed()) requestClose(PopupCloseReason.CLOSE_ACTION);
                },
                0,
                0,
                closeWidth);
        buttonEpoch = epoch;
      }
      closeButton.setPosition(
          bounds.x() + bounds.width() - padding - closeWidth,
          bounds.y() + padding + (stacked ? titleHeight + gap : 0));
      closeButton.setWidth(closeWidth);
      closeButton.setHeight(buttonHeight);
      closeButton.active = closeAvailability.available();
    }

    UiAvailability dismissalAvailability(PopupCloseReason request) {
      if (!attached()
          || top() != this
          || state != State.ACTIVE
          || requested != null
          || !admission.allowed())
        return UiAvailability.blocked("popup.not_current", "This popup is not the active layer.");
      if (guardNeedsRetry) return UiAvailability.READY;
      // Mounted commands already run in their declared projection. Nesting another projection
      // here would attempt to enter a mutable phase while the row is being projected.
      return options.dismissGuard().availability(request);
    }

    void updateGuard() {
      if (feedbackPrivate && !feedbackAdmission.allowed()) {
        feedback.replace("");
        feedbackFailure = false;
        feedbackPrivate = false;
        feedbackReason = null;
        guardStamp = null;
      }
      if (top() != this || state == State.CLOSED || guardNeedsRetry) return;
      UiDisclosure captured = unavailableDetails;
      try {
        var stamp =
            scope.project(
                guardInputs,
                () -> {
                  var result = new ArrayList<Object>();
                  for (var input : guardInputs) {
                    result.add(input.snapshot().revision());
                    result.add(input.disclosure());
                  }
                  return List.copyOf(result);
                });
        if (stamp.equals(guardStamp)) return;
        guardStamp = stamp;
        captured = scope.captureDisclosure(guardInputs);
        if (!captured.allowed()) {
          closeAvailability =
              UiAvailability.blocked("popup.dismiss_unavailable", "Closing is unavailable.");
          closeButton.active = false;
          return;
        }
        var ready =
            scope.project(
                guardInputs,
                () -> options.dismissGuard().availability(PopupCloseReason.CLOSE_ACTION));
        closeAvailability = feedbackFailure ? UiAvailability.READY : ready;
        closeButton.active = closeAvailability.available();
        feedbackAdmission = captured;
        if (!feedbackFailure) {
          var reason = feedbackReason == null ? PopupCloseReason.CLOSE_ACTION : feedbackReason;
          var observed =
              reason == PopupCloseReason.CLOSE_ACTION
                  ? ready
                  : scope.project(guardInputs, () -> options.dismissGuard().availability(reason));
          feedbackPrivate = !observed.available();
          feedback.replace(
              observed.available() ? "" : observed.report().issues().getFirst().fallback());
        }
      } catch (RuntimeException | Error failed) {
        // Retry is an explicit presentation check, not permission to close or enter a domain
        // effect.
        closeAvailability = UiAvailability.READY;
        closeButton.active = true;
        feedbackAdmission = captured;
        feedbackFailure = true;
        feedbackPrivate = false;
        guardNeedsRetry = true;
        feedback.replace("The dismissal check failed. Retry close to check it again.");
        rememberFailure(
            "popup.dismiss_failed",
            "The popup's dismissal guard could not be checked.",
            failed,
            captured,
            UiViewFailure.Kind.PROJECTION);
      }
    }

    void rememberFailure(
        String code,
        String text,
        Throwable cause,
        UiDisclosure disclosure,
        UiViewFailure.Kind kind) {
      var summary = new PolicyRefusal(code, text).report();
      if (lifecycle.issues().size() < 16
          && lifecycle.issues().stream().noneMatch(issue -> issue.code().equals(code)))
        lifecycle = lifecycle.and(summary);
      failure = new UiViewFailure(summary, cause, disclosure, kind);
      lastFailure = failure;
      record(code, text);
    }

    @Override
    public State state() {
      return state;
    }

    @Override
    public Optional<PopupCloseReason> closeReason() {
      return Optional.ofNullable(reason);
    }

    @Override
    public ValidationReport lifecycleReport() {
      return lifecycle;
    }

    @Override
    public Optional<UiViewFailure> failure() {
      return Optional.ofNullable(failure);
    }

    @Override
    public UiActionResult requestClose(PopupCloseReason request) {
      Objects.requireNonNull(request);
      if (request != PopupCloseReason.CLOSE_ACTION
          && request != PopupCloseReason.ESCAPE
          && request != PopupCloseReason.OUTSIDE_PRESS
          && request != PopupCloseReason.PROGRAMMATIC)
        throw new IllegalArgumentException("Forced retirement reasons belong to the actual host");
      if (state == State.CLOSED)
        return new UiActionResult.Refused(
            new PolicyRefusal("popup.closed", "This popup has closed.").report(), Optional.empty());
      requireCurrent();
      UiActionResult[] result = new UiActionResult[1];
      root.scope()
          .update(
              () -> {
                UiDisclosure captured = unavailableDetails;
                try {
                  if (top() != this || state != State.ACTIVE || requested != null) {
                    result[0] =
                        new UiActionResult.Refused(
                            new PolicyRefusal(
                                    "popup.not_current", "This popup is not the active layer.")
                                .report(),
                            Optional.empty());
                    return;
                  }
                  captured = scope.captureDisclosure(guardInputs);
                  if (!captured.allowed()) {
                    result[0] =
                        new UiActionResult.Refused(
                            new PolicyRefusal(
                                    "popup.dismiss_unavailable", "Closing is unavailable.")
                                .report(),
                            Optional.empty());
                    return;
                  }
                  feedbackReason = request;
                  feedbackFailure = false;
                  guardNeedsRetry = false;
                  guardStamp = null;
                  var ready = scope.project(guardInputs, () -> dismissalAvailability(request));
                  if (!ready.available()) {
                    feedbackAdmission = captured;
                    feedbackPrivate = true;
                    if (captured.allowed())
                      feedback.replace(ready.report().issues().getFirst().fallback());
                    result[0] = new UiActionResult.Refused(ready.report(), Optional.empty());
                  } else {
                    requested = request;
                    setInteractive(false);
                    mount.inputEnabled(false);
                    closeButton.active = false;
                    blockTails();
                    result[0] = new UiActionResult.Applied();
                  }
                } catch (RuntimeException | Error failed) {
                  feedbackAdmission = captured;
                  feedbackReason = request;
                  feedbackFailure = true;
                  feedbackPrivate = false;
                  guardNeedsRetry = true;
                  closeAvailability = UiAvailability.READY;
                  closeButton.active = true;
                  guardStamp = null;
                  feedback.replace("The dismissal check failed. Retry close to check it again.");
                  rememberFailure(
                      "popup.dismiss_failed",
                      "The popup could not close. Its content is retained.",
                      failed,
                      captured,
                      UiViewFailure.Kind.PROJECTION);
                  result[0] =
                      new UiActionResult.Refused(
                          new PolicyRefusal(
                                  "popup.dismiss_failed",
                                  "The popup could not close. Its content is retained.")
                              .report(),
                          captured.allowed() ? Optional.of(failed) : Optional.empty());
                }
              });
      return result[0];
    }

    void dispose(PopupCloseReason why) {
      if (state == State.CLOSED && mount == null) return;
      state = State.CLOSED;
      reason = why;
      epoch = Math.incrementExact(epoch);
      try {
        if (mount != null) {
          mount.close();
          var failed = mount.releaseFailure();
          if (failed.isPresent()) {
            var cause = failed.orElseThrow();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Popup presentation retirement failed", cause);
          }
        } else if (scope.isOpen()) scope.close();
      } catch (RuntimeException | Error failed) {
        rememberFailure(
            "popup.cleanup_failed",
            "Popup presentation cleanup failed; closure does not certify resource retirement.",
            failed,
            admission,
            UiViewFailure.Kind.CLEANUP);
      } finally {
        mount = null;
        closeButton = null;
        titleSource = null;
        options = null;
        currentAnchor = null;
        opener = null;
        guardInputs = List.of();
        guardStamp = null;
        feedbackView = null;
        feedback = null;
        interactive = null;
        closeReads = List.of();
        fields = Set.of();
      }
    }

    @Override
    public void close() {
      if (state == State.CLOSED) return;
      ClientSettingsRuntime.requireClientThread();
      requireMutationPhase();
      root.scope().update(() -> remove(this, PopupCloseReason.DISPOSED));
    }
  }
}
