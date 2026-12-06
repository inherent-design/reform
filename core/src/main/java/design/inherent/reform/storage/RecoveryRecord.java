package design.inherent.reform.storage;

import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.*;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueTypes;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Strict private journal metadata. Parsing one creates neither a plan nor approval authority. */
record RecoveryRecord(
    int journalVersion,
    UUID operation,
    DocumentId document,
    String sourceKey,
    MigrationKind kind,
    DocumentId historyId,
    int historyRevision,
    String historyDigest,
    DocumentId formatId,
    int formatRevision,
    String formatDigest,
    MigrationPolicy policy,
    UUID originContext,
    UUID attemptContext,
    Optional<Integer> fromVersion,
    Optional<Integer> toVersion,
    SourceSchemaState fromState,
    SourceSchemaState toState,
    String originalHash,
    String targetHash,
    int originalBytes,
    int targetBytes,
    int sequence,
    Optional<String> previousHash,
    MigrationPhase phase,
    Optional<OwnedFile.Persistence> persistence,
    Optional<CommitReceipt.Application> application,
    List<MigrationStepDescriptor> steps,
    String confidentialityHash) {

  RecoveryRecord {
    Objects.requireNonNull(operation);
    Objects.requireNonNull(document);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(historyId);
    Objects.requireNonNull(formatId);
    Objects.requireNonNull(policy);
    Objects.requireNonNull(originContext);
    Objects.requireNonNull(attemptContext);
    Objects.requireNonNull(fromVersion);
    Objects.requireNonNull(toVersion);
    Objects.requireNonNull(fromState);
    Objects.requireNonNull(toState);
    Objects.requireNonNull(previousHash);
    Objects.requireNonNull(phase);
    Objects.requireNonNull(persistence);
    Objects.requireNonNull(application);
    steps = List.copyOf(steps);
    for (String hash :
        List.of(
            sourceKey, historyDigest, formatDigest, originalHash, targetHash, confidentialityHash))
      requireHash(hash);
    previousHash.ifPresent(RecoveryRecord::requireHash);
    if (journalVersion != 1
        || historyRevision < 1
        || formatRevision < 1
        || originalBytes < 0
        || targetBytes < 0
        || originalBytes > 8 * 1024 * 1024
        || targetBytes > 8 * 1024 * 1024
        || sequence < 0
        || sequence > 32
        || steps.size() > 31
        || fromVersion.isPresent() && fromVersion.orElseThrow() < 1
        || toVersion.isPresent() && toVersion.orElseThrow() < 1)
      throw new IllegalArgumentException("Recovery metadata exceeds its declared format");
    if ((sequence == 0) != previousHash.isEmpty()
        || (sequence == 0) != (phase == MigrationPhase.PREPARING))
      throw new IllegalArgumentException("Recovery sequence and predecessor disagree");
    if (fromState == SourceSchemaState.MISSING || toState == SourceSchemaState.MISSING)
      throw new IllegalArgumentException("A recovery operation retains existing source bytes");
    if (fromState == SourceSchemaState.UNVERSIONED && fromVersion.isPresent()
        || toState == SourceSchemaState.UNVERSIONED && toVersion.isPresent())
      throw new IllegalArgumentException("An unversioned source has no observed version");
    if (kind == MigrationKind.UPGRADE
        && (fromVersion.isEmpty()
            || toVersion.isEmpty()
            || fromVersion.orElseThrow() >= toVersion.orElseThrow()
            || fromState != SourceSchemaState.UPGRADE_AVAILABLE
            || toState != SourceSchemaState.CURRENT))
      throw new IllegalArgumentException(
          "An upgrade needs positive declared historical and current versions");
  }

  private static void requireHash(String hash) {
    if (!Objects.requireNonNull(hash).matches("[a-f0-9]{64}"))
      throw new IllegalArgumentException("Expected a complete SHA-256 digest");
  }

  RecoveryRecord observed(
      UUID context,
      String priorRecordHash,
      MigrationPhase next,
      Optional<OwnedFile.Persistence> persisted,
      Optional<CommitReceipt.Application> applied) {
    return copy(context, sequence + 1, Optional.of(priorRecordHash), next, persisted, applied);
  }

  boolean sameOperation(RecoveryRecord other) {
    return intentBasis().equals(other.intentBasis());
  }

  private RecoveryRecord intentBasis() {
    return copy(
        originContext,
        0,
        Optional.empty(),
        MigrationPhase.PREPARING,
        Optional.empty(),
        Optional.empty());
  }

  private RecoveryRecord copy(
      UUID context,
      int sequence,
      Optional<String> prior,
      MigrationPhase phase,
      Optional<OwnedFile.Persistence> persisted,
      Optional<CommitReceipt.Application> applied) {
    return new RecoveryRecord(
        journalVersion,
        operation,
        document,
        sourceKey,
        kind,
        historyId,
        historyRevision,
        historyDigest,
        formatId,
        formatRevision,
        formatDigest,
        policy,
        originContext,
        context,
        fromVersion,
        toVersion,
        fromState,
        toState,
        originalHash,
        targetHash,
        originalBytes,
        targetBytes,
        sequence,
        prior,
        phase,
        persisted,
        applied,
        steps,
        confidentialityHash);
  }

  private static final Schema<RecoveryRecord> SCHEMA =
      Schema.record(
              MethodHandles.lookup(),
              DocumentId.parse("reform:recovery-record"),
              RecoveryRecord.class)
          .schemaVersion(1)
          .defaults(example())
          .limits(new DerivationLimits(16, 256, 255, 31))
          .register(UUID.class, ValueTypes.uuid())
          .register(
              new TypeRef<Optional<Integer>>() {},
              ValueTypes.optional(
                  ValueTypes.integer(1, Integer.MAX_VALUE),
                  ValueShape.OptionalEncoding.NULL_OR_VALUE))
          .register(
              new TypeRef<Optional<String>>() {},
              ValueTypes.optional(ValueTypes.text(64), ValueShape.OptionalEncoding.NULL_OR_VALUE))
          .register(
              new TypeRef<Optional<OwnedFile.Persistence>>() {},
              ValueTypes.optional(
                  ValueTypes.enumeration(OwnedFile.Persistence.class),
                  ValueShape.OptionalEncoding.NULL_OR_VALUE))
          .register(
              new TypeRef<Optional<CommitReceipt.Application>>() {},
              ValueTypes.optional(
                  ValueTypes.enumeration(CommitReceipt.Application.class),
                  ValueShape.OptionalEncoding.NULL_OR_VALUE))
          .build();

  static RecoveryRecord example() {
    var id = DocumentId.parse("reform:recovery");
    var zero = new UUID(0, 0);
    var hash = "0".repeat(64);
    return new RecoveryRecord(
        1,
        zero,
        id,
        hash,
        MigrationKind.UPGRADE,
        id,
        1,
        hash,
        id,
        1,
        hash,
        MigrationPolicy.REQUIRE_CONFIRMATION,
        zero,
        zero,
        Optional.of(1),
        Optional.of(2),
        SourceSchemaState.UPGRADE_AVAILABLE,
        SourceSchemaState.CURRENT,
        hash,
        hash,
        0,
        0,
        0,
        Optional.empty(),
        MigrationPhase.PREPARING,
        Optional.empty(),
        Optional.empty(),
        List.of(new MigrationStepDescriptor(id, 1, 1, 2, MigrationStep.Kind.DRAFT_AWARE)),
        hash);
  }

  byte[] encode(MigrationLimits limits) {
    var checked = SCHEMA.validate(this);
    if (!checked.report().valid()) throw corrupt("value.encode");
    String json = SCHEMA.encode(this).getOrThrow().toString();
    try {
      JsonInput.read(json, jsonLimits(limits));
    } catch (JsonInputException invalid) {
      throw corrupt(invalid.code());
    }
    return json.getBytes(StandardCharsets.UTF_8);
  }

  static RecoveryRecord decode(byte[] bytes, MigrationLimits limits) {
    final JsonInput.Parsed parsed;
    try {
      parsed = JsonInput.read(bytes, jsonLimits(limits));
    } catch (JsonInputException invalid) {
      throw corrupt(invalid.code());
    }
    var root = parsed.copyTree();
    if (!root.isJsonObject() || !root.getAsJsonObject().has("journalVersion"))
      throw corrupt("value.missing");
    var version =
        ExactCodecs.INT.parse(JsonOps.INSTANCE, root.getAsJsonObject().get("journalVersion"));
    if (version.error().isPresent() || version.result().filter(value -> value == 1).isEmpty())
      throw corrupt("migration.recovery_version");
    var result = SCHEMA.decode(parsed);
    if (!result.report().valid())
      throw corrupt(
          result.report().issues().isEmpty()
              ? "validation.unavailable"
              : result.report().issues().getFirst().code());
    var record = result.value().orElseThrow();
    if (record.sequence > limits.maximumStateRecords()
        || record.steps.size() > limits.maximumSteps()) throw corrupt("migration.capacity");
    return record;
  }

  private static JsonLimits jsonLimits(MigrationLimits limits) {
    return new JsonLimits(limits.maximumMetadataBytes(), 32, 4096, 255, 16, 32);
  }

  private static PolicyRefusal corrupt(String causeCode) {
    return new PolicyRefusal(
        new ValidationReport(
            List.of(
                new Issue(
                    "migration.recovery_corrupt",
                    Issue.Severity.ERROR,
                    FieldPath.ROOT,
                    List.of(),
                    Map.of("causeCode", causeCode),
                    "Recovery metadata is invalid or unsupported. Preserve it for inspection.")),
            false));
  }
}
