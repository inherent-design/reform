package design.inherent.reform.storage;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.value.ValueTypes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Real local recovery-file behavior, not journal semantics or crash/publication qualification. */
class RecoveryFilesTest {
  @TempDir Path root;
  private static final Schema<Integer> SCHEMA =
      Schema.of(DocumentId.parse("test:settings"), 2, ValueTypes.integer(0, 100), () -> 1);
  private static final SchemaHistory<Integer> HISTORY =
      SchemaHistory.current(SCHEMA, DocumentId.parse("test:history"), 1).build();
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);
  private static final MigrationOptions OPTIONS = MigrationOptions.reviewed();

  private VersionedSource<Integer> source() {
    var store =
        new JsonStore<>(
            SCHEMA,
            new OwnedFile(StorageBinding.relative(root, "settings.json"), 8192),
            JsonStore.Format.NEW_ENVELOPE,
            JSON,
            DraftLimits.CONFIGURATION);
    return VersionedSource.bind(store, HISTORY, SchemaSourceFormat.envelope());
  }

  private VersionedSource.Prepared<Integer> prepared(VersionedSource<Integer> source)
      throws Exception {
    Files.writeString(source.binding().path(), "{\"schemaVersion\":2,\"values\":1}");
    var target =
        DraftTree.from(SCHEMA.type(), 2, DraftLimits.CONFIGURATION)
            .inspect(SCHEMA, JSON)
            .candidate()
            .orElseThrow();
    return source.prepare(source.store().read(), target);
  }

  private Path operation(RecoveryFiles files, UUID id) {
    return root.resolve(".reform-recovery").resolve(files.sourceKey()).resolve(id.toString());
  }

  @Test
  void constructionInventoryAndCapacityChecksNeverCreateRecoveryPaths() throws Exception {
    var source = source();
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    assertEquals(List.of(), files.operations());
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
    assertEquals(64, files.sourceKey().length());
    assertEquals(
        files.sourceKey(), new RecoveryFiles(source, "live-settings", OPTIONS).sourceKey());
    assertNotEquals(
        files.sourceKey(), new RecoveryFiles(source, "startup-choices", OPTIONS).sourceKey());
    assertThrows(
        IllegalArgumentException.class, () -> new RecoveryFiles(source, "invented role", OPTIONS));
    assertTrue(files.reserve(0, 0, 0, 100, 200) > 300);
    assertThrows(PolicyRefusal.class, () -> files.reserve(0, 0, 1, 100, 200));
    assertThrows(PolicyRefusal.class, () -> files.reserve(0, 8, 0, 100, 200));
    var small =
        new RecoveryFiles(
            source,
            "live-settings",
            new MigrationOptions(
                MigrationPolicy.REQUIRE_CONFIRMATION,
                MigrationLimits.standard(),
                new RecoveryRetention(1, 1024)));
    assertThrows(PolicyRefusal.class, () -> small.reserve(0, 0, 0, 100, 200));
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
  }

  @Test
  void materialAndMetadataAreForcedImmutableAndKeepTheActualSourceUnchanged() throws Exception {
    var source = source();
    var prepared = prepared(source);
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    var id = UUID.randomUUID();
    var original = Files.readAllBytes(source.binding().path());
    var sourcePermissions =
        Files.getFileAttributeView(source.binding().path(), PosixFileAttributeView.class);
    if (sourcePermissions != null)
      Files.setPosixFilePermissions(
          source.binding().path(), PosixFilePermissions.fromString("rw-r-----"));
    var confidentiality = files.confidentiality();
    files.reserve(
        0, 0, 0, original.length, prepared.targetText().getBytes(StandardCharsets.UTF_8).length);
    files.writeMaterial(id, prepared, confidentiality, () -> {});
    byte[] metadata = "{\"journalVersion\":1}".getBytes(StandardCharsets.UTF_8);
    files.writeMetadata(id, 0, metadata, confidentiality, () -> {});
    files.writeMetadata(id, 1, metadata, confidentiality, () -> {});
    assertArrayEquals(original, Files.readAllBytes(source.binding().path()));
    assertArrayEquals(original, files.readMaterial(id, false));
    assertEquals(
        prepared.targetText(), new String(files.readMaterial(id, true), StandardCharsets.UTF_8));
    assertEquals(
        Set.of("original.bin", "target.bin", "intent.json", "state-001.json"), files.entries(id));
    assertEquals(List.of(id), files.operations());
    var copy = files.readMetadata(id, 0);
    copy[0] = 0;
    assertArrayEquals(metadata, files.readMetadata(id, 0));
    var directory = operation(files, id);
    if (sourcePermissions != null) {
      assertEquals(
          Files.getPosixFilePermissions(source.binding().path()),
          Files.getPosixFilePermissions(directory.resolve("original.bin")));
      var originalAttrs = sourcePermissions.readAttributes();
      var backupAttrs =
          Files.readAttributes(directory.resolve("original.bin"), PosixFileAttributes.class);
      assertEquals(originalAttrs.owner(), backupAttrs.owner());
      assertEquals(originalAttrs.group(), backupAttrs.group());
      assertEquals(
          PosixFilePermissions.fromString("rwx------"), Files.getPosixFilePermissions(directory));
      assertEquals(
          PosixFilePermissions.fromString("rw-------"),
          Files.getPosixFilePermissions(directory.resolve("intent.json")));
    } else {
      var expected =
          Files.getFileAttributeView(source.binding().path(), AclFileAttributeView.class).getAcl();
      assertEquals(
          expected,
          Files.getFileAttributeView(directory.resolve("original.bin"), AclFileAttributeView.class)
              .getAcl());
    }
    // Exact publication retries do not rewrite existing files or leave temporary copies.
    var key =
        Files.readAttributes(directory.resolve("intent.json"), BasicFileAttributes.class).fileKey();
    files.writeMetadata(id, 0, metadata, confidentiality, () -> {});
    assertEquals(
        key,
        Files.readAttributes(directory.resolve("intent.json"), BasicFileAttributes.class)
            .fileKey());
    assertEquals(4, files.entries(id).size());
    assertThrows(
        IOException.class,
        () ->
            files.writeMetadata(
                id, 0, "different".getBytes(StandardCharsets.UTF_8), confidentiality, () -> {}));
    assertArrayEquals(metadata, files.readMetadata(id, 0));
  }

  @Test
  void cancellationBeforePublicationRetainsPartialMaterialAndNeverTouchesTheSource()
      throws Exception {
    var source = source();
    prepared(source);
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    var id = UUID.randomUUID();
    var original = Files.readAllBytes(source.binding().path());
    var confidentiality = files.confidentiality();
    assertThrows(
        PolicyRefusal.class,
        () ->
            files.writeMetadata(
                id,
                0,
                new byte[] {1},
                confidentiality,
                () -> {
                  throw new PolicyRefusal(
                      "operation.cancelled", "Cancelled before recovery creation");
                }));
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
    Runnable stopAfterTemporary =
        () -> {
          var path = operation(files, id);
          if (Files.isDirectory(path)) {
            try (var entries = Files.newDirectoryStream(path, "*.pending")) {
              if (entries.iterator().hasNext())
                throw new PolicyRefusal(
                    "operation.cancelled", "Stopped before recovery publication");
            } catch (IOException failed) {
              throw new AssertionError(failed);
            }
          }
        };
    assertThrows(
        PolicyRefusal.class,
        () -> files.writeMetadata(id, 0, new byte[] {1, 2}, confidentiality, stopAfterTemporary));
    assertArrayEquals(original, Files.readAllBytes(source.binding().path()));
    assertFalse(Files.exists(operation(files, id).resolve("intent.json")));
    try (var entries = Files.newDirectoryStream(operation(files, id), "*.pending")) {
      var partial = entries.iterator().next();
      assertArrayEquals(new byte[] {1, 2}, Files.readAllBytes(partial));
    }
    assertThrows(IOException.class, () -> files.entries(id));
  }

  @Test
  void foreignPreparationsAndOutOfBoundsMetadataRefuseBeforeCreatingDirectories() throws Exception {
    var source = source();
    var prepared = prepared(source);
    var other = VersionedSource.bind(source.store(), HISTORY, SchemaSourceFormat.envelope());
    var files = new RecoveryFiles(other, "live-settings", OPTIONS);
    var id = UUID.randomUUID();
    var confidentiality = files.confidentiality();
    assertThrows(
        PolicyRefusal.class, () -> files.writeMaterial(id, prepared, confidentiality, () -> {}));
    assertThrows(
        PolicyRefusal.class,
        () -> files.writeMetadata(id, 33, new byte[] {1}, confidentiality, () -> {}));
    assertThrows(
        PolicyRefusal.class,
        () -> files.writeMetadata(id, 0, new byte[65537], confidentiality, () -> {}));
    assertThrows(
        PolicyRefusal.class,
        () -> files.writeMetadata(id, 0, new byte[0], confidentiality, () -> {}));
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
  }

  @Test
  void symlinkedRecoveryAncestorCannotRedirectMaterial() throws Exception {
    var source = source();
    var prepared = prepared(source);
    var outside = Files.createDirectory(root.resolve("outside"));
    Files.createSymbolicLink(root.resolve(".reform-recovery"), outside);
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    var id = UUID.randomUUID();
    assertThrows(
        IOException.class,
        () -> files.writeMaterial(id, prepared, files.confidentiality(), () -> {}));
    try (var children = Files.list(outside)) {
      assertEquals(0, children.count());
    }
  }

  @Test
  void recoveryRootCannotExceedTheOriginalSourceDirectoryAdmission() throws Exception {
    var store =
        new JsonStore<>(
            SCHEMA,
            new OwnedFile(StorageBinding.relative(root, "settings.json"), 8192, 1),
            JsonStore.Format.NEW_ENVELOPE,
            JSON,
            DraftLimits.CONFIGURATION);
    var source = VersionedSource.bind(store, HISTORY, SchemaSourceFormat.envelope());
    var prepared = prepared(source);
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    var failed =
        assertThrows(
            PolicyRefusal.class,
            () ->
                files.writeMaterial(
                    UUID.randomUUID(), prepared, files.confidentiality(), () -> {}));
    assertEquals("migration.capacity", failed.report().issues().getFirst().code());
    assertFalse(Files.exists(root.resolve(".reform-recovery")));
    assertEquals("{\"schemaVersion\":2,\"values\":1}", Files.readString(store.binding().path()));
    assertEquals(TextStore.State.READY, store.read().state());
  }

  @Test
  void unknownOrNonregularMembershipIsHeldAndNotRemoved() throws Exception {
    var source = source();
    var prepared = prepared(source);
    var files = new RecoveryFiles(source, "live-settings", OPTIONS);
    var id = UUID.randomUUID();
    files.writeMaterial(id, prepared, files.confidentiality(), () -> {});
    var unknown = operation(files, id).resolve("other.json");
    Files.writeString(unknown, "retained");
    assertThrows(IOException.class, () -> files.entries(id));
    assertEquals("retained", Files.readString(unknown));
    var foreign = operation(files, id).getParent().resolve("unknown-operation");
    Files.createDirectory(foreign);
    assertThrows(IOException.class, files::operations);
    assertTrue(Files.isDirectory(foreign));
  }
}
