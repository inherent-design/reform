package design.inherent.reform.storage;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.serialization.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VersionedSourceTest {
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);
  private static final DraftLimits DRAFT = DraftLimits.CONFIGURATION;
  private static final DocumentId ID = DocumentId.parse("test:number");
  private static final Schema<Integer> OLD = Schema.of(ID, 1, ValueTypes.integer(0, 100), () -> 4);
  private static final Schema<Integer> CURRENT =
      Schema.of(ID, 3, ValueTypes.integer(0, 100), () -> 8);
  private static final SchemaHistory<Integer> HISTORY =
      SchemaHistory.current(CURRENT, DocumentId.parse("test:number-history"), 1)
          .stepValues(OLD, CURRENT, DocumentId.parse("test:convert"), 1, n -> n * 2)
          .build();
  @TempDir Path root;

  private TextStore<Integer> json() {
    return new JsonStore<>(
        CURRENT,
        new OwnedFile(StorageBinding.relative(root, "nested", "number.json"), 8192),
        JsonStore.Format.NEW_ENVELOPE,
        JSON,
        DRAFT);
  }

  @Test
  void constructionAndClassificationNeverCreateSourcesOrRunTransforms() throws Exception {
    var store = json();
    var source = VersionedSource.bind(store, HISTORY, SchemaSourceFormat.envelope());
    assertSame(store, source.store());
    assertSame(CURRENT, source.schema());
    assertSame(HISTORY, source.history());
    assertEquals(store.binding(), source.binding());
    assertEquals(
        SourceSchemaState.UPGRADE_AVAILABLE,
        source.classify("{\"schemaVersion\":1,\"values\":4}").state());
    assertEquals(
        SourceSchemaState.CURRENT, source.classify("{\"schemaVersion\":3,\"values\":4}").state());
    assertEquals(
        SourceSchemaState.INVALID, source.classify("{\"schemaVersion\":1,\"values\":101}").state());
    assertEquals(SourceSchemaState.INVALID, source.classify("{\"values\":4}").state());
    assertEquals(
        SourceSchemaState.TOO_NEW, source.classify("{\"schemaVersion\":4,\"values\":4}").state());
    assertEquals(
        SourceSchemaState.UNSUPPORTED,
        source.classify("{\"schemaVersion\":2,\"values\":4}").state());
    assertFalse(Files.exists(store.binding().path().getParent()));
    try (var files = Files.list(root)) {
      assertEquals(0, files.count());
    }
    assertEquals(TextStore.State.MISSING, store.read().state());
    assertFalse(Files.exists(store.binding().path().getParent()));
  }

  @Test
  void identicalIdsDoNotReplaceExactStoreSchemaOrFormatRevision() {
    var equalId = Schema.of(ID, 3, CURRENT.type(), CURRENT::defaults);
    var history = SchemaHistory.current(equalId, DocumentId.parse("test:other"), 1).build();
    assertThrows(
        IllegalArgumentException.class,
        () -> VersionedSource.bind(json(), history, SchemaSourceFormat.envelope()));
    assertThrows(
        IllegalArgumentException.class,
        () -> VersionedSource.bind(json(), HISTORY, format(0, false)));
    var revision = new AtomicInteger(1);
    var mutable =
        new SchemaSourceFormat() {
          public DocumentId id() {
            return DocumentId.parse("test:mutable");
          }

          public int revision() {
            return revision.get();
          }

          public SourceSchemaValue inspect(String source, JsonLimits limits)
              throws JsonInputException {
            return SchemaSourceFormat.envelope().inspect(source, limits);
          }
        };
    var bound = VersionedSource.bind(json(), HISTORY, mutable);
    revision.set(2);
    assertEquals(
        SourceSchemaState.UNAVAILABLE,
        bound.classify("{\"schemaVersion\":3,\"values\":4}").state());
  }

  @Test
  void unversionedAdapterIsExplicitAndInvalidSelectionsAreNotGuessed() throws Exception {
    var unversioned = VersionedSource.bind(json(), HISTORY, format(1, true));
    assertEquals(SourceSchemaState.UNVERSIONED, unversioned.classify("4").state());
    var parsed = JsonInput.read("{\"value\":null}", JSON);
    assertThrows(
        IllegalArgumentException.class,
        () -> new SourceSchemaValue(OptionalInt.of(0), parsed, SourcePath.ROOT));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new SourceSchemaValue(OptionalInt.of(1), parsed, SourcePath.ROOT.property("missing")));
    assertThrows(
        IllegalArgumentException.class,
        () -> new SourceSchemaValue(OptionalInt.of(1), parsed, SourcePath.ROOT.key("value")));
    assertNotNull(
        new SourceSchemaValue(OptionalInt.of(1), parsed, SourcePath.ROOT.property("value")));
  }

  @Test
  void adapterRepresentationsAndUnicodeAreReadmittedUnderOriginalLimits() {
    var dishonest =
        new SchemaSourceFormat() {
          public DocumentId id() {
            return DocumentId.parse("test:too-large");
          }

          public int revision() {
            return 1;
          }

          public SourceSchemaValue inspect(String source, JsonLimits ignored)
              throws JsonInputException {
            return new SourceSchemaValue(
                OptionalInt.of(3),
                JsonInput.read(
                    "[" + "0,".repeat(2000) + "0]",
                    new JsonLimits(10000, 32, 10000, 1024, 64, 4096)),
                SourcePath.ROOT);
          }
        };
    var bound = VersionedSource.bind(json(), HISTORY, dishonest);
    assertEquals("json.nodes", bound.classify("4").report().issues().getFirst().code());
    assertEquals("json.encoding", bound.classify("\uD800").report().issues().getFirst().code());
    assertEquals(
        "json.bytes", bound.classify(" ".repeat(8193)).report().issues().getFirst().code());
  }

  @Test
  void explicitExistingTextSelectorRetainsOriginalEncoderAndConditionalWriter() throws Exception {
    var format = new ExistingText();
    var path = root.resolve("owned.txt");
    var store =
        new TextStore<Integer>(
            CURRENT,
            new OwnedFile(StorageBinding.relative(root, "owned.txt"), 8192),
            JSON,
            DRAFT,
            "test-versioned-text",
            "Explicit versioned text") {
          @Override
          protected DraftTree decode(String text) {
            try {
              var selected = format.inspect(text, JSON);
              if (selected.schemaVersion().getAsInt() != CURRENT.schemaVersion())
                throw new IllegalArgumentException("Historical version");
              return DraftTree.fromParsed(
                  CURRENT.type(), selected.parsed(), selected.values(), DRAFT);
            } catch (JsonInputException invalid) {
              throw new IllegalArgumentException(invalid);
            }
          }

          @Override
          protected String encode(Read<Integer> baseline, Candidate<Integer> candidate) {
            return "version=3\nvalue=" + candidate.authoredJson() + "\n";
          }

          @Override
          protected void validateEncoded(String text) throws JsonInputException {
            format.inspect(text, JSON);
          }
        };
    var source = VersionedSource.bind(store, HISTORY, format);
    Files.writeString(path, "version=1\nvalue=5\n");
    var before = Files.readAllBytes(path);
    assertEquals(TextStore.State.UNAVAILABLE, store.read().state()); // no invented current editor
    assertEquals(
        SourceSchemaState.UPGRADE_AVAILABLE, source.classify(Files.readString(path)).state());
    var selected = source.select(Files.readString(path));
    var historical = DraftTree.fromParsed(OLD.type(), selected.parsed(), selected.values(), DRAFT);
    var target = HISTORY.upgrade(1, historical, JSON, DRAFT, () -> {});
    assertEquals(10, target.value());
    assertArrayEquals(before, Files.readAllBytes(path));
    var written = store.write(store.prepareWrite(store.read(), target.draft()), () -> {});
    assertEquals(OwnedFile.Persistence.SAVED, written.persistence().state());
    assertEquals("version=3\nvalue=10\n", Files.readString(path));
    assertEquals(SourceSchemaState.CURRENT, source.classify(Files.readString(path)).state());
  }

  @Test
  void policiesAreExplicitAndRetentionCannotDisableFiniteAdmission() {
    assertEquals(MigrationPolicy.REQUIRE_CONFIRMATION, MigrationOptions.reviewed().policy());
    assertEquals(MigrationPolicy.AUTO_DECLARED, MigrationOptions.automatic().policy());
    assertThrows(
        NullPointerException.class,
        () -> new MigrationOptions(null, MigrationLimits.standard(), RecoveryRetention.standard()));
    assertThrows(IllegalArgumentException.class, () -> new RecoveryRetention(9, 1024));
    assertThrows(
        IllegalArgumentException.class, () -> new RecoveryRetention(1, 8L * 1024 * 1024 + 1));
    assertThrows(IllegalArgumentException.class, () -> new RecoveryRetention(1, 0));
  }

  private static SchemaSourceFormat format(int revision, boolean unversioned) {
    return new SchemaSourceFormat() {
      public DocumentId id() {
        return DocumentId.parse("test:bare");
      }

      public int revision() {
        return revision;
      }

      public SourceSchemaValue inspect(String source, JsonLimits limits) throws JsonInputException {
        return new SourceSchemaValue(
            unversioned ? OptionalInt.empty() : OptionalInt.of(3),
            JsonInput.read(source, limits),
            SourcePath.ROOT);
      }
    };
  }

  /**
   * This exact text grammar is owned by the fixture, not advertised as generic properties
   * migration.
   */
  private static final class ExistingText implements SchemaSourceFormat {
    public DocumentId id() {
      return DocumentId.parse("test:versioned-text");
    }

    public int revision() {
      return 1;
    }

    public SourceSchemaValue inspect(String text, JsonLimits limits) throws JsonInputException {
      var match =
          java.util.regex.Pattern.compile("version=([1-9][0-9]*)\\nvalue=(-?[0-9]+)\\n")
              .matcher(text);
      if (!match.matches())
        throw new JsonInputException("text.shape", "$", "Expected an explicit version and value");
      final int version;
      try {
        version = Integer.parseInt(match.group(1));
      } catch (NumberFormatException invalid) {
        throw new JsonInputException("text.version", "$", "Version exceeds its integer domain");
      }
      return new SourceSchemaValue(
          OptionalInt.of(version), JsonInput.read(match.group(2), limits), SourcePath.ROOT);
    }
  }
}
