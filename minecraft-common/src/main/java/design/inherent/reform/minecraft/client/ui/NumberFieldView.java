package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.FieldRef;
import design.inherent.reform.value.ValueShape;
import java.math.BigDecimal;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Numeric interaction hints never narrow the field's complete accepted domain. */
public final class NumberFieldView<T, N extends Number> extends FieldView<T, N> {
  private final Optional<N> step;
  private final NumberControlMode presentation;

  NumberFieldView(
      FieldRef<T, N> field,
      Optional<Component> label,
      Optional<Component> help,
      Optional<N> step,
      NumberControlMode presentation) {
    super(field, Kind.NUMBER, label, help, List.of());
    this.step = step.map(field.type()::freeze);
    this.presentation = Objects.requireNonNull(presentation);
    this.step.ifPresent(
        value -> {
          try {
            if (new BigDecimal(value.toString()).signum() <= 0)
              throw new IllegalArgumentException("Numeric interaction step must be positive");
          } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Numeric interaction step must be finite", invalid);
          }
        });
    if (presentation == NumberControlMode.SLIDER_WITH_INPUT) {
      var scalar = (ValueShape.Scalar) field.type().shape();
      var display =
          scalar
              .numericDisplay()
              .orElseThrow(
                  () ->
                      new IllegalArgumentException(
                          "Slider presentation needs an original declared mapping"));
      if (display.slider().isEmpty())
        throw new IllegalArgumentException(
            "Slider presentation needs an original declared mapping");
      display.requireSliderBounds(scalar.domain(), scalar.kind());
    }
  }

  public Optional<N> step() {
    return step.map(field().type()::freeze);
  }

  public NumberControlMode presentation() {
    return presentation;
  }

  @Override
  public NumberFieldView<T, N> label(Component value) {
    return new NumberFieldView<>(field(), Optional.of(value), help(), step, presentation);
  }

  @Override
  public NumberFieldView<T, N> help(Component value) {
    return new NumberFieldView<>(field(), label(), Optional.of(value), step, presentation);
  }

  public NumberFieldView<T, N> step(N value) {
    return new NumberFieldView<>(field(), label(), help(), Optional.of(value), presentation);
  }

  public NumberFieldView<T, N> presentation(NumberControlMode mode) {
    return new NumberFieldView<>(field(), label(), help(), step, mode);
  }
}
