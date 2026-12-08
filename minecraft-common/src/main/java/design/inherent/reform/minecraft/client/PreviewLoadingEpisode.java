package design.inherent.reform.minecraft.client;

import java.util.Objects;
import java.util.function.LongSupplier;

/** Presentation timing only; admission, work, and retained images remain with their owners. */
final class PreviewLoadingEpisode implements AutoCloseable {
  static final long DELAY_NANOS = 800_000_000L;

  record Observation(boolean indicator, long elapsedNanos) {
    private static final Observation QUIET = new Observation(false, 0);
  }

  private final LongSupplier clock;
  private boolean pending;
  private boolean closed;
  private long started;

  PreviewLoadingEpisode(LongSupplier monotonicNanos) {
    clock = Objects.requireNonNull(monotonicNanos);
  }

  /** Pending reasons and request/frame identities deliberately do not start distinct episodes. */
  Observation observe(boolean visible, boolean unresolved) {
    if (closed || !visible || !unresolved) {
      suspend();
      return Observation.QUIET;
    }
    long now = clock.getAsLong();
    if (!pending) {
      started = now;
      pending = true;
    }
    // nanoTime subtraction remains valid across its signed wrap for this finite interval.
    long elapsed = Math.max(0, now - started);
    return new Observation(elapsed >= DELAY_NANOS, elapsed);
  }

  void suspend() {
    pending = false;
    started = 0;
  }

  @Override
  public void close() {
    closed = true;
    suspend();
  }
}
