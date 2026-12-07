package example.reform;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.serialization.DecimalText;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Four catalogue families and an optional custom slot, all borrowing one complete subject. */
public final class SubjectControls {
  public record Subject(boolean enabled, int kind, String caption, double amount) {}

  public static final ValueType<Double> AMOUNT =
      ValueTypes.numericDisplay(
          ValueTypes.decimal(0, 1),
          new NumericDisplay(
                  "ratio",
                  List.of(new NumericDisplay.Unit("ratio", "Fraction", BigDecimal.ONE)),
                  new BigDecimal("0.001"),
                  Optional.empty(),
                  DecimalText.Limits.CONFIGURATION)
              .withSlider());
  public static final ValueType<Subject> TYPE =
      RecordTypes.record(Subject.class)
          .field("kind", FieldKey.of("kind", ValueTypes.integer(0, 1)))
          .field("caption", FieldKey.of("caption", ValueTypes.text(32)))
          .field("amount", FieldKey.of("amount", AMOUNT))
          .build();

  public static SubjectForms.Form<Subject> build(UiScope scope, boolean includeCustomSlot) {
    return SubjectForms.of(
        scope,
        DocumentId.parse("reform_example:subject"),
        TYPE,
        new Subject(true, 0, "Example", 0.371),
        builder -> {
          var context = builder.context();
          var enabled =
              context.binding(
                  "enabled_read",
                  ValueTypes.bool(),
                  new UiLens<>(
                      Subject::enabled,
                      (v, next) -> new Subject(next, v.kind(), v.caption(), v.amount())));
          builder.group(
              "options",
              Component.translatable("example.subject.options"),
              group -> {
                group.row(
                    "identity",
                    row -> {
                      row.toggle(
                              "enabled",
                              new UiLens<>(
                                  Subject::enabled,
                                  (v, next) ->
                                      new Subject(next, v.kind(), v.caption(), v.amount())))
                          .label(UiText.of(Component.translatable("example.settings.enabled")));
                      row.choice(
                              "kind",
                              ValueTypes.integer(0, 1),
                              new UiLens<>(
                                  Subject::kind,
                                  (v, next) ->
                                      new Subject(v.enabled(), next, v.caption(), v.amount())),
                              List.of(
                                  new ControlChoice<>(
                                      "first",
                                      UiText.of(Component.translatable("example.subject.first")),
                                      0),
                                  new ControlChoice<>(
                                      "second",
                                      UiText.of(Component.translatable("example.subject.second")),
                                      1)))
                          .label(UiText.of(Component.translatable("example.subject.kind")));
                    });
                group
                    .text(
                        "caption",
                        ValueTypes.text(32),
                        new UiLens<>(
                            Subject::caption,
                            (v, next) -> new Subject(v.enabled(), v.kind(), next, v.amount())))
                    .label(UiText.of(Component.translatable("example.subject.caption")));
                group.when(
                    "amount_visible",
                    enabled.value(),
                    conditional ->
                        conditional
                            .number(
                                "amount",
                                AMOUNT,
                                new UiLens<>(
                                    Subject::amount,
                                    (v, next) ->
                                        new Subject(v.enabled(), v.kind(), v.caption(), next)))
                            .label(UiText.of(Component.translatable("example.subject.amount")))
                            .presentation(NumberControlMode.SLIDER_WITH_INPUT)
                            .step(0.001));
              });
          builder.information(
              "meaning",
              UiText.of(Component.translatable("example.subject.meaning")),
              UiText.from(
                  context.value(),
                  value -> Component.translatable("example.subject.accepted", value.amount())));
          builder.action(
              "toggle_action",
              UiText.of(Component.translatable("example.subject.toggle")),
              UiText.of(Component.translatable("example.screen.enabled.help")),
              UiBindings.toggle(enabled));
          if (includeCustomSlot)
            builder.custom(
                "projection",
                sameSubject ->
                    Views.text(
                        "display",
                        UiText.of(Component.translatable("example.subject.projected")),
                        UiText.from(
                            sameSubject.displayValue(),
                            value -> Component.literal(Double.toString(value.amount())))));
        });
  }

  private SubjectControls() {}
}
