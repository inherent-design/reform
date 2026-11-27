package example.reform.platform;

import net.minecraft.client.gui.components.Tooltip;

/** Passive identity-scoped observation of the native tooltip scheduling call. */
public final class PlatformClipOverlayObservations {
  private static Tooltip watched;
  private static int scheduled;
  private static long lastFrame;

  static void watch(Tooltip tooltip) {
    watched = tooltip;
    scheduled = 0;
    lastFrame = 0;
  }

  public static void scheduled(Tooltip tooltip) {
    if (watched == null || tooltip != watched) return;
    scheduled++;
    lastFrame = PlatformFrameObservations.sequence();
  }

  static int count() {
    return scheduled;
  }

  static long lastFrame() {
    return lastFrame;
  }

  static void clear() {
    watched = null;
  }

  private PlatformClipOverlayObservations() {}
}
