package design.inherent.reform.edit;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.datafixers.util.Pair;
import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.serialization.SourcePath;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.TaggedType;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Composition through the original codecs and edit owner; no native or file-save claim. */
class NestedEditorCompositionTest {
  record Measure(double value) {}

  interface Mode {}

  record Active(Pair<Measure, Optional<Optional<String>>> payload) implements Mode {}

  record Idle(String reason) implements Mode {}

  record Profile(List<Optional<Mode>> modes, int sibling) {}

  private static final JsonLimits JSON = new JsonLimits(32768, 32, 4096, 2048, 128, 1024);
  private static final ValueType<Measure> MEASURE =
      ValueType.of(
          ValueTypes.decimal(0, 100).codec().xmap(Measure::new, Measure::value),
          ValueTypes.decimal(0, 100).shape(),
          SnapshotPolicy.immutable());
  private static final ValueType<Optional<Optional<String>>> NOTE =
      ValueTypes.optional(
          ValueTypes.optional(ValueTypes.text(64), ValueShape.OptionalEncoding.NULL_OR_VALUE),
          ValueShape.OptionalEncoding.SINGLETON_LIST);
  private static final FieldKey<Measure> FIRST = FieldKey.of("first", MEASURE);
  private static final FieldKey<Optional<Optional<String>>> SECOND = FieldKey.of("second", NOTE);
  private static final RecordType<Pair<Measure, Optional<Optional<String>>>> PAIR =
      RecordType.<Pair<Measure, Optional<Optional<String>>>>builder(
              v -> Pair.of(v.get(FIRST), v.get(SECOND)))
          .field(FIRST, Pair::getFirst)
          .field(SECOND, Pair::getSecond)
          .build();
  private static final Pair<Measure, Optional<Optional<String>>> FALLBACK =
      Pair.of(new Measure(1.25), Optional.of(Optional.empty()));
  private static final FieldKey<Pair<Measure, Optional<Optional<String>>>> PAYLOAD =
      FieldKey.of("payload", ValueTypes.defaultedField(PAIR, FALLBACK));
  private static final RecordType<Active> ACTIVE =
      RecordType.<Active>builder(v -> new Active(v.get(PAYLOAD)))
          .field(PAYLOAD, Active::payload)
          .build();
  private static final FieldKey<String> REASON = FieldKey.of("reason", ValueTypes.text(32));
  private static final RecordType<Idle> IDLE =
      RecordType.<Idle>builder(v -> new Idle(v.get(REASON))).field(REASON, Idle::reason).build();
  private static final TaggedType<Mode> MODE =
      TaggedType.<Mode>builder("kind", "settings")
          .variant("active", Active.class, ACTIVE)
          .variant("idle", Idle.class, IDLE)
          .build();
  private static final ValueType<Optional<Mode>> OPTIONAL_MODE =
      ValueTypes.optional(MODE, ValueShape.OptionalEncoding.NULL_OR_VALUE);
  private static final FieldKey<List<Optional<Mode>>> MODES =
      FieldKey.of("modes", ValueTypes.list(OPTIONAL_MODE, 4));
  private static final FieldKey<Integer> SIBLING =
      FieldKey.of("sibling", ValueTypes.integer(0, 100));
  private static final RecordType<Profile> PROFILE =
      RecordType.<Profile>builder(v -> new Profile(v.get(MODES), v.get(SIBLING)))
          .field(MODES, Profile::modes)
          .field(SIBLING, Profile::sibling)
          .build();
  private static final DocumentDefinition<Profile> DEFINITION =
      new DocumentDefinition<>(
          DocumentId.parse("fixture:nested_editors"),
          1,
          PROFILE,
          () -> new Profile(List.of(Optional.of(new Active(FALLBACK)), Optional.empty()), 11));
  private static final String SOURCE =
      "{\"modes\":[{\"kind\":\"active\",\"settings\":{\"payload\":{\"first\":2.750,"
          + "\"second\":[\"remember\"]}}},null],\"sibling\":11}";
  private static final FieldPath MODES_PATH = FieldPath.ROOT.field("modes");

  private static DraftTree draft(String source) throws Exception {
    return DraftTree.fromParsed(PROFILE, JsonInput.read(source, JSON), DraftLimits.CONFIGURATION);
  }

  private static EditSession<Profile> session() throws Exception {
    return EditSession.fromSource(
        DEFINITION,
        UUID.randomUUID(),
        "original",
        JsonInput.read(SOURCE, JSON),
        JSON,
        DraftLimits.CONFIGURATION);
  }

  @Test
  void mappedPairKeepsInactiveRawAcrossDefaultTagOptionalAndAcknowledgement() throws Exception {
    try (var session = session()) {
      var rows = ((DraftNode.Sequence) session.snapshot().draft().at(MODES_PATH)).rows();
      var option = MODES_PATH.row(rows.getFirst().id());
      var mode = option.append(FieldPath.Part.VALUE);
      var payload = mode.variant("active").field("payload");
      var first = payload.append(FieldPath.Part.VALUE).field("first");
      var untouched = rows.get(1);
      assertSame(MEASURE, DraftTypes.at(PROFILE, session.snapshot().draft(), first));
      assertEquals("2.750", ((DraftNode.Scalar) session.snapshot().draft().at(first)).raw());
      var submitted = session.prepareSubmission().submission().orElseThrow();
      var sourcePath =
          SourcePath.ROOT
              .property("modes")
              .index(0)
              .property("settings")
              .property("payload")
              .property("first");
      assertEquals(EditSession.TargetState.CURRENT, session.locate(submitted, sourcePath).state());

      session.setRaw(first, "-");
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      session.edit(payload, n -> ((DraftNode.Defaulted) n).withOverride(false), "Use default pair");
      assertEquals(
          Optional.of(new Active(FALLBACK)),
          session.snapshot().inspect().candidate().orElseThrow().value().modes().getFirst());
      assertEquals("-", ((DraftNode.Scalar) session.snapshot().draft().at(first)).raw());
      assertEquals(
          EditSession.TargetState.STALE_VALUE, session.locate(submitted, sourcePath).state());
      assertTrue(session.discardPrepared(submitted));
      session.edit(
          mode,
          n ->
              ((DraftNode.Alternative) n)
                  .select(
                      "idle",
                      DraftTree.from(IDLE, new Idle("quiet"), DraftLimits.CONFIGURATION).root()),
          "Select idle branch");
      session.edit(option, n -> ((DraftNode.OptionalValue) n).withPresent(false), "Use null row");
      session.setRaw(FieldPath.ROOT.field("sibling"), "12");
      var save = session.prepareSubmission().submission().orElseThrow();
      session.markInFlight(save);
      assertEquals(
          EditSession.Acknowledgement.ACCEPTED,
          session.acknowledge(save, draft(save.candidate().authoredJson()), "acknowledged"));
      assertFalse(session.dirty());
      assertEquals(
          new Profile(List.of(Optional.empty(), Optional.empty()), 12),
          session.snapshot().inspect().candidate().orElseThrow().value());
      assertEquals(
          rows.stream().map(DraftNode.Row::id).toList(),
          ((DraftNode.Sequence) session.snapshot().draft().at(MODES_PATH))
              .rows().stream().map(DraftNode.Row::id).toList());

      session.edit(option, n -> ((DraftNode.OptionalValue) n).withPresent(true), "Restore row");
      session.edit(
          mode,
          n -> ((DraftNode.Alternative) n).select("active", new DraftNode.Missing()),
          "Restore active branch");
      session.edit(payload, n -> ((DraftNode.Defaulted) n).withOverride(true), "Restore override");
      assertEquals("-", ((DraftNode.Scalar) session.snapshot().draft().at(first)).raw());
      assertTrue(session.snapshot().inspect().candidate().isEmpty());
      session.setRaw(first, "3.500");
      assertEquals(
          Optional.of(new Active(Pair.of(new Measure(3.5), Optional.of(Optional.of("remember"))))),
          session.snapshot().inspect().candidate().orElseThrow().value().modes().getFirst());
      assertEquals(
          untouched,
          ((DraftNode.Sequence) session.snapshot().draft().at(MODES_PATH)).rows().get(1));
      assertTrue(session.undo());
      assertEquals("-", ((DraftNode.Scalar) session.snapshot().draft().at(first)).raw());
      assertTrue(session.redo());
      assertEquals("3.500", ((DraftNode.Scalar) session.snapshot().draft().at(first)).raw());
      assertEquals(12, session.snapshot().inspect().candidate().orElseThrow().value().sibling());
    }
  }

  @Test
  void omittedPairAndBothNestedNullStatesKeepTheirOriginalCodecMeanings() throws Exception {
    for (var entry :
        List.of(
            Pair.of("[]", Optional.<Optional<String>>empty()),
            Pair.of("[null]", Optional.of(Optional.<String>empty())),
            Pair.of("[\"present\"]", Optional.of(Optional.of("present"))))) {
      var tree = draft(SOURCE.replace("[\"remember\"]", entry.getFirst()));
      var value =
          (Active)
              tree.inspect(DEFINITION, JSON)
                  .candidate()
                  .orElseThrow()
                  .value()
                  .modes()
                  .getFirst()
                  .orElseThrow();
      assertEquals(entry.getSecond(), value.payload().getSecond());
    }
    var omitted = draft("{\"modes\":[{\"kind\":\"active\",\"settings\":{}},null],\"sibling\":11}");
    assertEquals(
        Optional.of(new Active(FALLBACK)),
        omitted.inspect(DEFINITION, JSON).candidate().orElseThrow().value().modes().getFirst());
    assertFalse(
        omitted
            .inspect(DEFINITION, JSON)
            .candidate()
            .orElseThrow()
            .authoredJson()
            .contains("payload"));
    var malformed = draft(SOURCE.replace("[\"remember\"]", "[null,null]"));
    assertTrue(malformed.inspect(DEFINITION, JSON).candidate().isEmpty());
    assertFalse(malformed.inspect(DEFINITION, JSON).report().valid());
  }
}
