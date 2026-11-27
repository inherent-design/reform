package example.reform.platform;

import net.minecraft.client.gui.components.Tooltip;

/** Passive identity-scoped observation of the native tooltip scheduling call. */
public final class PlatformClipOverlayObservations {
  private static Tooltip watched;
  private static Object watchedWidget;
  private static com.google.gson.JsonArray renders = new com.google.gson.JsonArray();
  private static int scheduled, renderedCalls;
  private static long lastFrame;

  static void watch(Tooltip tooltip, Object widget) {
    watchedWidget = widget;
    renders = new com.google.gson.JsonArray();
    watched = tooltip;
    scheduled = 0;
    renderedCalls = 0;
    lastFrame = 0;
  }

  public static void scheduled(Tooltip tooltip) {
    if (watched == null || tooltip != watched) return;
    scheduled++;
    lastFrame = PlatformFrameObservations.sequence();
  }

  public static void rendered(Object widget, int x, int y, boolean inside, boolean hovered) {
    if (widget != watchedWidget) return;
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

  static void retarget(Object widget) {
    watchedWidget = widget;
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
    watched = null;
    watchedWidget = null;
  }

  private PlatformClipOverlayObservations() {}
}
