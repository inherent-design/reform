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
}
