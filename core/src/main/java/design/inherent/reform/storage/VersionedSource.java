package design.inherent.reform.storage;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.definition.SchemaHistory;
import design.inherent.reform.edit.Candidate;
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
  /** Exact admitted output, sealed to this binding and its original conditional writer. */
  public static final class Prepared<T> {
    private final VersionedSource<T> source;
    private final TextStore.Read<T> baseline;
    private final TextStore.PreparedWrite<T> output;
    private final Candidate<T> candidate;
    private final String text;

    private Prepared(
        VersionedSource<T> source,
        TextStore.Read<T> baseline,
        TextStore.PreparedWrite<T> output,
        Candidate<T> candidate,
        String text) {
      this.source = source;
      this.baseline = baseline;
      this.output = output;
      this.candidate = candidate;
      this.text = text;
    }

    public OwnedFile.Snapshot original() {
      return baseline.source();
    }

    public Candidate<T> candidate() {
      return candidate;
    }

    /** Private source data for the admitted recovery service, never a public diagnostic summary. */
    public String targetText() {
      return text;
    }
  }

  /** Exact output minted only from this source's verified recovery chain. Not write authority. */
  public static final class RecoveryPrepared<T> {
    private final VersionedSource<T> source;
    private final TextStore.PreparedWrite<T> output;
    private final java.util.UUID operation;

    private RecoveryPrepared(
        VersionedSource<T> source, TextStore.PreparedWrite<T> output, java.util.UUID operation) {
      this.source = source;
      this.output = output;
      this.operation = operation;
    }

    public java.util.UUID operationId() {
      return operation;
    }
  }

  RecoveryPrepared<T> prepareRecovery(
      TextStore.Read<T> baseline, String retainedText, java.util.UUID operation)
      throws java.io.IOException {
    return new RecoveryPrepared<>(this, store.prepareRecovery(baseline, retainedText), operation);
  }

  /** Original conditional writer; the owner must recheck actual WRITE and lifetime admission. */
  public TextStore.Write<T> write(RecoveryPrepared<T> prepared, Runnable currentLifetime) {
    if (Objects.requireNonNull(prepared).source != this)
      throw new PolicyRefusal("migration.foreign_plan", "Recovery belongs to another source.");
    return store.write(prepared.output, currentLifetime);
  }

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

  boolean owns(Prepared<?> prepared) {
    return prepared.source == this;
  }

  /**
   * Pure preparation through the original encoder, followed by independent format/schema/draft
   * readback. This creates no recovery material, file, publication, or confirmation authority.
   */
  public Prepared<T> prepare(TextStore.Read<T> baseline, Candidate<T> candidate) {
    Objects.requireNonNull(baseline);
    Objects.requireNonNull(candidate);
    var output = store.prepareRepresentation(baseline, candidate);
    var text = store.preparedText(output);
    final SourceSchemaValue selected;
    try {
      selected = select(text);
    } catch (JsonInputException invalid) {
      throw new PolicyRefusal(failure(invalid.code(), invalid.getMessage(), true));
    }
    if (selected.schemaVersion().isEmpty()
        || selected.schemaVersion().getAsInt() != schema().schemaVersion())
      throw new PolicyRefusal(
          "migration.target_version",
          "The encoded target does not select the current schema version.");
    var readback =
        DraftTree.fromParsed(
                schema().type(), selected.parsed(), selected.values(), store.draftLimits())
            .inspect(schema(), store.valueLimits());
    if (!readback.report().valid()) throw new PolicyRefusal(readback.report());
    var actual = readback.candidate().orElseThrow();
    var expectedDraft = new DraftTree(candidate.draft().root(), store.draftLimits());
    var actualDraft = new DraftTree(actual.draft().root(), store.draftLimits());
    if (!schema().type().equivalent(candidate.value(), actual.value())
        || !expectedDraft.sameValue(actualDraft))
      throw new PolicyRefusal(
          "migration.target_changed",
          "The encoded target does not retain the reviewed value and authored presence.");
    return new Prepared<>(this, baseline, output, actual, text);
  }

  /** The caller must perform fresh owner/WRITE admission before entering this original writer. */
  public TextStore.Write<T> write(Prepared<T> prepared, Runnable currentLifetime) {
    Objects.requireNonNull(prepared);
    if (prepared.source != this)
      throw new PolicyRefusal(
          "migration.foreign_plan", "The preparation belongs to another source binding.");
    if (!formatId.equals(format.id()) || formatRevision != format.revision())
      throw new PolicyRefusal("migration.format_changed", "The source format declaration changed.");
    return store.write(prepared.output, currentLifetime);
  }

  /** Re-admit the adapter's returned representation under this store's actual finite limits. */
  public SourceSchemaValue select(String exactSource) throws JsonInputException {
    Objects.requireNonNull(exactSource);
    if (!formatId.equals(format.id()) || formatRevision != format.revision())
      throw new PolicyRefusal("migration.format_changed", "The source format declaration changed.");
    if (!StandardCharsets.UTF_8.newEncoder().canEncode(exactSource))
      throw new JsonInputException("json.encoding", "$", "The source is not valid Unicode");
    if (exactSource.length() > store.sourceByteLimit()
        || exactSource.getBytes(StandardCharsets.UTF_8).length > store.sourceByteLimit())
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
              version > schema().schemaVersion()
                  ? "migration.too_new"
                  : "migration.unsupported_version",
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
          SourceSchemaState.UNAVAILABLE,
          OptionalInt.of(version),
          failure("migration.draft_limit", "The historical draft could not be admitted.", false));
    }
  }

  private static ValidationReport failure(String code, String message, boolean complete) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, message)), complete);
  }
}
