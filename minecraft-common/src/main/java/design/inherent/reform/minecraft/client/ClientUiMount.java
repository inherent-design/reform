package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiBody;
import design.inherent.reform.minecraft.client.ui.UiComponent;
import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.minecraft.client.ui.UiRowFailure;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;

/**
 * A native component viewport for a caller-owned screen. Add this one stable child to the native
 * screen, call update on its host turn and reflow on resize. Neither mounting nor closing creates
 * or closes a document/workflow, and rendering never refreshes observations or invokes a factory.
 */
public final class ClientUiMount extends NativeViewport implements AutoCloseable {
  private final ClientViewContext context;
  private final MountedUiTree tree;
  private FormPanel panel;
  private FormGeometry.Placement bounds;
  private ClientTheme theme;
  private boolean visible = true;
  private boolean inputEnabled = true;
  private long inputAdmission = 1;
  private ClientPopupHost popupHost;
  private boolean rendering, dispatchingInput;
  private boolean reflowRequested;
  private boolean retainingInputReflow;
  private final StatusAnnouncements announcements;
  private net.minecraft.client.gui.screens.Screen announcementHost;
  private ClientPopupHost announcementPopup;

  private ClientUiMount(ClientViewContext context, MountedUiTree tree) {
    this.context = context;
    this.tree = tree;
    announcements = new StatusAnnouncements(tree.scope().limits().maximumScopes());
    tree.scope()
        .onRetire(
            () -> {
              if (panel != null) panel.cancelPointerCapture();
              setDragging(false);
              panel = null;
              announcements.clear();
              announcementHost = null;
              announcementPopup = null;
              visible = false;
              retainingInputReflow = false;
              setFocused((GuiEventListener) null);
            });
  }

  public static Builder builder(ClientViewContext context) {
    return new Builder(context);
  }

  /** Pure configuration until build; a built viewport owns its captured configuration. */
  public static final class Builder {
    private final ClientViewContext context;
    private UiBody body;
    private UiLimits limits = UiLimits.STANDARD;
    private FormGeometry.Placement bounds;
    private ClientTheme theme;

    private Builder(ClientViewContext context) {
      this.context = Objects.requireNonNull(context);
    }

    public <P> Builder component(UiComponent<P> component, P props) {
      Objects.requireNonNull(component);
      Objects.requireNonNull(props);
      body = scope -> component.build(scope, props);
      return this;
    }

    public Builder component(UiBody body) {
      this.body = Objects.requireNonNull(body);
      return this;
    }

    public Builder bounds(FormGeometry.Placement bounds) {
      this.bounds = Objects.requireNonNull(bounds);
      return this;
    }

    public Builder limits(UiLimits limits) {
      this.limits = Objects.requireNonNull(limits);
      return this;
    }

    public Builder theme(ClientTheme theme) {
      this.theme = Objects.requireNonNull(theme);
      return this;
    }

    public ClientUiMount build() {
      if (body == null || bounds == null || theme == null)
        throw new IllegalStateException(
            "Declare the component, content bounds, and actual host theme");
      if (bounds.width() < 1 || bounds.height() < 1)
        throw new IllegalArgumentException("A component viewport needs positive content bounds");
      return mount(
          context, limits, (scope, captured) -> captured.build(scope), body, bounds, theme);
    }
  }

  private static <P> ClientUiMount mount(
      ClientViewContext context,
      UiLimits limits,
      UiComponent<P> component,
      P props,
      FormGeometry.Placement bounds,
      ClientTheme theme) {
    Objects.requireNonNull(context).requireCurrent();
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    var tree = MountedUiTree.open(context, limits, component, props);
    try {
      var mounted = new ClientUiMount(context, tree);
      mounted.reflow(bounds, theme);
      return mounted;
    } catch (RuntimeException | Error failed) {
      try {
        tree.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failed) failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  public UiScope scope() {
    return tree.scope();
  }

  /**
   * One modal controller sharing this root's lifetime and limits. Add it after this mount as a
   * direct child of the actual native screen, render it last, and offer its input first.
   */
  public ClientPopupHost popups(net.minecraft.client.gui.screens.Screen host) {
    context.requireCurrent();
    context.checkNativeThread();
    Objects.requireNonNull(host);
    if (rendering)
      throw new design.inherent.reform.owner.PolicyRefusal(
          "popup.write_in_render", "Acquire popup services outside rendering.");
    if (popupHost == null) popupHost = new ClientPopupHost(this, host);
    else if (!popupHost.belongsTo(host))
      throw new design.inherent.reform.owner.PolicyRefusal(
          "popup.foreign_host", "This popup controller belongs to a different native screen.");
    return popupHost;
  }

  static ClientUiMount child(
      ClientUiMount parent,
      UiScope admitted,
      UiBody body,
      FormGeometry.Placement bounds,
      ClientTheme theme,
      design.inherent.reform.presentation.ui.UiDisclosure admission,
      java.util.Set<ClientFieldParts<?>> fields) {
    parent.context.requireCurrent();
    parent.context.checkNativeThread();
    if (admitted == parent.scope() || !parent.scope().contains(admitted))
      throw new IllegalArgumentException("A popup must borrow an owned child of this root");
    var tree = MountedUiTree.child(admitted, body, admission, fields);
    try {
      var child = new ClientUiMount(parent.context, tree);
      child.inputEnabled(false);
      child.reflow(bounds, theme);
      return child;
    } catch (RuntimeException | Error failed) {
      try {
        tree.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failed) failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  ClientTheme mountedTheme() {
    return theme;
  }

  FormGeometry.Placement mountedBounds() {
    return bounds;
  }

  boolean locallyVisible() {
    return visible && isOpen();
  }

  String focusBookmark() {
    return panel == null ? null : panel.rememberedFocusKey();
  }

  void restoreInputFocus(String key) {
    if (!visible || !inputEnabled || !isOpen() || panel == null) return;
    panel.restoreFocus(key);
    if (panel.getFocused() != null) setFocused(panel);
  }

  /** Keep the parent visible, but permanently revoke its earlier callback admission. */
  void inputEnabled(boolean value) {
    context.requireCurrent();
    context.checkNativeThread();
    if (inputEnabled == value) return;
    if (!value) {
      cancelCapturedInteraction();
      setFocused(false);
      announcements.clear();
    }
    inputAdmission = Math.incrementExact(inputAdmission);
    inputEnabled = value;
    if (value && visible && isOpen()) reflow(bounds, theme);
  }

  boolean needsLoadingPrepass() {
    return tree.needsLoadingPrepass();
  }

  void prepareSharedRefresh() {
    if (visible) tree.prepareSharedRefresh();
  }

  void updateSharedCached() {
    update(false);
  }

  /**
   * Explicit opt-in developer capture; no source refresh, UI construction or service invocation.
   */
  public ClientUiInspectionSnapshot inspect(
      design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits limits) {
    context.requireCurrent();
    context.checkNativeThread();
    return tree.inspect(limits);
  }

  /**
   * Interrupt the actual focused local gesture. Text keeps its raw buffer; use
   * escapeCapturedInteraction for an explicit discard. Does not close this mount, edit a document,
   * cancel a service operation, or claim rollback.
   */
  public boolean cancelCapturedInteraction() {
    if (!visible || !isOpen() || panel == null) return false;
    context.requireCurrent();
    context.checkNativeThread();
    return NativeInputCaptures.cancelFocused(this);
  }

  /** Explicit Escape may discard authored raw text; focus loss only interrupts its proposal. */
  public boolean escapeCapturedInteraction() {
    if (!visible || !isOpen() || panel == null) return false;
    context.requireCurrent();
    context.checkNativeThread();
    return NativeInputCaptures.escapeFocused(this);
  }

  /**
   * Offer a real native drag before a caller-owned screen's normal dispatch. NativeFormScreen
   * already forwards this. Only the current admitted focus path can retain a non-left button.
   */
  public boolean dragCapturedInteraction(double x, double y, int button, double dx, double dy) {
    if (!visible || !isOpen() || panel == null) return false;
    context.requireCurrent();
    context.checkNativeThread();
    return NativeInputCaptures.drag(this, x, y, button, dx, dy);
  }

  /** Offer a real native release before the caller's normal handler; never search other mounts. */
  public boolean releaseCapturedInteraction(int button) {
    if (!visible || !isOpen() || panel == null) return false;
    context.requireCurrent();
    context.checkNativeThread();
    return NativeInputCaptures.release(this, button);
  }

  /**
   * Cached local-input readiness for a caller-owned Save policy. True means finish or cancel the
   * gesture first; this neither commits its proposal nor grants document write authority.
   */
  public boolean hasCapturedInteraction() {
    context.requireCurrent();
    context.checkNativeThread();
    return tree.hasCapturedInteraction();
  }

  boolean beginInputReflow() {
    if (retainingInputReflow
        || !visible
        || !isOpen()
        || panel == null
        || getFocused() != panel
        || !(hasCapturedInteraction() || NativeInputCaptures.hasPointerCapture(this))) return false;
    retainingInputReflow = true;
    return true;
  }

  boolean finishInputReflow(boolean keep) {
    retainingInputReflow = false;
    if (keep
        && visible
        && isOpen()
        && panel != null
        && getFocused() == panel
        && Minecraft.getInstance().isWindowActive()
        && (hasCapturedInteraction() || NativeInputCaptures.hasPointerCapture(this))) return true;
    setFocused(false);
    return false;
  }

  public boolean isOpen() {
    return tree.isOpen();
  }

  public Optional<UiActionResult> lastAction() {
    return tree.lastAction();
  }

  public List<UiRowFailure> rowFailures() {
    return tree.rowFailures();
  }

  public List<design.inherent.reform.minecraft.client.ui.UiDisclosureFailure> disclosureFailures() {
    return tree.disclosureFailures();
  }

  /** Persistent authored text only; hidden and closed mounts disclose no cached content. */
  public UiReadingContent readingContent() {
    if (!visible || !inputEnabled || !isOpen()) return UiReadingContent.EMPTY;
    context.requireCurrent();
    return tree.readingContent();
  }

  /** Original local cause and safe report; never an operation result or retry capability. */
  public Optional<design.inherent.reform.minecraft.client.ui.UiViewFailure> viewFailure() {
    context.requireCurrent();
    return isOpen() ? tree.viewFailure() : Optional.empty();
  }

  /** Enable declared polite status regions while this mount is an actual child of this screen. */
  public void statusAnnouncements(net.minecraft.client.gui.screens.Screen host) {
    context.requireCurrent();
    tree.scope().requireCurrent();
    Objects.requireNonNull(host);
    if (announcementHost == host) return;
    announcementHost = host;
    announcementPopup = null;
    announcements.clear();
  }

  void statusAnnouncements(ClientPopupHost host) {
    announcementPopup = Objects.requireNonNull(host);
    announcementHost = host.nativeScreen();
    announcements.clear();
  }

  /** Explicit cached-observation/update boundary; never call this from paint or measurement. */
  public void update() {
    if (popupHost != null && popupHost.isOpen()) popupHost.update();
    else update(true);
  }

  private void update(boolean observe) {
    context.requireCurrent();
    if (visible) {
      boolean changed = observe ? tree.refresh(false) : tree.refreshCached(false);
      if (changed || reflowRequested) reflow(bounds, theme);
    }
    if (visible
        && inputEnabled
        && isOpen()
        && announcementHost != null
        && NativeScreens.current(Minecraft.getInstance()) == announcementHost
        && (announcementPopup == null
            ? announcementHost.children().contains(this)
            : announcementPopup.isActiveMount(this))) {
      long now = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
      announcements.observe(tree.announcementOffers(), now);
      announcements
          .poll(now, FormPanel.editingText(announcementHost))
          .ifPresent(delivery -> delivery.deliver(NativeStatusAnnouncements::request));
    } else announcements.clear();
  }

  /** Suspension preserves local data while removing native input/render participation. */
  public void visible(boolean value) {
    visible(value, true);
  }

  void visibleShared(boolean value) {
    visible(value, false);
  }

  private void visible(boolean value, boolean observe) {
    context.requireCurrent();
    if (visible == value) return;
    inputAdmission = Math.incrementExact(inputAdmission);
    if (popupHost != null && popupHost.isOpen()) popupHost.visible(value);
    visible = value;
    if (!value) {
      retainingInputReflow = false;
      announcements.clear();
      tree.hide();
      if (panel != null) panel.cancelPointerCapture();
      setDragging(false);
      setFocused((GuiEventListener) null);
    } else {
      if (observe) tree.refresh(false);
      else tree.refreshCached(false);
      reflow(bounds, theme);
    }
  }

  public void reflow(FormGeometry.Placement bounds, ClientTheme theme) {
    context.requireCurrent();
    tree.scope().requireCurrent();
    Objects.requireNonNull(bounds);
    Objects.requireNonNull(theme);
    if (bounds.width() < 1 || bounds.height() < 1)
      throw new IllegalArgumentException("A component viewport needs a positive measured offer");
    reflowRequested = false;
    var old = panel;
    var bookmark = old == null ? null : old.bookmark();
    String focus = old == null ? null : old.rememberedFocusKey();
    boolean wasFocused = old != null && getFocused() == old;
    boolean wasDragging = isDragging();
    GuiEventListener captured =
        wasFocused && wasDragging && old.isDragging() && !old.scrollbarDragging()
            ? old.getFocused()
            : null;
    var next =
        new FormPanel(
            Minecraft.getInstance(),
            bounds.x(),
            bounds.y(),
            bounds.width(),
            bounds.height(),
            false,
            theme);
    long capturedAdmission = inputAdmission;
    tree.append(
        next,
        theme,
        effect ->
            () -> {
              if (visible && inputEnabled && inputAdmission == capturedAdmission && isOpen())
                effect.run();
            },
        // A native parent finishes focus and drag admission after the child callback returns.
        // Replacing that parent inside this effect loses its just-started pointer capture.
        () -> reflowRequested = true,
        () -> setFocused(next));
    next.readingContent(tree::readingContent);
    next.finish(0);
    tree.bindAnchors(this, next);
    // Old and new panels may refer to the same retained native control. Clear the old
    // container's focus before restoring that control, so it cannot clear the new focus.
    if (old != null) old.cancelPointerCapture();
    if (wasFocused) setFocused((GuiEventListener) null);
    if (bookmark != null) next.restore(bookmark);
    if (inputEnabled) next.restoreFocus(focus);
    else next.rememberFocus(focus);
    this.bounds = bounds;
    this.theme = theme;
    panel = next;
    if (wasFocused) setFocused(next);
    if (wasDragging) {
      boolean retained =
          captured != null && next.getFocused() == captured && next.children().contains(captured);
      next.setDragging(retained);
      setDragging(retained);
    }
    if (popupHost != null && popupHost.isOpen()) popupHost.reflow();
  }

  @Override
  public List<? extends GuiEventListener> children() {
    return visible && inputEnabled && isOpen() && panel != null ? List.of(panel) : List.of();
  }

  @Override
  public boolean isMouseOver(double x, double y) {
    return visible && inputEnabled && isOpen() && panel != null && panel.isMouseOver(x, y);
  }

  @Override
  public void setFocused(GuiEventListener listener) {
    if (listener != null && !children().contains(listener)) return;
    // Native pointer admission reaffirms this panel after its child handled the press.
    // Clearing and restoring that same container would discard the child's focus.
    if (getFocused() != listener) super.setFocused(listener);
  }

  @Override
  public void setFocused(boolean focused) {
    if (!focused) {
      if (retainingInputReflow) return;
      cancelCapturedInteraction();
      setDragging(false);
      setFocused((GuiEventListener) null);
    }
  }

  boolean rendering() {
    return rendering;
  }

  boolean dispatchingInput() {
    return dispatchingInput;
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    boolean previous = dispatchingInput;
    dispatchingInput = true;
    try {
      return super.mouseClicked(x, y, button);
    } finally {
      dispatchingInput = previous;
    }
  }

  @Override
  public void render(FormCanvas canvas, int x, int y, float delta) {
    if (!visible || !isOpen() || panel == null) return;
    context.checkNativeThread();
    boolean previous = rendering;
    rendering = true;
    try {
      panel.render(
          canvas,
          inputEnabled ? x : Integer.MIN_VALUE,
          inputEnabled ? y : Integer.MIN_VALUE,
          delta);
    } finally {
      rendering = previous;
    }
  }

  @Override
  public NarrationPriority narrationPriority() {
    return visible && inputEnabled && isOpen() && panel != null
        ? panel.narrationPriority()
        : NarrationPriority.NONE;
  }

  @Override
  public void updateNarration(NarrationElementOutput output) {
    if (visible && inputEnabled && isOpen() && panel != null) panel.updateNarration(output);
  }

  /** Package-owned cleanup observation remains readable after the borrowed owner closes. */
  Optional<Throwable> releaseFailure() {
    return tree.scope().releaseFailure();
  }

  @Override
  public void close() {
    tree.close();
  }
}
