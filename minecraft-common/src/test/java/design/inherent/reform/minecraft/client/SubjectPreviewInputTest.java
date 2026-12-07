package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Tests the actual original gesture/request provenance; no host, scheduling, or GPU claim. */
class SubjectPreviewInputTest {
  @Test
  void confirmedReleaseRetainsTheRequestButMotionCancelAndForeignEditDoNot() {
    var type =
        ValueTypes.numericDisplay(
            ValueTypes.decimal(0, 1),
            new NumericDisplay(
                    "ratio",
                    List.of(new NumericDisplay.Unit("ratio", "Fraction", BigDecimal.ONE)),
                    new BigDecimal("0.001"),
                    Optional.empty(),
                    design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
                .withSlider());
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var slider = new AtomicReference<ScalarSliderParts<Double>>();
      var foreign = new AtomicReference<UiBinding<Double>>();
      var form =
          SubjectForms.compose(
              scope,
              DocumentId.parse("test:preview_proposal"),
              type,
              0.2,
              context -> {
                var tuning =
                    context
                        .scope()
                        .derive(
                            new UiReadKey<>(
                                DocumentId.parse("test:tuning"),
                                SnapshotPolicy.immutable(),
                                SnapshotContext.Limits.CONFIGURATION,
                                128,
                                ignored -> 64),
                            List.of(),
                            ignored -> ScalarSliderParts.Tuning.DEFAULT);
                var lens = new UiLens<Double, Double>(value -> value, (before, value) -> value);
                slider.set(
                    context.slider(
                        "amount",
                        UiText.of(Component.literal("Amount")),
                        UiText.of(Component.empty()),
                        type,
                        lens,
                        tuning));
                foreign.set(context.binding("other", type, lens));
                return Views.scalarSlider("amount", slider.get());
              });
      var accepted = SubjectPreviewInput.capture(scope, form);
      try (var attachment = scope.child()) {
        var control = slider.get().attach(attachment);
        var capture = control.begin().capture().orElseThrow();
        control.slide(capture, 0.371);
        assertFalse(accepted.current());
        var first = SubjectPreviewInput.capture(scope, form);
        assertEquals(0.371, first.subject());
        assertEquals(0.2, form.value().snapshot().value());
        control.slide(capture, 0.727);
        assertFalse(first.current());
        var finalProposal = SubjectPreviewInput.capture(scope, form);
        assertTrue(finalProposal.current());
        assertInstanceOf(UiActionResult.Applied.class, control.commit(capture));
        assertTrue(finalProposal.current(), "Actual Applied promotion retains the prepared input");
        assertEquals(0.727, finalProposal.subject());
        var acceptedAfter = SubjectPreviewInput.capture(scope, form);
        var cancel = control.begin().capture().orElseThrow();
        control.slide(cancel, 0.8);
        var abandoned = SubjectPreviewInput.capture(scope, form);
        control.cancel(cancel);
        assertFalse(abandoned.current());
        assertTrue(acceptedAfter.current());
        assertFalse(
            finalProposal.current(), "A later gesture cannot reattribute the old promotion");
        foreign.get().changes().invoke(0.3);
        assertFalse(acceptedAfter.current());
        assertEquals(0.727, finalProposal.subject(), "Captured input remains immutable");
      }
    }
  }
}
