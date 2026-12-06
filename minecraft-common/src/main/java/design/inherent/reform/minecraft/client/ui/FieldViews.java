package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldRef;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.value.ValueShape;
import java.util.*;

/** Standard field declarations; all edits lower to the original field parts on mount. */
public final class FieldViews {
  private FieldViews() {}

  public static <T> FieldView<T, Boolean> toggle(FieldRef<T, Boolean> field) {
    require(field, ValueShape.ScalarKind.BOOLEAN);
    return new FieldView<>(
        field, FieldView.Kind.TOGGLE, Optional.empty(), Optional.empty(), List.of());
  }

  public static <T> FieldView<T, String> text(FieldRef<T, String> field) {
    require(field, ValueShape.ScalarKind.TEXT);
    return new FieldView<>(
        field, FieldView.Kind.TEXT, Optional.empty(), Optional.empty(), List.of());
  }

  public static <T, N extends Number> NumberFieldView<T, N> number(FieldRef<T, N> field) {
    var scalar = scalar(field);
    switch (scalar.kind()) {
      case BYTE, SHORT, INTEGER, LONG, FLOAT, DOUBLE -> {}
      default ->
          throw new IllegalArgumentException("Number presentation needs an original numeric field");
    }
    return new NumberFieldView<>(
        field, Optional.empty(), Optional.empty(), Optional.empty(), NumberControlMode.INPUT);
  }

  public static <T, V> FieldView<T, V> choice(
      FieldRef<T, V> field, List<ControlChoice<V>> choices) {
    scalar(field);
    if (choices.isEmpty() || choices.size() > 128)
      throw new IllegalArgumentException("Static choices need one to 128 entries");
    var keys = new HashSet<String>();
    var capture = new ViewStateKey<>(DocumentId.parse("reform:field_choice"), field.type());
    var owned =
        choices.stream()
            .map(
                c -> {
                  if (!keys.add(c.key()))
                    throw new IllegalArgumentException("Duplicate static choice key");
                  return new ControlChoice<>(
                      c.key(), c.label(), capture.capture(c.value()).value());
                })
            .toList();
    var declaration =
        new FieldView<>(field, FieldView.Kind.CHOICE, Optional.empty(), Optional.empty(), owned);
    declaration.scalarChoices();
    return declaration;
  }

  private static ValueShape.Scalar scalar(FieldRef<?, ?> field) {
    if (!(Objects.requireNonNull(field).type().shape() instanceof ValueShape.Scalar value))
      throw new IllegalArgumentException("This standard control needs a direct scalar field");
    return value;
  }

  private static void require(FieldRef<?, ?> field, ValueShape.ScalarKind kind) {
    if (scalar(field).kind() != kind)
      throw new IllegalArgumentException(
          "The requested control does not match this field's domain");
  }
}
