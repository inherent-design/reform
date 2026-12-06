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

class SubjectBuilderTest {
  record Subject(boolean enabled, String caption, double lid) {}

  private static final ValueType<Boolean> BOOL = ValueTypes.bool();
  private static final ValueType<String> TEXT = ValueTypes.text(32);
  private static final ValueType<Double> NUMBER = ValueTypes.decimal(0, 1);
  private static final FieldKey<Boolean> ENABLED = FieldKey.of("enabled", BOOL);
  private static final FieldKey<String> CAPTION = FieldKey.of("caption", TEXT);
  private static final FieldKey<Double> LID = FieldKey.of("lid", NUMBER);
  private static final ValueType<Subject> TYPE =
      RecordType.<Subject>builder(
              values -> new Subject(values.get(ENABLED), values.get(CAPTION), values.get(LID)))
          .field(ENABLED, Subject::enabled)
          .field(CAPTION, Subject::caption)
          .field(LID, Subject::lid)
          .build();
  private static final UiLens<Subject, Boolean> ENABLED_LENS =
      new UiLens<>(
          Subject::enabled, (before, value) -> new Subject(value, before.caption(), before.lid()));
  private static final UiLens<Subject, String> CAPTION_LENS =
      new UiLens<>(
          Subject::caption, (before, value) -> new Subject(before.enabled(), value, before.lid()));
  private static final UiLens<Subject, Double> LID_LENS =
      new UiLens<>(
          Subject::lid, (before, value) -> new Subject(before.enabled(), before.caption(), value));

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static ValueType<Double> sliderType() {
    return ValueTypes.numericDisplay(
        NUMBER,
        new design.inherent.reform.presentation.NumericDisplay(
                "ratio",
                List.of(
                    new design.inherent.reform.presentation.NumericDisplay.Unit(
                        "ratio", "Fraction", java.math.BigDecimal.ONE)),
                new java.math.BigDecimal("0.001"),
                Optional.empty(),
                design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
            .withSlider());
  }

  @Test
  void catalogueMountsOriginalControlsAndRetiresConditionalInteractionsWithoutReauthoring() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var form = new AtomicReference<SubjectForms.Form<Subject>>();
      var hostScope = new AtomicReference<UiScope>();
      var builder = new AtomicReference<SubjectBuilder<Subject>>();
      var numeric = new AtomicReference<SubjectNumber<Subject, Double>>();
      var other = new AtomicReference<UiBinding<Boolean>>();
      var ready = new AtomicReference<UiLocal<Boolean>>();
      var authored = new AtomicInteger();
      var custom = new AtomicInteger();
      var effects = new AtomicInteger();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                hostScope.set(scope);
                ready.set(
                    scope.local(
                        new design.inherent.reform.presentation.ViewStateKey<>(
                            DocumentId.parse("test:editing"), BOOL),
                        true));
                var built =
                    SubjectForms.of(
                        scope,
                        DocumentId.parse("test:catalogue"),
                        TYPE,
                        new Subject(true, "Hello", .2),
                        ui -> {
                          authored.incrementAndGet();
                          builder.set(ui);
                          var context = ui.context();
                          other.set(context.binding("external-enabled", BOOL, ENABLED_LENS));
                          assertSame(
                              other.get(), context.binding("external-enabled", BOOL, ENABLED_LENS));
                          ui.group(
                              "appearance",
                              Component.literal("Appearance"),
                              group -> {
                                group.row(
                                    "related",
                                    row -> {
                                      var handle = row.toggle("enabled", ENABLED_LENS);
                                      assertSame(
                                          handle,
                                          handle
                                              .label(text("Enabled"))
                                              .help(text("Show the subject")));
                                      row.choice(
                                              "name",
                                              TEXT,
                                              CAPTION_LENS,
                                              List.of(
                                                  new ControlChoice<>(
                                                      "hello", text("Hello"), "Hello"),
                                                  new ControlChoice<>(
                                                      "world", text("World"), "World")))
                                          .label(text("Name"));
                                    });
                                group
                                    .text("caption", TEXT, CAPTION_LENS)
                                    .label(text("Caption"))
                                    .enabledWhen(ready.get());
                              });
                          var visible = context.equalTo("show-lid", BOOL, ENABLED_LENS, true);
                          ui.when(
                              "chest",
                              visible,
                              chest -> {
                                var handle = chest.number("lid", sliderType(), LID_LENS);
                                numeric.set(handle);
                                assertSame(
                                    handle,
                                    handle
                                        .label(text("Lid"))
                                        .help(text("Opening"))
                                        .presentation(NumberControlMode.SLIDER_WITH_INPUT)
                                        .step(.01));
                              });
                          ui.information(
                              "purpose", text("Purpose"), text("Inspect the complete subject"));
                          ui.action(
                              "reset",
                              text("Reset view"),
                              text("Reset the view camera"),
                              new UiCommand<Void>() {
                                public UiAvailability availability() {
                                  return UiAvailability.READY;
                                }

                                public UiActionResult invoke(Void ignored) {
                                  effects.incrementAndGet();
                                  return new UiActionResult.Applied();
                                }
                              });
                          ui.custom(
                              "inspection",
                              selected -> {
                                custom.incrementAndGet();
                                return Views.text(
                                    "value",
                                    text("Accepted"),
                                    UiText.from(
                                        selected.value(),
                                        value -> Component.literal(value.caption())));
                              });
                        });
                form.set(built);
                return built.content();
              },
              "fixed")) {
        assertTrue(tree.failure().isEmpty());
        assertEquals(1, authored.get());
        assertEquals(1, custom.get());
        assertEquals(0, effects.get());
        assertEquals(
            1,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.SCALAR_SLIDER)
                .count());
        assertEquals(
            2,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.TEXT_INPUT)
                .count());
        ready.get().replace(false);
        tree.refresh(false);
        var caption =
            tree.snapshot().stream()
                .filter(
                    row ->
                        row.kind() == MountedUiTree.Kind.TEXT_INPUT
                            && row.label().getString().equals("Caption"))
                .findFirst()
                .orElseThrow();
        assertFalse(caption.availability().available());
        other.get().changes().invoke(false);
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertEquals(
            0,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.SCALAR_SLIDER)
                .count());
        assertEquals(.2, form.get().value().snapshot().value().lid());
        other.get().changes().invoke(true);
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertEquals(
            1,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.SCALAR_SLIDER)
                .count());
        assertEquals(1, authored.get());
        assertEquals(1, custom.get());
        assertEquals(0, effects.get());
        var slider = firstSlider(form.get().content(), hostScope.get());
        try (var attachment = hostScope.get().child()) {
          var control = slider.parts().attach(attachment);
          var capture = control.begin().capture().orElseThrow();
          assertInstanceOf(UiActionResult.Applied.class, control.step(capture, 1));
          assertInstanceOf(UiActionResult.Applied.class, control.commit(capture));
          assertEquals(.21, form.get().value().snapshot().value().lid());
        }
        assertThrows(PolicyRefusal.class, () -> numeric.get().step(.1));
        assertThrows(
            PolicyRefusal.class, () -> builder.get().information("late", text("Late"), text("")));
      }
    }
  }

  private static ViewSpec.ScalarSlider<?> firstSlider(ViewSpec value, UiScope scope) {
    if (value instanceof ViewSpec.ScalarSlider<?> slider) return slider;
    List<ViewSpec> children =
        switch (value) {
          case ViewSpec.Column column -> column.children();
          case ViewSpec.Row row -> row.children();
          case ViewSpec.Section section -> section.children();
          case ViewSpec.Show show -> List.of(show.yes().build(scope));
          case ViewSpec.Enabled enabled -> List.of(enabled.content());
          default -> List.of();
        };
    for (var child : children) {
      var found = firstSlider(child, scope);
      if (found != null) return found;
    }
    return null;
  }

  @Test
  void inactiveControlsStillCountAndFailedBuildRefundsOnlyItsOwnLifetime() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var falseValue =
          scope.local(
              new design.inherent.reform.presentation.ViewStateKey<>(
                  DocumentId.parse("test:false"), BOOL),
              false);
      var before = scope.usage();
      assertThrows(
          IllegalArgumentException.class,
          () ->
              SubjectForms.of(
                  scope,
                  DocumentId.parse("test:too_many"),
                  BOOL,
                  false,
                  ui ->
                      ui.when(
                          "hidden",
                          falseValue,
                          branch -> {
                            for (int i = 0; i < 17; i++)
                              branch.toggle(
                                  "toggle-" + i,
                                  new UiLens<>(value -> value, (original, value) -> value));
                          })));
      assertEquals(before, scope.usage());
      assertTrue(scope.isOpen());
      assertThrows(
          IllegalArgumentException.class,
          () ->
              SubjectForms.of(
                  scope,
                  DocumentId.parse("test:duplicates"),
                  BOOL,
                  false,
                  ui -> {
                    ui.toggle("same", new UiLens<>(value -> value, (original, value) -> value));
                    ui.information("same", text("Same"), text(""));
                  }));
      assertEquals(before, scope.usage());
    }
  }

  @Test
  void foreignConditionsAndRetargetedBindingsRefuse() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var a = UiScope.borrow(owner, UiLimits.STANDARD);
        var b = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var foreign =
          b.local(
              new design.inherent.reform.presentation.ViewStateKey<>(
                  DocumentId.parse("test:foreign"), BOOL),
              true);
      assertThrows(
          PolicyRefusal.class,
          () ->
              SubjectForms.of(
                  a,
                  DocumentId.parse("test:bad_root"),
                  BOOL,
                  false,
                  ui ->
                      ui.toggle("toggle", new UiLens<>(value -> value, (original, value) -> value))
                          .enabledWhen(foreign)));
      var context = new AtomicReference<SubjectContext<Boolean>>();
      var lens = new UiLens<Boolean, Boolean>(value -> value, (original, value) -> value);
      var binding = new AtomicReference<UiBinding<Boolean>>();
      SubjectForms.compose(
          a,
          DocumentId.parse("test:stable_binding"),
          BOOL,
          false,
          selected -> {
            context.set(selected);
            binding.set(selected.binding("flag", BOOL, lens));
            return Views.toggle("flag", new ToggleParts(text("Flag"), text(""), binding.get()));
          });
      assertSame(binding.get(), context.get().binding("flag", BOOL, lens));
      assertThrows(
          PolicyRefusal.class,
          () ->
              context
                  .get()
                  .binding("flag", BOOL, new UiLens<>(value -> value, (original, value) -> value)));
      assertThrows(
          PolicyRefusal.class, () -> context.get().binding("flag", ValueTypes.bool(), lens));
    }
  }
}
