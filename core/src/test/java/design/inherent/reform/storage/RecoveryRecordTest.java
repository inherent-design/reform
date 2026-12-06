package design.inherent.reform.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import design.inherent.reform.definition.SchemaException;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.PolicyRefusal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class RecoveryRecordTest {
  private static final MigrationLimits LIMITS = MigrationLimits.standard();

  private RecoveryRecord example() {
    try {
      return RecoveryRecord.example();
    } catch (ExceptionInInitializerError failed) {
      if (failed.getCause() instanceof SchemaException schema) fail(schema.report().toString());
      throw failed;
    }
  }

  @Test
  void settledMetadataRequiresActualKnownSourceAndPublicationOutcomes() {
    var record = example();
    for (var persistence :
        List.of(
            Optional.<OwnedFile.Persistence>empty(),
            Optional.of(OwnedFile.Persistence.UNKNOWN),
            Optional.of(OwnedFile.Persistence.REFUSED)))
      assertThrows(
          IllegalArgumentException.class,
          () ->
              record.observed(
                  UUID.randomUUID(),
                  "1".repeat(64),
                  MigrationPhase.SETTLED,
                  persistence,
                  Optional.of(CommitReceipt.Application.APPLIED)));
    for (var application :
        List.of(
            Optional.<CommitReceipt.Application>empty(),
            Optional.of(CommitReceipt.Application.UNAVAILABLE)))
      assertThrows(
          IllegalArgumentException.class,
          () ->
              record.observed(
                  UUID.randomUUID(),
                  "1".repeat(64),
                  MigrationPhase.SETTLED,
                  Optional.of(OwnedFile.Persistence.SAVED),
                  application));
  }

  @Test
  void explicitNoApplicationIsKnownAndDoesNotInventPublication() {
    var record =
        example()
            .observed(
                UUID.randomUUID(),
                "1".repeat(64),
                MigrationPhase.SETTLED,
                Optional.of(OwnedFile.Persistence.SAVED),
                Optional.of(CommitReceipt.Application.NOT_ATTEMPTED));
    assertEquals(
        Optional.of(CommitReceipt.Application.NOT_ATTEMPTED),
        RecoveryRecord.decode(record.encode(LIMITS), LIMITS).application());
  }

  @Test
  void actualSchemaRoundTripRetainsTypedIdentityWithoutAuthorityOrFileIo() {
    var record = example();
    var bytes = record.encode(LIMITS);
    var copy = RecoveryRecord.decode(bytes, LIMITS);
    assertEquals(record, copy);
    assertEquals(1, copy.journalVersion());
    assertEquals(Optional.of(1), copy.fromVersion());
    assertEquals(Optional.of(2), copy.toVersion());
    assertEquals(32, copy.reservedStateRecords());
    assertEquals(65536, copy.reservedMetadataBytes());
    assertEquals(33L * 65536, copy.reservedBytes());
    assertEquals(MigrationStep.Kind.DRAFT_AWARE, copy.steps().getFirst().kind());
    assertThrows(UnsupportedOperationException.class, () -> copy.steps().clear());
  }

  @Test
  void futureTruncatedExtraMissingAndInvalidMetadataRefuseWithoutDefaults() {
    var json = new String(example().encode(LIMITS), StandardCharsets.UTF_8);
    var variants = new ArrayList<String>();
    variants.add(json.substring(0, json.length() - 1));
    variants.add(json.replace("\"journalVersion\":1", "\"journalVersion\":2"));
    variants.add(json.replace("\"journalVersion\":1", "\"journalVersion\":0"));
    variants.add(json.replace("\"journalVersion\":1", "\"journalVersion\":\"1\""));
    variants.add(json.replace("\"journalVersion\":1", "\"journalVersion\":1,\"journalVersion\":1"));
    var extra = JsonParser.parseString(json).getAsJsonObject();
    extra.addProperty("extra", "private metadata value");
    variants.add(extra.toString());
    var missing = JsonParser.parseString(json).getAsJsonObject();
    missing.remove("targetHash");
    variants.add(missing.toString());
    var wrongHash = JsonParser.parseString(json).getAsJsonObject();
    wrongHash.addProperty("targetHash", "short");
    variants.add(wrongHash.toString());
    var fractional = JsonParser.parseString(json).getAsJsonObject();
    fractional.addProperty("sequence", 1.5);
    variants.add(fractional.toString());
    var badReservation = JsonParser.parseString(json).getAsJsonObject();
    badReservation.addProperty("reservedBytes", 1);
    variants.add(badReservation.toString());
    for (var value : variants) {
      var failed =
          assertThrows(
              PolicyRefusal.class,
              () -> RecoveryRecord.decode(value.getBytes(StandardCharsets.UTF_8), LIMITS),
              value);
      assertEquals("migration.recovery_corrupt", failed.report().issues().getFirst().code());
      assertFalse(failed.report().complete());
      assertFalse(failed.getMessage().contains("private metadata value"));
      assertNotNull(failed.report().issues().getFirst().arguments().get("causeCode"));
    }
  }

  @Test
  void stateObservationsRetainOneOperationAndAnExactPredecessorDigest() {
    var intent = example();
    var digest = RecoveryFiles.hash(intent.encode(LIMITS));
    var prepared =
        intent.observed(
            UUID.randomUUID(), digest, MigrationPhase.PREPARED, Optional.empty(), Optional.empty());
    assertTrue(intent.sameOperation(prepared));
    assertNotEquals(intent.attemptContext(), prepared.attemptContext());
    assertEquals(Optional.of(digest), prepared.previousHash());
    assertEquals(1, prepared.sequence());
    assertEquals(prepared, RecoveryRecord.decode(prepared.encode(LIMITS), LIMITS));
    var entered =
        prepared.observed(
            UUID.randomUUID(),
            RecoveryFiles.hash(prepared.encode(LIMITS)),
            MigrationPhase.WRITE_ENTERED,
            Optional.of(OwnedFile.Persistence.UNKNOWN),
            Optional.empty());
    assertTrue(intent.sameOperation(entered));
    assertEquals(2, entered.sequence());
    var settled =
        entered.observed(
            UUID.randomUUID(),
            RecoveryFiles.hash(entered.encode(LIMITS)),
            MigrationPhase.SETTLED,
            Optional.of(OwnedFile.Persistence.SAVED),
            Optional.of(CommitReceipt.Application.APPLIED));
    assertTrue(intent.sameOperation(settled));
    assertEquals(Optional.of(OwnedFile.Persistence.SAVED), settled.persistence());
    var mutated =
        JsonParser.parseString(new String(settled.encode(LIMITS), StandardCharsets.UTF_8))
            .getAsJsonObject();
    mutated.addProperty("historyRevision", 2);
    assertFalse(
        intent.sameOperation(
            RecoveryRecord.decode(mutated.toString().getBytes(StandardCharsets.UTF_8), LIMITS)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            settled.observed(
                UUID.randomUUID(),
                "short",
                MigrationPhase.HELD,
                Optional.empty(),
                Optional.empty()));
  }

  @Test
  void restoreVersionsAreOptionalAndNeverInventVersionZero() {
    var json =
        JsonParser.parseString(new String(example().encode(LIMITS), StandardCharsets.UTF_8))
            .getAsJsonObject();
    json.addProperty("kind", "RESTORE");
    json.addProperty("operation", UUID.randomUUID().toString());
    json.addProperty("restorePointOperation", new UUID(0, 0).toString());
    json.addProperty("restorePointHash", "0".repeat(64));
    json.add("steps", new com.google.gson.JsonArray());
    json.addProperty("fromState", "INVALID");
    json.addProperty("toState", "UNVERSIONED");
    json.add("fromVersion", JsonNull.INSTANCE);
    json.add("toVersion", JsonNull.INSTANCE);
    var restored = RecoveryRecord.decode(json.toString().getBytes(StandardCharsets.UTF_8), LIMITS);
    assertEquals(MigrationKind.RESTORE, restored.kind());
    assertTrue(restored.fromVersion().isEmpty());
    assertTrue(restored.toVersion().isEmpty());
    assertEquals(SourceSchemaState.UNVERSIONED, restored.toState());
    json.addProperty("fromVersion", 0);
    assertThrows(
        PolicyRefusal.class,
        () -> RecoveryRecord.decode(json.toString().getBytes(StandardCharsets.UTF_8), LIMITS));
  }

  @Test
  void metadataAndStateBudgetsAreEnforcedOnBothEncodingAndReadback() {
    var initial = example();
    var record = initial;
    var tiny = new MigrationLimits(32, 31, 128, 64, 128, 8);
    assertThrows(PolicyRefusal.class, () -> initial.encode(tiny));
    assertThrows(PolicyRefusal.class, () -> RecoveryRecord.decode(initial.encode(LIMITS), tiny));
    for (int i = 1; i <= 32; i++) {
      record =
          record.observed(
              UUID.randomUUID(),
              RecoveryFiles.hash(record.encode(LIMITS)),
              MigrationPhase.HELD,
              Optional.of(OwnedFile.Persistence.UNKNOWN),
              Optional.empty());
    }
    var last = record;
    assertThrows(
        IllegalArgumentException.class,
        () ->
            last.observed(
                UUID.randomUUID(),
                RecoveryFiles.hash(last.encode(LIMITS)),
                MigrationPhase.HELD,
                Optional.empty(),
                Optional.empty()));
    var eight = new MigrationLimits(32, 31, 128, 64, 65536, 8);
    assertThrows(PolicyRefusal.class, () -> RecoveryRecord.decode(last.encode(LIMITS), eight));
  }
}
