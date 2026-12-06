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
    int historyOrder,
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
    String confidentialityHash,
    Optional<UUID> restorePointOperation,
    Optional<String> restorePointHash,
    Optional<UUID> clearsRestoreHold,
    int reservedStateRecords,
    int reservedMetadataBytes,
    long reservedBytes) {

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
    Objects.requireNonNull(restorePointOperation);
    Objects.requireNonNull(restorePointHash);
    Objects.requireNonNull(clearsRestoreHold);
    steps = List.copyOf(steps);
    for (String hash :
        List.of(
            sourceKey, historyDigest, formatDigest, originalHash, targetHash, confidentialityHash))
      requireHash(hash);
    previousHash.ifPresent(RecoveryRecord::requireHash);
    restorePointHash.ifPresent(RecoveryRecord::requireHash);
    if (historyOrder < 1
        || journalVersion != 1
        || historyRevision < 1
        || formatRevision < 1
        || originalBytes < 0
        || targetBytes < 0
        || originalBytes > 8 * 1024 * 1024
        || targetBytes > 8 * 1024 * 1024
        || sequence < 0
        || reservedStateRecords < 8
        || reservedStateRecords > 32
        || reservedMetadataBytes < 1
        || reservedMetadataBytes > 65536
        || reservedBytes < 1
        || reservedBytes > 8L * 1024 * 1024
        || reservedBytes
            != (long) originalBytes
                + targetBytes
                + ((long) reservedStateRecords + 1) * reservedMetadataBytes
        || sequence > reservedStateRecords
        || steps.size() > 31
        || fromVersion.isPresent() && fromVersion.orElseThrow() < 1
        || toVersion.isPresent() && toVersion.orElseThrow() < 1)
      throw new IllegalArgumentException("Recovery metadata exceeds its declared format");
    if ((sequence == 0) != previousHash.isEmpty()
        || (sequence == 0) != (phase == MigrationPhase.PREPARING))
      throw new IllegalArgumentException("Recovery sequence and predecessor disagree");
    if (phase == MigrationPhase.SETTLED
        && (persistence
                .filter(
                    value ->
                        value == OwnedFile.Persistence.SAVED
                            || value == OwnedFile.Persistence.UNCHANGED)
                .isEmpty()
            || application
                .filter(value -> value != CommitReceipt.Application.UNAVAILABLE)
                .isEmpty()))
      throw new IllegalArgumentException(
          "A settled operation needs known source and publication outcomes");
    if (fromState == SourceSchemaState.MISSING || toState == SourceSchemaState.MISSING)
      throw new IllegalArgumentException("A recovery operation retains existing source bytes");
    if (fromState == SourceSchemaState.UNVERSIONED && fromVersion.isPresent()
        || toState == SourceSchemaState.UNVERSIONED && toVersion.isPresent())
      throw new IllegalArgumentException("An unversioned source has no observed version");
    var recognized =
        Set.of(
            SourceSchemaState.CURRENT,
            SourceSchemaState.UPGRADE_AVAILABLE,
            SourceSchemaState.UNSUPPORTED,
            SourceSchemaState.TOO_NEW);
    if (recognized.contains(fromState) && fromVersion.isEmpty()
        || recognized.contains(toState) && toVersion.isEmpty())
      throw new IllegalArgumentException("A recognized source state needs its observed version");
    if (kind == MigrationKind.UPGRADE
        && (fromVersion.isEmpty()
            || toVersion.isEmpty()
            || fromVersion.orElseThrow() >= toVersion.orElseThrow()
            || fromState != SourceSchemaState.UPGRADE_AVAILABLE
            || toState != SourceSchemaState.CURRENT))
      throw new IllegalArgumentException(
          "An upgrade needs positive declared historical and current versions");
    if (kind == MigrationKind.UPGRADE
        && (restorePointOperation.isPresent() || restorePointHash.isPresent()))
      throw new IllegalArgumentException("An upgrade is not a restore selection");
    if (kind == MigrationKind.RESTORE
        && (restorePointOperation.isEmpty()
            || restorePointHash.isEmpty()
            || restorePointOperation.orElseThrow().equals(operation)
            || !restorePointHash.orElseThrow().equals(targetHash)
            || clearsRestoreHold.isPresent()
            || !steps.isEmpty()))
      throw new IllegalArgumentException("A restore must link its exact selected recovery point");
    if (clearsRestoreHold.filter(operation::equals).isPresent())
      throw new IllegalArgumentException("A cleared restore hold must name an earlier operation");
  }

  private static void requireHash(String hash) {
    if (!Objects.requireNonNull(hash).matches("[a-f0-9]{64}"))
      throw new IllegalArgumentException("Expected a complete SHA-256 digest");
  }

  static <T> RecoveryRecord upgrade(
      UUID operation,
      int historyOrder,
      UUID context,
      VersionedSource<T> source,
      VersionedSource.Prepared<T> prepared,
      String sourceKey,
      String confidentiality,
      MigrationOptions options,
      long reservedBytes,
      Optional<UUID> clearsHold) {
    if (!source.owns(prepared) || !prepared.original().present())
      throw new PolicyRefusal(
          "migration.foreign_plan", "The recovery preparation belongs to another source.");
    var classification = source.classify(prepared.original().text().orElseThrow());
    if (classification.state() != SourceSchemaState.UPGRADE_AVAILABLE)
      throw new PolicyRefusal(
          "migration.source_conflict",
          "The prepared source is not a valid declared historical version.");
    int version = classification.observedVersion().orElseThrow();
    var route = source.history().route(version);
    if (route.size() > options.limits().maximumSteps())
      throw new PolicyRefusal(
          "migration.capacity", "The selected route exceeds the operation's step limit.");
    byte[] original = prepared.original().text().orElseThrow().getBytes(StandardCharsets.UTF_8);
    byte[] target = prepared.targetText().getBytes(StandardCharsets.UTF_8);
    return new RecoveryRecord(
        1,
        operation,
        historyOrder,
        source.schema().id(),
        sourceKey,
        MigrationKind.UPGRADE,
        source.history().id(),
        source.history().declarationRevision(),
        source.history().declarationDigest(),
        source.formatId(),
        source.formatRevision(),
        formatDigest(source),
        options.policy(),
        context,
        context,
        Optional.of(version),
        Optional.of(source.schema().schemaVersion()),
        SourceSchemaState.UPGRADE_AVAILABLE,
        SourceSchemaState.CURRENT,
        RecoveryFiles.hash(original),
        RecoveryFiles.hash(target),
        original.length,
        target.length,
        0,
        Optional.empty(),
        MigrationPhase.PREPARING,
        Optional.empty(),
        Optional.empty(),
        route,
        confidentiality,
        Optional.empty(),
        Optional.empty(),
        clearsHold,
        options.limits().maximumStateRecords(),
        options.limits().maximumMetadataBytes(),
        reservedBytes);
  }

  static RecoveryRecord restore(
      UUID operation,
      int historyOrder,
      UUID context,
      VersionedSource<?> source,
      String original,
      String target,
      RecoveryPointRef selected,
      String sourceKey,
      String confidentiality,
      MigrationOptions options,
      long reservedBytes) {
    var from = source.classify(original);
    var to = source.classify(target);
    return new RecoveryRecord(
        1,
        operation,
        historyOrder,
        source.schema().id(),
        sourceKey,
        MigrationKind.RESTORE,
        source.history().id(),
        source.history().declarationRevision(),
        source.history().declarationDigest(),
        source.formatId(),
        source.formatRevision(),
        formatDigest(source),
        options.policy(),
        context,
        context,
        from.observedVersion().isPresent()
            ? Optional.of(from.observedVersion().getAsInt())
            : Optional.empty(),
        to.observedVersion().isPresent()
            ? Optional.of(to.observedVersion().getAsInt())
            : Optional.empty(),
        from.state(),
        to.state(),
        RecoveryFiles.hash(original.getBytes(StandardCharsets.UTF_8)),
        RecoveryFiles.hash(target.getBytes(StandardCharsets.UTF_8)),
        original.getBytes(StandardCharsets.UTF_8).length,
        target.getBytes(StandardCharsets.UTF_8).length,
        0,
        Optional.empty(),
        MigrationPhase.PREPARING,
        Optional.empty(),
        Optional.empty(),
        List.of(),
        confidentiality,
        Optional.of(selected.operationId()),
        Optional.of(selected.originalHash()),
        Optional.empty(),
        options.limits().maximumStateRecords(),
        options.limits().maximumMetadataBytes(),
        reservedBytes);
  }

  static String formatDigest(VersionedSource<?> source) {
    return RecoveryFiles.hash(
        (source.formatId() + "\n" + source.formatRevision()).getBytes(StandardCharsets.UTF_8));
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
        historyOrder,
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
        confidentialityHash,
        restorePointOperation,
        restorePointHash,
        clearsRestoreHold,
        reservedStateRecords,
        reservedMetadataBytes,
        reservedBytes);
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
              new TypeRef<Optional<UUID>>() {},
              ValueTypes.optional(ValueTypes.uuid(), ValueShape.OptionalEncoding.NULL_OR_VALUE))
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
        1,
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
        hash,
        Optional.empty(),
        Optional.empty(),
        Optional.empty(),
        32,
        65536,
        33L * 65536);
  }

  byte[] encode(MigrationLimits limits) {
    var checked = SCHEMA.validate(this);
    if (!checked.report().valid()) throw corrupt("value.encode");
    String json = SCHEMA.encode(this).getOrThrow().toString();
    if (json.getBytes(StandardCharsets.UTF_8).length > limits.maximumMetadataBytes())
      throw new PolicyRefusal(
          "migration.capacity", "Recovery metadata exceeds its admitted byte limit.");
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
