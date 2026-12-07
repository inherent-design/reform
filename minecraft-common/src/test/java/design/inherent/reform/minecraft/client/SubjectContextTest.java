package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual controlled subject/kernel checks, not preparation, GPU, or native input proof. */
class SubjectContextTest {
  record Subject(boolean enabled, double lid, boolean retained) {}

  private static final ValueType<Boolean> BOOL = ValueTypes.bool();
  private static final ValueType<Double> LID = ValueTypes.decimal(0, 1);
  private static final FieldKey<Boolean> ENABLED = FieldKey.of("enabled", BOOL),
      RETAINED = FieldKey.of("retained", BOOL);
  private static final FieldKey<Double> AMOUNT = FieldKey.of("lid", LID);
  private static final ValueType<Subject> TYPE =
      RecordType.<Subject>builder(v -> new Subject(v.get(ENABLED), v.get(AMOUNT), v.get(RETAINED)))
          .field(ENABLED, Subject::enabled)
          .field(AMOUNT, Subject::lid)
          .field(RETAINED, Subject::retained)
          .build();
  private static final UiLens<Subject, Double> LENS =
      new UiLens<>(
          Subject::lid, (before, value) -> new Subject(before.enabled(), value, before.retained()));

  private static UiRead<ScalarSliderParts.Tuning> tuning(UiScope scope) {
    return scope.derive(
        new UiReadKey<>(
            DocumentId.parse("test:subject_tuning"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            128,
            ignored -> 64),
        List.of(),
        ignored -> ScalarSliderParts.Tuning.DEFAULT);
  }

  private static ValueType<Double> sliderType() {
    return ValueTypes.numericDisplay(
        LID,
        new design.inherent.reform.presentation.NumericDisplay(
                "ratio",
                List.of(
                    new design.inherent.reform.presentation.NumericDisplay.Unit(
                        "ratio", "fraction", java.math.BigDecimal.ONE)),
                new java.math.BigDecimal("0.001"),
                Optional.empty(),
                design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
            .withSlider());
  }

  @Test
  void stampedSliderProjectsOneCompleteSubjectAndReleaseCommitsOnlyOnce() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var parent = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var parts = new AtomicReference<ScalarSliderParts<Double>>();
      var other = new AtomicReference<UiBinding<Boolean>>();
      var form =
          SubjectForms.compose(
              parent,
              DocumentId.parse("test:slider_subject"),
              TYPE,
              new Subject(true, 0.2, true),
              context -> {
                parts.set(
                    context.slider(
                        "lid",
                        UiText.of(Component.literal("Lid")),
                        UiText.of(Component.empty()),
                        sliderType(),
                        LENS,
                        tuning(context.scope())));
                other.set(
                    context.binding(
                        "enabled",
                        BOOL,
                        new UiLens<>(
                            Subject::enabled,
                            (before, value) ->
                                new Subject(value, before.lid(), before.retained()))));
                return Views.scalarSlider("lid", parts.get());
              });
      try (var attachment = parent.child()) {
        var control = parts.get().attach(attachment);
        var capture = control.begin().capture().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, control.slide(capture, 0.371));
        assertEquals(new Subject(true, 0.2, true), form.value().snapshot().value());
        assertEquals(new Subject(true, 0.371, true), form.displayValue().snapshot().value());
        var projected = form.presentation().snapshot().value();
        assertTrue(projected.control().isPresent());
        assertTrue(projected.promotion().isEmpty());
        // Repeated equal pointer input does not manufacture another presentation epoch.
        assertInstanceOf(UiActionResult.Applied.class, control.slide(capture, 0.371));
        assertEquals(projected, form.presentation().snapshot().value());
        assertInstanceOf(UiActionResult.Applied.class, other.get().changes().invoke(true));
        assertEquals(new Subject(true, 0.371, true), form.displayValue().snapshot().value());
        assertInstanceOf(UiActionResult.Applied.class, control.commit(capture));
        assertEquals(new Subject(true, 0.371, true), form.value().snapshot().value());
        assertEquals(form.value().snapshot().value(), form.displayValue().snapshot().value());
        var accepted = form.presentation().snapshot().value();
        assertTrue(accepted.control().isEmpty());
        assertTrue(
            accepted.retains(projected), "Only the confirmed release promotes this proposal");
        assertTrue(accepted.promotion().isPresent());
        assertInstanceOf(UiActionResult.Refused.class, control.commit(capture));
        var cancelled = control.begin().capture().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, control.slide(cancelled, 0.8));
        assertEquals(0.8, form.displayValue().snapshot().value().lid());
        var abandoned = form.presentation().snapshot().value();
        assertFalse(abandoned.retains(projected));
        assertInstanceOf(UiActionResult.Applied.class, control.cancel(cancelled));
        assertEquals(0.371, form.displayValue().snapshot().value().lid());
        assertFalse(form.presentation().snapshot().value().retains(abandoned));
        assertTrue(form.presentation().snapshot().value().promotion().isEmpty());
        var stale = control.begin().capture().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, control.slide(stale, 0.9));
        assertInstanceOf(UiActionResult.Applied.class, other.get().changes().invoke(false));
        assertEquals(new Subject(false, 0.371, true), form.displayValue().snapshot().value());
        assertInstanceOf(UiActionResult.Refused.class, control.commit(stale));
        assertEquals(new Subject(false, 0.371, true), form.value().snapshot().value());
        assertFalse(form.presentation().snapshot().value().retains(projected));
      }
    }
  }

  @Test
  void oneProjectionRefusesAnotherGestureAndAttachmentRetirementRestoresAcceptedDisplay() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var parent = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var first = new AtomicReference<ScalarSliderParts<Double>>();
      var second = new AtomicReference<ScalarSliderParts<Double>>();
      var form =
          SubjectForms.compose(
              parent,
              DocumentId.parse("test:single_projection"),
              TYPE,
              new Subject(true, 0.2, true),
              context -> {
                var tuning = tuning(context.scope());
                first.set(
                    context.slider(
                        "first",
                        UiText.of(Component.literal("First")),
                        UiText.of(Component.empty()),
                        sliderType(),
                        LENS,
                        tuning));
                second.set(
                    context.slider(
                        "second",
                        UiText.of(Component.literal("Second")),
                        UiText.of(Component.empty()),
                        sliderType(),
                        LENS,
                        tuning));
                return Views.column(
                    "body",
                    List.of(
                        Views.scalarSlider("first", first.get()),
                        Views.scalarSlider("second", second.get())));
              });
      var a = parent.child();
      try (var b = parent.child()) {
        var firstControl = first.get().attach(a);
        var secondControl = second.get().attach(b);
        var capture = firstControl.begin().capture().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, firstControl.slide(capture, 0.7));
        assertInstanceOf(UiActionResult.Refused.class, secondControl.begin().result());
        assertEquals(0.7, form.displayValue().snapshot().value().lid());
        a.close();
        assertEquals(new Subject(true, 0.2, true), form.displayValue().snapshot().value());
        assertInstanceOf(UiActionResult.Refused.class, firstControl.commit(capture));
        assertTrue(secondControl.begin().capture().isPresent());
      } finally {
        a.close();
      }
      assertEquals(form.value().snapshot().value(), form.displayValue().snapshot().value());
    }
  }

  @Test
  void compositionAuthorsOnceAndControlledBindingsKeepOneCompleteSubject() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var authors = new AtomicInteger();
      var context = new AtomicReference<SubjectContext<Subject>>();
      var amount = new AtomicReference<UiBinding<Double>>();
      var form = new AtomicReference<SubjectForms.Form<Subject>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var built =
                    SubjectForms.compose(
                        scope,
                        DocumentId.parse("reform:subject_value"),
                        TYPE,
                        new Subject(true, 0.5, true),
                        subject -> {
                          authors.incrementAndGet();
                          context.set(subject);
                          amount.set(subject.binding("lid", LID, LENS));
                          var enabled =
                              subject.binding(
                                  "enabled",
                                  BOOL,
                                  new UiLens<>(
                                      Subject::enabled,
                                      (before, value) ->
                                          new Subject(value, before.lid(), before.retained())));
                          return Views.column(
                              "body",
                              List.of(
                                  Views.toggle(
                                      "enabled",
                                      new ToggleParts(
                                          UiText.of(Component.literal("Enabled")),
                                          UiText.of(Component.empty()),
                                          enabled)),
                                  Views.text(
                                      "amount",
                                      UiText.of(Component.literal("Amount")),
                                      UiText.from(
                                          amount.get().value(),
                                          v -> Component.literal(v.toString())))));
                        });
                form.set(built);
                return built.content();
              },
              "same")) {
        assertSame(TYPE, form.get().type());
        assertFalse(form.get().value() instanceof UiLocal<?>);
        assertFalse(form.get().displayValue() instanceof UiLocal<?>);
        assertSame(amount.get().changes(), amount.get().changes());
        assertFalse(
            amount.get().changes().dependencies().stream()
                .anyMatch(read -> read instanceof UiLocal<?>),
            "Command dependencies must not expose the complete mutable subject");
        assertInstanceOf(UiActionResult.Applied.class, amount.get().changes().invoke(0.371));
        assertEquals(new Subject(true, 0.371, true), form.get().value().snapshot().value());
        assertEquals(
            form.get().value().snapshot().value(), form.get().displayValue().snapshot().value());
        assertInstanceOf(UiActionResult.Refused.class, amount.get().changes().invoke(2.0));
        assertEquals(new Subject(true, 0.371, true), form.get().value().snapshot().value());
        tree.refresh(false);
        tree.refresh(false);
        assertEquals(1, authors.get());
        assertThrows(PolicyRefusal.class, () -> context.get().binding("late", LID, LENS));
      }
      assertFalse(amount.get().changes().availability().available());
      assertInstanceOf(UiActionResult.Refused.class, amount.get().changes().invoke(0.4));
    }
  }

  @Test
  void failedSliderDeclarationRefundsItsSlotBeforeTheAuthorChoosesAnotherControl() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var parent = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var form =
          SubjectForms.compose(
              parent,
              DocumentId.parse("test:refunded_slider"),
              TYPE,
              new Subject(true, 0.2, true),
              context -> {
                var before = context.scope().usage();
                assertThrows(
                    NullPointerException.class,
                    () ->
                        context.slider(
                            "reused",
                            UiText.of(Component.literal("Lid")),
                            UiText.of(Component.empty()),
                            sliderType(),
                            LENS,
                            null));
                assertEquals(before, context.scope().usage());
                context.binding("reused", LID, LENS);
                for (int i = 0; i < 15; i++) context.binding("part-" + i, LID, LENS);
                return Views.text("body", Component.literal("Subject"), Component.empty());
              });
      assertEquals(new Subject(true, 0.2, true), form.value().snapshot().value());
    }
  }

  @Test
  void inconsistentLensRefusesWithoutChangingTheCompleteSubject() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var parent = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var binding = new AtomicReference<UiBinding<Double>>();
      var form =
          SubjectForms.compose(
              parent,
              DocumentId.parse("test:subject"),
              TYPE,
              new Subject(true, 0.5, true),
              context -> {
                binding.set(
                    context.binding(
                        "lid",
                        LID,
                        new UiLens<>(
                            Subject::lid,
                            (before, value) -> new Subject(before.enabled(), value, false))));
                return Views.text("body", Component.literal("Subject"), Component.empty());
              });
      assertInstanceOf(UiActionResult.Refused.class, binding.get().changes().invoke(0.4));
      assertEquals(new Subject(true, 0.5, true), form.value().snapshot().value());
    }
  }

  @Test
  void authorFailureAndExcessControlsCloseOnlyTheNewFormAndRefundItsBudget() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var parent = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var before = parent.usage();
      assertThrows(
          IllegalArgumentException.class,
          () ->
              SubjectForms.compose(
                  parent,
                  DocumentId.parse("test:too-many"),
                  TYPE,
                  new Subject(true, 0.5, true),
                  context -> {
                    for (int i = 0; i < 17; i++) context.binding("lid-" + i, LID, LENS);
                    return Views.text("unreachable", Component.empty(), Component.empty());
                  }));
      assertEquals(before, parent.usage());
      assertTrue(parent.isOpen());
      var original = new IllegalStateException("Original author failure");
      assertSame(
          original,
          assertThrows(
              IllegalStateException.class,
              () ->
                  SubjectForms.compose(
                      parent,
                      DocumentId.parse("test:failed"),
                      TYPE,
                      new Subject(true, 0.5, true),
                      context -> {
                        throw original;
                      })));
      assertEquals(before, parent.usage());
    }
  }
}
