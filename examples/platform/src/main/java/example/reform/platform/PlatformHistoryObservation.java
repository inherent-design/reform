package example.reform.platform;

import java.util.function.BiConsumer;

/** Bounded, passive fixture observation; never included in a library artifact. */
public final class PlatformHistoryObservation {
  static BiConsumer<String, String> listener;

  private PlatformHistoryObservation() {}

  public static void observe(Object source, String phase, Object value) {
    var current = listener;
    if (current == null) return;
    var text = String.valueOf(value);
    current.accept(
        phase + "@" + source.getClass().getSimpleName() + "/" + System.identityHashCode(source),
        text.substring(0, Math.min(text.length(), 2048)));
  }
}
