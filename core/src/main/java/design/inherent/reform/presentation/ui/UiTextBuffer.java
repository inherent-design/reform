package design.inherent.reform.presentation.ui;

import java.util.Objects;

/** Exact UI-local text and UTF-16 positions; no parsed value, document, or edit authority. */
public record UiTextBuffer(String text, int caret, int anchor) {
  public UiTextBuffer {
    Objects.requireNonNull(text);
    if (text.length() > 4096
        || caret < 0
        || caret > text.length()
        || anchor < 0
        || anchor > text.length())
      throw new IllegalArgumentException("Invalid bounded text or UTF-16 positions");
  }

  public static UiTextBuffer atEnd(String text) {
    return new UiTextBuffer(text, text.length(), text.length());
  }

  /** The actual displayed basis; a callback must carry it instead of reading a newer target. */
  public record State<S>(S stamp, UiTextBuffer buffer) {
    public State {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(buffer);
    }
  }

  /** A local buffer proposal tied to its displayed basis, not a domain edit acknowledgement. */
  public record Change<S>(S stamp, UiTextBuffer buffer) {
    public Change {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(buffer);
    }
  }
}
