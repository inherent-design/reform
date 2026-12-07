package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class SubjectInputTest {
  private static UiText text(String text) {
    return UiText.of(Component.literal(text));
  }

  @Test
  void selectionOnlyDoesNotBecomeAStaleContentProposal() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.text(16);
      var binding = new java.util.concurrent.atomic.AtomicReference<UiBinding<String>>();
      var lens = new UiLens<String, String>(value -> value, (before, value) -> value);
      var form =
          SubjectForms.compose(
              root,
              DocumentId.parse("test:selection_only"),
              type,
              "old",
              context -> {
                binding.set(context.binding("other", type, lens));
                return new SubjectForms.Text<>("text", text("Text"), text(""), type, lens)
                    .build(context.scope(), context);
              });
      var parts =
          ((ViewSpec.TextInput<?>) ((ViewSpec.Column) form.content()).children().getFirst())
              .parts();
      selectionOnly(form, parts, binding.get());
    }
  }

  private static <S> void selectionOnly(
      SubjectForms.Form<String> form, TextInputParts<S> parts, UiBinding<String> binding) {
    var before = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(before.stamp(), new UiTextBuffer("old", 1, 2))));
    assertEquals(new UiTextBuffer("old", 1, 2), parts.value().snapshot().value().buffer());
    assertInstanceOf(UiActionResult.Applied.class, binding.changes().invoke("new"));
    assertTrue(parts.editing().snapshot().value().available());
    assertEquals("new", parts.value().snapshot().value().buffer().text());
    assertEquals("new", form.value().snapshot().value());
    assertInstanceOf(
        UiActionResult.Refused.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(before.stamp(), UiTextBuffer.atEnd("late"))));
  }

  @Test
  void textKeepsInvalidRawSelectionUntilExplicitSubmitOrDiscard() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.text(4);
      var form =
          SubjectForms.of(
              root,
              DocumentId.parse("test:text_subject"),
              type,
              "old",
              List.of(
                  new SubjectForms.Text<>(
                      "caption",
                      text("Caption"),
                      text("Enter a caption"),
                      type,
                      new UiLens<>(value -> value, (before, value) -> value))));
      var column = (ViewSpec.Column) ((ViewSpec.Column) form.content()).children().getFirst();
      var input = (ViewSpec.TextInput<?>) column.children().getFirst();
      exerciseText(root, form, input.parts());
    }
  }

  private static <S> void exerciseText(
      UiScope scope, SubjectForms.Form<String> form, TextInputParts<S> parts) {
    assertTrue(parts.editing().snapshot().value().available());
    var discard = parts.discard().orElseThrow();
    assertFalse(
        scope.project(discard.dependencies(), () -> discard.availability().available()),
        "A clean field must leave Escape for the surrounding host");
    assertInstanceOf(UiActionResult.Refused.class, discard.invoke(null));
    var before = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(before.stamp(), new UiTextBuffer("new", 1, 2))));
    assertEquals("old", form.value().snapshot().value());
    assertTrue(
        scope.project(discard.dependencies(), () -> discard.availability().available()),
        "An active local proposal receives Escape before its host");
    assertEquals(new UiTextBuffer("new", 1, 2), parts.value().snapshot().value().buffer());
    assertInstanceOf(
        UiActionResult.Refused.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(before.stamp(), UiTextBuffer.atEnd("no"))));
    assertTrue(
        scope.project(
            parts.submit().dependencies(), () -> parts.submit().availability().available()));
    assertInstanceOf(UiActionResult.Applied.class, parts.submit().invoke(null));
    assertEquals("new", form.value().snapshot().value());
    var next = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Refused.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(next.stamp(), UiTextBuffer.atEnd("12345"))));
    assertEquals("new", form.value().snapshot().value());
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts.changes().invoke(new UiTextBuffer.Change<>(next.stamp(), UiTextBuffer.atEnd("x"))));
    parts.interrupted().run();
    assertEquals("x", parts.value().snapshot().value().buffer().text());
    assertEquals("new", form.value().snapshot().value());
    assertInstanceOf(UiActionResult.Applied.class, parts.discard().orElseThrow().invoke(null));
    assertEquals("new", parts.value().snapshot().value().buffer().text());
    assertFalse(
        scope.project(discard.dependencies(), () -> discard.availability().available()),
        "Discarding the proposal returns Escape to the host");
    assertTrue(parts.changes().dependencies().stream().noneMatch(UiLocal.class::isInstance));
  }

  @Test
  void numericRawInputDoesNotRoundOrPublishIncompleteValues() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.decimal(0, 1);
      var form =
          SubjectForms.of(
              root,
              DocumentId.parse("test:number_subject"),
              type,
              .2,
              List.of(
                  new SubjectForms.NumberControl<>(
                      "amount",
                      text("Amount"),
                      text("Fraction"),
                      type,
                      new UiLens<>(value -> value, (before, value) -> value),
                      NumberControlMode.INPUT)));
      var column = (ViewSpec.Column) ((ViewSpec.Column) form.content()).children().getFirst();
      exerciseNumber(root, form, ((ViewSpec.TextInput<?>) column.children().getFirst()).parts());
    }
  }

  private static <S> void exerciseNumber(
      UiScope root, SubjectForms.Form<Double> form, TextInputParts<S> parts) {
    for (String invalid : List.of("-", "1e-", "2", "NaN")) {
      var prior = parts.value().snapshot().value();
      assertInstanceOf(
          UiActionResult.Applied.class,
          parts
              .changes()
              .invoke(new UiTextBuffer.Change<>(prior.stamp(), UiTextBuffer.atEnd(invalid))));
      assertEquals(invalid, parts.value().snapshot().value().buffer().text());
      assertFalse(
          root.project(
              parts.submit().dependencies(), () -> parts.submit().availability().available()));
      assertInstanceOf(UiActionResult.Refused.class, parts.submit().invoke(null));
      assertEquals(.2, form.value().snapshot().value());
    }
    var prior = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(prior.stamp(), UiTextBuffer.atEnd("0.371"))));
    assertInstanceOf(UiActionResult.Applied.class, parts.submit().invoke(null));
    assertEquals(.371, form.value().snapshot().value());
  }

  @Test
  void externalSubjectEditPreservesRawButRejectsItsOldSubmit() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var binding = new java.util.concurrent.atomic.AtomicReference<UiBinding<Double>>();
      var type = ValueTypes.decimal(0, 1);
      var lens = new UiLens<Double, Double>(value -> value, (before, value) -> value);
      var form =
          SubjectForms.compose(
              root,
              DocumentId.parse("test:stale_input"),
              type,
              .2,
              context -> {
                binding.set(context.binding("other", type, lens));
                return new SubjectForms.NumberControl<>(
                        "amount", text("Amount"), text(""), type, lens, NumberControlMode.INPUT)
                    .build(context.scope(), context);
              });
      var input =
          ((ViewSpec.TextInput<?>) ((ViewSpec.Column) form.content()).children().getFirst())
              .parts();
      stale(root, form, input, binding.get());
    }
  }

  private static <S> void stale(
      UiScope root,
      SubjectForms.Form<Double> form,
      TextInputParts<S> parts,
      UiBinding<Double> binding) {
    var before = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(before.stamp(), UiTextBuffer.atEnd("0.371"))));
    assertInstanceOf(UiActionResult.Applied.class, binding.changes().invoke(.5));
    assertEquals("0.371", parts.value().snapshot().value().buffer().text());
    assertFalse(parts.editing().snapshot().value().available());
    assertFalse(
        root.project(
            parts.submit().dependencies(), () -> parts.submit().availability().available()));
    assertInstanceOf(UiActionResult.Refused.class, parts.submit().invoke(null));
    assertEquals(.5, form.value().snapshot().value());
    assertInstanceOf(UiActionResult.Applied.class, parts.discard().orElseThrow().invoke(null));
    assertEquals("0.5", parts.value().snapshot().value().buffer().text());
    assertTrue(parts.editing().snapshot().value().available());
  }

  @Test
  void sliderKeepsExactInputAndBlocksWhileRawIsPending() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type =
          ValueTypes.numericDisplay(
              ValueTypes.decimal(0, 1),
              new design.inherent.reform.presentation.NumericDisplay(
                      "ratio",
                      List.of(
                          new design.inherent.reform.presentation.NumericDisplay.Unit(
                              "ratio", "Fraction", java.math.BigDecimal.ONE)),
                      new java.math.BigDecimal("0.001"),
                      Optional.empty(),
                      design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
                  .withSlider());
      var form =
          SubjectForms.of(
              root,
              DocumentId.parse("test:exact_and_slider"),
              type,
              .2,
              List.of(
                  new SubjectForms.NumberControl<>(
                      "amount",
                      text("Amount"),
                      text("Fraction"),
                      type,
                      new UiLens<>(value -> value, (before, value) -> value),
                      NumberControlMode.SLIDER_WITH_INPUT)));
      var contents =
          ((ViewSpec.Column) ((ViewSpec.Column) form.content()).children().getFirst()).children();
      var slider = (ViewSpec.ScalarSlider<?>) contents.getFirst();
      var exact = (ViewSpec.TextInput<?>) contents.get(1);
      try (var attachment = root.child()) {
        var control = slider.parts().attach(attachment);
        pending(exact.parts());
        assertFalse(control.presentation().availability().available());
        assertThrows(design.inherent.reform.owner.PolicyRefusal.class, control::begin);
        assertEquals(.2, form.value().snapshot().value());
        exact.parts().discard().orElseThrow().invoke(null);
        assertTrue(control.presentation().availability().available());
        var capture = control.begin().capture().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, control.slide(capture, .371));
        assertEquals(.371, form.displayValue().snapshot().value());
        assertEquals(.2, form.value().snapshot().value());
        assertInstanceOf(UiActionResult.Applied.class, control.commit(capture));
        assertEquals("0.371", exact.parts().value().snapshot().value().buffer().text());
      }
    }
  }

  private static <S> void pending(TextInputParts<S> parts) {
    var state = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class,
        parts
            .changes()
            .invoke(new UiTextBuffer.Change<>(state.stamp(), UiTextBuffer.atEnd("1e-"))));
  }

  @Test
  void exactNumericStepsRemainRawAndCarryTheirDisplayedBasis() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.decimal(0, 1);
      var form =
          SubjectForms.of(
              root,
              DocumentId.parse("test:stepped_exact"),
              type,
              .2,
              ui ->
                  ui.number("amount", type, new UiLens<>(value -> value, (before, value) -> value))
                      .step(.01));
      var column = (ViewSpec.Column) ((ViewSpec.Column) form.content()).children().getFirst();
      stepped(form, ((ViewSpec.TextInput<?>) column.children().getFirst()).parts());
    }
  }

  private static <S> void stepped(SubjectForms.Form<Double> form, TextInputParts<S> parts) {
    var step = parts.step().orElseThrow();
    var old = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Applied.class, step.invoke(new TextInputParts.Step<>(old.stamp(), 1)));
    assertEquals("0.21", parts.value().snapshot().value().buffer().text());
    assertEquals(.2, form.value().snapshot().value());
    assertInstanceOf(
        UiActionResult.Refused.class, step.invoke(new TextInputParts.Step<>(old.stamp(), 1)));
    assertEquals("0.21", parts.value().snapshot().value().buffer().text());
    assertInstanceOf(UiActionResult.Applied.class, parts.submit().invoke(null));
    assertEquals(.21, form.value().snapshot().value());
    pending(parts);
    var incomplete = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Refused.class,
        step.invoke(new TextInputParts.Step<>(incomplete.stamp(), -1)));
    assertEquals("1e-", parts.value().snapshot().value().buffer().text());
    parts.discard().orElseThrow().invoke(null);
    var current = parts.value().snapshot().value();
    parts.changes().invoke(new UiTextBuffer.Change<>(current.stamp(), UiTextBuffer.atEnd("1")));
    var maximum = parts.value().snapshot().value();
    assertInstanceOf(
        UiActionResult.Refused.class, step.invoke(new TextInputParts.Step<>(maximum.stamp(), 1)));
    assertEquals("1", parts.value().snapshot().value().buffer().text());
    assertEquals(.21, form.value().snapshot().value());
  }

  @Test
  void unsupportedTypesRefuseBeforeAllocatingAForm() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SubjectForms.NumberControl<>(
                "bad",
                text("Bad"),
                text(""),
                ValueTypes.decimal(0, 1),
                new UiLens<>(value -> value, (Double before, Double value) -> value),
                NumberControlMode.SLIDER_WITH_INPUT));
    assertEquals(4, SubjectForms.Control.class.getPermittedSubclasses().length);
  }
}
