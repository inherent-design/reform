package design.inherent.reform.definition;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.Codec;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SchemaTest {
  public record Preferences(boolean enabled, int distance, String label) {}

  public record Names(List<String> names) {}

  public record Pair(int lower, int upper) {}

  public record Nested(Pair pair) {}

  public record Timeout(Duration timeout) {}

  private record PrivateValue(int count) {}

  private static final DocumentId ID = DocumentId.parse("test:builder");

  @Test
  void oneCompiledSchemaKeepsStoredNamesAndExactFields() {
    var key = FieldKey.of("distance", ValueTypes.integer(1, 512));
    var schema =
        Schema.record(ID, Preferences.class)
            .schemaVersion(1)
            .defaults(new Preferences(false, 64, "Example"))
            .field("distance", key)
            .field("label", ValueTypes.text(128))
            .build();
    assertSame(key.type(), schema.field("distance", Integer.class).type());
    assertSame(schema, schema.field(key).schema());
    assertEquals(FieldPath.ROOT.field("distance"), schema.field(key).path());
    assertEquals(
        Boolean.class, schema.field("enabled", boolean.class).type().javaType().orElseThrow());
    assertEquals(
        "{\"enabled\":false,\"distance\":64,\"label\":\"Example\"}",
        schema.encode(schema.defaults()).getOrThrow().toString());
    assertCode("schema.foreign_field", () -> schema.field(FieldKey.of("distance", key.type())));
    assertCode("schema.carrier_mismatch", () -> schema.field("distance", Long.class));
    assertCode("schema.unknown_field", () -> schema.field("missing", String.class));
  }

  @Test
  void javaRenameRetainsDeclaredStorageIdentity() {
    var stored = FieldKey.of("enabled", ValueTypes.bool());
    record Renamed(boolean requested) {}
    var schema =
        Schema.record(MethodHandles.lookup(), ID, Renamed.class)
            .schemaVersion(4)
            .defaults(new Renamed(false))
            .field("requested", stored)
            .build();
    assertEquals("{\"enabled\":false}", schema.encode(schema.defaults()).getOrThrow().toString());
    assertSame(stored.type(), schema.field("enabled", Boolean.class).type());
    assertCode("schema.unknown_field", () -> schema.field("requested", Boolean.class));
  }

  @Test
  void builderMutationAndMutableInputCannotRetargetBuiltSchemas() {
    var initial = new ArrayList<>(List.of("first"));
    var builder = Schema.record(ID, Names.class).schemaVersion(1).defaults(new Names(initial));
    var first = builder.build();
    var ref = first.field(FieldPath.ROOT.field("names"), new TypeRef<List<String>>() {});
    initial.add("external");
    builder.defaults(new Names(List.of("second")));
    var second = builder.build();
    assertEquals(List.of("first"), first.defaults().names());
    assertEquals(List.of("second"), second.defaults().names());
    assertSame(first, ref.schema());
    assertNotSame(first, second);
    assertThrows(UnsupportedOperationException.class, () -> first.defaults().names().add("bad"));
  }

  @Test
  void genericAndNestedCarriersDoNotCollapseToErasure() {
    var names =
        Schema.record(ID, Names.class)
            .schemaVersion(1)
            .defaults(new Names(List.of("hello")))
            .build();
    assertNotNull(names.field(FieldPath.ROOT.field("names"), new TypeRef<List<String>>() {}));
    assertCode(
        "schema.carrier_mismatch",
        () -> names.field(FieldPath.ROOT.field("names"), new TypeRef<List<Integer>>() {}));
    assertCode(
        "schema.static_path_required",
        () ->
            names.field(
                FieldPath.ROOT.field("names").row(UUID.randomUUID()), TypeRef.of(String.class)));
    var nested =
        Schema.record(ID, Nested.class)
            .schemaVersion(1)
            .defaults(new Nested(new Pair(1, 2)))
            .build();
    assertEquals(
        Integer.class,
        nested
            .field(FieldPath.ROOT.field("pair").field("lower"), TypeRef.of(int.class))
            .type()
            .javaType()
            .orElseThrow());
  }

  @Test
  void unsupportedTypeDescriptionsAreRejectedBeforeUse() {
    assertCode("schema.unsupported_type", () -> TypeRef.of(List.class));
    assertCode("schema.unsupported_type", () -> new TypeRef<List<?>>() {});
    assertEquals(TypeRef.of(Integer.class), TypeRef.of(int.class));
    assertEquals(new TypeRef<List<String>>() {}, new TypeRef<List<String>>() {});
  }

  @Test
  void mismatchedOverrideUnknownComponentAndDuplicateNamesAreStructured() {
    assertCode(
        "schema.carrier_mismatch",
        () ->
            Schema.record(ID, Preferences.class)
                .schemaVersion(1)
                .defaults(new Preferences(true, 1, "a"))
                .field("distance", ValueTypes.longInteger(0, 10))
                .build());
    assertCode(
        "schema.unknown_component",
        () -> Schema.record(ID, Pair.class).field("missing", ValueTypes.integer(0, 10)));
    assertCode(
        "schema.duplicate_component",
        () ->
            Schema.record(ID, Pair.class)
                .field("lower", ValueTypes.integer(0, 10))
                .field("lower", ValueTypes.integer(0, 10)));
    assertCode(
        "schema.duplicate_stored_id",
        () ->
            Schema.record(ID, Pair.class)
                .schemaVersion(1)
                .defaults(new Pair(1, 2))
                .field("lower", FieldKey.of("same", ValueTypes.integer(0, 10)))
                .field("upper", FieldKey.of("same", ValueTypes.integer(0, 10)))
                .build());
  }

  @Test
  void opaqueCodecsNeedAnExplicitCarrierDespiteTheirScalarShape() {
    var duration = duration();
    assertTrue(duration.javaType().isEmpty());
    assertCode(
        "schema.carrier_mismatch",
        () ->
            Schema.record(ID, Timeout.class)
                .schemaVersion(1)
                .defaults(new Timeout(Duration.ofSeconds(2)))
                .field("timeout", duration)
                .build());
    var key = FieldKey.of("timeout", duration);
    var explicit =
        Schema.record(ID, Timeout.class)
            .schemaVersion(1)
            .defaults(new Timeout(Duration.ofSeconds(2)))
            .field("timeout", key, TypeRef.of(Duration.class))
            .build();
    assertSame(duration, explicit.field("timeout", Duration.class).type());
    assertCode("schema.carrier_mismatch", () -> explicit.field("timeout", Long.class));
    var registered =
        Schema.record(ID, Timeout.class)
            .schemaVersion(1)
            .defaults(new Timeout(Duration.ofSeconds(3)))
            .register(Duration.class, duration)
            .build();
    assertEquals(Duration.ofSeconds(3), registered.defaults().timeout());
    assertSame(duration, registered.field("timeout", Duration.class).type());
  }

  @Test
  void advancedOriginalTypeAndActualKeyRemainUsableWithoutReflection() {
    var key = FieldKey.of("value", duration());
    var type =
        RecordType.<Timeout>builder(v -> new Timeout(v.get(key)))
            .field(key, TypeRef.of(Duration.class), Timeout::timeout)
            .build();
    var schema = Schema.of(ID, 1, type, () -> new Timeout(Duration.ofSeconds(2)));
    assertSame(type, schema.type());
    assertSame(key.type(), schema.field(key).type());
    assertSame(key.type(), schema.field("value", Duration.class).type());
  }

  @Test
  void advancedOpaqueFieldDoesNotAcquireAnInferredCarrier() {
    var key = FieldKey.of("timeout", duration());
    var type = RecordTypes.record(Timeout.class).field("timeout", key).build();
    var schema = Schema.of(ID, 1, type, () -> new Timeout(Duration.ofSeconds(2)));
    assertSame(key.type(), schema.field(key).type());
    assertCode("schema.carrier_unknown", () -> schema.field("timeout", Duration.class));
  }

  @Test
  void privateRecordAccessRequiresTheActualCallersLookup() {
    assertCode(
        "schema.inaccessible_record",
        () ->
            Schema.record(ID, PrivateValue.class)
                .schemaVersion(1)
                .defaults(new PrivateValue(1))
                .build());
    assertEquals(
        1,
        Schema.record(MethodHandles.lookup(), ID, PrivateValue.class)
            .schemaVersion(1)
            .defaults(new PrivateValue(1))
            .build()
            .defaults()
            .count());
  }

  @Test
  void defaultsVersionAndCompleteValidationAreRequired() {
    assertCode("schema.incomplete_declaration", () -> Schema.record(ID, Pair.class).build());
    assertCode("schema.invalid_version", () -> Schema.record(ID, Pair.class).schemaVersion(0));
    assertCode(
        "schema.invalid_defaults",
        () ->
            Schema.record(ID, Pair.class)
                .schemaVersion(1)
                .defaults(new Pair(5, 1))
                .validate(
                    (value, problems) -> {
                      if (value.lower() > value.upper())
                        problems.error(
                            "test.order", "lower", "Lower must not exceed upper.", "upper");
                    })
                .build());
    var schema =
        Schema.record(ID, Pair.class)
            .schemaVersion(1)
            .defaults(new Pair(1, 2))
            .validate(value -> ValidationReport.VALID)
            .validate(
                (value, problems) -> {
                  if (value.lower() > value.upper())
                    problems.error("test.order", "lower", "Lower must not exceed upper.", "upper");
                })
            .build();
    var issue = schema.validate(new Pair(4, 2)).report().issues().getFirst();
    assertEquals(FieldPath.ROOT.field("lower"), issue.path());
    assertEquals(List.of(FieldPath.ROOT.field("upper")), issue.related());
  }

  @Test
  void badRoutingOnANondefaultBranchRemainsIncomplete() {
    var schema =
        Schema.record(ID, Pair.class)
            .schemaVersion(1)
            .defaults(new Pair(1, 2))
            .validate(
                (value, problems) -> {
                  if (value.lower() > 5)
                    problems.error("test.bad", "undeclared", "Cannot use this field.");
                })
            .build();
    var checked = schema.validate(new Pair(6, 7));
    assertFalse(checked.report().complete());
    assertTrue(checked.value().isEmpty());
    assertEquals("schema.issue_path", checked.report().issues().getFirst().code());
  }

  private static ValueType<Duration> duration() {
    return ValueType.of(
        Codec.LONG.xmap(Duration::ofSeconds, Duration::getSeconds),
        ValueTypes.longInteger(0, 100).shape(),
        SnapshotPolicy.immutable());
  }

  @Test
  void constructionNamesTheDocumentAndSnapshotFailuresDoNotExposeExceptionText() {
    var invalid =
        assertThrows(
            SchemaException.class,
            () ->
                Schema.record(ID, Pair.class)
                    .schemaVersion(1)
                    .defaults(new Pair(1, 2))
                    .field("lower", ValueTypes.longInteger(0, 10))
                    .build());
    assertEquals(ID.toString(), invalid.report().issues().getFirst().arguments().get("document"));
    assertEquals("lower", invalid.report().issues().getFirst().arguments().get("component"));
    var type =
        ValueType.of(
            Codec.INT,
            ValueTypes.integer(0, 10).shape(),
            (value, context) -> {
              if (value == 2) throw new IllegalArgumentException("private-input-must-not-escape");
              return value;
            });
    var schema = Schema.of(ID, 1, type, () -> 1);
    var issue = schema.validate(2).report().issues().getFirst();
    assertEquals("value.snapshot", issue.code());
    assertFalse(issue.fallback().contains("private-input"));
    assertEquals(IllegalArgumentException.class.getName(), issue.arguments().get("cause"));
  }

  private static void assertCode(String code, org.junit.jupiter.api.function.Executable action) {
    var exception = assertThrows(SchemaException.class, action);
    assertTrue(
        exception.report().issues().stream().anyMatch(issue -> issue.code().equals(code)),
        () -> "Expected " + code + " but got " + exception.report());
  }
}
