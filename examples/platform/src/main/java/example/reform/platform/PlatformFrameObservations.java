package example.reform.platform;

import design.inherent.reform.minecraft.client.NativeScreens;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Test-only native frame-loop returns. Several client ticks can precede one return; a skipped
 * surface can still return without painting. Pixel evidence and native-use fences remain separate.
 */
public final class PlatformFrameObservations {
  private static long completed;
  private static Capture pending;

  private record Capture(
      Screen screen, Path path, BooleanSupplier painted, CompletableFuture<Void> result) {}

  private PlatformFrameObservations() {}

  public static void completedFrame() {
    completed++;
    var request = pending;
    if (request == null) return;
    if (request.result().isDone()) {
      pending = null;
      return;
    }
    try {
      var client = Minecraft.getInstance();
      if (NativeScreens.current(client) != request.screen())
        throw new IllegalStateException("Completed-frame capture lost its expected root");
      if (!request.painted().getAsBoolean()) return;
      pending = null;
      NativeClientProbe.capture(client, request.path())
          .whenComplete(
              (ignored, failure) -> {
                if (failure == null) request.result().complete(null);
                else request.result().completeExceptionally(failure);
              });
    } catch (Exception | AssertionError failure) {
      pending = null;
      request.result().completeExceptionally(failure);
    }
  }

  static CompletableFuture<Void> captureAfterPaint(
      Screen screen, Path path, BooleanSupplier painted) {
    if (pending != null) throw new IllegalStateException("A completed-frame capture is pending");
    var result = new CompletableFuture<Void>();
    pending = new Capture(screen, path, painted, result);
    return result;
  }

  static long sequence() {
    return completed;
  }
}
