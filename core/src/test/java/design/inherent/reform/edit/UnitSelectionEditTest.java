package design.inherent.reform.edit;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UnitSelectionEditTest {
  private static final ValueType<Integer> NUMBER =
      ValueTypes.numericDisplay(ValueTypes.integer(0, 100), NumericDisplay.blocks());

  private static <T> EditSession<T> editor(ValueType<T> type, T initial) {
    var definition =
        new DocumentDefinition<>(DocumentId.parse("test:unit_step"), 1, type, () -> initial);
    return EditSession.fromDraft(
        definition,
        UUID.randomUUID(),
        "one",
        DraftTree.from(type, initial, DraftLimits.CONFIGURATION),
        new JsonLimits(32768, 64, 4096, 8192, 128, 4096),
        DraftLimits.CONFIGURATION);
  }

  @Test
  void separateUnitChoicesRetainIntermediateHistoryAndExactUnitInput() {
    try (var editor = editor(NUMBER, 64)) {
      for (String text : List.of("65", "66"))
        editor.execute(
            new DraftEdit(
                editor.snapshot().target(FieldPath.ROOT),
                new DraftEdit.SelectUnitScalar("blocks", text)));
      assertEquals(2, editor.historySize());
      assertTrue(editor.undo());
      assertEquals(65, editor.snapshot().inspect().candidate().orElseThrow().value());
      var node = (DraftNode.Scalar) editor.snapshot().draft().root();
      assertEquals("65", node.raw());
      assertEquals("blocks", node.unitInput().orElseThrow().unit());
      assertEquals("65", node.unitInput().orElseThrow().text());
      assertTrue(editor.undo());
      assertEquals(64, editor.snapshot().inspect().candidate().orElseThrow().value());
      assertTrue(editor.redo());
      assertEquals(node, editor.snapshot().draft().root());
    }
  }

  @Test
  void discreteUnitChoicesRequireExactOwnerVersionDeclaredUnitAndScalarShape() {
    try (var editor = editor(NUMBER, 64);
        var foreign = editor(NUMBER, 64)) {
      var original = editor.snapshot().target(FieldPath.ROOT);
      var action = new DraftEdit.SelectUnitScalar("blocks", "65");
      assertThrows(IllegalArgumentException.class, () -> new DraftEdit(original.typing(), action));
      assertThrows(DraftEditRefusal.class, () -> foreign.execute(new DraftEdit(original, action)));
      editor.execute(new DraftEdit(original, action));
      var before = editor.snapshot();
      assertThrows(DraftEditRefusal.class, () -> editor.execute(new DraftEdit(original, action)));
      assertThrows(
          DraftEditRefusal.class,
          () ->
              editor.execute(
                  new DraftEdit(
                      before.target(FieldPath.ROOT),
                      new DraftEdit.SelectUnitScalar("unknown", "66"))));
      assertThrows(
          IllegalArgumentException.class,
          () ->
              editor.execute(
                  new DraftEdit(before.target(FieldPath.ROOT), action),
                  editor.beginGroup(FieldPath.ROOT)));
      assertEquals(before.version(), editor.snapshot().version());
      assertEquals(before.draft().root(), editor.snapshot().draft().root());
      assertEquals(1, editor.historySize());
    }
    try (var editor = editor(ValueTypes.integer(0, 100), 64)) {
      assertThrows(
          DraftEditRefusal.class,
          () ->
              editor.execute(
                  new DraftEdit(
                      editor.snapshot().target(FieldPath.ROOT),
                      new DraftEdit.SelectUnitScalar("blocks", "65"))));
      assertEquals(0, editor.historySize());
    }
    try (var editor = editor(ValueTypes.list(NUMBER, 3), List.of(64))) {
      assertThrows(
          DraftEditRefusal.class,
          () ->
              editor.execute(
                  new DraftEdit(
                      editor.snapshot().target(FieldPath.ROOT),
                      new DraftEdit.SelectUnitScalar("blocks", "65"))));
      assertEquals(0, editor.historySize());
    }
  }

  @Test
  void addedUnitSelectionCodecKeepsOldTypingTagAndRefusesExtraAndOversizedInput() {
    try (var editor = editor(NUMBER, 64)) {
      var target = editor.snapshot().target(FieldPath.ROOT);
      var edit = new DraftEdit(target, new DraftEdit.SelectUnitScalar("chunks", "4.125"));
      var typing = new DraftEdit(target.typing(), new DraftEdit.SetUnitRaw("blocks", "6"));
      var codec = DraftEdits.type().codec();
      for (var ops : List.of(JsonOps.INSTANCE, JsonOps.COMPRESSED)) {
        assertEquals(
            edit, codec.parse(ops, codec.encodeStart(ops, edit).getOrThrow()).getOrThrow());
        assertEquals(
            typing, codec.parse(ops, codec.encodeStart(ops, typing).getOrThrow()).getOrThrow());
      }
      var json = codec.encodeStart(JsonOps.INSTANCE, edit).getOrThrow().getAsJsonObject();
      assertEquals("unit_selection", json.getAsJsonObject("action").get("kind").getAsString());
      var old = codec.encodeStart(JsonOps.INSTANCE, typing).getOrThrow().getAsJsonObject();
      assertEquals("unit_raw", old.getAsJsonObject("action").get("kind").getAsString());
      json.getAsJsonObject("action").getAsJsonObject("value").addProperty("extra", true);
      assertTrue(codec.parse(JsonOps.INSTANCE, json).error().isPresent());
      assertThrows(
          IllegalArgumentException.class,
          () -> new DraftEdit.SelectUnitScalar("a".repeat(65), "1"));
      assertThrows(
          IllegalArgumentException.class,
          () -> new DraftEdit.SelectUnitScalar("blocks", "1".repeat(32769)));
      assertThrows(NullPointerException.class, () -> new DraftEdit.SelectUnitScalar(null, "1"));
    }
  }
}
