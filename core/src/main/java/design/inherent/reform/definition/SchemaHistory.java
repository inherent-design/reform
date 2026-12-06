package design.inherent.reform.definition;

import com.google.gson.JsonArray;
import design.inherent.reform.edit.Candidate;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.migration.MigrationLimits;
import design.inherent.reform.migration.MigrationStep;
import design.inherent.reform.migration.MigrationStepDescriptor;
import design.inherent.reform.migration.MigrationTransform;
import design.inherent.reform.migration.SourceSchemaState;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.JsonEnvelope;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.JsonInputException;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.serialization.SourcePath;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

/** Immutable historical declarations and pure transformation; never a source owner or writer. */
public final class SchemaHistory<T> {
  /** A pure schema observation. It carries no source revision, confirmation, or write authority. */
  public record Classification(
      SourceSchemaState state, OptionalInt observedVersion, ValidationReport report) {
    public Classification {
      Objects.requireNonNull(state);
      Objects.requireNonNull(observedVersion);
      Objects.requireNonNull(report);
      if (observedVersion.isPresent() && observedVersion.getAsInt() < 1)
        throw new IllegalArgumentException("Observed schema versions are positive");
    }
  }

  public static final class Builder<T> {
    private final Schema<T> current;
    private final DocumentId id;
    private final int revision;
    private final List<MigrationStep<?, ?>> steps = new ArrayList<>();
    private MigrationLimits limits = MigrationLimits.standard();

    private Builder(Schema<T> current, DocumentId id, int revision) {
      this.current = Objects.requireNonNull(current);
      this.id = Objects.requireNonNull(id);
      if (revision < 1)
        throw declaration("migration.history_revision", "The history revision must be positive.");
      this.revision = revision;
    }

    public <A, B> Builder<T> step(
        Schema<A> from,
        Schema<B> to,
        DocumentId id,
        int revision,
        MigrationTransform<A, B> transform) {
      return add(MigrationStep.drafts(from, to, id, revision, transform));
    }

    public <A, B> Builder<T> stepValues(
        Schema<A> from, Schema<B> to, DocumentId id, int revision, Function<A, B> transform) {
      return add(MigrationStep.values(from, to, id, revision, transform));
    }

    private Builder<T> add(MigrationStep<?, ?> step) {
      if (steps.size() >= 31)
        throw declaration(
            "migration.history_limit", "The history exceeds the supported step count.");
      steps.add(step);
      return this;
    }

    public Builder<T> limits(MigrationLimits limits) {
      this.limits = Objects.requireNonNull(limits);
      return this;
    }

    public SchemaHistory<T> build() {
      return new SchemaHistory<>(current, id, revision, List.copyOf(steps), limits);
    }
  }

  private final Schema<T> current;
  private final DocumentId id;
  private final int revision;
  private final Map<Integer, Schema<?>> schemas;
  private final Map<Integer, MigrationStep<?, ?>> edges;
  private final List<MigrationStepDescriptor> authoredSteps;
  private final Set<Integer> supportedVersions;
  private final MigrationLimits limits;
  private final String digest;

  private SchemaHistory(
      Schema<T> current,
      DocumentId id,
      int revision,
      List<MigrationStep<?, ?>> steps,
      MigrationLimits limits) {
    this.current = current;
    this.id = id;
    this.revision = revision;
    this.limits = limits;
    var schemaMap = new TreeMap<Integer, Schema<?>>();
    schemaMap.put(current.schemaVersion(), current);
    var edgeMap = new TreeMap<Integer, MigrationStep<?, ?>>();
    var ids = new HashSet<DocumentId>();
    for (var step : steps) {
      register(schemaMap, step.from());
      register(schemaMap, step.to());
      if (!ids.add(step.descriptor().id()))
        throw declaration("migration.duplicate_step", "Migration step identities must be unique.");
      if (edgeMap.putIfAbsent(step.from().schemaVersion(), step) != null)
        throw declaration(
            "migration.branch", "A stored version must have exactly one outgoing route.");
    }
    if (schemaMap.size() > limits.maximumVersions() || steps.size() > limits.maximumSteps())
      throw declaration(
          "migration.history_limit", "The history exceeds its declared version or step limit.");
    for (int version : schemaMap.keySet()) {
      int next = version;
      int count = 0;
      while (next != current.schemaVersion()) {
        var step = edgeMap.get(next);
        if (step == null)
          throw declaration(
              "migration.route_missing",
              "Every historical version needs a declared route to the current schema.");
        if (++count > limits.maximumSteps())
          throw declaration(
              "migration.history_limit", "The migration route exceeds its step limit.");
        next = step.to().schemaVersion();
      }
    }
    schemas = Collections.unmodifiableMap(schemaMap);
    edges = Collections.unmodifiableMap(edgeMap);
    supportedVersions = Collections.unmodifiableSet(new LinkedHashSet<>(schemaMap.keySet()));
    authoredSteps = steps.stream().map(MigrationStep::descriptor).toList();
    digest = digest();
  }

  private void register(Map<Integer, Schema<?>> schemas, Schema<?> schema) {
    if (!schema.id().equals(current.id()))
      throw declaration(
          "migration.foreign_document",
          "All historical schemas must retain the current document identity.");
    if (schema.schemaVersion() > current.schemaVersion())
      throw declaration(
          "migration.current_version", "The current schema must have the largest version.");
    var existing = schemas.putIfAbsent(schema.schemaVersion(), schema);
    if (existing != null && existing != schema)
      throw declaration(
          "migration.schema_identity", "A stored version must bind one exact schema object.");
  }

  private String digest() {
    var declaration = new JsonArray();
    declaration.add(current.id().toString());
    declaration.add(id.toString());
    declaration.add(revision);
    var versions = new JsonArray();
    schemas.keySet().forEach(versions::add);
    declaration.add(versions);
    var steps = new JsonArray();
    for (var step : edges.values()) {
      var tuple = new JsonArray();
      var descriptor = step.descriptor();
      tuple.add(descriptor.id().toString());
      tuple.add(descriptor.revision());
      tuple.add(descriptor.fromVersion());
      tuple.add(descriptor.toVersion());
      tuple.add(descriptor.kind().name());
      steps.add(tuple);
    }
    declaration.add(steps);
    byte[] bytes = declaration.toString().getBytes(StandardCharsets.UTF_8);
    if (bytes.length > limits.maximumMetadataBytes())
      throw declaration(
          "migration.metadata_limit", "The history declaration exceeds its metadata byte limit.");
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException unavailable) {
      throw new IllegalStateException("SHA-256 is required", unavailable);
    }
  }

  public static <T> Builder<T> current(Schema<T> current, DocumentId historyId, int revision) {
    return new Builder<>(current, historyId, revision);
  }

  public Schema<T> current() {
    return current;
  }

  public DocumentId id() {
    return id;
  }

  public int declarationRevision() {
    return revision;
  }

  public Set<Integer> supportedVersions() {
    return supportedVersions;
  }

  public String declarationDigest() {
    return digest;
  }

  public MigrationLimits limits() {
    return limits;
  }

  public List<MigrationStepDescriptor> steps() {
    return authoredSteps;
  }

  /** Exact traversal order for this observed version, distinct from authored display order. */
  public List<MigrationStepDescriptor> route(int observedVersion) {
    if (!schemas.containsKey(observedVersion))
      throw new PolicyRefusal(
          "migration.unsupported_version",
          "The observed schema version has no admitted migration route.");
    var result = new ArrayList<MigrationStepDescriptor>();
    int version = observedVersion;
    while (version != current.schemaVersion()) {
      var step = edges.get(version);
      result.add(step.descriptor());
      version = step.to().schemaVersion();
    }
    return List.copyOf(result);
  }

  public Optional<Schema<?>> schemaAt(int version) {
    return Optional.ofNullable(schemas.get(version));
  }

  /** Classify a strict owned envelope without invoking transformations or performing source IO. */
  public Classification classifyEnvelope(
      JsonInput.Parsed source, JsonLimits jsonLimits, DraftLimits draftLimits) {
    final int version;
    try {
      version = JsonEnvelope.schemaVersion(source);
    } catch (JsonInputException invalid) {
      return new Classification(
          SourceSchemaState.INVALID,
          OptionalInt.empty(),
          report(invalid.code(), invalid.getMessage(), true));
    }
    var unsupported = unsupported(version);
    if (unsupported.isPresent()) return unsupported.orElseThrow();
    final DraftTree draft;
    try {
      draft =
          DraftTree.fromParsed(
              schemas.get(version).type(), source, SourcePath.ROOT.property("values"), draftLimits);
    } catch (RuntimeException refused) {
      return new Classification(
          SourceSchemaState.UNAVAILABLE,
          OptionalInt.of(version),
          report("migration.draft_limit", "The source draft could not be admitted.", false));
    }
    return classify(version, draft, jsonLimits);
  }

  /**
   * A format adapter supplies a positively observed version and its actual authored value draft.
   */
  public Classification classify(int version, DraftTree draft, JsonLimits jsonLimits) {
    if (version < 1) throw new IllegalArgumentException("A recognized version must be positive");
    var unsupported = unsupported(version);
    if (unsupported.isPresent()) return unsupported.orElseThrow();
    var inspection = Objects.requireNonNull(draft).inspect(schemas.get(version), jsonLimits);
    var report = bounded(inspection.report());
    return new Classification(
        report.valid()
            ? version == current.schemaVersion()
                ? SourceSchemaState.CURRENT
                : SourceSchemaState.UPGRADE_AVAILABLE
            : report.complete() ? SourceSchemaState.INVALID : SourceSchemaState.UNAVAILABLE,
        OptionalInt.of(version),
        report);
  }

  private Optional<Classification> unsupported(int version) {
    if (schemas.containsKey(version)) return Optional.empty();
    return Optional.of(
        new Classification(
            version > current.schemaVersion()
                ? SourceSchemaState.TOO_NEW
                : SourceSchemaState.UNSUPPORTED,
            OptionalInt.of(version),
            report(
                version > current.schemaVersion()
                    ? "migration.too_new"
                    : "migration.unsupported_version",
                "The observed schema version has no admitted migration route.",
                true)));
  }

  /**
   * Run the exact declared route over an already selected value draft. The caller owns worker,
   * cancellation, source observation, and all later persistence admission.
   */
  public Candidate<T> upgrade(
      int observedVersion,
      DraftTree draft,
      JsonLimits jsonLimits,
      DraftLimits draftLimits,
      Runnable checkCurrent) {
    Objects.requireNonNull(jsonLimits);
    Objects.requireNonNull(draftLimits);
    Objects.requireNonNull(checkCurrent).run();
    var schema =
        schemaAt(observedVersion)
            .orElseThrow(
                () ->
                    new PolicyRefusal(
                        "migration.unsupported_version",
                        "The observed schema version has no admitted migration route."));
    var inspection =
        new DraftTree(Objects.requireNonNull(draft).root(), draftLimits)
            .inspect(schema, jsonLimits);
    var report = bounded(inspection.report());
    if (!report.valid()) throw new PolicyRefusal(report);
    Candidate<?> candidate = inspection.candidate().orElseThrow();
    while (candidate.schema() != current) {
      checkCurrent.run();
      candidate =
          apply(edges.get(candidate.schema().schemaVersion()), candidate, jsonLimits, draftLimits);
      checkCurrent.run();
    }
    checkCurrent.run();
    return currentCandidate(candidate);
  }

  private <A, B> Candidate<B> apply(
      MigrationStep<A, B> step,
      Candidate<?> candidate,
      JsonLimits jsonLimits,
      DraftLimits draftLimits) {
    if (step == null || candidate.schema() != step.from())
      throw new PolicyRefusal(
          "migration.foreign_input", "The candidate does not belong to the declared route.");
    return step.apply(checkedInput(step, candidate), jsonLimits, draftLimits, limits);
  }

  @SuppressWarnings("unchecked") // The exact Schema<A> identity seals the actual Candidate<A>.
  private static <A> Candidate<A> checkedInput(MigrationStep<A, ?> step, Candidate<?> candidate) {
    if (candidate.schema() != step.from()) throw new IllegalArgumentException("Foreign schema");
    return (Candidate<A>) candidate;
  }

  @SuppressWarnings(
      "unchecked") // The complete candidate was minted for the exact current Schema<T>.
  private Candidate<T> currentCandidate(Candidate<?> candidate) {
    if (candidate.schema() != current) throw new IllegalArgumentException("Foreign schema");
    return (Candidate<T>) candidate;
  }

  private ValidationReport bounded(ValidationReport report) {
    return report.issues().size() <= limits.maximumDiagnostics()
        ? report
        : report(
            "migration.diagnostic_limit",
            "Migration diagnostics exceed their admission limit.",
            false);
  }

  private static ValidationReport report(String code, String message, boolean complete) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, message)), complete);
  }

  private static SchemaException declaration(String code, String message) {
    return new SchemaException(code, message);
  }
}
