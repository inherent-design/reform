package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import java.math.BigDecimal;
import java.util.*;

/** Numeric staged slot; interaction hints never change its accepted type or complete domain. */
public final class SubjectNumber<S, N extends Number> extends SubjectControl<S, N> {
  private final String key;
  private final ValueType<N> type;
  private final UiLens<S, N> lens;
  private NumberControlMode presentation = NumberControlMode.INPUT;
  private Optional<N> step = Optional.empty();

  SubjectNumber(
      SubjectBuilder.Authoring<S> authoring, String key, ValueType<N> type, UiLens<S, N> lens) {
    super(
        authoring,
        key,
        (label, help) ->
            new SubjectForms.NumberControl<>(
                key, label, help, type, lens, NumberControlMode.INPUT));
    this.key = key;
    this.type = type;
    this.lens = lens;
  }

  @Override
  public SubjectNumber<S, N> label(UiText value) {
    super.label(value);
    return this;
  }

  @Override
  public SubjectNumber<S, N> help(UiText value) {
    super.help(value);
    return this;
  }

  @Override
  public SubjectNumber<S, N> enabledWhen(UiRead<Boolean> condition) {
    super.enabledWhen(condition);
    return this;
  }

  public SubjectNumber<S, N> presentation(NumberControlMode value) {
    authoring.requireOpen();
    new SubjectForms.NumberControl<>(
        key, label(), help(), type, lens, Objects.requireNonNull(value), step);
    presentation = value;
    return this;
  }

  public SubjectNumber<S, N> step(N value) {
    authoring.requireOpen();
    var frozen = type.freeze(Objects.requireNonNull(value));
    try {
      if (new BigDecimal(frozen.toString()).signum() <= 0)
        throw new IllegalArgumentException("A numeric interaction step must be positive");
    } catch (NumberFormatException invalid) {
      throw new IllegalArgumentException("A numeric interaction step must be finite", invalid);
    }
    step = Optional.of(frozen);
    return this;
  }

  @Override
  SubjectForms.Control<S> control() {
    return new SubjectForms.NumberControl<>(key, label(), help(), type, lens, presentation, step);
  }
}
