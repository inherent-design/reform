package design.inherent.reform.migration;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.SettingsHandle;
import design.inherent.reform.storage.VersionedSource;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/**
 * Exact reviewed output, minted by one live service; no constructor or serialized approval form.
 */
public final class MigrationPlan<T> {
  final Object issuer;
  final MigrationInspection inspection;
  final VersionedSource.Prepared<T> prepared;
  final SettingsHandle.Revision ownerRevision;
  private final DocumentId history;
  private final List<MigrationStepDescriptor> steps;
  private final String originalHash, targetHash;
  private final int originalBytes, targetBytes;
  private final ValidationReport report;
  private final MigrationChangeSummary changes;
  boolean consumed;

  private MigrationPlan(
      Object issuer,
      MigrationInspection inspection,
      VersionedSource.Prepared<T> prepared,
      SettingsHandle.Revision ownerRevision,
      DocumentId history,
      List<MigrationStepDescriptor> steps,
      String originalHash,
      String targetHash,
      int originalBytes,
      int targetBytes,
      ValidationReport report,
      MigrationChangeSummary changes) {
    this.issuer = Objects.requireNonNull(issuer);
    this.inspection = Objects.requireNonNull(inspection);
    this.prepared = Objects.requireNonNull(prepared);
    this.ownerRevision = Objects.requireNonNull(ownerRevision);
    this.history = Objects.requireNonNull(history);
    this.steps = List.copyOf(steps);
    this.originalHash = Objects.requireNonNull(originalHash);
    this.targetHash = Objects.requireNonNull(targetHash);
    this.originalBytes = originalBytes;
    this.targetBytes = targetBytes;
    this.report = Objects.requireNonNull(report);
    this.changes = Objects.requireNonNull(changes);
  }

  static <T> MigrationPlan<T> issue(
      Object issuer,
      MigrationInspection inspection,
      VersionedSource.Prepared<T> prepared,
      SettingsHandle.Revision ownerRevision,
      DocumentId history,
      List<MigrationStepDescriptor> steps,
      String originalHash,
      String targetHash,
      int originalBytes,
      int targetBytes,
      ValidationReport report,
      MigrationChangeSummary changes) {
    return new MigrationPlan<>(
        issuer,
        inspection,
        prepared,
        ownerRevision,
        history,
        steps,
        originalHash,
        targetHash,
        originalBytes,
        targetBytes,
        report,
        changes);
  }

  public DocumentId documentId() {
    return inspection.documentId();
  }

  public DocumentId historyId() {
    return history;
  }

  public int fromVersion() {
    return inspection.observedVersion().orElseThrow();
  }

  public int toVersion() {
    return prepared.candidate().schema().schemaVersion();
  }

  public List<MigrationStepDescriptor> steps() {
    return steps;
  }

  public String originalHash() {
    return originalHash;
  }

  public String targetHash() {
    return targetHash;
  }

  public int originalBytes() {
    return originalBytes;
  }

  public int targetBytes() {
    return targetBytes;
  }

  public ValidationReport report() {
    return report;
  }

  public MigrationChangeSummary changes() {
    return changes;
  }
}
