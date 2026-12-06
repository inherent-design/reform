package design.inherent.reform.storage;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.edit.Candidate;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SourceCanonicalizationTest {
  enum Mode {
    AUTO,
    OFF
  }

  private static final Schema<Mode> SCHEMA =
      Schema.of(
          DocumentId.parse("test:mode"), 1, ValueTypes.enumeration(Mode.class), () -> Mode.AUTO);
  @TempDir Path root;

  private TextStore<Mode> source(String name, boolean canonicalize) {
    return new TextStore<Mode>(
        SCHEMA,
        new OwnedFile(StorageBinding.relative(root, name), 1024),
        new JsonLimits(1024, 16, 32, 256, 32, 32),
        DraftLimits.CONFIGURATION,
        "test",
        "Legacy mode") {
      @Override
      protected DraftTree decode(String text) {
        return DraftTree.from(
            SCHEMA.type(),
            text.equals("ON") ? Mode.AUTO : Mode.valueOf(text),
            DraftLimits.CONFIGURATION);
      }

      @Override
      protected String encode(Read<Mode> baseline, Candidate<Mode> candidate) {
        return candidate.value().name();
      }

      @Override
      protected void validateEncoded(String text) {
        Mode.valueOf(text);
      }

      @Override
      protected boolean preserveUnchangedSource(Read<Mode> baseline, Candidate<Mode> candidate) {
        return !canonicalize || !baseline.source().text().orElseThrow().equals("ON");
      }
    };
  }

  @Test
  void explicitUnchangedSaveCanonicalizesOnlyTheRecognizedLegacyRepresentation() throws Exception {
    var store = source("legacy.txt", true);
    Files.writeString(root.resolve("legacy.txt"), "ON");
    var before = store.read();
    assertEquals(Mode.AUTO, before.candidate().orElseThrow().value());
    assertEquals("ON", Files.readString(root.resolve("legacy.txt")));
    store.initializeDefaultsIfMissing();
    assertEquals("ON", Files.readString(root.resolve("legacy.txt")));
    var result = store.write(store.prepareWrite(before, before.draft().orElseThrow()), () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, result.persistence().state());
    assertEquals("AUTO", Files.readString(root.resolve("legacy.txt")));
    var after = store.read();
    assertEquals(
        OwnedFile.Persistence.UNCHANGED,
        store
            .write(store.prepareWrite(after, after.draft().orElseThrow()), () -> {})
            .persistence()
            .state());
  }

  @Test
  void defaultPreservationAndExternalEditGuardRemainAuthoritative() throws Exception {
    var store = source("preserved.txt", false);
    Files.writeString(root.resolve("preserved.txt"), "ON");
    var before = store.read();
    assertEquals(
        OwnedFile.Persistence.UNCHANGED,
        store
            .write(store.prepareWrite(before, before.draft().orElseThrow()), () -> {})
            .persistence()
            .state());
    assertEquals("ON", Files.readString(root.resolve("preserved.txt")));
    var canonical = source("conditional.txt", true);
    Files.writeString(root.resolve("conditional.txt"), "ON");
    var old = canonical.read();
    var prepared = canonical.prepareWrite(old, old.draft().orElseThrow());
    Files.writeString(root.resolve("conditional.txt"), "OFF");
    assertEquals(
        OwnedFile.Persistence.REFUSED, canonical.write(prepared, () -> {}).persistence().state());
    assertEquals("OFF", Files.readString(root.resolve("conditional.txt")));
  }
}
