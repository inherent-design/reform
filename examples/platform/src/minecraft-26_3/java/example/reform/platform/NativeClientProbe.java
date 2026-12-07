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
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLVideo;

final class NativeClientProbe {
  static long millis() {
    return net.minecraft.util.Util.getMillis();
  }

  /** Original native event consumer, including native input-type tracking; not backend delivery. */
  static void keyboardEvent(Minecraft client, Screen screen, String name) {
    if (!client.isWindowActive()
        || design.inherent.reform.minecraft.client.NativeScreens.current(client) != screen)
      throw new AssertionError("Keyboard event requires the current owned active screen");
    client.keyboardHandler.keyPress(client.getWindow().handle(), 1, keyEvent(name));
    client.keyboardHandler.keyPress(client.getWindow().handle(), 0, keyEvent(name));
  }

  static void queue(Runnable action) {
    Minecraft.getInstance().schedule(action);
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
    input.addFormatter(
        (text, offset) ->
            net.minecraft.network.chat.Component.literal(text)
                .withStyle(net.minecraft.network.chat.Style.EMPTY.withBold(true))
                .getVisualOrderText());
    return input;
  }

  static boolean normalizesSmallTextAlpha() {
    return false;
  }

  static java.util.concurrent.Executor ioPool() {
    return net.minecraft.util.Util.ioPool();
  }

  static boolean ready(Minecraft client) {
    return client.gui.overlay() == null;
  }

  static boolean character(Screen screen, char value) {
    return screen.charTyped(new CharacterEvent(value));
  }

  static KeyMapping mapping(String name) {
    return new KeyMapping(name, InputConstants.KEY_G, KeyMapping.Category.MISC);
  }

  static KeyMapping mapping(String name, String key) {
    return new KeyMapping(name, InputConstants.getKey(key).getValue(), KeyMapping.Category.MISC);
  }

  static void size(Minecraft client, int[] width, int[] height) {
    try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
      var nativeWidth = stack.mallocInt(1);
      var nativeHeight = stack.mallocInt(1);
      if (!SDLVideo.SDL_GetWindowSize(client.getWindow().handle(), nativeWidth, nativeHeight))
        throw new AssertionError("Native SDL window size unavailable");
      width[0] = nativeWidth.get(0);
      height[0] = nativeHeight.get(0);
    }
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
            client.getWindow().handle(),
            x * client.getWindow().getScreenWidth() / screen.width,
            y * client.getWindow().getScreenHeight() / screen.height,
            0,
            0);
  }

  static double[] cursorPosition(Minecraft client) {
    if (!client.isWindowActive()) return new double[] {Double.NaN, Double.NaN};
    try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
      var x = stack.mallocFloat(1);
      var y = stack.mallocFloat(1);
      org.lwjgl.sdl.SDLMouse.SDL_GetMouseState(x, y);
      return new double[] {x.get(0), y.get(0)};
    }
  }

  static boolean click(Screen screen, AbstractWidget widget) {
    var event =
        new MouseButtonEvent(
            widget.getX() + widget.getWidth() / 2.0,
            widget.getY() + widget.getHeight() / 2.0,
            new MouseButtonInfo(1, 0));
    boolean consumed = screen.mouseClicked(event, false);
    screen.mouseReleased(event);
    return consumed;
  }

  static void pressRetired(net.minecraft.client.gui.components.Button button) {
    button.onPress(
        new net.minecraft.client.input.KeyEvent(
            InputConstants.getKey("key.keyboard.enter").getValue(), 0, 0));
  }

  static boolean key(
      net.minecraft.client.gui.components.events.GuiEventListener target,
      String name,
      boolean pressed) {
    var event = keyEvent(name);
    return pressed ? target.keyPressed(event) : target.keyReleased(event);
  }

  static boolean key(Screen screen, String name, boolean pressed) {
    var event = keyEvent(name);
    return pressed ? screen.keyPressed(event) : screen.keyReleased(event);
  }

  static String narration(
      java.util.function.Consumer<net.minecraft.client.gui.narration.NarrationElementOutput>
          source) {
    var collector = new net.minecraft.client.gui.narration.ScreenNarrationCollector();
    collector.update(source, net.minecraft.client.gui.narration.NarrationTrigger.KEYBOARD);
    return collector.collectNarrationText(true);
  }

  private static KeyEvent keyEvent(String name) {
    int scan = InputConstants.getKey(name).getValue();
    return new KeyEvent(scan, SDLKeyboard.SDL_GetKeyFromScancode(scan, (short) 0, false), 0);
  }

  private static MouseButtonEvent pointer(double x, double y) {
    return new MouseButtonEvent(x, y, new MouseButtonInfo(1, 0));
  }

  static boolean pointerDown(Screen screen, double x, double y) {
    return screen.mouseClicked(pointer(x, y), false);
  }

  static boolean pointerDown(Screen screen, double x, double y, int button) {
    return screen.mouseClicked(
        new MouseButtonEvent(x, y, new MouseButtonInfo(button, shiftDown() ? shiftModifier() : 0)),
        false);
  }

  static boolean pointerUp(Screen screen, double x, double y, int button) {
    return screen.mouseReleased(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)));
  }

  static boolean drag(Screen screen, double x, double y, int button, double dx, double dy) {
    return screen.mouseDragged(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)), dx, dy);
  }

  static boolean tooltipAbsent(net.minecraft.client.gui.components.AbstractWidget widget) {
    try {
      // Passive fixture observation: this version exposes the holder getter, not a widget getter.
      var field =
          net.minecraft.client.gui.components.AbstractWidget.class.getDeclaredField("tooltip");
      field.setAccessible(true);
      return ((net.minecraft.client.gui.components.WidgetTooltipHolder) field.get(widget)).get()
          == null;
    } catch (ReflectiveOperationException failed) {
      throw new AssertionError("Native tooltip observation is unavailable", failed);
    }
  }

  /** Actual held-key observation; an event modifier flag does not set GLFW key state. */
  static boolean shiftDown() {
    return (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
        || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT));
  }

  static int shiftModifier() {
    return InputConstants.MOD_SHIFT;
  }

  static int controlModifier() {
    return InputConstants.MOD_CONTROL;
  }

  static boolean key(Screen screen, String name, int modifiers) {
    int scan = InputConstants.getKey(name).getValue();
    return screen.keyPressed(
        new KeyEvent(
            scan, SDLKeyboard.SDL_GetKeyFromScancode(scan, (short) modifiers, false), modifiers));
  }

  static net.minecraft.client.gui.components.MultiLineEditBox foreignMultiline() {
    return net.minecraft.client.gui.components.MultiLineEditBox.builder()
        .build(
            Minecraft.getInstance().font,
            180,
            44,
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
    return ((example.reform.platform.mixin.MultilineScrollObservation) widget).reformProbe$barX();
  }

  static void pointerUp(Screen screen, double x, double y) {
    screen.mouseReleased(pointer(x, y));
  }

  static boolean drag(Screen screen, double x, double y, double dx, double dy) {
    return screen.mouseDragged(pointer(x, y), dx, dy);
  }

  static void press(AbstractButton button) {
    button.onPress(keyEvent("key.keyboard.space"));
  }

  static void clickSlider(AbstractSliderButton slider) {
    slider.onClick(pointer(slider.getX() + 8, slider.getY() + 8), false);
  }

  static void resize(Minecraft client, int width, int height) {
    SDLVideo.SDL_SetWindowSize(client.getWindow().handle(), width, height);
  }

  /** Request focus on this fixture's real window; success still needs its actual focus event. */
  static String requestWindowFocus(Minecraft client) {
    if (!client.isSameThread()) throw new IllegalStateException("Native client thread required");
    long window = client.getWindow().handle();
    long before = SDLVideo.SDL_GetWindowFlags(window);
    boolean requested = SDLVideo.SDL_RaiseWindow(window);
    return "SDL raise="
        + requested
        + ", flags="
        + before
        + "→"
        + SDLVideo.SDL_GetWindowFlags(window);
  }

  /** Logical screen reflow only; this does not resize the OS window. */
  static void resizeScreen(Screen screen, int width, int height) {
    screen.resize(width, height);
  }

  static void reflow(Minecraft client) {
    client.resizeGui();
  }

  static void mouse(Screen screen, int button) {
    var event = new MouseButtonEvent(2, 2, new MouseButtonInfo(button, 0));
    screen.mouseClicked(event, false);
    screen.mouseReleased(event);
  }

  static CompletableFuture<Void> capture(Minecraft client, Path file) {
    var result = new CompletableFuture<Void>();
    Screenshot.takeScreenshot(
        client.gameRenderer.mainRenderTarget(),
        image -> {
          try (image) {
            image.writeToFile(file);
            result.complete(null);
          } catch (Exception failed) {
            result.completeExceptionally(failed);
          }
        });
    return result;
  }

  private NativeClientProbe() {}
}
