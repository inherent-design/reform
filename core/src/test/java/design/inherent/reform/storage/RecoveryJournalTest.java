package design.inherent.reform.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.*;
import design.inherent.reform.value.ValueTypes;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Actual journal/file behavior, deliberately separate from FileOwner/native/crash acceptance. */
class RecoveryJournalTest {
  @TempDir Path root;
  private static final DocumentId ID = DocumentId.parse("test:preferences");
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);
  private static final DraftLimits DRAFT = DraftLimits.CONFIGURATION;
  private static final MigrationOptions OPTIONS = MigrationOptions.reviewed();

  private static final class Fixture {
    final Schema<Integer> old = Schema.of(ID, 1, ValueTypes.integer(0, 100), () -> 4);
    final Schema<Integer> current = Schema.of(ID, 2, ValueTypes.integer(0, 100), () -> 8);
    final AtomicInteger transforms = new AtomicInteger();
    final SchemaHistory<Integer> history =
        SchemaHistory.current(current, DocumentId.parse("test:history"), 1)
            .stepValues(
                old,
                current,
                DocumentId.parse("test:upgrade"),
                1,
                value -> {
                  transforms.incrementAndGet();
                  return value + 1;
                })
            .build();
    final Path root;
    final TextStore<Integer> store;
    final VersionedSource<Integer> source;
    final RecoveryJournal<Integer> journal;
    final UUID context = UUID.randomUUID();

    Fixture(Path root) throws IOException {
      this.root = root;
      Files.createDirectories(root);
      store =
          new JsonStore<>(
              current,
              new OwnedFile(StorageBinding.relative(root, "preferences.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              JSON,
              DRAFT);
      source = VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
      journal = new RecoveryJournal<>(source, "live-settings", OPTIONS);
    }

    VersionedSource.Prepared<Integer> preview() throws Exception {
      Files.writeString(store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
      return previewExisting();
    }

    VersionedSource.Prepared<Integer> previewExisting() throws Exception {
      var parsed = JsonInput.read(Files.readString(store.binding().path()), JSON);
      var draft = DraftTree.fromParsed(old.type(), parsed, JsonEnvelope.values(parsed, 1), DRAFT);
      var candidate = history.upgrade(1, draft, JSON, DRAFT, () -> {});
      return source.prepare(store.read(), candidate);
    }

    Path directory(UUID operation) {
      var files = new RecoveryFiles(source, "live-settings", OPTIONS);
      return root.resolve(".reform-recovery")
          .resolve(files.sourceKey())
          .resolve(operation.toString());
    }

    RecoveryJournal.Entry append(
        RecoveryJournal.Entry entry,
        MigrationPhase phase,
        Optional<OwnedFile.Persistence> persistence,
        Optional<CommitReceipt.Application> application)
        throws Exception {
      return journal.append(entry, context, phase, persistence, application, () -> {});
    }
  }

  @Test
  void completeChainRetainsExactMaterialAndOnlyTheOriginalWriterChangesTheSource()
      throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var operation = UUID.randomUUID();
    assertTrue(h.journal.inventory().isEmpty());
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
    var entry = h.journal.begin(operation, h.context, prepared, () -> {});
    assertEquals(operation, entry.operationId());
    assertEquals(ID, entry.documentId());
    assertEquals(MigrationPhase.PREPARED, entry.phase());
    assertEquals(1, entry.sequence());
    assertEquals(OptionalInt.of(1), entry.fromVersion());
    assertEquals(OptionalInt.of(2), entry.toVersion());
    assertEquals(entry.point(), new RecoveryPointRef(operation, entry.originalHash()));
    assertEquals(prepared.original().text().orElseThrow(), entry.originalText());
    assertEquals(prepared.targetText(), entry.targetText());
    assertFalse(entry.settled());
    assertFalse(entry.writeEntered());
    assertTrue(entry.declarationsMatch());
    assertEquals(entry.originalText(), Files.readString(h.store.binding().path()));
    entry = h.append(entry, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    assertTrue(entry.writeEntered());
    assertEquals(
        entry.originalText(),
        Files.readString(h.store.binding().path())); // marker is not call proof
    var saved = h.source.write(prepared, () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, saved.persistence().state());
    entry =
        h.append(
            entry,
            MigrationPhase.SOURCE_CONFIRMED,
            Optional.of(saved.persistence().state()),
            Optional.empty());
    entry =
        h.append(
            entry,
            MigrationPhase.SETTLED,
            Optional.of(saved.persistence().state()),
            Optional.of(CommitReceipt.Application.NOT_ATTEMPTED));
    assertTrue(entry.settled());
    assertEquals(4, entry.sequence());
    assertEquals(prepared.targetText(), Files.readString(h.store.binding().path()));
    assertEquals(1, h.transforms.get());
    var reader = new RecoveryJournal<>(h.source, "live-settings", OPTIONS);
    var reopened = reader.read(operation);
    assertEquals(entry.lastRecordHash(), reopened.lastRecordHash());
    assertEquals(entry.point(), reopened.point());
    assertEquals(entry.originalText(), reopened.originalText());
    assertTrue(reopened.settled());
    assertEquals(1, reader.inventory().size());
    assertEquals(1, h.transforms.get());
    assertEquals(0, RecoveryJournal.Entry.class.getConstructors().length);
  }

  @Test
  void lostAcknowledgementReturnsTheSameNextRecordWithoutOverwritingIt() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var operation = UUID.randomUUID();
    var first = h.journal.begin(operation, h.context, prepared, () -> {});
    var next = h.append(first, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    var state = h.directory(operation).resolve("state-002.json");
    var bytes = Files.readAllBytes(state);
    var key = Files.readAttributes(state, BasicFileAttributes.class).fileKey();
    var repeated =
        h.append(first, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    assertEquals(next.lastRecordHash(), repeated.lastRecordHash());
    assertEquals(2, repeated.sequence());
    assertArrayEquals(bytes, Files.readAllBytes(state));
    assertEquals(key, Files.readAttributes(state, BasicFileAttributes.class).fileKey());
    assertThrows(
        PolicyRefusal.class,
        () ->
            h.journal.append(
                first,
                UUID.randomUUID(),
                MigrationPhase.WRITE_ENTERED,
                Optional.empty(),
                Optional.empty(),
                () -> {}));
    assertEquals(first.originalText(), Files.readString(h.store.binding().path()));
  }

  @Test
  void unresolvedOperationBlocksAnotherUuidWithoutReplacingOrDeletingAnything() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var operation = UUID.randomUUID();
    var first = h.journal.begin(operation, h.context, prepared, () -> {});
    var other = UUID.randomUUID();
    var failure =
        assertThrows(
            PolicyRefusal.class, () -> h.journal.begin(other, h.context, prepared, () -> {}));
    assertEquals("migration.capacity", failure.report().issues().getFirst().code());
    assertFalse(Files.exists(h.directory(other)));
    assertTrue(Files.exists(h.directory(operation)));
    assertEquals(first.lastRecordHash(), h.journal.read(operation).lastRecordHash());
    assertEquals(1, h.transforms.get());
    assertEquals(first.originalText(), Files.readString(h.store.binding().path()));
  }

  @Test
  void changedSourceOrForeignBindingRefusesBeforeCreatingRecoveryMaterial() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":6}");
    var failure =
        assertThrows(
            PolicyRefusal.class,
            () -> h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {}));
    assertEquals("migration.source_conflict", failure.report().issues().getFirst().code());
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
    var foreign = VersionedSource.bind(h.store, h.history, SchemaSourceFormat.envelope());
    assertThrows(
        PolicyRefusal.class,
        () ->
            new RecoveryJournal<>(foreign, "live-settings", OPTIONS)
                .begin(UUID.randomUUID(), h.context, prepared, () -> {}));
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
  }

  @Test
  void corruptMaterialExtraMissingAndBrokenChainRemainHeldAndByteIdentical() throws Exception {
    for (String variant :
        List.of("original", "target", "extra", "missing", "chain", "future", "transition")) {
      var h = new Fixture(root.resolve(variant));
      var prepared = h.preview();
      var operation = UUID.randomUUID();
      var entry = h.journal.begin(operation, h.context, prepared, () -> {});
      var directory = h.directory(operation);
      var source = Files.readAllBytes(h.store.binding().path());
      if (variant.equals("original") || variant.equals("target"))
        Files.writeString(directory.resolve(variant + ".bin"), "different");
      else if (variant.equals("extra"))
        Files.writeString(directory.resolve("unknown.json"), "retained");
      else if (variant.equals("missing")) {
        h.append(entry, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
        Files.delete(directory.resolve("state-001.json"));
      } else {
        var path = directory.resolve("state-001.json");
        var json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        if (variant.equals("chain")) json.addProperty("previousHash", "f".repeat(64));
        if (variant.equals("future")) json.addProperty("journalVersion", 2);
        if (variant.equals("transition")) json.addProperty("phase", "SETTLED");
        Files.writeString(path, json.toString());
      }
      var failed = assertThrows(Exception.class, () -> h.journal.read(operation), variant);
      assertTrue(
          failed instanceof IOException || failed instanceof PolicyRefusal, failed.toString());
      assertArrayEquals(source, Files.readAllBytes(h.store.binding().path()));
      var other = UUID.randomUUID();
      assertThrows(Exception.class, () -> h.journal.begin(other, h.context, prepared, () -> {}));
      assertFalse(Files.exists(h.directory(other)));
      assertTrue(Files.exists(directory));
    }
  }

  @Test
  void declarationsCanBeInspectedButCannotAppendUnderAChangedHistory() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var operation = UUID.randomUUID();
    var entry = h.journal.begin(operation, h.context, prepared, () -> {});
    var changedHistory =
        SchemaHistory.current(h.current, DocumentId.parse("test:history"), 2)
            .stepValues(h.old, h.current, DocumentId.parse("test:upgrade"), 1, value -> value + 1)
            .build();
    var changed =
        new RecoveryJournal<>(
            VersionedSource.bind(h.store, changedHistory, SchemaSourceFormat.envelope()),
            "live-settings",
            OPTIONS);
    var inspected = changed.read(operation);
    assertFalse(inspected.declarationsMatch());
    var failure =
        assertThrows(
            PolicyRefusal.class,
            () ->
                changed.append(
                    inspected,
                    UUID.randomUUID(),
                    MigrationPhase.WRITE_ENTERED,
                    Optional.empty(),
                    Optional.empty(),
                    () -> {}));
    assertEquals("migration.declaration_changed", failure.report().issues().getFirst().code());
    assertThrows(
        PolicyRefusal.class,
        () ->
            changed.append(
                entry,
                h.context,
                MigrationPhase.WRITE_ENTERED,
                Optional.empty(),
                Optional.empty(),
                () -> {}));
    assertEquals(entry.lastRecordHash(), h.journal.read(operation).lastRecordHash());
  }

  @Test
  void cancellationCannotClaimRetirementOfAnUnconfirmedPublicationFromMarkerAbsence()
      throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var entry = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    entry = h.append(entry, MigrationPhase.HELD, Optional.empty(), Optional.empty());
    // Another admitted primitive writes matching bytes; reconciliation need not repeat persistence.
    assertEquals(
        OwnedFile.Persistence.SAVED, h.source.write(prepared, () -> {}).persistence().state());
    entry =
        h.append(
            entry,
            MigrationPhase.SOURCE_CONFIRMED,
            Optional.of(OwnedFile.Persistence.UNCHANGED),
            Optional.empty());
    entry =
        h.append(
            entry,
            MigrationPhase.PUBLICATION_PENDING,
            Optional.of(OwnedFile.Persistence.UNCHANGED),
            Optional.empty());
    entry =
        h.append(
            entry,
            MigrationPhase.CANCELLED,
            Optional.of(OwnedFile.Persistence.UNCHANGED),
            Optional.empty());
    assertFalse(entry.writeEntered());
    assertFalse(
        entry.settled(), "No source-write marker does not prove that publication did not enter");
  }

  private static RecoveryJournal.Entry settle(
      Fixture h, RecoveryJournal.Entry entry, OwnedFile.Persistence persistence) throws Exception {
    entry =
        h.append(
            entry, MigrationPhase.SOURCE_CONFIRMED, Optional.of(persistence), Optional.empty());
    return h.append(
        entry,
        MigrationPhase.SETTLED,
        Optional.of(persistence),
        Optional.of(CommitReceipt.Application.NOT_ATTEMPTED));
  }

  @Test
  void freshBindingReusesExactRetainedTargetWithoutRepeatingTheTransform() throws Exception {
    var h = new Fixture(root);
    var preview = h.preview();
    var first = h.journal.begin(UUID.randomUUID(), h.context, preview, () -> {});
    var fresh = new Fixture(root);
    var retained = fresh.journal.read(first.operationId());
    var write = fresh.journal.prepareWrite(retained, fresh.store.read());
    assertEquals(first.operationId(), write.operationId());
    assertEquals(0, fresh.transforms.get());
    retained =
        fresh.append(retained, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    var result = fresh.source.write(write, () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, result.persistence().state());
    assertEquals(preview.targetText(), Files.readString(h.store.binding().path()));
    retained = settle(fresh, retained, result.persistence().state());
    assertTrue(retained.settled());
    assertEquals(0, fresh.transforms.get());
    assertEquals(1, fresh.journal.inventory().size());
    assertEquals(0, VersionedSource.RecoveryPrepared.class.getConstructors().length);
  }

  @Test
  void targetAlreadyPresentHasAnUnchangedReceiptAndNoSourceReplacement() throws Exception {
    var h = new Fixture(root);
    var preview = h.preview();
    var first = h.journal.begin(UUID.randomUUID(), h.context, preview, () -> {});
    assertEquals(
        OwnedFile.Persistence.SAVED, h.source.write(preview, () -> {}).persistence().state());
    var before = Files.readAttributes(h.store.binding().path(), BasicFileAttributes.class);
    var retained = h.journal.prepareWrite(first, h.store.read());
    var result = h.source.write(retained, () -> {});
    assertEquals(OwnedFile.Persistence.UNCHANGED, result.persistence().state());
    var after = Files.readAttributes(h.store.binding().path(), BasicFileAttributes.class);
    assertEquals(before.fileKey(), after.fileKey());
    assertEquals(before.lastModifiedTime(), after.lastModifiedTime());
    first = settle(h, first, result.persistence().state());
    assertTrue(first.settled());
    assertFalse(first.writeEntered());
    assertEquals(1, h.transforms.get());
  }

  @Test
  void linkedRestoreBacksUpMalformedCurrentBytesAndCanLaterRestoreThoseExactBytes()
      throws Exception {
    var h = new Fixture(root);
    var preview = h.preview();
    var upgrade = h.journal.begin(UUID.randomUUID(), h.context, preview, () -> {});
    upgrade = h.append(upgrade, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    upgrade = settle(h, upgrade, h.source.write(preview, () -> {}).persistence().state());
    String malformed = "{broken but admissible UTF-8 text";
    Files.writeString(h.store.binding().path(), malformed);
    var restore =
        h.journal.beginRestore(
            UUID.randomUUID(), h.context, upgrade.point(), h.store.read(), () -> {});
    assertEquals(MigrationKind.RESTORE, restore.kind());
    assertEquals(SourceSchemaState.INVALID, restore.fromState());
    assertEquals(OptionalInt.empty(), restore.fromVersion());
    assertEquals(OptionalInt.of(1), restore.toVersion());
    assertEquals(malformed, restore.originalText());
    assertEquals(upgrade.originalText(), restore.targetText());
    assertEquals(malformed, Files.readString(h.store.binding().path()));
    var prepared = h.journal.prepareWrite(restore, h.store.read());
    restore = h.append(restore, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    var result = h.source.write(prepared, () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, result.persistence().state());
    assertEquals(upgrade.originalText(), Files.readString(h.store.binding().path()));
    assertTrue(result.observation().orElseThrow().candidate().isEmpty());
    restore = settle(h, restore, result.persistence().state());
    var second =
        h.journal.beginRestore(
            UUID.randomUUID(), h.context, restore.point(), h.store.read(), () -> {});
    assertEquals(SourceSchemaState.INVALID, second.toState());
    var restoreMalformed = h.journal.prepareWrite(second, h.store.read());
    second = h.append(second, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    var restored = h.source.write(restoreMalformed, () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, restored.persistence().state());
    assertEquals(malformed, Files.readString(h.store.binding().path()));
    assertTrue(restored.observation().orElseThrow().candidate().isEmpty());
    assertEquals(1, h.transforms.get());
  }

  @Test
  void restoreSelectionAndRetainedWriteRefuseForeignOrStaleSourceBeforeEffects() throws Exception {
    var h = new Fixture(root);
    var preview = h.preview();
    var entry = h.journal.begin(UUID.randomUUID(), h.context, preview, () -> {});
    var baseline = h.store.read();
    var fresh = new Fixture(root);
    assertThrows(PolicyRefusal.class, () -> h.journal.prepareWrite(entry, fresh.store.read()));
    var write = h.journal.prepareWrite(entry, baseline);
    Files.writeString(h.store.binding().path(), "{\"schemaVersion\":2,\"values\":91}");
    var changed = Files.readString(h.store.binding().path());
    assertThrows(PolicyRefusal.class, () -> h.journal.prepareWrite(entry, baseline));
    assertEquals(
        OwnedFile.Persistence.REFUSED, h.source.write(write, () -> {}).persistence().state());
    var foreign = new Fixture(root.resolve("foreign"));
    assertThrows(PolicyRefusal.class, () -> foreign.source.write(write, () -> {}));
    assertThrows(
        PolicyRefusal.class,
        () ->
            h.journal.beginRestore(
                UUID.randomUUID(), h.context, entry.point(), baseline, () -> {}));
    assertEquals(changed, Files.readString(h.store.binding().path()));
    assertEquals(1, h.journal.inventory().size());
  }

  @Test
  void restoreHoldSurvivesFreshBindingsAndOnlyAnExactReviewedUpgradeClearsIt() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var upgrade = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    upgrade = h.append(upgrade, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    upgrade = settle(h, upgrade, h.source.write(prepared, () -> {}).persistence().state());
    var restored =
        h.journal.beginRestore(
            UUID.randomUUID(), h.context, upgrade.point(), h.store.read(), () -> {});
    var target = h.journal.prepareWrite(restored, h.store.read());
    restored = h.append(restored, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    restored = settle(h, restored, h.source.write(target, () -> {}).persistence().state());
    assertEquals(1, upgrade.historyOrder());
    assertEquals(2, restored.historyOrder());
    var expectedHold = Optional.of(restored.point());
    var fresh = new Fixture(root);
    assertEquals(
        expectedHold, fresh.journal.restoreHold(fresh.journal.inventory(), fresh.store.read()));
    var reviewed = fresh.previewExisting();
    String original = Files.readString(fresh.store.binding().path());
    assertEquals(
        "migration.restore_hold",
        assertThrows(
                PolicyRefusal.class,
                () -> fresh.journal.begin(UUID.randomUUID(), fresh.context, reviewed, () -> {}))
            .report()
            .issues()
            .getFirst()
            .code());
    assertEquals(original, Files.readString(fresh.store.binding().path()));
    var explicit =
        fresh.journal.beginReviewed(
            UUID.randomUUID(), fresh.context, reviewed, expectedHold, () -> {});
    assertEquals(3, explicit.historyOrder());
    assertEquals(Optional.of(restored.operationId()), explicit.clearsRestoreHold());
    assertEquals(
        expectedHold, fresh.journal.restoreHold(fresh.journal.inventory(), fresh.store.read()));
    explicit =
        fresh.append(explicit, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    explicit =
        settle(fresh, explicit, fresh.source.write(reviewed, () -> {}).persistence().state());
    assertTrue(explicit.confirmedSourceRecorded());
    Files.writeString(
        fresh.store.binding().path(),
        original); // later external edit is not a new restore decision
    assertTrue(fresh.journal.restoreHold(fresh.journal.inventory(), fresh.store.read()).isEmpty());
    var again =
        fresh.journal.beginRestore(
            UUID.randomUUID(), fresh.context, upgrade.point(), fresh.store.read(), () -> {});
    var noOp = fresh.journal.prepareWrite(again, fresh.store.read());
    var unchanged = fresh.source.write(noOp, () -> {});
    assertEquals(OwnedFile.Persistence.UNCHANGED, unchanged.persistence().state());
    again = settle(fresh, again, unchanged.persistence().state());
    assertEquals(4, again.historyOrder());
    assertEquals(
        Optional.of(again.point()),
        fresh.journal.restoreHold(fresh.journal.inventory(), fresh.store.read()));
  }

  @Test
  void metadataOnlyNewRestoreHoldInvalidatesAnEarlierReviewedSelection() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var upgrade = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    upgrade = h.append(upgrade, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    upgrade = settle(h, upgrade, h.source.write(prepared, () -> {}).persistence().state());
    var first =
        h.journal.beginRestore(
            UUID.randomUUID(), h.context, upgrade.point(), h.store.read(), () -> {});
    var target = h.journal.prepareWrite(first, h.store.read());
    first = h.append(first, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    first = settle(h, first, h.source.write(target, () -> {}).persistence().state());
    var oldHold = Optional.of(first.point());
    var reviewed = h.previewExisting();
    var second =
        h.journal.beginRestore(
            UUID.randomUUID(), h.context, upgrade.point(), h.store.read(), () -> {});
    var same = h.journal.prepareWrite(second, h.store.read());
    second = settle(h, second, h.source.write(same, () -> {}).persistence().state());
    assertNotEquals(oldHold, Optional.of(second.point()));
    var requested = UUID.randomUUID();
    assertThrows(
        PolicyRefusal.class,
        () -> h.journal.beginReviewed(requested, h.context, reviewed, oldHold, () -> {}));
    assertFalse(Files.exists(h.directory(requested)));
    assertEquals(
        reviewed.original().text().orElseThrow(), Files.readString(h.store.binding().path()));
    assertEquals(3, h.journal.inventory().size());
  }

  @Test
  void ambiguousPersistedOperationOrderIsHeldWithoutTouchingSourceOrMaterials() throws Exception {
    var h = new Fixture(root);
    var firstTarget = h.preview();
    var first = h.journal.begin(UUID.randomUUID(), h.context, firstTarget, () -> {});
    first = h.append(first, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    first = settle(h, first, h.source.write(firstTarget, () -> {}).persistence().state());
    var secondTarget = h.preview();
    var second = h.journal.begin(UUID.randomUUID(), h.context, secondTarget, () -> {});
    second = h.append(second, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    second = settle(h, second, h.source.write(secondTarget, () -> {}).persistence().state());
    String source = Files.readString(h.store.binding().path());
    var directory = h.directory(second.operationId());
    String previous = null;
    for (int sequence = 0; sequence <= second.sequence(); sequence++) {
      var path =
          directory.resolve(
              sequence == 0
                  ? "intent.json"
                  : String.format(Locale.ROOT, "state-%03d.json", sequence));
      var json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
      json.addProperty("historyOrder", 1);
      if (previous != null) json.addProperty("previousHash", previous);
      byte[] bytes = json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
      Files.write(path, bytes);
      previous = RecoveryFiles.hash(bytes);
    }
    assertEquals(1, h.journal.read(second.operationId()).historyOrder());
    assertThrows(PolicyRefusal.class, h.journal::inventory);
    assertEquals(source, Files.readString(h.store.binding().path()));
    assertEquals(
        first.originalText(),
        Files.readString(h.directory(first.operationId()).resolve("original.bin")));
    assertEquals(second.targetText(), Files.readString(directory.resolve("target.bin")));
  }

  @Test
  void cancelledUnknownOutcomeCannotBeRetiredMerelyBecauseEntryMarkersAreAbsent() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var entry = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    entry =
        h.append(
            entry,
            MigrationPhase.HELD,
            Optional.of(OwnedFile.Persistence.UNKNOWN),
            Optional.of(CommitReceipt.Application.UNAVAILABLE));
    entry = h.append(entry, MigrationPhase.CANCELLED, entry.persistence(), entry.application());
    assertFalse(entry.writeEntered());
    assertFalse(entry.publicationMayHaveEntered());
    assertFalse(entry.settled());
    assertEquals(Optional.of(OwnedFile.Persistence.UNKNOWN), entry.persistence());
  }

  @Test
  void recordedSourceChangeCannotBeRetiredFromAbsenceOfAPublicationMarker() throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var entry = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    h.source.write(prepared, () -> {});
    entry =
        h.append(
            entry,
            MigrationPhase.SOURCE_CONFIRMED,
            Optional.of(OwnedFile.Persistence.SAVED),
            Optional.empty());
    entry = h.append(entry, MigrationPhase.CANCELLED, entry.persistence(), entry.application());
    assertTrue(entry.confirmedSourceRecorded());
    assertFalse(entry.writeEntered());
    assertFalse(entry.publicationMayHaveEntered());
    assertFalse(entry.settled());
  }

  @Test
  void actualPreEntryRefusalCanSettleCancellationAfterTheConservativeWriteMarker()
      throws Exception {
    var h = new Fixture(root);
    var prepared = h.preview();
    var entry = h.journal.begin(UUID.randomUUID(), h.context, prepared, () -> {});
    entry = h.append(entry, MigrationPhase.WRITE_ENTERED, Optional.empty(), Optional.empty());
    entry =
        h.append(
            entry,
            MigrationPhase.CANCELLED,
            Optional.of(OwnedFile.Persistence.REFUSED),
            Optional.of(CommitReceipt.Application.NOT_ATTEMPTED));
    assertEquals(
        prepared.original().text().orElseThrow(), Files.readString(h.store.binding().path()));
    assertTrue(entry.writeEntered());
    assertFalse(entry.confirmedSourceRecorded());
    assertTrue(entry.settled());
  }
}
