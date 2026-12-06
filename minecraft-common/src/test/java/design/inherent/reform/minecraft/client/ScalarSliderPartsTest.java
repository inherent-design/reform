package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Real owner/local controls and numeric mapping. These tests make no native-input claim. */
class ScalarSliderPartsTest {
  @TempDir Path directory;
  private static final ValueType<Integer> NUMBER =
      ValueTypes.numericDisplay(ValueTypes.integer(0, 100), NumericDisplay.blocks().withSlider());
  private static final UiText LABEL = UiText.of(Component.literal("Distance"));
  private static final UiText HELP = UiText.of(Component.literal("Exact text remains available."));

  private static OwnerContext context() {
    return new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
  }

  private static UiRead<ScalarSliderParts.Tuning> tuning(UiScope scope) {
    return scope.derive(
        new UiReadKey<>(
            DocumentId.parse("test:slider_tuning"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            128,
            value -> 64),
        List.of(),
        ignored -> ScalarSliderParts.Tuning.DEFAULT);
  }

  @Test
  void multipleLocalSlidersNeedIndependentLeafScopesAndRefusalKeepsExistingControlUsable() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var red = root.local(new ViewStateKey<>(DocumentId.parse("test:color_red"), NUMBER), 7);
      var green = root.local(new ViewStateKey<>(DocumentId.parse("test:color_green"), NUMBER), 12);
      var tune = tuning(root);
      var first = ScalarSliderParts.local(LABEL, HELP, NUMBER, red, tune).attach(root);
      var before = root.usage();
      var failed =
          assertThrows(
              PolicyRefusal.class,
              () -> ScalarSliderParts.local(LABEL, HELP, NUMBER, green, tune).attach(root));
      assertEquals("ui.binding_mismatch", failed.report().issues().getFirst().code());
      assertEquals(before, root.usage());
      var firstCapture = first.begin().capture().orElseThrow();
      applied(first.step(firstCapture, 1));
      applied(first.cancel(firstCapture));
      assertEquals(7, red.snapshot().value());
      assertEquals(12, green.snapshot().value());
      try (var leaf = root.child()) {
        var second = ScalarSliderParts.local(LABEL, HELP, NUMBER, green, tune).attach(leaf);
        var capture = second.begin().capture().orElseThrow();
        applied(second.step(capture, 1));
        applied(second.commit(capture));
        assertEquals(13, green.snapshot().value());
        assertEquals(7, red.snapshot().value());
      }
      assertEquals(before, root.usage());
    }
  }

  @Test
  void localToolKeepsTheOriginalCellUntilOneCommitAndCancellationDoesNotEditIt() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var cell = root.local(new ViewStateKey<>(DocumentId.parse("test:zoom"), NUMBER), 7);
      var control = ScalarSliderParts.local(LABEL, HELP, NUMBER, cell, tuning(root)).attach(root);
      var capture = control.begin().capture().orElseThrow();
      for (int i = 0; i < 80; i++) applied(control.slide(capture, i / 100d));
      assertEquals(7, cell.snapshot().value());
      assertEquals("79", control.presentation().value());
      applied(control.commit(capture));
      assertEquals(79, cell.snapshot().value());
      var next = control.begin().capture().orElseThrow();
      applied(control.slide(next, .16));
      applied(control.cancel(next));
      assertEquals(79, cell.snapshot().value());
      assertEquals("79", control.presentation().value());
    }
  }

  @Test
  void originalProbabilityGridQuantizesOnlyTheProposalAndPreservesTinyExactValues() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var type =
          ValueTypes.numericDisplay(
              ValueTypes.decimal(0, 1), NumericDisplay.probability().withSlider());
      var cell = root.local(new ViewStateKey<>(DocumentId.parse("test:probability"), type), .00003);
      var control = ScalarSliderParts.local(LABEL, HELP, type, cell, tuning(root)).attach(root);
      assertEquals(.00003, control.presentation().position());
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .355));
      assertEquals("0.36", control.presentation().value());
      assertEquals(.00003, cell.snapshot().value());
      applied(control.cancel(capture));
      assertEquals(.00003, cell.snapshot().value());
      assertEquals(.00003, control.presentation().position());
    }
  }

  @Test
  void staleCapturedEventsCannotChangeTheNextProposalAndOriginalLocalSchemaStillChecksCommit() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var cell =
          root.local(
              new ViewStateKey<>(DocumentId.parse("test:limited"), ValueTypes.integer(0, 20)), 7);
      var control = ScalarSliderParts.local(LABEL, HELP, NUMBER, cell, tuning(root)).attach(root);
      var old = control.begin().capture().orElseThrow();
      applied(control.cancel(old));
      var next = control.begin().capture().orElseThrow();
      applied(control.slide(next, .32));
      assertThrows(PolicyRefusal.class, () -> control.slide(old, .50));
      assertEquals("32", control.presentation().value());
      assertInstanceOf(UiActionResult.Refused.class, control.commit(next));
      assertEquals(7, cell.snapshot().value());
      // A current, legal new gesture can recover from the prior refusal.
      assertTrue(control.presentation().availability().available());
      next = control.begin().capture().orElseThrow();
      applied(control.slide(next, .16));
      applied(control.commit(next));
      assertEquals(16, cell.snapshot().value());
    }
  }

  @Test
  void nonfiniteCoordinatesRefuseWithoutReplacingTheLastAdmittedProposal() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var cell = root.local(new ViewStateKey<>(DocumentId.parse("test:local"), NUMBER), 7);
      var control = ScalarSliderParts.local(LABEL, HELP, NUMBER, cell, tuning(root)).attach(root);
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .16));
      for (double value : new double[] {Double.NaN, Double.POSITIVE_INFINITY, -.01, 1.01})
        assertThrows(PolicyRefusal.class, () -> control.slide(capture, value));
      assertEquals("16", control.presentation().value());
      assertEquals(7, cell.snapshot().value());
    }
  }

  @Test
  void actualFieldCommitsOneHistoryStepAndNeverSavesItsSource() throws Exception {
    try (var context = context()) {
      var definition = Schema.of(DocumentId.parse("test:slider"), 1, NUMBER, () -> 7);
      var json = new JsonLimits(8192, 32, 1024, 512, 64, 1024);
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(StorageBinding.relative(directory, "slider.json"), 8192, 4096),
              JsonStore.Format.NEW_ENVELOPE,
              json,
              DraftLimits.CONFIGURATION);
      var access = context.access(() -> true, () -> true);
      var session = new FileOwner<>(context, store, 16).open(access);
      session.initialize().toCompletableFuture().join();
      var actor =
          new EditorActor<>(context, session, definition, json, DraftLimits.CONFIGURATION, 32);
      try (var actions = new DocumentActions<>(context, access, actor);
          var root = UiScope.borrow(context, UiLimits.STANDARD)) {
        DocumentActions.result(actions.load(OperationDescriptor.EntryPoint.GUI))
            .toCompletableFuture()
            .join();
        var original = Files.readAllBytes(directory.resolve("slider.json"));
        var field = FieldBinding.bind(root, actions, FieldPath.ROOT, NUMBER);
        var parts = ScalarSliderParts.field(LABEL, HELP, field, tuning(root));
        {
          var attachment = root.child();
          var control = parts.attach(attachment);
          var capture = control.begin().capture().orElseThrow();
          for (int i = 0; i <= 80; i++) applied(control.slide(capture, i / 100d));
          assertEquals(7, field.state().snapshot().value().value().orElseThrow());
          var requested = assertInstanceOf(UiActionResult.Pending.class, control.commit(capture));
          DocumentActions.result(requested.operation()).toCompletableFuture().join();
          root.refreshObservations();
          assertEquals(80, field.state().snapshot().value().value().orElseThrow());
          DocumentActions.result(actions.undo(OperationDescriptor.EntryPoint.GUI))
              .toCompletableFuture()
              .join();
          root.refreshObservations();
          assertEquals(7, field.state().snapshot().value().value().orElseThrow());
          assertArrayEquals(original, Files.readAllBytes(directory.resolve("slider.json")));
          var abandoned = control.begin().capture().orElseThrow();
          applied(control.slide(abandoned, .42));
          attachment.close();
          assertThrows(PolicyRefusal.class, control::presentation);
          assertInstanceOf(UiActionResult.Refused.class, control.commit(abandoned));
          assertEquals(7, field.state().snapshot().value().value().orElseThrow());
        }
        // A form interaction hint changes only proposal spacing, not type identity or its writer.
        var display = ((ValueShape.Scalar) NUMBER.shape()).numericDisplay().orElseThrow();
        var coarse =
            new NumericDisplay(
                display.canonicalUnit(),
                display.units(),
                java.math.BigDecimal.valueOf(5),
                display.referenceTicksPerSecond(),
                display.limits(),
                display.slider(),
                display.captions());
        try (var leaf = root.child()) {
          var stepped =
              ScalarSliderParts.field(LABEL, HELP, field, tuning(leaf), coarse).attach(leaf);
          var capture = stepped.begin().capture().orElseThrow();
          applied(stepped.step(capture, 1));
          assertEquals("12", stepped.presentation().canonical());
          assertEquals(7, field.state().snapshot().value().value().orElseThrow());
          var pending = assertInstanceOf(UiActionResult.Pending.class, stepped.commit(capture));
          DocumentActions.result(pending.operation()).toCompletableFuture().join();
          root.refreshObservations();
          assertEquals(12, field.state().snapshot().value().value().orElseThrow());
          assertSame(NUMBER, field.identity().type());
          assertArrayEquals(original, Files.readAllBytes(directory.resolve("slider.json")));
          DocumentActions.result(actions.undo(OperationDescriptor.EntryPoint.GUI))
              .toCompletableFuture()
              .join();
          root.refreshObservations();
          assertEquals(7, field.state().snapshot().value().value().orElseThrow());
        }
        assertThrows(
            IllegalArgumentException.class,
            () ->
                ScalarSliderParts.field(
                    LABEL,
                    HELP,
                    field,
                    tuning(root.child()),
                    NumericDisplay.ticks(java.math.BigDecimal.valueOf(20)).withSlider()));
        // Exercise the same original field through the mounted typed-editor factory too.
        // A local-only mounted slider does not qualify this binding/construction path.
        var editor =
            new TypedFieldComponent<>(
                NUMBER,
                (scope, originalField) -> {
                  var liveTuning =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:field_gesture_tuning"),
                              RecordTypes.record(ScalarSliderParts.Tuning.class).build()),
                          ScalarSliderParts.Tuning.DEFAULT);
                  var expanded =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:exact_input"), ValueTypes.bool()),
                          false);
                  return Views.column(
                      "numeric-field",
                      List.of(
                          originalField.label("label"),
                          originalField.description("description"),
                          originalField.controlSurface(
                              "control",
                              Views.scalarSlider(
                                  "slider",
                                  ScalarSliderParts.field(
                                      LABEL, HELP, originalField.binding(), liveTuning)),
                              UiBindings.local(expanded),
                              UiText.of(Component.literal("Exact input"))),
                          originalField.feedback("feedback")));
                });
        try (var tree =
            MountedUiTree.field(
                root,
                editor,
                scope ->
                    new ClientFieldParts<>(
                        scope,
                        FieldBinding.bind(scope, actions, FieldPath.ROOT, NUMBER),
                        LABEL,
                        HELP,
                        List::of,
                        Optional::empty))) {
          assertTrue(tree.failure().isEmpty());
          assertTrue(
              tree.snapshot().stream()
                  .anyMatch(row -> row.kind() == MountedUiTree.Kind.SCALAR_SLIDER));
          assertArrayEquals(original, Files.readAllBytes(directory.resolve("slider.json")));
        }
      }
    }
  }

  @Test
  void declarationRejectsMissingSliderPolicyAndUnboundedInteractionChoices() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var plain = ValueTypes.integer(0, 100);
      var cell = root.local(new ViewStateKey<>(DocumentId.parse("test:plain"), plain), 7);
      assertThrows(
          IllegalArgumentException.class,
          () -> ScalarSliderParts.local(LABEL, HELP, plain, cell, tuning(root)));
    }
    assertThrows(
        IllegalArgumentException.class, () -> new ScalarSliderParts.Tuning(Double.NaN, .1, 3, 250));
    assertThrows(IllegalArgumentException.class, () -> new ScalarSliderParts.Tuning(1, 0, 3, 250));
    assertThrows(
        IllegalArgumentException.class, () -> new ScalarSliderParts.Tuning(1, .1, 13, 250));
    assertThrows(IllegalArgumentException.class, () -> new ScalarSliderParts.Tuning(1, .1, 3, 751));
  }

  private static void applied(UiActionResult result) {
    assertInstanceOf(UiActionResult.Applied.class, result);
  }

  @Test
  void longAdmittedInvalidDraftDoesNotExhaustTheAlternativeControlPresentation() throws Exception {
    var mapping = NumericDisplay.blocks();
    var type =
        ValueTypes.numericDisplay(
            ValueTypes.integer(0, 100),
            new NumericDisplay(
                    mapping.canonicalUnit(),
                    mapping.units(),
                    mapping.step(),
                    mapping.referenceTicksPerSecond(),
                    new design.inherent.reform.serialization.DecimalText.Limits(8192, 4096))
                .withSlider());
    try (var context = context()) {
      var definition = Schema.of(DocumentId.parse("test:long_numeric_input"), 1, type, () -> 7);
      var json = new JsonLimits(16384, 32, 1024, 8192, 8192, 4096);
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(StorageBinding.relative(directory, "long-input.json"), 16384, 8192),
              JsonStore.Format.NEW_ENVELOPE,
              json,
              DraftLimits.CONFIGURATION);
      var access = context.access(() -> true, () -> true);
      var session = new FileOwner<>(context, store, 16).open(access);
      session.initialize().toCompletableFuture().join();
      var actor =
          new EditorActor<>(context, session, definition, json, DraftLimits.CONFIGURATION, 32);
      try (var actions = new DocumentActions<>(context, access, actor);
          var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
        DocumentActions.result(actions.load(OperationDescriptor.EntryPoint.GUI))
            .toCompletableFuture()
            .join();
        var before = Files.readAllBytes(directory.resolve("long-input.json"));
        var raw = "x".repeat(4096);
        DocumentActions.result(
                actions.edit(
                    OperationDescriptor.EntryPoint.GUI,
                    new DraftEdit(
                        actions.view().snapshot().orElseThrow().target(FieldPath.ROOT),
                        new DraftEdit.SetRaw(raw))))
            .toCompletableFuture()
            .join();
        var field = FieldBinding.bind(scope, actions, FieldPath.ROOT, type);
        assertEquals(raw, ((DraftNode.Scalar) field.state().snapshot().value().draft()).raw());
        var control = ScalarSliderParts.field(LABEL, HELP, field, tuning(scope)).attach(scope);
        var presentation =
            assertDoesNotThrow(
                () -> {
                  return control.presentation();
                });
        assertFalse(presentation.availability().available());
        assertEquals("", presentation.value());
        assertEquals("", presentation.canonical());
        assertEquals(
            "gesture.value_invalid",
            presentation.availability().report().issues().getFirst().code());
        assertEquals(raw, ((DraftNode.Scalar) field.state().snapshot().value().draft()).raw());
        assertArrayEquals(before, Files.readAllBytes(directory.resolve("long-input.json")));
      }
    }
  }

  @Test
  void displayOnlyUnitSelectionKeepsCanonicalStorageAndThePendingProposalExact() {
    try (var context = context();
        var root = UiScope.borrow(context, UiLimits.STANDARD)) {
      var type =
          ValueTypes.numericDisplay(
              ValueTypes.decimal(0, 1), NumericDisplay.probability().withSlider());
      var local = root.local(new ViewStateKey<>(DocumentId.parse("test:display_unit"), type), .35);
      var control = ScalarSliderParts.local(LABEL, HELP, type, local, tuning(root)).attach(root);
      var selected = control.presentation("percent");
      assertEquals("35", selected.value());
      assertEquals("0.35", selected.canonical());
      assertEquals("percent", selected.unit().orElseThrow().id());
      assertEquals(.35, local.snapshot().value());
      assertFalse(control.presentation("unavailable-unit").availability().available());
      assertTrue(control.presentation().availability().available());
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .427));
      assertEquals("43", control.presentation("percent").value());
      assertEquals("0.43", control.presentation("percent").canonical());
      assertEquals(.35, local.snapshot().value());
      applied(control.cancel(capture));
      assertEquals("35", control.presentation("percent").value());
      assertEquals(.35, local.snapshot().value());
    }
  }

  @Test
  void finiteDeclarationProjectsThroughTheRealMountedTreeWithoutAWidgetFactoryOrDocument() {
    try (var context = context()) {
      var cell = new java.util.concurrent.atomic.AtomicReference<UiLocal<Integer>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(context),
              UiLimits.STANDARD,
              (scope, props) -> {
                var local =
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:mounted_zoom"), NUMBER), 7);
                cell.set(local);
                return Views.focusRegion(
                    "tool",
                    "zoom",
                    List.of(
                        Views.scalarSlider(
                            "zoom",
                            ScalarSliderParts.local(LABEL, HELP, NUMBER, local, tuning(scope)))));
              },
              "fixed")) {
        var row =
            tree.snapshot().stream()
                .filter(value -> value.kind() == MountedUiTree.Kind.SCALAR_SLIDER)
                .findFirst()
                .orElseThrow();
        assertEquals("Distance", row.label().getString());
        assertTrue(row.availability().available());
        cell.get().replace(16);
        assertTrue(tree.refresh(false));
        assertTrue(tree.failure().isEmpty());
        assertEquals(16, cell.get().snapshot().value());
      }
      assertTrue(context.isOpen());
    }
  }
}
