package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.ColorDisplay;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.validation.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ColorFieldGestureTest {
  @TempDir Path directory;

  record Color(double red, double green, double blue, String note) {}

  static final ValueType<Double> NUMBER = ValueTypes.decimal(0, 1);
  static final FieldKey<Double> RED = FieldKey.of("r", NUMBER),
      GREEN = FieldKey.of("g", NUMBER),
      BLUE = FieldKey.of("b", NUMBER);
  static final FieldKey<String> NOTE = FieldKey.of("note", ValueTypes.text(64));
  static final ValueType<Color> TYPE =
      RecordType.<Color>builder(v -> new Color(v.get(RED), v.get(GREEN), v.get(BLUE), v.get(NOTE)))
          .field(RED, Color::red)
          .field(GREEN, Color::green)
          .field(BLUE, Color::blue)
          .field(NOTE, Color::note)
          .build();
  static final ColorDisplay<Color> DISPLAY =
      ColorDisplay.record(
          TYPE,
          ColorDisplay.Space.SRGB,
          Map.of(
              ColorDisplay.Channel.RED, new ColorDisplay.FieldChannel(RED, ColorDisplay.Range.UNIT),
              ColorDisplay.Channel.GREEN,
                  new ColorDisplay.FieldChannel(GREEN, ColorDisplay.Range.UNIT),
              ColorDisplay.Channel.BLUE,
                  new ColorDisplay.FieldChannel(BLUE, ColorDisplay.Range.UNIT)));

  final class Host implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope scope = UiScope.borrow(context, UiLimits.STANDARD);
    final Path path = directory.resolve("colors.json");
    final DocumentActions<Color> actions;
    final FieldBinding<Color, Color> field;
    final byte[] source;
    final BasicFileAttributes attributes;
    boolean write = true;

    Host() throws Exception {
      var definition =
          new DocumentDefinition<>(
              DocumentId.parse("test:colors"),
              1,
              TYPE,
              () -> new Color(.1, .2, .3, "retain me"),
              value ->
                  value.red() + value.green() + value.blue() <= 1
                      ? ValidationReport.VALID
                      : new ValidationReport(
                          List.of(
                              Issue.error(
                                  "test.color_total",
                                  FieldPath.ROOT,
                                  "Reduce the channel total before saving.")),
                          true));
      var json = new JsonLimits(8192, 32, 1024, 512, 64, 1024);
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(StorageBinding.relative(directory, "colors.json"), 8192, 4096),
              JsonStore.Format.NEW_ENVELOPE,
              json,
              DraftLimits.CONFIGURATION);
      var owner = new FileOwner<>(context, store, 16);
      var access = context.access(() -> true, () -> write);
      var session = owner.open(access);
      session.initialize().toCompletableFuture().join();
      var actor =
          new EditorActor<>(context, session, definition, json, DraftLimits.CONFIGURATION, 32);
      actions = new DocumentActions<>(context, access, actor);
      assertEquals(
          design.inherent.reform.operation.OperationSnapshot.State.COMPLETED,
          actions.load(EntryPoint.GUI).completion().toCompletableFuture().join().state());
      field = FieldBinding.bind(scope, actions, FieldPath.ROOT, TYPE);
      source = Files.readAllBytes(path);
      attributes = Files.readAttributes(path, BasicFileAttributes.class);
    }

    Color value() {
      scope.refreshObservations();
      return field.state().snapshot().value().value().orElseThrow();
    }

    void sourceUnchanged() throws Exception {
      assertArrayEquals(source, Files.readAllBytes(path));
      var actual = Files.readAttributes(path, BasicFileAttributes.class);
      assertEquals(attributes.lastModifiedTime(), actual.lastModifiedTime());
      assertEquals(attributes.fileKey(), actual.fileKey());
    }

    public void close() {
      field.close();
      scope.close();
      actions.close();
      context.close();
    }
  }

  @Test
  void colorSamplesAreProposalsUntilOneActualOwnerCommitAndOneUndo() throws Exception {
    try (var h = new Host();
        var gesture = h.field.recordGesture(h.scope, List.of(RED))) {
      var initial = h.value();
      var started = gesture.begin(initial);
      assertInstanceOf(UiActionResult.Applied.class, started.result());
      var capture = started.capture().orElseThrow();
      for (int i = 2; i <= 9; i++) {
        var next =
            DISPLAY.withChannel(initial, ColorDisplay.Channel.RED, "0." + i).value().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, gesture.update(capture, next));
      }
      assertEquals(initial, h.value());
      assertFalse(h.actions.view().dirty());
      h.sourceUnchanged();
      var requested = assertInstanceOf(UiActionResult.Pending.class, gesture.commit(capture));
      assertEquals(
          design.inherent.reform.operation.OperationSnapshot.State.COMPLETED,
          requested.operation().completion().toCompletableFuture().join().state());
      var edited = h.value();
      assertEquals(.9, edited.red());
      assertEquals(initial.green(), edited.green());
      assertEquals(initial.blue(), edited.blue());
      assertEquals(initial.note(), edited.note());
      assertFalse(
          h.actions.view().validation().valid(),
          "The original complete-owner validator must still see the coupled failure");
      h.sourceUnchanged();
      assertEquals(
          design.inherent.reform.operation.OperationSnapshot.State.COMPLETED,
          h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join().state());
      assertEquals(initial, h.value());
      assertFalse(h.actions.view().dirty());
      h.sourceUnchanged();
    }
  }

  @Test
  void changingOneChannelPreservesOtherSelectedChannelsExactAcceptedRaw() throws Exception {
    try (var h = new Host()) {
      var path = FieldPath.ROOT.field("g");
      var original = "0.2000000000000000";
      h.actions
          .edit(
              EntryPoint.GUI,
              new design.inherent.reform.edit.DraftEdit(
                  h.actions.view().snapshot().orElseThrow().target(path),
                  new design.inherent.reform.edit.DraftEdit.SetRaw(original)))
          .completion()
          .toCompletableFuture()
          .join();
      var initial = h.value();
      try (var gesture = h.field.recordGesture(h.scope, DISPLAY.recordFields())) {
        var capture = gesture.begin(initial).capture().orElseThrow();
        var next =
            DISPLAY.withChannel(initial, ColorDisplay.Channel.RED, "0.3").value().orElseThrow();
        assertInstanceOf(UiActionResult.Applied.class, gesture.update(capture, next));
        assertInstanceOf(UiActionResult.Pending.class, gesture.commit(capture))
            .operation()
            .completion()
            .toCompletableFuture()
            .join();
        var actual =
            (design.inherent.reform.edit.DraftNode.Scalar)
                h.actions.view().snapshot().orElseThrow().draft().at(path);
        assertEquals(
            original, actual.raw(), "Changing red must not normalize unchanged green input");
        assertEquals(.3, h.value().red());
        h.sourceUnchanged();
      }
    }
  }

  @Test
  void unchangedProposalPreservesRawAndAddsNoEmptyUndoStep() throws Exception {
    try (var h = new Host()) {
      var path = FieldPath.ROOT.field("g");
      var raw = "0.2000000000000000";
      h.actions
          .edit(
              EntryPoint.GUI,
              new design.inherent.reform.edit.DraftEdit(
                  h.actions.view().snapshot().orElseThrow().target(path),
                  new design.inherent.reform.edit.DraftEdit.SetRaw(raw)))
          .completion()
          .toCompletableFuture()
          .join();
      var initial = h.value();
      try (var gesture = h.field.recordGesture(h.scope, DISPLAY.recordFields())) {
        var capture = gesture.begin(initial).capture().orElseThrow();
        var result =
            assertInstanceOf(UiActionResult.Pending.class, gesture.commit(capture))
                .operation()
                .completion()
                .toCompletableFuture()
                .join();
        assertEquals(
            design.inherent.reform.operation.OperationSnapshot.State.COMPLETED, result.state());
        assertEquals(
            raw,
            ((design.inherent.reform.edit.DraftNode.Scalar)
                    h.actions.view().snapshot().orElseThrow().draft().at(path))
                .raw());
        h.actions.undo(EntryPoint.GUI).completion().toCompletableFuture().join();
        assertEquals(
            "0.2",
            ((design.inherent.reform.edit.DraftNode.Scalar)
                    h.actions.view().snapshot().orElseThrow().draft().at(path))
                .raw());
        assertFalse(h.actions.view().canUndo());
        h.sourceUnchanged();
      }
    }
  }

  @Test
  void colorCancellationAndLostWritePermissionNeverEditOrSaveTheOwner() throws Exception {
    try (var h = new Host();
        var gesture = h.field.recordGesture(h.scope, DISPLAY.recordFields())) {
      var initial = h.value();
      var first = gesture.begin(initial).capture().orElseThrow();
      var replacement = DISPLAY.fromHex(initial, "#112233").value().orElseThrow();
      assertInstanceOf(UiActionResult.Applied.class, gesture.update(first, replacement));
      assertInstanceOf(UiActionResult.Applied.class, gesture.cancel(first));
      assertEquals(initial, h.value());
      var second = gesture.begin(initial).capture().orElseThrow();
      assertInstanceOf(UiActionResult.Applied.class, gesture.update(second, replacement));
      h.write = false;
      h.scope.refreshObservations();
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit(second));
      assertEquals(initial, h.value());
      assertFalse(h.actions.view().dirty());
      h.sourceUnchanged();
    }
  }
}
