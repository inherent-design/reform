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
