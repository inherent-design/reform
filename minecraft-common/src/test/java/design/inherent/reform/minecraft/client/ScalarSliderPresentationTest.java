package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual native widget messages; no paint, physical input, or OS focus claim. */
class ScalarSliderPresentationTest {
  @Test
  void originalOwnerCaptionRemainsOnTheNativeSliderMessage() {
    var display =
        NumericDisplay.blocks()
            .withSlider()
            .withCaptions(
                List.of(
                    new NumericDisplay.Caption(
                        BigDecimal.ZERO, "example.zoom.native", "Native initial view")));
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var widget = widget(scope, ValueTypes.numericDisplay(ValueTypes.integer(0, 64), display), 0);
      assertTrue(
          widget.getMessage().getString().contains("Native initial view"),
          widget.getMessage().getString());
      assertTrue(
          widget.getMessage().getString().contains("0"),
          "The caption retains the serialized number");
    }
  }

  @Test
  void originalDeclaredDisplayUnitRemainsOnTheNativeSliderMessage() {
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var widget =
          widget(
              scope,
              ValueTypes.numericDisplay(
                  ValueTypes.integer(0, 64), NumericDisplay.blocks().withSlider()),
              7);
      assertTrue(
          widget.getMessage().getString().contains("blocks"), widget.getMessage().getString());
      assertTrue(widget.getMessage().getString().contains("7"));
    }
  }

  private static <V> ScalarSliderWidget<V> widget(UiScope scope, ValueType<V> type, V value) {
    var local = scope.local(new ViewStateKey<>(DocumentId.parse("test:slider_value"), type), value);
    var tuning =
        scope.derive(
            new UiReadKey<>(
                DocumentId.parse("test:slider_tuning"),
                SnapshotPolicy.immutable(),
                SnapshotContext.Limits.CONFIGURATION,
                128,
                ignored -> 64),
            List.of(),
            ignored -> ScalarSliderParts.Tuning.DEFAULT);
    var label = Component.literal("Value");
    var control =
        ScalarSliderParts.local(UiText.of(label), UiText.of(Component.empty()), type, local, tuning)
            .attach(scope);
    var widget = new ScalarSliderWidget<>(label, control);
    widget.bind(
        label,
        control.presentation(),
        ScalarSliderParts.Tuning.DEFAULT,
        () -> false,
        ignored -> {},
        ignored -> {});
    return widget;
  }

  @Test
  void suspensionDropsCachedNativeValueAndNarration() {
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var widget =
          widget(
              scope,
              ValueTypes.numericDisplay(
                  ValueTypes.integer(0, 64), NumericDisplay.blocks().withSlider()),
              7);
      assertTrue(widget.getMessage().getString().contains("7"));
      widget.suspend();
      assertEquals("", widget.getMessage().getString());
      assertFalse(widget.createNarrationMessage().getString().contains("7"));
    }
  }
}
