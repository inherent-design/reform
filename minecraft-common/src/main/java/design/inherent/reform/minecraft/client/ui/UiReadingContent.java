package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiStatusStamp;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * Cached authored reading order, not an action tree or a capture of native input values. Hidden
 * content is absent. Previously returned immutable values cannot be recalled from their caller.
 */
public record UiReadingContent(List<Entry> entries) {
  public static final UiReadingContent EMPTY = new UiReadingContent(List.of());

  public enum Role {
    TEXT,
    HEADING,
    STATUS,
    ALERT
  }

  public record Entry(
      String id,
      Role role,
      String title,
      String body,
      boolean available,
      Optional<UiStatusStamp> announcement) {
    public Entry(String id, Role role, String title, String body, boolean available) {
      this(id, role, title, body, available, Optional.empty());
    }

    public Entry {
      Objects.requireNonNull(id);
      Objects.requireNonNull(role);
      Objects.requireNonNull(title);
      Objects.requireNonNull(body);
      Objects.requireNonNull(announcement);
    }
  }

  public UiReadingContent {
    entries = List.copyOf(entries);
  }

  /** Pure formatting of committed text; never polls a source, factory, command, or operation. */
  public Component narrationMessage() {
    var result = Component.empty();
    for (var entry : entries) {
      append(result, entry.title());
      append(result, entry.body());
    }
    return result;
  }

  private static void append(net.minecraft.network.chat.MutableComponent result, String text) {
    if (text.isBlank()) return;
    if (!result.getString().isEmpty()) result.append("\n");
    result.append(text);
  }
}
