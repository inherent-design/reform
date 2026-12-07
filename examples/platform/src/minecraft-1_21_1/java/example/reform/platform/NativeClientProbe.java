package example.reform.platform;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

final class NativeClientProbe {
  static long millis() {
    return net.minecraft.Util.getMillis();
  }

  /** Original native event consumer, including native input-type tracking; not backend delivery. */
  static void keyboardEvent(Minecraft client, Screen screen, String name) {
    if (!client.isWindowActive()
        || design.inherent.reform.minecraft.client.NativeScreens.current(client) != screen)
      throw new AssertionError("Keyboard event requires the current owned active screen");
    int code = InputConstants.getKey(name).getValue();
    client.keyboardHandler.keyPress(client.getWindow().getWindow(), code, 0, GLFW.GLFW_PRESS, 0);
    client.keyboardHandler.keyPress(client.getWindow().getWindow(), code, 0, GLFW.GLFW_RELEASE, 0);
  }

  static void queue(Runnable action) {
    Minecraft.getInstance().tell(action);
  }

  static net.minecraft.client.gui.components.EditBox rawTextAlphaInput(
      net.minecraft.client.gui.Font font, int x, int y) {
    var input =
        new net.minecraft.client.gui.components.EditBox(
            font,
            x,
            y,
            160,
            20,
            net.minecraft.network.chat.Component.literal("Raw native alpha reference"));
    input.setValue("Example");
    input.setTextColor(0x03ffffff);
    input.setFormatter(
        (text, offset) ->
            net.minecraft.network.chat.Component.literal(text)
                .withStyle(net.minecraft.network.chat.Style.EMPTY.withBold(true))
                .getVisualOrderText());
    return input;
  }

  static boolean normalizesSmallTextAlpha() {
    return true;
  }

  static java.util.concurrent.Executor ioPool() {
    return net.minecraft.Util.ioPool();
  }

  static boolean ready(Minecraft client) {
    return client.getOverlay() == null;
  }

  static boolean character(Screen screen, char value) {
    return screen.charTyped(value, 0);
  }

  static KeyMapping mapping(String name) {
    return new KeyMapping(name, InputConstants.KEY_G, "key.categories.misc");
  }

  static KeyMapping mapping(String name, String key) {
    return new KeyMapping(name, InputConstants.getKey(key).getValue(), "key.categories.misc");
  }

  static void size(Minecraft client, int[] width, int[] height) {
    GLFW.glfwGetWindowSize(client.getWindow().getWindow(), width, height);
  }

  /** Controlled original MouseHandler event; not a physical or backend-delivery claim. */
  static void movePointer(Minecraft client, Screen screen, double x, double y) {
    if (!Double.isFinite(x)
        || !Double.isFinite(y)
        || x < 0
        || y < 0
        || x >= screen.width
        || y >= screen.height)
      throw new AssertionError(
          "Native hover sample is outside the owned fixture window: " + x + "," + y);
    // This dispatches only inside the owned client; it does not move the OS pointer or focus a
    // window.
    ((example.reform.platform.mixin.NativeMouseMovement) client.mouseHandler)
        .reform$move(
            client.getWindow().getWindow(),
            x * client.getWindow().getScreenWidth() / screen.width,
            y * client.getWindow().getScreenHeight() / screen.height);
  }

  static double[] cursorPosition(Minecraft client) {
    if (!client.isWindowActive()) return new double[] {Double.NaN, Double.NaN};
    double[] x = new double[1], y = new double[1];
    GLFW.glfwGetCursorPos(client.getWindow().getWindow(), x, y);
    return new double[] {x[0], y[0]};
  }

  static boolean click(Screen screen, AbstractWidget widget) {
    var x = widget.getX() + widget.getWidth() / 2.0;
    var y = widget.getY() + widget.getHeight() / 2.0;
    boolean consumed = screen.mouseClicked(x, y, 0);
    screen.mouseReleased(x, y, 0);
    return consumed;
  }

  static void pressRetired(net.minecraft.client.gui.components.Button button) {
    button.onPress();
  }

  static String narration(
      java.util.function.Consumer<net.minecraft.client.gui.narration.NarrationElementOutput>
          source) {
    var collector = new net.minecraft.client.gui.narration.ScreenNarrationCollector();
    collector.update(source);
    return collector.collectNarrationText(true);
  }

  static boolean key(
      net.minecraft.client.gui.components.events.GuiEventListener target,
      String name,
      boolean pressed) {
    int code = InputConstants.getKey(name).getValue();
    return pressed ? target.keyPressed(code, 0, 0) : target.keyReleased(code, 0, 0);
  }

  static boolean key(Screen screen, String name, boolean pressed) {
    int code = InputConstants.getKey(name).getValue();
    return pressed ? screen.keyPressed(code, 0, 0) : screen.keyReleased(code, 0, 0);
  }

  static boolean pointerDown(Screen screen, double x, double y) {
    return screen.mouseClicked(x, y, 0);
  }

  static boolean pointerDown(Screen screen, double x, double y, int button) {
    return screen.mouseClicked(x, y, button);
  }

  static boolean pointerUp(Screen screen, double x, double y, int button) {
    return screen.mouseReleased(x, y, button);
  }

  static boolean drag(Screen screen, double x, double y, int button, double dx, double dy) {
    return screen.mouseDragged(x, y, button, dx, dy);
  }

  static boolean tooltipAbsent(net.minecraft.client.gui.components.AbstractWidget widget) {
    return widget.getTooltip() == null;
  }

  /** Actual held-key observation; an event modifier flag does not set GLFW key state. */
  static boolean shiftDown() {
    return net.minecraft.client.gui.screens.Screen.hasShiftDown();
  }

  static int shiftModifier() {
    return 1;
  }

  static int controlModifier() {
    return 2;
  }

  static boolean key(Screen screen, String name, int modifiers) {
    return screen.keyPressed(InputConstants.getKey(name).getValue(), 0, modifiers);
  }

  static net.minecraft.client.gui.components.MultiLineEditBox foreignMultiline() {
    return new net.minecraft.client.gui.components.MultiLineEditBox(
        Minecraft.getInstance().font,
        0,
        0,
        180,
        44,
        net.minecraft.network.chat.Component.empty(),
        net.minecraft.network.chat.Component.literal("Unbound native input"));
  }

  // Verification-only native multi-character insertion, not the OS clipboard or physical paste.
  static void insertMultiline(
      net.minecraft.client.gui.components.MultiLineEditBox widget, String text) {
    if (!widget.active || !widget.visible || !widget.isFocused())
      throw new IllegalStateException("Native insertion requires the current focused input");
    ((design.inherent.reform.minecraft.client.NativeMultilineAccess) widget)
        .reform$buffer()
        .insertText(text);
  }

  static int scrollbarX(net.minecraft.client.gui.components.MultiLineEditBox widget) {
    // This fixture's built-in adapter includes the pinned native eight-unit gutter.
    return widget.getX() + widget.getWidth() - widget.scrollbarWidth();
  }

  static void pointerUp(Screen screen, double x, double y) {
    screen.mouseReleased(x, y, 0);
  }

  static boolean drag(Screen screen, double x, double y, double dx, double dy) {
    return screen.mouseDragged(x, y, 0, dx, dy);
  }

  static void press(AbstractButton button) {
    button.onPress();
  }

  static void clickSlider(AbstractSliderButton slider) {
    slider.onClick(slider.getX() + 8, slider.getY() + 8);
  }

  static void resize(Minecraft client, int width, int height) {
    GLFW.glfwSetWindowSize(client.getWindow().getWindow(), width, height);
  }

  /** Request focus on this fixture's real window; never fabricate the game's focus flag. */
  static String requestWindowFocus(Minecraft client) {
    if (!client.isSameThread()) throw new IllegalStateException("Native client thread required");
    long window = client.getWindow().getWindow();
    int before = GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED);
    GLFW.glfwFocusWindow(window);
    return "GLFW focused=" + before + "→" + GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_FOCUSED);
  }

  /** Logical screen reflow only; this does not resize the OS window. */
  static void resizeScreen(Screen screen, int width, int height) {
    screen.resize(Minecraft.getInstance(), width, height);
  }

  static void reflow(Minecraft client) {
    client.resizeDisplay();
  }

  static void mouse(Screen screen, int button) {
    screen.mouseClicked(2, 2, button);
    screen.mouseReleased(2, 2, button);
  }

  static CompletableFuture<Void> capture(Minecraft client, Path file) {
    var result = new CompletableFuture<Void>();
    try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
      image.writeToFile(file);
      result.complete(null);
    } catch (Exception failed) {
      result.completeExceptionally(failed);
    }
    return result;
  }

  private NativeClientProbe() {}
}
