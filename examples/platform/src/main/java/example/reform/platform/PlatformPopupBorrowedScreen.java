package example.reform.platform;

import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.*;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Complete cooperating native host. The supplied lifetime and domain bindings remain borrowed. */
final class PlatformPopupBorrowedScreen extends NativeFormScreen implements AutoCloseable {
  private final Screen parent;
  private final ClientViewContext context;
  private final UiBody body;
  private final PopupBody popupBody;
  private final Runnable foreignEffect;
  ClientUiMount mount;
  ClientPopupHost popups;
  PopupHandle last;
  Button foreign;
  boolean closed;
  int authors;

  PlatformPopupBorrowedScreen(
      Screen parent,
      ClientViewContext context,
      UiBody body,
      PopupBody popupBody,
      Runnable foreignEffect) {
    super(Component.literal("Borrowed popup host"), parent);
    this.parent = parent;
    this.context = Objects.requireNonNull(context);
    this.body = Objects.requireNonNull(body);
    this.popupBody = Objects.requireNonNull(popupBody);
    this.foreignEffect = Objects.requireNonNull(foreignEffect);
  }

  protected void init() {
    if (closed) throw new IllegalStateException("This borrowed host is closed");
    var bounds =
        new FormGeometry.Placement(8, 40, Math.max(1, width - 16), Math.max(1, height - 48));
    if (mount == null) {
      mount =
          ClientUiMount.builder(context)
              .bounds(bounds)
              .theme(theme())
              .component(
                  scope -> {
                    authors++;
                    var anchor = PopupAnchor.create(scope);
                    return Views.column(
                        "root",
                        body.build(scope),
                        Views.anchor(
                            "trigger",
                            anchor,
                            Views.action(
                                "open",
                                Component.literal("Borrowed popover"),
                                command(
                                    scope,
                                    () ->
                                        last =
                                            popups.show(
                                                Component.literal("Borrowed controls"),
                                                popupBody,
                                                PopupOptions.popover(anchor)
                                                    .withPreferredSize(300, 200))))));
                  })
              .build();
      popups = mount.popups(this);
    } else {
      mount.visible(true);
      mount.reflow(bounds, theme());
    }
    // Foreign native actions keep their own real admission; a saved callback is not a grant.
    foreign =
        addRenderableWidget(
            theme()
                .button(
                    Component.literal("Foreign action"),
                    ignored -> {
                      if (current() && !popups.hasModalLayer()) foreignEffect.run();
                    },
                    8,
                    8,
                    140,
                    20));
    addRenderableWidget(mount);
    // One render registration, last. Do not also call popups.render from a custom paint loop.
    addRenderableWidget(popups);
    mount.statusAnnouncements(this);
  }

  private UiCommand<Void> command(UiScope scope, Runnable action) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        scope.requireCurrent();
        return current()
            ? UiAvailability.READY
            : UiAvailability.blocked("example.not_current", "This host is not current.");
      }

      public UiActionResult invoke(Void ignored) {
        var ready = availability();
        if (!ready.available())
          return new UiActionResult.Refused(ready.report(), java.util.Optional.empty());
        action.run();
        return new UiActionResult.Applied();
      }
    };
  }

  private boolean current() {
    return !closed && context.isOpen() && NativeScreens.current(Minecraft.getInstance()) == this;
  }

  public void tick() {
    if (mount != null && mount.isOpen()) {
      mount.update();
      foreign.active = current() && !popups.hasModalLayer();
    }
  }

  public void removed() {
    if (mount != null && mount.isOpen()) mount.visible(false);
  }

  public void onClose() {
    if (popups != null && popups.hasModalLayer()) {
      popups.requestClose(PopupCloseReason.CLOSE_ACTION);
      return;
    }
    close();
    if (NativeScreens.current(Minecraft.getInstance()) == this)
      NativeScreens.open(Minecraft.getInstance(), parent);
  }

  // Every native event reaches the modal child first, retaining each game adapter's real event.
  public boolean mouseClicked(double x, double y, int button) {
    return popups != null && popupMouseClicked(popups, x, y, button)
        || super.mouseClicked(x, y, button);
  }

  public boolean mouseReleased(double x, double y, int button) {
    if (popups != null && popupMouseReleased(popups, x, y, button)) {
      setDragging(false);
      return true;
    }
    return super.mouseReleased(x, y, button);
  }

  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return popups != null && popupMouseDragged(popups, x, y, button, dx, dy)
        || super.mouseDragged(x, y, button, dx, dy);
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
    return popups != null && popups.hasModalLayer() ? popups.narrationMessage() : getTitle();
  }

  // The actual caller invokes this at final abandonment. removed() alone only suspends.
  public void close() {
    if (closed) return;
    closed = true;
    if (mount != null) mount.close();
    // Never close context: it can also own original fields and other caller presentations.
  }
}
