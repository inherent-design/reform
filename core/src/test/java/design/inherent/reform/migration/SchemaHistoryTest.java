package design.inherent.reform.migration;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.*;
import design.inherent.reform.validation.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class SchemaHistoryTest {
  private static final DocumentId ID = DocumentId.parse("test:preferences");
  private static final DocumentId HISTORY = DocumentId.parse("test:history");
  private static final JsonLimits JSON = new JsonLimits(16_384, 64, 4096, 4096, 128, 4096);
  private static final DraftLimits DRAFT = DraftLimits.CONFIGURATION;

  public record Old(int distance) {}

  public record New(int radius, String mode) {}

  public record Presence(boolean enabled, double amount) {}

  public record Lists(List<Integer> values) {}

  public record Flag(boolean enabled) {}

  private static Schema<Old> old(int version) {
    return Schema.record(ID, Old.class).schemaVersion(version).defaults(new Old(4)).build();
  }

  private static Schema<New> latest(int version) {
    return Schema.record(ID, New.class)
        .schemaVersion(version)
        .defaults(new New(8, "on"))
        .field("radius", ValueTypes.integer(0, 64))
        .build();
  }

  private static DocumentId step(String name) {
    return DocumentId.parse("test:" + name);
  }

  private static DraftTree draft(Schema<?> schema, String json) throws Exception {
    return DraftTree.fromParsed(schema.type(), JsonInput.read(json, JSON), DRAFT);
  }

  private static <T> Candidate<T> upgrade(SchemaHistory<T> history, int version, String json)
      throws Exception {
    return history.upgrade(
        version, draft(history.schemaAt(version).orElseThrow(), json), JSON, DRAFT, () -> {});
  }

  private static void code(String expected, org.junit.jupiter.api.function.Executable action) {
    assertEquals(
        expected, assertThrows(PolicyRefusal.class, action).report().issues().getFirst().code());
  }

  private static void declaration(
      String expected, org.junit.jupiter.api.function.Executable action) {
    assertEquals(
        expected, assertThrows(SchemaException.class, action).report().issues().getFirst().code());
  }

  @Test
  void exactRouteUsesHistoricalDefaultsAndRunsEachTransformOnce() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var v4 = latest(4);
    var calls = new ArrayList<String>();
    var history =
        SchemaHistory.current(v4, HISTORY, 1)
            .stepValues(
                v2,
                v4,
                step("second"),
                3,
                value -> {
                  calls.add("2-4");
                  return new New(value.distance(), "converted");
                })
            .stepValues(
                v1,
                v2,
                step("first"),
                2,
                value -> {
                  calls.add("1-2");
                  return new Old(value.distance() * 2);
                })
            .build();
    var result = upgrade(history, 1, "{\"distance\":5}");
    assertSame(v4, result.schema());
    assertEquals(new New(10, "converted"), result.value());
    assertEquals(List.of("1-2", "2-4"), calls);
    assertEquals(Set.of(1, 2, 4), history.supportedVersions());
    assertEquals(2, history.steps().getFirst().fromVersion()); // authored display order
    assertEquals(
        List.of(step("first"), step("second")),
        history.route(1).stream().map(MigrationStepDescriptor::id).toList());
    assertTrue(history.route(4).isEmpty());
    code("migration.unsupported_version", () -> history.route(3));
    calls.clear();
    assertEquals(
        new New(8, "current"), upgrade(history, 4, "{\"radius\":8,\"mode\":\"current\"}").value());
    assertTrue(calls.isEmpty());
  }

  @Test
  void directEdgeDoesNotInventIntermediateVersionAndBuildersFreeze() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var v3 = latest(3);
    var builder =
        SchemaHistory.current(v3, HISTORY, 2)
            .stepValues(v1, v3, step("direct"), 1, value -> new New(value.distance(), "direct"));
    var first = builder.build();
    var digest = first.declarationDigest();
    builder.stepValues(v2, v3, step("other"), 1, value -> new New(value.distance(), "other"));
    var second = builder.build();
    assertEquals(Set.of(1, 3), first.supportedVersions());
    assertEquals(Set.of(1, 2, 3), second.supportedVersions());
    assertEquals("direct", upgrade(first, 1, "{\"distance\":2}").value().mode());
    assertEquals(digest, first.declarationDigest());
    assertNotEquals(digest, second.declarationDigest());
    assertThrows(UnsupportedOperationException.class, () -> first.supportedVersions().clear());
    assertThrows(UnsupportedOperationException.class, () -> first.steps().clear());
  }

  @Test
  void digestDependsOnDeclarationsNotLambdaNamesOrAuthoredOrder() {
    var v1 = old(1);
    var v2 = old(2);
    var v3 = latest(3);
    var a =
        SchemaHistory.current(v3, HISTORY, 1)
            .stepValues(v1, v2, step("a"), 1, x -> x)
            .stepValues(v2, v3, step("b"), 1, x -> new New(x.distance(), "one"))
            .build();
    var b =
        SchemaHistory.current(v3, HISTORY, 1)
            .stepValues(v2, v3, step("b"), 1, x -> new New(x.distance(), "two"))
            .stepValues(v1, v2, step("a"), 1, x -> new Old(x.distance()))
            .build();
    assertEquals(a.declarationDigest(), b.declarationDigest());
    assertEquals(64, a.declarationDigest().length());
    var changed =
        SchemaHistory.current(v3, HISTORY, 2)
            .stepValues(v1, v2, step("a"), 1, x -> x)
            .stepValues(v2, v3, step("b"), 1, x -> new New(x.distance(), "one"))
            .build();
    assertNotEquals(a.declarationDigest(), changed.declarationDigest());
    var kind =
        SchemaHistory.current(v3, HISTORY, 1)
            .step(v1, v2, step("a"), 1, (input, target) -> target.fromDraft(input.draft()))
            .stepValues(v2, v3, step("b"), 1, x -> new New(x.distance(), "one"))
            .build();
    assertNotEquals(a.declarationDigest(), kind.declarationDigest());
  }

  @Test
  void invalidGraphsAndForeignSchemasAreRefused() {
    var v1 = old(1);
    var v2 = old(2);
    var v3 = old(3);
    declaration(
        "migration.step_declaration", () -> MigrationStep.values(v2, v1, step("back"), 1, x -> x));
    declaration(
        "migration.step_declaration", () -> MigrationStep.values(v1, v1, step("self"), 1, x -> x));
    declaration(
        "migration.step_declaration", () -> MigrationStep.values(v1, v2, step("zero"), 0, x -> x));
    declaration("migration.history_revision", () -> SchemaHistory.current(v3, HISTORY, 0));
    declaration(
        "migration.route_missing",
        () ->
            SchemaHistory.current(v3, HISTORY, 1)
                .stepValues(v1, v2, step("gap"), 1, x -> x)
                .build());
    declaration(
        "migration.branch",
        () ->
            SchemaHistory.current(v3, HISTORY, 1)
                .stepValues(v1, v2, step("a"), 1, x -> x)
                .stepValues(v1, v3, step("b"), 1, x -> x)
                .build());
    declaration(
        "migration.duplicate_step",
        () ->
            SchemaHistory.current(v3, HISTORY, 1)
                .stepValues(v1, v2, step("a"), 1, x -> x)
                .stepValues(v2, v3, step("a"), 1, x -> x)
                .build());
    declaration(
        "migration.schema_identity",
        () ->
            SchemaHistory.current(v3, HISTORY, 1)
                .stepValues(v1, v2, step("a"), 1, x -> x)
                .stepValues(old(2), v3, step("b"), 1, x -> x)
                .build());
    declaration(
        "migration.current_version",
        () ->
            SchemaHistory.current(v2, HISTORY, 1).stepValues(v1, v3, step("a"), 1, x -> x).build());
    var foreign = Schema.of(DocumentId.parse("foreign:settings"), 2, v2.type(), v2::defaults);
    declaration(
        "migration.foreign_document",
        () -> MigrationStep.values(v1, foreign, step("a"), 1, x -> x));
    declaration(
        "migration.foreign_document",
        () ->
            SchemaHistory.current(foreign, HISTORY, 1)
                .stepValues(v1, v2, step("a"), 1, x -> x)
                .build());
  }

  @Test
  void limitsAreFiniteAndEnforcedBeforeAnyCallback() {
    assertThrows(
        IllegalArgumentException.class, () -> new MigrationLimits(33, 31, 128, 64, 65536, 32));
    assertThrows(
        IllegalArgumentException.class, () -> new MigrationLimits(32, 32, 128, 64, 65536, 32));
    assertThrows(
        IllegalArgumentException.class, () -> new MigrationLimits(32, 31, 128, 64, 65536, 7));
    var calls = new AtomicInteger();
    var v1 = old(1);
    var v2 = old(2);
    declaration(
        "migration.history_limit",
        () ->
            SchemaHistory.current(v2, HISTORY, 1)
                .stepValues(
                    v1,
                    v2,
                    step("a"),
                    1,
                    x -> {
                      calls.incrementAndGet();
                      return x;
                    })
                .limits(new MigrationLimits(1, 1, 1, 1, 65536, 8))
                .build());
    declaration(
        "migration.metadata_limit",
        () ->
            SchemaHistory.current(v2, HISTORY, 1)
                .limits(new MigrationLimits(2, 1, 1, 1, 1, 8))
                .build());
    assertEquals(0, calls.get());
  }

  @Test
  void classificationRequiresCompleteHistoricalValidationAndNoTransform() throws Exception {
    var v1 = old(1);
    var v3 = latest(3);
    var calls = new AtomicInteger();
    var history =
        SchemaHistory.current(v3, HISTORY, 1)
            .stepValues(
                v1,
                v3,
                step("a"),
                1,
                x -> {
                  calls.incrementAndGet();
                  return new New(x.distance(), "on");
                })
            .build();
    assertState(
        history,
        "{\"schemaVersion\":1,\"values\":{\"distance\":4}}",
        SourceSchemaState.UPGRADE_AVAILABLE,
        1);
    assertState(
        history,
        "{\"schemaVersion\":3,\"values\":{\"radius\":8,\"mode\":\"on\"}}",
        SourceSchemaState.CURRENT,
        3);
    assertState(history, "{\"schemaVersion\":1,\"values\":{}}", SourceSchemaState.INVALID, 1);
    assertState(
        history,
        "{\"schemaVersion\":3,\"values\":{\"radius\":65,\"mode\":\"on\"}}",
        SourceSchemaState.INVALID,
        3);
    assertState(history, "{\"schemaVersion\":2,\"values\":{}}", SourceSchemaState.UNSUPPORTED, 2);
    assertState(history, "{\"schemaVersion\":4,\"values\":{}}", SourceSchemaState.TOO_NEW, 4);
    for (var text :
        List.of(
            "{}",
            "{\"values\":{}}",
            "{\"schemaVersion\":0,\"values\":{}}",
            "{\"schemaVersion\":\"1\",\"values\":{}}",
            "{\"schemaVersion\":1.2,\"values\":{}}",
            "{\"schemaVersion\":1,\"values\":{},\"extra\":true}")) {
      var result = history.classifyEnvelope(JsonInput.read(text, JSON), JSON, DRAFT);
      assertEquals(SourceSchemaState.INVALID, result.state());
      assertTrue(result.observedVersion().isEmpty());
    }
    assertEquals(0, calls.get());
    code("input.required", () -> upgrade(history, 1, "{}"));
    assertEquals(0, calls.get());
    var tiny = new DraftLimits(1, 1, 1, 0, 0);
    var bounded =
        history.classifyEnvelope(
            JsonInput.read("{\"schemaVersion\":1,\"values\":{\"distance\":4}}", JSON), JSON, tiny);
    assertEquals(SourceSchemaState.UNAVAILABLE, bounded.state());
    assertFalse(bounded.report().complete());
  }

  @Test
  void draftAwareRouteRetainsOmissionFalseAndNumberSpelling() throws Exception {
    var enabled = FieldKey.of("enabled", ValueTypes.defaultedField(ValueTypes.bool(), false));
    var amount = FieldKey.of("amount", ValueTypes.decimal(0, 100));
    var type =
        RecordType.<Presence>builder(v -> new Presence(v.get(enabled), v.get(amount)))
            .field(enabled, Presence::enabled)
            .field(amount, Presence::amount)
            .build();
    var v1 = Schema.of(ID, 1, type, () -> new Presence(false, 1));
    var v2 = Schema.of(ID, 2, type, () -> new Presence(true, 1));
    var history =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("preserve"),
                1,
                (input, target) -> {
                  assertFalse(input.value().enabled());
                  return target.fromDraft(input.draft());
                })
            .build();
    var omitted = upgrade(history, 1, "{\"amount\":1.00e0}");
    var explicit = upgrade(history, 1, "{\"enabled\":false,\"amount\":1.00e0}");
    assertFalse(omitted.authoredJson().contains("enabled"));
    assertTrue(explicit.authoredJson().contains("\"enabled\":false"));
    assertTrue(omitted.authoredJson().contains("1.00e0"));
    assertEquals(omitted.value(), explicit.value());
    assertNotEquals(omitted.draft().root(), explicit.draft().root());
    declaration(
        "migration.draft_required",
        () -> SchemaHistory.current(v2, HISTORY, 1).stepValues(v1, v2, step("unsafe"), 1, x -> x));
  }

  @Test
  void targetDecodeValuesAdmitsNullableRootWithoutTreatingItAsAnEnvelope() throws Exception {
    var type = ValueTypes.optional(ValueTypes.bool(), ValueShape.OptionalEncoding.NULL_OR_VALUE);
    var v1 = Schema.of(ID, 1, type, Optional::<Boolean>empty);
    var v2 = Schema.of(ID, 2, type, () -> Optional.of(false));
    var history =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("null"),
                1,
                (input, target) -> {
                  assertEquals(Optional.empty(), input.value());
                  return target.decodeValues("null");
                })
            .build();
    var result = upgrade(history, 1, "null");
    assertEquals(Optional.empty(), result.value());
    assertEquals("null", result.authoredJson());
    declaration(
        "migration.draft_required", () -> MigrationStep.values(v1, v2, step("unsafe"), 1, x -> x));
  }

  @Test
  void targetCannotReusePriorInvocationEvenForSameSchemaAndCarrier() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var retained = new AtomicReference<MigratedValue<Old>>();
    var history =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("seal"),
                1,
                (input, target) -> {
                  var previous = retained.get();
                  if (previous != null) return previous;
                  var minted = target.fromDraft(input.draft());
                  retained.set(minted);
                  return minted;
                })
            .build();
    assertEquals(new Old(5), upgrade(history, 1, "{\"distance\":5}").value());
    code("migration.foreign_result", () -> upgrade(history, 1, "{\"distance\":6}"));
  }

  @Test
  void failedIntermediateStopsRouteAndRetainsOriginalValidationReport() throws Exception {
    var v1 = old(1);
    var v2 = latest(2);
    var v3 = latest(3);
    var calls = new AtomicInteger();
    var history =
        SchemaHistory.current(v3, HISTORY, 1)
            .step(
                v1,
                v2,
                step("invalid"),
                1,
                (input, target) -> target.decodeValues("{\"radius\":100,\"mode\":\"on\"}"))
            .stepValues(
                v2,
                v3,
                step("later"),
                1,
                x -> {
                  calls.incrementAndGet();
                  return x;
                })
            .build();
    var failure = assertThrows(PolicyRefusal.class, () -> upgrade(history, 1, "{\"distance\":1}"));
    assertFalse(failure.report().valid());
    assertTrue(failure.report().complete());
    assertTrue(
        failure.report().issues().stream()
            .anyMatch(i -> i.path().equals(FieldPath.ROOT.field("radius"))));
    assertEquals(0, calls.get());
  }

  @Test
  void missingThrownAndOverBudgetOutputsNeverBecomeCandidates() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var missing =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(v1, v2, step("a"), 1, (input, target) -> null)
            .build();
    code("migration.missing_result", () -> upgrade(missing, 1, "{\"distance\":1}"));
    var thrown =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("a"),
                1,
                (input, target) -> {
                  throw new IllegalStateException("secret source must not leak");
                })
            .build();
    var failure = assertThrows(PolicyRefusal.class, () -> upgrade(thrown, 1, "{\"distance\":1}"));
    assertEquals("migration.transform_unavailable", failure.report().issues().getFirst().code());
    assertEquals(
        IllegalStateException.class.getName(),
        failure.report().issues().getFirst().arguments().get("cause"));
    assertFalse(failure.getMessage().contains("secret"));
    assertFalse(failure.report().complete());
    var large =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("a"),
                1,
                (input, target) -> target.decodeValues(" ".repeat(JSON.maximumBytes()) + "{}"))
            .build();
    code("json.bytes", () -> upgrade(large, 1, "{\"distance\":1}"));
    var envelope =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(
                v1,
                v2,
                step("a"),
                1,
                (input, target) ->
                    target.decodeValues("{\"schemaVersion\":2,\"values\":{\"distance\":1}}"))
            .build();
    assertThrows(PolicyRefusal.class, () -> upgrade(envelope, 1, "{\"distance\":1}"));
  }

  @Test
  void cancellationBetweenActualStepsDoesNotExecuteLaterCallbacks() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var v3 = old(3);
    var calls = new AtomicInteger();
    var history =
        SchemaHistory.current(v3, HISTORY, 1)
            .stepValues(
                v1,
                v2,
                step("a"),
                1,
                x -> {
                  calls.incrementAndGet();
                  return x;
                })
            .stepValues(
                v2,
                v3,
                step("b"),
                1,
                x -> {
                  calls.incrementAndGet();
                  return x;
                })
            .build();
    assertThrows(
        CancellationException.class,
        () ->
            history.upgrade(
                1,
                draft(v1, "{\"distance\":1}"),
                JSON,
                DRAFT,
                () -> {
                  if (calls.get() > 0) throw new CancellationException();
                }));
    assertEquals(1, calls.get());
  }

  @Test
  void opaqueAndNestedPresenceCannotMasqueradeAsValueOnlyTypes() {
    var opaque =
        ValueType.of(
            Codec.INT, ValueTypes.integer(0, 100).shape(), SnapshotPolicy.<Integer>immutable());
    assertFalse(ValueTypes.supportsValueOnlyMigration(opaque));
    assertFalse(ValueTypes.supportsValueOnlyMigration(ValueTypes.list(opaque, 4)));
    assertFalse(
        ValueTypes.supportsValueOnlyMigration(
            ValueTypes.list(
                ValueTypes.optional(ValueTypes.bool(), ValueShape.OptionalEncoding.SINGLETON_LIST),
                4)));
    assertTrue(
        ValueTypes.supportsValueOnlyMigration(ValueTypes.list(ValueTypes.integer(0, 100), 4)));
    var v1 = Schema.of(ID, 1, opaque, () -> 1);
    var v2 = Schema.of(ID, 2, opaque, () -> 1);
    declaration(
        "migration.draft_required", () -> MigrationStep.values(v1, v2, step("unsafe"), 1, x -> x));
  }

  @Test
  void mutableValuesAreFrozenAndDoNotRetargetInputOrOutput() throws Exception {
    var type = ValueTypes.list(ValueTypes.integer(0, 100), 10);
    var v1 = Schema.of(ID, 1, type, List::of);
    var v2 = Schema.of(ID, 2, type, List::of);
    var caller = new ArrayList<>(List.of(9));
    var history =
        SchemaHistory.current(v2, HISTORY, 1)
            .stepValues(v1, v2, step("a"), 1, input -> caller)
            .build();
    var result = upgrade(history, 1, "[1,2]");
    caller.clear();
    assertEquals(List.of(9), result.value());
    assertThrows(UnsupportedOperationException.class, () -> result.value().clear());
    assertEquals("[9]", result.authoredJson());
  }

  @Test
  void historicalFallbackChangesRequireAnExplicitAuthoredDecision() throws Exception {
    var oldKey = FieldKey.of("enabled", ValueTypes.defaultedField(ValueTypes.bool(), false));
    var newKey = FieldKey.of("enabled", ValueTypes.defaultedField(ValueTypes.bool(), true));
    var oldType =
        RecordType.<Flag>builder(values -> new Flag(values.get(oldKey)))
            .field(oldKey, Flag::enabled)
            .build();
    var newType =
        RecordType.<Flag>builder(values -> new Flag(values.get(newKey)))
            .field(newKey, Flag::enabled)
            .build();
    var before = Schema.of(ID, 1, oldType, () -> new Flag(false));
    var after = Schema.of(ID, 2, newType, () -> new Flag(true));
    var history =
        SchemaHistory.current(after, HISTORY, 1)
            .step(
                before,
                after,
                step("defaults"),
                1,
                (input, target) -> {
                  assertFalse(input.value().enabled());
                  return target.decodeValues("{\"enabled\":false}");
                })
            .build();
    var result = upgrade(history, 1, "{}");
    assertFalse(result.value().enabled());
    assertEquals("{\"enabled\":false}", result.authoredJson());
  }

  @Test
  void intermediateBoundsAndIncompleteValidationStopTheNextStep() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var incomplete =
        Schema.of(
            ID,
            2,
            v2.type(),
            v2::defaults,
            value ->
                value.distance() == 4
                    ? ValidationReport.VALID
                    : new ValidationReport(List.of(), false));
    var history =
        SchemaHistory.current(incomplete, HISTORY, 1)
            .stepValues(v1, incomplete, step("a"), 1, value -> new Old(5))
            .build();
    var refused = assertThrows(PolicyRefusal.class, () -> upgrade(history, 1, "{\"distance\":1}"));
    assertFalse(refused.report().complete());
    var tinyDraft = new DraftLimits(4, 4, 3, 0, 0);
    assertThrows(
        IllegalArgumentException.class,
        () -> history.upgrade(1, draft(v1, "{\"distance\":1}"), JSON, tinyDraft, () -> {}));
    var identity =
        SchemaHistory.current(v2, HISTORY, 1)
            .step(v1, v2, step("a"), 1, (input, target) -> target.fromDraft(input.draft()))
            .build();
    var tinyJson = new JsonLimits(4, 4, 4, 4, 4, 4);
    assertThrows(
        PolicyRefusal.class,
        () -> identity.upgrade(1, draft(v1, "{\"distance\":1}"), tinyJson, DRAFT, () -> {}));
  }

  @Test
  void diagnosticLimitsAndForeignCandidateCannotEnterTheTransform() throws Exception {
    var v1 = old(1);
    var v2 = old(2);
    var calls = new AtomicInteger();
    var migration =
        MigrationStep.values(
            v1,
            v2,
            step("a"),
            1,
            value -> {
              calls.incrementAndGet();
              return value;
            });
    var foreign = old(1);
    var candidate =
        draft(foreign, "{\"distance\":1}").inspect(foreign, JSON).candidate().orElseThrow();
    code(
        "migration.foreign_input",
        () -> migration.apply(candidate, JSON, DRAFT, MigrationLimits.standard()));
    assertEquals(0, calls.get());
    var noisy =
        Schema.of(
            ID,
            1,
            v1.type(),
            v1::defaults,
            value ->
                value.distance() == 4
                    ? ValidationReport.VALID
                    : new ValidationReport(
                        List.of(
                            Issue.error("a", FieldPath.ROOT, "First failure"),
                            Issue.error("b", FieldPath.ROOT, "Second failure")),
                        true));
    var history =
        SchemaHistory.current(v2, HISTORY, 1)
            .stepValues(
                noisy,
                v2,
                step("a"),
                1,
                value -> {
                  calls.incrementAndGet();
                  return value;
                })
            .limits(new MigrationLimits(2, 1, 1, 1, 65536, 8))
            .build();
    var result = history.classify(1, draft(noisy, "{\"distance\":1}"), JSON);
    assertEquals(SourceSchemaState.UNAVAILABLE, result.state());
    assertEquals("migration.diagnostic_limit", result.report().issues().getFirst().code());
    assertFalse(result.report().complete());
    code("migration.diagnostic_limit", () -> upgrade(history, 1, "{\"distance\":1}"));
    assertEquals(0, calls.get());
  }

  private static void assertState(
      SchemaHistory<?> history, String json, SourceSchemaState expected, int version)
      throws Exception {
    var result = history.classifyEnvelope(JsonInput.read(json, JSON), JSON, DRAFT);
    assertEquals(expected, result.state());
    assertEquals(OptionalInt.of(version), result.observedVersion());
    assertEquals(
        expected == SourceSchemaState.CURRENT || expected == SourceSchemaState.UPGRADE_AVAILABLE,
        result.report().valid());
  }
}
