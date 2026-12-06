package design.inherent.reform.minecraft.client.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.value.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Declaration checks on the actual target classpath, not a mounted control qualification. */
class FieldViewsTest {
  public record Values(boolean enabled, String text, double amount) {}

  private final FieldKey<Boolean> enabled = FieldKey.of("enabled", ValueTypes.bool());
  private final FieldKey<String> text = FieldKey.of("text", ValueTypes.text(32));
  private final FieldKey<Double> amount = FieldKey.of("amount", ValueTypes.decimal(0, 1));
  private final Schema<Values> schema =
      Schema.of(
          DocumentId.parse("test:field-views"),
          1,
          RecordType.<Values>builder(v -> new Values(v.get(enabled), v.get(text), v.get(amount)))
              .field(enabled, Values::enabled)
              .field(text, Values::text)
              .field(amount, Values::amount)
              .build(),
          () -> new Values(true, "", 0.5));

  @Test
  void declarationsKeepExactFieldsAndIndependentCopiedText() {
    var field = schema.field(enabled);
    var original = FieldViews.toggle(field);
    var caption = Component.literal("Enabled");
    var changed = original.label(caption).help(Component.literal("Enable the feature"));
    caption.append(" changed");
    assertTrue(original.label().isEmpty());
    assertSame(field, changed.field());
    assertEquals("Enabled", changed.label().orElseThrow().getString());
    ((net.minecraft.network.chat.MutableComponent) changed.label().orElseThrow()).append(" leaked");
    assertEquals("Enabled", changed.label().orElseThrow().getString());
    assertEquals(FieldView.Kind.TEXT, FieldViews.text(schema.field(text)).kind());
  }

  @Test
  void numericFluentHintsKeepTheOriginalCompleteDomain() {
    var original = FieldViews.number(schema.field(amount));
    var changed =
        original
            .label(Component.literal("Amount"))
            .help(Component.literal("Exact fraction"))
            .step(0.1);
    assertTrue(original.step().isEmpty());
    assertEquals(0.1, changed.step().orElseThrow());
    assertEquals(NumberControlMode.INPUT, changed.presentation());
    assertEquals(
        new java.math.BigDecimal("0.1"),
        changed.inputShape().numericDisplay().orElseThrow().step());
    assertEquals(
        ((ValueShape.Scalar) original.field().type().shape()).domain(),
        changed.inputShape().domain());
    assertEquals(0.371, changed.field().type().freeze(0.371));
    assertThrows(IllegalArgumentException.class, () -> original.step(0.0));
    assertThrows(IllegalArgumentException.class, () -> original.step(Double.NaN));
    assertThrows(
        IllegalArgumentException.class,
        () -> original.presentation(NumberControlMode.SLIDER_WITH_INPUT));
  }

  @Test
  void choicesCaptureOrderedValuesAndRefuseInvalidKeysValuesAndCapacity() {
    var first = new ControlChoice<>("off", UiText.of(Component.literal("Off")), false);
    var second = new ControlChoice<>("on", UiText.of(Component.literal("On")), true);
    var input = new ArrayList<>(List.of(first, second));
    var declaration = FieldViews.choice(schema.field(enabled), input);
    assertEquals(List.of("false", "true"), List.copyOf(declaration.scalarChoices().keySet()));
    input.clear();
    assertEquals(
        List.of("off", "on"), declaration.choices().stream().map(ControlChoice::key).toList());
    assertThrows(UnsupportedOperationException.class, () -> declaration.choices().clear());
    assertThrows(
        IllegalArgumentException.class,
        () -> FieldViews.choice(schema.field(enabled), List.of(first, first)));
    assertThrows(
        IllegalArgumentException.class, () -> FieldViews.choice(schema.field(enabled), List.of()));
    assertThrows(
        IllegalArgumentException.class, () -> new ControlChoice<>("bad key", first.label(), true));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FieldViews.choice(
                schema.field(amount), List.of(new ControlChoice<>("outside", first.label(), 2.0))));
  }

  @Test
  void conditionsAreSchemaBoundAndNumericFluentCallsKeepEveryRestriction() {
    var condition = FieldConditions.equalTo(schema.field(enabled), true);
    var original = FieldViews.number(schema.field(amount));
    var declared =
        original
            .when(condition)
            .enabledWhen(condition)
            .label(Component.literal("Amount"))
            .help(Component.literal("Fraction"))
            .step(0.1);
    assertTrue(original.visibility().isEmpty());
    assertEquals(List.of(condition), declared.visibility());
    assertEquals(List.of(condition), declared.enablement());
    assertEquals(0.1, declared.step().orElseThrow());
    var other = Schema.of(schema.id(), 1, schema.type(), () -> new Values(true, "", 0.5));
    assertThrows(
        IllegalArgumentException.class,
        () -> original.when(FieldConditions.equalTo(other.field(enabled), true)));
  }
}
