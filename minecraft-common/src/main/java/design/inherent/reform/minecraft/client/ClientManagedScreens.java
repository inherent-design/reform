package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.minecraft.internal.ManagedHostTransitions;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ThemeValues;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.*;
import java.util.*;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Original mount, native screens, bounded client context registry, and shared worker service. */
final class ClientManagedScreens implements ManagedScreens {
  private final ClientRegistration registration;

  ClientManagedScreens(ClientRegistration registration) {
    this.registration = registration;
  }

  public <P> ManagedScreen create(Screen parent, Component title, UiComponent<P> body, P props) {
    return create(parent, title, body, props, ManagedScreenOptions.standard());
  }

  public ManagedScreen create(Screen parent, Component title, UiBody body) {
    return create(parent, title, body, ManagedScreenOptions.standard());
  }

  public <P> ManagedScreen create(
      Screen parent, Component title, UiComponent<P> body, P props, ManagedScreenOptions options) {
    Objects.requireNonNull(body);
    Objects.requireNonNull(props);
    return create(parent, title, scope -> body.build(scope, props), options);
  }

  public ManagedScreen create(
      Screen parent, Component title, UiBody body, ManagedScreenOptions options) {
    ClientSettingsRuntime.requireClientThread();
    var client = Minecraft.getInstance();
    if (client.font == null || client.getWindow() == null)
      throw new PolicyRefusal("host.not_ready", "Create a managed screen after client startup.");
    var capturedTitle = UiText.of(Objects.requireNonNull(title)).resolve();
    return new Host(
        parent, capturedTitle, Objects.requireNonNull(body), Objects.requireNonNull(options));
  }

  private final class Host implements ManagedScreen {
    final Minecraft client = Minecraft.getInstance();
    final Screen parent;
    final UiBody body;
    final ManagedScreenOptions options;
    final OwnerContext owner;
    final HostedScreen screen;
    ClientUiMount mount;
    ClientPopupHost popups;
    ClientRegistration.Subscription subscription;
    OwnerContext.CloseHook retirementHook;
    AutoCloseable transitionSubscription;
    Screen child;
    long lastAdmission;
    Object connection;
    boolean connectionCaptured;
    volatile HostState state = HostState.CREATED;
    volatile ValidationReport report = ValidationReport.VALID;

    Host(Screen parent, Component title, UiBody body, ManagedScreenOptions options) {
      this.parent = parent;
      this.body = body;
      this.options = options;
      owner =
          new OwnerContext(
              client::execute,
              ClientSettingsRuntime.workers(),
              ClientSettingsRuntime::requireClientThread,
              OwnerContext.Limits.STANDARD);
      screen = new HostedScreen(title);
      screen.withTheme(options.theme());
      try {
        retirementHook = owner.onClose(this::retire);
        transitionSubscription = ManagedHostTransitions.register(screen, this::transitioned);
        ClientSettingsRuntime.manageContext(owner);
        subscription = registration.onTick(this::tick);
      } catch (RuntimeException | Error failed) {
        try {
          owner.close();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
        throw failed;
      }
    }

    public Screen screen() {
      return screen;
    }

    public HostState state() {
      return state;
    }

    public ClientPopupHost popups() {
      requireOpen();
      if (state != HostState.ACTIVE || NativeScreens.current(client) != screen || popups == null)
        throw new PolicyRefusal(
            "popup.host_not_current", "Open this screen before requesting its popup host.");
      return popups;
    }

    public boolean isOpen() {
      return state != HostState.CLOSED;
    }

    public ValidationReport lifecycleReport() {
      return report;
    }

    private void record(String code, String message) {
      if (report.issues().stream().anyMatch(issue -> issue.code().equals(code))) return;
      if (report.issues().size() >= 16) return;
      report = report.and(new PolicyRefusal(code, message).report());
    }

    private UiActionResult refused(String code, String message, Throwable cause) {
      record(code, message);
      return new UiActionResult.Refused(
          new PolicyRefusal(code, message).report(), Optional.ofNullable(cause));
    }

    private void requireOpen() {
      ClientSettingsRuntime.requireClientThread();
      if (!isOpen() || !owner.isOpen())
        throw new PolicyRefusal("host.closed", "This managed screen has closed.");
    }

    public void open() {
      requireOpen();
      if (state == HostState.SUSPENDED)
        throw new PolicyRefusal("host.suspended", "Return through the declared child screen.");
      try {
        NativeScreens.open(client, screen);
      } catch (RuntimeException | Error failed) {
        record(
            "host.open_failed",
            "Screen opening failed. Inspect the actual current screen before retrying.");
        throw failed;
      }
    }

    public UiActionResult openChild(Function<Screen, Screen> factory) {
      requireOpen();
      Objects.requireNonNull(factory);
      if (state != HostState.ACTIVE || NativeScreens.current(client) != screen || child != null)
        return refused("host.not_current", "Open this screen before opening its child.", null);
      final Screen next;
      try {
        next = Objects.requireNonNull(factory.apply(screen));
      } catch (RuntimeException | Error failed) {
        return refused(
            "host.child_factory_failed",
            "The child screen could not be created. Inspect the current screen before retrying.",
            failed);
      }
      if (next == screen)
        return refused("host.same_child", "A child must be a different native screen.", null);
      if (!isOpen() || NativeScreens.current(client) != screen || state != HostState.ACTIVE)
        return refused(
            "host.changed",
            "Navigation changed while creating the child; it was not opened again.",
            null);
      child = next;
      state = HostState.SUSPENDED;
      if (mount != null) mount.visible(false);
      try {
        NativeScreens.open(client, next);
      } catch (RuntimeException | Error failed) {
        return refused(
            "host.child_open_failed",
            "Child opening failed. It may already be visible; inspect the current screen before retrying.",
            failed);
      }
      return state == HostState.SUSPENDED && NativeScreens.current(client) == next
          ? new UiActionResult.Applied()
          : refused(
              "host.child_not_entered",
              "The requested child did not become current. No opening was repeated.",
              null);
    }

    public void back() {
      ClientSettingsRuntime.requireClientThread();
      boolean current = NativeScreens.current(client) == screen;
      close();
      if (current) NativeScreens.open(client, parent);
    }

    public void close() {
      if (!isOpen()) return;
      ClientSettingsRuntime.requireClientThread();
      state = HostState.CLOSED;
      child = null;
      try {
        owner.close();
      } catch (RuntimeException | Error failed) {
        record(
            "host.cleanup_failed",
            "Owned presentation cleanup failed. Logical closure does not certify resource retirement.");
      }
    }

    private void retire() {
      state = HostState.CLOSED;
      child = null;
      Throwable failed = null;
      try {
        if (subscription != null) subscription.close();
      } catch (RuntimeException | Error ex) {
        failed = ex;
      }
      try {
        if (transitionSubscription != null) transitionSubscription.close();
      } catch (Exception | Error ex) {
        if (failed == null) failed = ex;
        else if (failed != ex) failed.addSuppressed(ex);
      }
      try {
        if (mount != null) {
          mount.close();
          var released = mount.releaseFailure();
          if (released.isPresent()) {
            var cause = released.orElseThrow();
            if (cause instanceof RuntimeException ex) throw ex;
            if (cause instanceof Error ex) throw ex;
            throw new IllegalStateException("Managed presentation retirement failed", cause);
          }
        }
      } catch (RuntimeException | Error ex) {
        if (failed == null) failed = ex;
        else if (failed != ex) failed.addSuppressed(ex);
      }
      if (failed != null) {
        record(
            "host.cleanup_failed",
            "Owned presentation cleanup failed. Logical closure does not certify resource retirement.");
        if (failed instanceof RuntimeException ex) throw ex;
        if (failed instanceof Error ex) throw ex;
        throw new IllegalStateException("Managed host cleanup failed", failed);
      }
    }

    private void tick() {
      if (!isOpen()) return;
      var actual = NativeScreens.current(client);
      if (connectionCaptured && client.getConnection() != connection
          || state == HostState.ACTIVE && actual != screen
          || state == HostState.SUSPENDED && actual != child) abandon();
    }

    private void abandon() {
      if (isOpen()
          && report.issues().stream().noneMatch(issue -> issue.code().equals("host.abandoned")))
        report =
            report.and(
                new ValidationReport(
                    List.of(
                        new Issue(
                            "host.abandoned",
                            Issue.Severity.INFO,
                            FieldPath.ROOT,
                            List.of(),
                            Map.of(),
                            "The native flow changed; its owned presentation has closed.")),
                    true));
      close();
    }

    private void transitioned(Screen before, Screen actual, long entry) {
      if (!isOpen() || state == HostState.CREATED) return;
      if (actual == screen) {
        if (state == HostState.SUSPENDED && before == screen) {
          child = null;
          state = HostState.ACTIVE;
          if (mount != null) mount.visible(true);
        } else if (lastAdmission < entry && before != screen) abandon();
      } else if (state != HostState.SUSPENDED || actual != child) abandon();
    }

    private final class HostedScreen extends NativeFormScreen
        implements ManagedHostTransitions.Target {
      HostedScreen(Component title) {
        super(title, parent);
      }

      public void requireNativeEntry(Screen before) {
        requireOpen();
        if (state == HostState.SUSPENDED && before != child
            || state == HostState.ACTIVE && before != this)
          throw new PolicyRefusal(
              "host.foreign_return",
              "This screen cannot be revived through an unrelated native return.");
      }

      protected void init() {
        requireOpen();
        if (NativeScreens.current(client) != this)
          throw new PolicyRefusal(
              "host.not_current",
              "Only the actual current native screen can initialize this host.");
        var entry = ManagedHostTransitions.currentSequence();
        if (entry != 0) requireNativeEntry(ManagedHostTransitions.currentBefore());
        if (state == HostState.SUSPENDED && entry == 0)
          throw new PolicyRefusal(
              "host.foreign_return", "Return through the declared native child.");
        if (entry != 0) lastAdmission = entry;
        state = HostState.ACTIVE;
        child = null;
        if (!connectionCaptured) {
          connection = client.getConnection();
          connectionCaptured = true;
        }
        int edge =
            Math.min(
                theme().values().value(ThemeValues.Role.SPACE_SCREEN),
                Math.max(0, (Math.min(width, height) - 1) / 2));
        var bounds =
            new FormGeometry.Placement(
                edge, edge, Math.max(1, width - 2 * edge), Math.max(1, height - 2 * edge));
        try {
          if (mount == null) {
            UiCommand<Void> back =
                new UiCommand<>() {
                  public List<UiRead<?>> dependencies() {
                    return List.of();
                  }

                  public UiAvailability availability() {
                    return state == HostState.ACTIVE
                            && NativeScreens.current(client) == HostedScreen.this
                        ? UiAvailability.READY
                        : UiAvailability.blocked("host.not_current", "This screen is not current.");
                  }

                  public UiActionResult invoke(Void ignored) {
                    var ready = availability();
                    if (!ready.available())
                      return new UiActionResult.Refused(ready.report(), Optional.empty());
                    Host.this.back();
                    return new UiActionResult.Applied();
                  }
                };
            mount =
                ClientUiMount.builder(ClientViewContext.borrow(owner))
                    .limits(options.limits())
                    .theme(theme())
                    .bounds(bounds)
                    .component(
                        scope ->
                            Views.column(
                                "managed-host",
                                Views.text("title", title, Component.empty()),
                                Views.component(
                                    "body",
                                    (childScope, declared) -> declared.build(childScope),
                                    body),
                                Views.action("back", Component.translatable("gui.back"), back)))
                    .build();
            // The borrowed root's own owner hook must revoke/dispose its scope first. An owner
            // is already closed while callbacks run, so public UI close cannot initiate disposal
            // from an earlier host hook. Created/unmounted hosts retain the original hook.
            retirementHook.close();
            retirementHook = owner.onClose(Host.this::retire);
            mount.statusAnnouncements(this);
          } else {
            mount.visible(true);
            mount.reflow(bounds, theme());
          }
          addRenderableWidget(mount);
          if (popups == null) popups = mount.popups(this);
          addRenderableWidget(popups);
        } catch (RuntimeException | Error failed) {
          record(
              "host.construction_failed",
              "The component could not be mounted. Inspect its lifecycle report before retrying.");
          close();
          throw failed;
        }
      }

      public void tick() {
        if (state == HostState.ACTIVE && mount != null && mount.isOpen()) mount.update();
      }

      public void removed() {
        if (mount != null && mount.isOpen()) mount.visible(false);
      }

      public void onClose() {
        if (popups != null && popups.hasModalLayer()) {
          popups.requestClose(PopupCloseReason.CLOSE_ACTION);
          return;
        }
        Host.this.back();
      }

      public boolean mouseClicked(double x, double y, int button) {
        return popups != null && popupMouseClicked(popups, x, y, button)
            || super.mouseClicked(x, y, button);
      }

      public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return popups != null && popupMouseDragged(popups, x, y, button, dx, dy)
            || super.mouseDragged(x, y, button, dx, dy);
      }

      public boolean mouseReleased(double x, double y, int button) {
        if (popups != null && popupMouseReleased(popups, x, y, button)) {
          setDragging(false);
          return true;
        }
        return super.mouseReleased(x, y, button);
      }

      public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        return popups != null && popups.mouseScrolled(x, y, horizontal, vertical)
            || super.mouseScrolled(x, y, horizontal, vertical);
      }

      public boolean keyPressed(int key, int scan, int modifiers) {
        return popups != null && popupKeyPressed(popups, key, scan, modifiers)
            || super.keyPressed(key, scan, modifiers);
      }

      public boolean keyReleased(int key, int scan, int modifiers) {
        return popups != null && popupKeyReleased(popups, key, scan, modifiers)
            || super.keyReleased(key, scan, modifiers);
      }

      public boolean charTyped(int codepoint, int modifiers) {
        return popups != null && popupCharacterTyped(popups, codepoint, modifiers)
            || super.charTyped(codepoint, modifiers);
      }

      public Component getNarrationMessage() {
        if (popups != null && popups.hasModalLayer()) return popups.narrationMessage();
        return title
            .copy()
            .append(
                mount != null && mount.isOpen()
                    ? Component.literal(". ").append(mount.readingContent().narrationMessage())
                    : Component.empty());
      }
    }
  }
}
