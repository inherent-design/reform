package example.reform.platform;

import design.inherent.reform.minecraft.client.NativeScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Passive observation of one declared action in its exact owned screen, across native attachments.
 */
public final class PlatformClipOverlayObservations {
  private static String watchedLabel;
  private static Screen watchedScreen;
  private static Object watchedHolder, watchedWidget;
  private static com.google.gson.JsonArray renders = new com.google.gson.JsonArray();
  private static int scheduled, renderedCalls, attachments;
  private static long lastFrame;

  static void watch(String label, Screen screen) {
    watchedLabel = label;
    watchedScreen = screen;
    watchedHolder = null;
    watchedWidget = null;
    renders = new com.google.gson.JsonArray();
    scheduled = renderedCalls = attachments = 0;
    lastFrame = 0;
  }

  private static boolean currentScreen() {
    return watchedScreen != null && NativeScreens.current(Minecraft.getInstance()) == watchedScreen;
  }

  public static void rendering(Object widget, Object holder, String label) {
    PlatformHelpObservations.rendering(widget, holder);
    if (!currentScreen() || !label.equals(watchedLabel)) return;
    if (widget != watchedWidget) attachments++;
    watchedWidget = widget;
    watchedHolder = holder;
  }

  public static void scheduled(Object holder) {
    PlatformHelpObservations.scheduled(holder);
    if (!currentScreen() || holder != watchedHolder) return;
    scheduled++;
    lastFrame = PlatformFrameObservations.sequence();
  }

  public static void rendered(Object widget, int x, int y, boolean inside, boolean hovered) {
    if (!currentScreen() || widget != watchedWidget) return;
    renderedCalls++;
    var sample = new com.google.gson.JsonObject();
    sample.addProperty("frame", PlatformFrameObservations.sequence());
    sample.addProperty("x", x);
    sample.addProperty("y", y);
    sample.addProperty("inScissor", inside);
    sample.addProperty("hovered", hovered);
    if (renders.size() == 16) renders.remove(0);
    renders.add(sample);
  }

  static com.google.gson.JsonArray renders() {
    return renders.deepCopy();
  }

  static boolean hovered() {
    return renders.size() > 0
        && renders.get(renders.size() - 1).getAsJsonObject().get("hovered").getAsBoolean();
  }

  static int attachments() {
    return attachments;
  }

  static int renderCount() {
    return renderedCalls;
  }

  static int count() {
    return scheduled;
  }

  static long lastFrame() {
    return lastFrame;
  }

  static void clear() {
    watchedLabel = null;
    watchedScreen = null;
    watchedHolder = null;
    watchedWidget = null;
  }

  private PlatformClipOverlayObservations() {}
}
