package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ColorDisplay;
import java.util.Objects;

/** Explicit auxiliary color proposals over the original field, history, and owner validation. */
public final class ColorEditors {
  /**
   * Register with {@link FieldEditors.Builder#field} or {@link FieldEditors.Builder#type}. Channels
   * and hex are unstaged proposal input; only Stage color edits the original draft, once. Neither
   * opening nor staging saves or applies the document. The original stored-value input remains
   * available in the parent form.
   */
  public static <T, V> FieldEditors.Editor<T> editor(ColorDisplay<V> display) {
    Objects.requireNonNull(display);
    return request -> {
      if (request.type() != display.type())
        throw new IllegalArgumentException("Use the color display's exact declared field type");
      return new ColorEditorScreen<>(request, display);
    };
  }

  private ColorEditors() {}
}
