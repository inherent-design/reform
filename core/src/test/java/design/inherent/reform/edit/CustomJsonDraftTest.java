package design.inherent.reform.edit;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CustomJsonDraftTest {
  record Profile(String tag, int quota) {}

  record Document(Profile body, int other) {}

  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 512, 64, 1024);
  private static final FieldKey<String> TAG = FieldKey.of("tag", ValueTypes.text(32));
  private static final FieldKey<Integer> QUOTA = FieldKey.of("quota", ValueTypes.integer(0, 8));
  private static final ValueType<Profile> RECORD =
      RecordType.<Profile>builder(v -> new Profile(v.get(TAG), v.get(QUOTA)))
          .field(TAG, Profile::tag)
          .field(QUOTA, Profile::quota)
          .build();
  private static final ValueType<Profile> CUSTOM =
      ValueType.of(
          RECORD.codec(), new ValueShape.Custom("fixture:profile_json"), RECORD.snapshotPolicy());
  private static final Profile INITIAL = new Profile("initial", 1);
  private static final String CHANGED = "{\r\n\"tag\":\"changed\",\"quota\":3\r\n}";

  private static <T> EditSession<T> session(ValueType<T> type, T value) {
    return new EditSession<>(
        new DocumentDefinition<>(DocumentId.parse("fixture:custom_json"), 1, type, () -> value),
        UUID.randomUUID(),
        "original",
        value,
        JSON,
        DraftLimits.CONFIGURATION);
  }

  @Test
  void sharedCommandCodecRetainsRawJsonAndExistingActionOrder() {
    try (var session = session(CUSTOM, INITIAL)) {
      var target = session.snapshot().target(FieldPath.ROOT).typing();
      for (String raw : List.of(CHANGED, "{", "\"emoji \ud83d\ude00\"")) {
        var action = new DraftEdit(target, new DraftEdit.SetCustomJson(raw));
        var encoded = DraftEdits.type().codec().encodeStart(JsonOps.INSTANCE, action).getOrThrow();
        assertEquals(
            action, DraftEdits.type().codec().parse(JsonOps.INSTANCE, encoded).getOrThrow());
        assertEquals(
            "custom_json",
            encoded.getAsJsonObject().getAsJsonObject("action").get("kind").getAsString());
      }
      var shape = (ValueShape.ObjectValue) DraftEdits.type().shape();
      var actions =
          (ValueShape.Alternative)
              shape.fields().stream()
                  .filter(f -> f.id().equals("action"))
                  .findFirst()
                  .orElseThrow()
                  .type()
                  .shape();
      assertEquals("raw", actions.variants().getFirst().id());
      assertEquals("custom_json", actions.variants().getLast().id());
      var scalar = new DraftEdit(target, new DraftEdit.SetRaw("unchanged protocol"));
      var json = DraftEdits.type().codec().encodeStart(JsonOps.INSTANCE, scalar).getOrThrow();
      assertEquals(scalar, DraftEdits.type().codec().parse(JsonOps.INSTANCE, json).getOrThrow());
    }
  }

  @Test
  void customJsonCannotReplaceAScalarOrADeclaredRecord() {
    rejectsCustomAction(ValueTypes.text(32), "original");
    rejectsCustomAction(RECORD, INITIAL);
  }

  private static <T> void rejectsCustomAction(ValueType<T> type, T initial) {
    try (var session = session(type, initial)) {
      var before = session.snapshot();
      var refused =
          assertThrows(
              DraftEditRefusal.class,
              () ->
                  session.execute(
                      new DraftEdit(
                          before.target(FieldPath.ROOT), new DraftEdit.SetCustomJson(CHANGED))));
      assertEquals("edit.invalid_action", refused.report().issues().getFirst().code());
      assertEquals(before.draft(), session.snapshot().draft());
      assertFalse(session.dirty());
    }
  }

  @Test
  void exactOldTargetCannotEnterAfterAnotherCustomEdit() {
    try (var session = session(CUSTOM, INITIAL)) {
      var stale = session.snapshot().target(FieldPath.ROOT);
      session.execute(new DraftEdit(stale, new DraftEdit.SetCustomJson(CHANGED)));
      var current = session.snapshot();
      var refused =
          assertThrows(
              DraftEditRefusal.class,
              () -> session.execute(new DraftEdit(stale, new DraftEdit.SetCustomJson("null"))));
      assertEquals("edit.stale_target", refused.report().issues().getFirst().code());
      assertEquals(current.draft(), session.snapshot().draft());
    }
  }

  @Test
  void matchingRawTypingKeepsInvalidTextAndOneUndoBoundary() {
    try (var session = session(CUSTOM, INITIAL)) {
      var group = session.beginGroup(FieldPath.ROOT);
      session.execute(
          new DraftEdit(
              session.snapshot().target(FieldPath.ROOT).typing(), new DraftEdit.SetCustomJson("{")),
          group);
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      assertEquals("{", ((DraftNode.Opaque) session.snapshot().draft().root()).json());
      session.execute(
          new DraftEdit(
              session.snapshot().target(FieldPath.ROOT).typing(),
              new DraftEdit.SetCustomJson(CHANGED)),
          group);
      assertEquals(
          new Profile("changed", 3),
          session.snapshot().inspect().candidate().orElseThrow().value());
      assertEquals(CHANGED, ((DraftNode.Opaque) session.snapshot().draft().root()).json());
      assertTrue(session.undo());
      assertFalse(session.dirty());
      assertFalse(session.undo());
      assertTrue(session.redo());
      assertEquals(CHANGED, ((DraftNode.Opaque) session.snapshot().draft().root()).json());
    }
  }

  @Test
  void commandAndLocalDraftBudgetsRefuseWithoutReplacingPriorInput() {
    try (var session = session(CUSTOM, INITIAL)) {
      var action =
          new DraftEdit(
              session.snapshot().target(FieldPath.ROOT),
              new DraftEdit.SetCustomJson(
                  " ".repeat(DraftEdit.SetCustomJson.MAXIMUM_CHARACTERS + 1)));
      assertTrue(
          DraftEdits.type().codec().encodeStart(JsonOps.INSTANCE, action).error().isPresent());
      assertEquals(INITIAL, session.snapshot().inspect().candidate().orElseThrow().value());
    }
    var definition =
        new DocumentDefinition<>(
            DocumentId.parse("fixture:small_custom_json"), 1, CUSTOM, () -> INITIAL);
    try (var session =
        new EditSession<>(
            definition,
            UUID.randomUUID(),
            "original",
            INITIAL,
            JSON,
            new DraftLimits(32, 128, 64, 16, 4096))) {
      var before = session.snapshot();
      assertThrows(
          DraftEditRefusal.class,
          () ->
              session.execute(
                  new DraftEdit(
                      before.target(FieldPath.ROOT), new DraftEdit.SetCustomJson(" ".repeat(65)))));
      assertEquals(before.draft(), session.snapshot().draft());
      assertFalse(session.dirty());
    }
  }

  @Test
  void nestedCustomDraftStillUsesWholeOwnerValidationAndPreservesOtherFields() {
    var body = FieldKey.of("body", CUSTOM);
    var other = FieldKey.of("other", ValueTypes.integer(0, 8));
    var type =
        RecordType.<Document>builder(v -> new Document(v.get(body), v.get(other)))
            .field(body, Document::body)
            .field(other, Document::other)
            .build();
    var path = FieldPath.ROOT.field("body");
    var initial = new Document(INITIAL, 4);
    var definition =
        new DocumentDefinition<>(
            DocumentId.parse("fixture:custom_document"),
            1,
            type,
            () -> initial,
            value ->
                value.body().quota() <= value.other()
                    ? ValidationReport.VALID
                    : new ValidationReport(
                        List.of(
                            Issue.error(
                                "fixture.quota_limit", path, "Quota exceeds the other field")),
                        true));
    try (var session =
        new EditSession<>(
            definition, UUID.randomUUID(), "original", initial, JSON, DraftLimits.CONFIGURATION)) {
      var sibling = session.snapshot().draft().at(FieldPath.ROOT.field("other"));
      String invalid = "{\"tag\":\"changed\",\"quota\":5}";
      session.execute(
          new DraftEdit(session.snapshot().target(path), new DraftEdit.SetCustomJson(invalid)));
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      assertTrue(
          session.snapshot().inspect().report().issues().stream()
              .anyMatch(i -> i.code().equals("fixture.quota_limit")));
      assertEquals(invalid, ((DraftNode.Opaque) session.snapshot().draft().at(path)).json());
      assertEquals(sibling, session.snapshot().draft().at(FieldPath.ROOT.field("other")));
      session.execute(
          new DraftEdit(session.snapshot().target(path), new DraftEdit.SetCustomJson(CHANGED)));
      assertEquals(
          new Document(new Profile("changed", 3), 4),
          session.snapshot().inspect().candidate().orElseThrow().value());
    }
  }
}
