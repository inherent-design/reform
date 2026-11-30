package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.value.ValueType;
import java.util.Objects;

/** Exact-type admission over the existing semantic field mount, not another component runtime. */
final class TypedFieldComponent<V> implements ClientFieldComponent {
  private final ValueType<V> type;
  private final ClientFieldEditor<V> editor;

  TypedFieldComponent(ValueType<V> type, ClientFieldEditor<V> editor) {
    this.type = Objects.requireNonNull(type);
    this.editor = Objects.requireNonNull(editor);
  }

  void requireType(ValueType<?> actual) {
    if (actual != type)
      throw new IllegalArgumentException("A field editor requires the exact declared value type");
  }

  @Override
  public ViewSpec build(UiScope scope, ClientFieldParts<?> field) {
    requireType(field.binding().identity().type());
    @SuppressWarnings("unchecked")
    var typed = (ClientFieldParts<V>) field;
    return editor.build(scope, typed);
  }
}
