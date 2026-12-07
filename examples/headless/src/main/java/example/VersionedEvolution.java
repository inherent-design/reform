package example;

import com.google.gson.JsonParser;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.migration.SourceSchemaState;
import design.inherent.reform.serialization.*;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;

/** Explicit semantic evolution and retained inactive drafts through the public packaged API. */
public final class VersionedEvolution {
  public enum OldMode {
    STREAMED,
    BATCH
  }

  public enum CurrentMode {
    LIVE,
    QUEUED
  }

  public record Old(long ticks, OldMode mode, String station, double precision, boolean enabled) {}

  public record Current(
      double seconds, CurrentMode mode, String station, double precision, boolean enabled) {}

  private static final DocumentId ID = DocumentId.parse("example:semantic_evolution");
  private static final DocumentId STATIONS = DocumentId.parse("example:stations");
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);
  private static final DraftLimits DRAFT = DraftLimits.CONFIGURATION;
  private static final Schema<Old> OLD =
      Schema.record(ID, Old.class)
          .schemaVersion(1)
          .defaults(new Old(20, OldMode.STREAMED, "missing:station", 1, false))
          .field("ticks", FieldKey.of("delay_ticks", ValueTypes.longInteger(0, 12000)))
          .field("station", ValueTypes.reference(ValueTypes.text(128), STATIONS))
          .field("precision", ValueTypes.decimal(0, 1))
          .build();
  private static final Schema<Current> CURRENT =
      Schema.record(ID, Current.class)
          .schemaVersion(2)
          .defaults(new Current(2, CurrentMode.QUEUED, "default:station", 1, true))
          .field("seconds", FieldKey.of("delay_seconds", ValueTypes.decimal(0, 600)))
          .field("station", ValueTypes.reference(ValueTypes.text(128), STATIONS))
          .field("precision", ValueTypes.decimal(0, 1))
          .build();

  static void verify() throws Exception {
    var calls = new AtomicInteger();
    var history =
        SchemaHistory.current(CURRENT, DocumentId.parse("example:semantic_history"), 1)
            .step(
                OLD,
                CURRENT,
                DocumentId.parse("example:seconds_and_modes"),
                1,
                (input, target) -> {
                  calls.incrementAndGet();
                  // Preserve authored unrelated values rather than re-encoding them through a typed
                  // record.
                  var values =
                      JsonParser.parseString(
                              input
                                  .draft()
                                  .inspect(OLD, JSON)
                                  .candidate()
                                  .orElseThrow()
                                  .authoredJson())
                          .getAsJsonObject();
                  values.remove("delay_ticks");
                  // This is the author's explicit nominal 20-ticks/second decision, not library
                  // inference.
                  values.addProperty(
                      "delay_seconds",
                      BigDecimal.valueOf(input.value().ticks()).divide(BigDecimal.valueOf(20)));
                  values.addProperty(
                      "mode",
                      switch (input.value().mode()) {
                        case STREAMED -> CurrentMode.LIVE.name();
                        case BATCH -> CurrentMode.QUEUED.name();
                      });
                  return target.decodeValues(values.toString());
                })
            .build();
    var original =
        "{\"delay_ticks\":1,\"mode\":\"STREAMED\",\"station\":\"missing:station\","
            + "\"precision\":1.2345678901234567e-200,\"enabled\":false}";
    var input = DraftTree.fromParsed(OLD.type(), JsonInput.read(original, JSON), DRAFT);
    var upgraded = history.upgrade(1, input, JSON, DRAFT, () -> {});
    require(
        upgraded
            .value()
            .equals(
                new Current(
                    .05, CurrentMode.LIVE, "missing:station", 1.2345678901234567e-200, false)),
        "Explicit key/unit/enum/reference meanings");
    require(
        upgraded.authoredJson().contains("1.2345678901234567e-200")
            && upgraded.authoredJson().contains("\"delay_seconds\":0.05")
            && !upgraded.authoredJson().contains("delay_ticks"),
        "Exact authored unrelated number and renamed unit key");
    require(calls.get() == 1, "Only the declared transform ran");
    var invalid =
        "{\"schemaVersion\":1,\"values\":" + original.replace("STREAMED", "UNKNOWN") + "}";
    require(
        history.classifyEnvelope(JsonInput.read(invalid, JSON), JSON, DRAFT).state()
                == SourceSchemaState.INVALID
            && calls.get() == 1,
        "Invalid historical enum does not select a fallback or transform");
    // No reference catalogue is consulted: unavailable providers cannot erase the authored ID.
    inactiveDraft();
  }

  public interface Mode {}

  public record Fixed(int count) implements Mode {}

  public record Automatic(boolean enabled) implements Mode {}

  private static void inactiveDraft() throws Exception {
    var count = FieldKey.of("count", ValueTypes.integer(0, 100));
    var enabled = FieldKey.of("enabled", ValueTypes.bool());
    var fixed =
        RecordType.<Fixed>builder(v -> new Fixed(v.get(count))).field(count, Fixed::count).build();
    var automatic =
        RecordType.<Automatic>builder(v -> new Automatic(v.get(enabled)))
            .field(enabled, Automatic::enabled)
            .build();
    var type =
        TaggedType.<Mode>builder("kind", "settings")
            .variant("fixed", Fixed.class, fixed)
            .variant("automatic", Automatic.class, automatic)
            .build();
    var id = DocumentId.parse("example:inactive_evolution");
    var old = Schema.<Mode>of(id, 1, type, () -> new Fixed(4));
    var current = Schema.<Mode>of(id, 2, type, () -> new Automatic(true));
    var before =
        DraftTree.from(old.type(), new Fixed(4), DRAFT)
            .change(FieldPath.ROOT.variant("fixed").field("count"), n -> new DraftNode.Scalar("-"))
            .change(
                FieldPath.ROOT,
                n ->
                    ((DraftNode.Alternative) n)
                        .select(
                            "automatic",
                            DraftTree.from(automatic, new Automatic(false), DRAFT).root()));
    var history =
        SchemaHistory.current(current, DocumentId.parse("example:inactive_history"), 1)
            .step(
                old,
                current,
                DocumentId.parse("example:retain_branches"),
                1,
                (input, target) -> target.fromDraft(input.draft()))
            .build();
    var after = history.upgrade(1, before, JSON, DRAFT, () -> {});
    require(
        after.value().equals(new Automatic(false)), "Active false survives the changed default");
    require(before.root().equals(after.draft().root()), "Inactive raw draft survives evolution");
    var restored =
        after
            .draft()
            .change(
                FieldPath.ROOT,
                n -> ((DraftNode.Alternative) n).select("fixed", new DraftNode.Missing()));
    require(
        restored.inspect(current, JSON).candidate().isEmpty(),
        "Inactive incomplete input remains repairable, never a default");
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  private VersionedEvolution() {}
}
