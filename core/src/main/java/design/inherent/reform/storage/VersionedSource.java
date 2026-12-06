package design.inherent.reform.storage;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.definition.SchemaHistory;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.migration.SourceSchemaState;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.JsonInputException;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

/** Pure binding of one actual source and its explicit history/format; no new owner or writer. */
public final class VersionedSource<T> {
  private final TextStore<T> store;
  private final SchemaHistory<T> history;
  private final SchemaSourceFormat format;
  private final DocumentId formatId;
  private final int formatRevision;

  private VersionedSource(TextStore<T> store, SchemaHistory<T> history, SchemaSourceFormat format) {
    this.store = Objects.requireNonNull(store);
    this.history = Objects.requireNonNull(history);
    this.format = Objects.requireNonNull(format);
    if (store.schema() != history.current())
      throw new IllegalArgumentException("The source must use the history's exact current schema");
    formatId = Objects.requireNonNull(format.id());
    formatRevision = format.revision();
    if (formatRevision < 1) throw new IllegalArgumentException("Format revisions must be positive");
  }

  public static <T> VersionedSource<T> bind(
      TextStore<T> store, SchemaHistory<T> history, SchemaSourceFormat format) {
    return new VersionedSource<>(store, history, format);
  }

  public Schema<T> schema() {
    return history.current();
  }

  public SchemaHistory<T> history() {
    return history;
  }

  public StorageBinding binding() {
    return store.binding();
  }

  /** Advanced access to the unchanged store, not a grant of source ownership or permission. */
  public TextStore<T> store() {
    return store;
  }

  public DocumentId formatId() {
    return formatId;
  }

  public int formatRevision() {
    return formatRevision;
  }

  /** Re-admit the adapter's returned representation under this store's actual finite limits. */
  public SourceSchemaValue select(String exactSource) throws JsonInputException {
    Objects.requireNonNull(exactSource);
    if (!formatId.equals(format.id()) || formatRevision != format.revision())
      throw new PolicyRefusal("migration.format_changed", "The source format declaration changed.");
    if (!StandardCharsets.UTF_8.newEncoder().canEncode(exactSource))
      throw new JsonInputException("json.encoding", "$", "The source is not valid Unicode");
    if (exactSource.length() > store.valueLimits().maximumBytes()
        || exactSource.getBytes(StandardCharsets.UTF_8).length > store.valueLimits().maximumBytes())
      throw new JsonInputException("json.bytes", "$", "The source exceeds its byte limit");
    var selected = Objects.requireNonNull(format.inspect(exactSource, store.valueLimits()));
    if (!formatId.equals(format.id()) || formatRevision != format.revision())
      throw new PolicyRefusal("migration.format_changed", "The source format declaration changed.");
    return new SourceSchemaValue(
        selected.schemaVersion(),
        JsonInput.read(selected.parsed().source(), store.valueLimits()),
        selected.values());
  }

  /**
   * Pure source classification, with no read, initialization, default creation, or transformation.
   */
  public SchemaHistory.Classification classify(String exactSource) {
    final SourceSchemaValue selected;
    try {
      selected = select(exactSource);
    } catch (JsonInputException invalid) {
      return new SchemaHistory.Classification(
          SourceSchemaState.INVALID,
          OptionalInt.empty(),
          failure(invalid.code(), invalid.getMessage(), true));
    } catch (PolicyRefusal refused) {
      return new SchemaHistory.Classification(
          SourceSchemaState.UNAVAILABLE, OptionalInt.empty(), refused.report());
    } catch (RuntimeException unavailable) {
      return new SchemaHistory.Classification(
          SourceSchemaState.UNAVAILABLE,
          OptionalInt.empty(),
          failure(
              "migration.format_unavailable", "The source format could not be inspected.", false));
    }
    if (selected.schemaVersion().isEmpty())
      return new SchemaHistory.Classification(
          SourceSchemaState.UNVERSIONED,
          OptionalInt.empty(),
          failure("migration.unversioned", "The source has no declared schema version.", true));
    int version = selected.schemaVersion().getAsInt();
    var historical = history.schemaAt(version);
    if (historical.isEmpty())
      return new SchemaHistory.Classification(
          version > schema().schemaVersion()
              ? SourceSchemaState.TOO_NEW
              : SourceSchemaState.UNSUPPORTED,
          OptionalInt.of(version),
          failure(
              "migration.unsupported_version",
              "The source has no declared migration route.",
              true));
    try {
      var draft =
          DraftTree.fromParsed(
              historical.orElseThrow().type(),
              selected.parsed(),
              selected.values(),
              store.draftLimits());
      return history.classify(version, draft, store.valueLimits());
    } catch (RuntimeException refused) {
      return new SchemaHistory.Classification(
          SourceSchemaState.INVALID,
          OptionalInt.of(version),
          failure("migration.draft_limit", "The historical draft could not be admitted.", false));
    }
  }

  private static ValidationReport failure(String code, String message, boolean complete) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, message)), complete);
  }
}
