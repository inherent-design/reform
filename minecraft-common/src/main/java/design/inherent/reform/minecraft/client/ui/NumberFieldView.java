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
    this(field, label, help, step, presentation, List.of(), List.of());
  }

  NumberFieldView(
      FieldRef<T, N> field,
      Optional<Component> label,
      Optional<Component> help,
      Optional<N> step,
      NumberControlMode presentation,
      List<FieldCondition<T>> visibility,
      List<FieldCondition<T>> enablement) {
    super(field, Kind.NUMBER, label, help, List.of(), visibility, enablement);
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
    inputShape();
  }

  /**
   * Presentation-only shape; the original type, codec, validation, and stored unit remain
   * authoritative.
   */
  public ValueShape.Scalar inputShape() {
    var scalar = (ValueShape.Scalar) field().type().shape();
    if (step.isEmpty()) return scalar;
    var mapping =
        scalar
            .numericDisplay()
            .orElseGet(
                () ->
                    new design.inherent.reform.presentation.NumericDisplay(
                        "value",
                        List.of(
                            new design.inherent.reform.presentation.NumericDisplay.Unit(
                                "value", "value", BigDecimal.ONE)),
                        BigDecimal.ONE,
                        Optional.empty(),
                        design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION));
    var changed =
        new design.inherent.reform.presentation.NumericDisplay(
            mapping.canonicalUnit(),
            mapping.units(),
            new BigDecimal(step.orElseThrow().toString()),
            mapping.referenceTicksPerSecond(),
            mapping.limits(),
            presentation == NumberControlMode.INPUT ? Optional.empty() : mapping.slider(),
            mapping.captions());
    return new ValueShape.Scalar(
        scalar.kind(),
        scalar.domain(),
        scalar.maximumLength(),
        scalar.choices(),
        Optional.of(changed),
        scalar.choiceDisplay());
  }

  public Optional<N> step() {
    return step.map(field().type()::freeze);
  }

  public NumberControlMode presentation() {
    return presentation;
  }

  @Override
  public NumberFieldView<T, N> label(Component value) {
    return new NumberFieldView<>(
        field(), Optional.of(value), help(), step, presentation, visibility(), enablement());
  }

  @Override
  public NumberFieldView<T, N> help(Component value) {
    return new NumberFieldView<>(
        field(), label(), Optional.of(value), step, presentation, visibility(), enablement());
  }

  public NumberFieldView<T, N> step(N value) {
    return new NumberFieldView<>(
        field(), label(), help(), Optional.of(value), presentation, visibility(), enablement());
  }

  public NumberFieldView<T, N> presentation(NumberControlMode mode) {
    return new NumberFieldView<>(field(), label(), help(), step, mode, visibility(), enablement());
  }

  @Override
  public NumberFieldView<T, N> when(FieldCondition<T> condition) {
    return new NumberFieldView<>(
        field(),
        label(),
        help(),
        step,
        presentation,
        adding(visibility(), condition),
        enablement());
  }

  @Override
  public NumberFieldView<T, N> enabledWhen(FieldCondition<T> condition) {
    return new NumberFieldView<>(
        field(),
        label(),
        help(),
        step,
        presentation,
        visibility(),
        adding(enablement(), condition));
  }
}
