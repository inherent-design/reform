package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.presentation.graphics.GraphicCamera;
import design.inherent.reform.presentation.graphics.GraphicRasterViewport;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** One view-local camera gesture, bound to the original prepared resource and camera revision. */
final class GraphicViewportInput {
  private static final int KEYPAD_PLUS =
      InputConstants.getKey("key.keyboard.keypad.add").getValue();
  private static final int KEYPAD_MINUS =
      InputConstants.getKey("key.keyboard.keypad.subtract").getValue();

  static Component help() {
    return Component.translatableWithFallback(
        "reform.preview.navigation",
        "• Drag: Orbit.\n"
            + "• Shift/Ctrl/Command-drag or right-drag: Pan.\n"
            + "• Shift-scroll or middle-drag: Zoom.\n"
            + "• Arrow keys: Pan.\n"
            + "• Shift-arrow keys: Rotate.\n"
            + "• Plus/Minus: Zoom.\n"
            + "• F: Frame subject.\n"
            + "• R: Reset view.\n"
            + "• Escape: Cancel a drag.");
  }

  private enum Mode {
    ORBIT,
    PAN,
    DOLLY
  }

  private record Bounds(int x, int y, int width, int height) {
    boolean contains(double px, double py) {
      return px >= x && py >= y && px < (double) x + width && py < (double) y + height;
    }

    double localX(double px) {
      return 2 * (px - x) / width - 1;
    }

    double localY(double py) {
      return 1 - 2 * (py - y) / height;
    }
  }

  private final ClientGraphicHost.View<?, ?> view;
  private final NativeGraphicWidget widget;
  private final Supplier<GraphicRasterViewport> raster;
  private Object source;
  private GraphicCamera before;
  private boolean beforeEdited;
  private Object revision;
  private Component problem;
  private int button = -1;
  private Mode mode;
  private Bounds geometry;
  private double lastX, lastY;

  Component problem() {
    return problem;
  }

  void drawFeedback(FormCanvas canvas, int color) {
    if (problem == null) return;
    canvas.enableScissor(
        widget.getX(),
        widget.getY(),
        widget.getX() + widget.getWidth(),
        widget.getY() + widget.getHeight());
    try {
      canvas.drawWordWrap(
          Minecraft.getInstance().font,
          problem,
          widget.getX() + 4,
          widget.getY() + 4,
          Math.max(1, widget.getWidth() - 8),
          color);
    } finally {
      canvas.disableScissor();
    }
  }

  private boolean change(Runnable action) {
    try {
      action.run();
      problem = null;
      return true;
    } catch (IllegalArgumentException invalid) {
      cancel();
      problem =
          Component.translatableWithFallback(
              "reform.preview.navigation_unrepresentable",
              "The last camera move was too large to represent. Frame or reset the view.");
      return false;
    }
  }

  GraphicViewportInput(
      ClientGraphicHost.View<?, ?> view,
      NativeGraphicWidget widget,
      Supplier<GraphicRasterViewport> raster) {
    this.view = Objects.requireNonNull(view);
    this.widget = Objects.requireNonNull(widget);
    this.raster = Objects.requireNonNull(raster);
  }

  private Bounds bounds() {
    if (widget.getWidth() < 1 || widget.getHeight() < 1) return null;
    var image = raster.get();
    return image == null || image.width() < 1 || image.height() < 1
        ? null
        : new Bounds(
            widget.getX() + image.x(), widget.getY() + image.y(), image.width(), image.height());
  }

  private boolean usable(boolean focus) {
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    var client = Minecraft.getInstance();
    return widget.active
        && widget.visible
        && client.isWindowActive()
        && (!focus
            || widget.isFocused()
                && NativeScreens.current(client) != null
                && NativeInputCaptures.focused(NativeScreens.current(client), widget))
        && view.navigationSource() != null;
  }

  boolean press(double x, double y, int requested, boolean panModifier) {
    if (!Double.isFinite(x) || !Double.isFinite(y) || !usable(false)) return false;
    var measured = bounds();
    if (measured == null || !measured.contains(x, y)) return false;
    Mode selected;
    if (requested == InputConstants.MOUSE_BUTTON_LEFT)
      selected = panModifier ? Mode.PAN : Mode.ORBIT;
    else if (requested == InputConstants.MOUSE_BUTTON_RIGHT) selected = Mode.PAN;
    else if (requested == InputConstants.MOUSE_BUTTON_MIDDLE) selected = Mode.DOLLY;
    else return false;
    view.beginNavigation(this);
    source = view.navigationSource();
    if (source == null) {
      view.endNavigation(this);
      return false;
    }
    before = view.camera();
    beforeEdited = view.cameraEdited();
    revision = view.cameraRevision();
    button = requested;
    mode = selected;
    geometry = measured;
    lastX = x;
    lastY = y;
    return true;
  }

  boolean hasPointerCapture() {
    return button >= 0;
  }

  private boolean current() {
    return usable(true) && view.navigationSource() == source && view.cameraRevision() == revision;
  }

  void poll() {
    if (hasPointerCapture() && !current()) cancel();
  }

  void focusLost() {
    if (!hasPointerCapture()) return;
    var root = NativeScreens.current(Minecraft.getInstance());
    if (root != null) NativeInputCaptures.clearDragging(root, widget);
  }

  boolean drag(double x, double y, int requested) {
    if (button != requested || !hasPointerCapture()) return false;
    if (!Double.isFinite(x) || !Double.isFinite(y) || !current()) {
      cancel();
      return true;
    }
    var measured = bounds();
    if (measured == null) {
      cancel();
      return true;
    }
    // The same retained control may move or resize. Rebase before consuming another delta.
    if (!measured.equals(geometry)) {
      geometry = measured;
      lastX = x;
      lastY = y;
      return true;
    }
    double dx = x - lastX, dy = y - lastY;
    var camera = view.camera();
    if (!change(
        () ->
            view.camera(
                switch (mode) {
                  case ORBIT ->
                      camera.orbit(dx * 360 / measured.height, dy * 360 / measured.height);
                  case PAN -> camera.pan(2 * dx / measured.width, -2 * dy / measured.height);
                  case DOLLY ->
                      camera.zoomAt(factor(-dy / 20), measured.localX(x), measured.localY(y));
                }))) return true;
    revision = view.cameraRevision();
    lastX = x;
    lastY = y;
    return true;
  }

  boolean release(int requested) {
    if (button != requested || !hasPointerCapture()) return false;
    if (!current()) cancel();
    else finish();
    return true;
  }

  boolean cancel() {
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    if (!hasPointerCapture()) return false;
    var expected = source;
    var original = before;
    var expectedRevision = revision;
    boolean edited = beforeEdited;
    finish();
    view.restoreNavigation(expected, expectedRevision, original, edited);
    return true;
  }

  private void finish() {
    focusLost();
    button = -1;
    source = null;
    before = null;
    mode = null;
    geometry = null;
    revision = null;
    view.endNavigation(this);
  }

  boolean wheel(double x, double y, double horizontal, double vertical, boolean zoomModifier) {
    if (!zoomModifier
        || !Double.isFinite(x)
        || !Double.isFinite(y)
        || !Double.isFinite(horizontal)
        || !Double.isFinite(vertical)
        || vertical == 0
        || !usable(false)) return false;
    var measured = bounds();
    if (measured == null || !measured.contains(x, y)) return false;
    if (hasPointerCapture() && !current()) cancel();
    if (!change(() -> view.zoomAt(factor(vertical), measured.localX(x), measured.localY(y))))
      return true;
    if (hasPointerCapture()) revision = view.cameraRevision();
    return true;
  }

  boolean key(int key, boolean shift, boolean shortcut) {
    if (!usable(true)) return false;
    if (key == InputConstants.KEY_ESCAPE) return cancel();
    if (shortcut) return false;
    var measured = bounds();
    if (measured == null) return false;
    int horizontal = key == InputConstants.KEY_LEFT ? -1 : key == InputConstants.KEY_RIGHT ? 1 : 0;
    int vertical = key == InputConstants.KEY_UP ? 1 : key == InputConstants.KEY_DOWN ? -1 : 0;
    if (horizontal != 0 || vertical != 0) {
      cancel();
      change(
          () -> {
            if (shift) view.orbit(horizontal * 15, -vertical * 15);
            else view.pan(14.0 * horizontal / measured.width, 14.0 * vertical / measured.height);
          });
      return true;
    }
    if (key == InputConstants.KEY_EQUALS
        || key == KEYPAD_PLUS
        || key == InputConstants.KEY_MINUS
        || key == KEYPAD_MINUS) {
      cancel();
      boolean increase = key == InputConstants.KEY_EQUALS || key == KEYPAD_PLUS;
      change(() -> view.zoomAt(increase ? 1.2 : 1 / 1.2, 0, 0));
      return true;
    }
    if (key == InputConstants.KEY_F || key == InputConstants.KEY_R) {
      cancel();
      change(
          () -> {
            if (key == InputConstants.KEY_F) view.frame();
            else view.resetCamera();
          });
      return true;
    }
    return false;
  }

  private static double factor(double amount) {
    return Math.pow(1.2, Math.clamp(amount, -64, 64));
  }
}
