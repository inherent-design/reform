package design.inherent.reform.migration;

import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/** Cached immutable observations only; accessors perform no source or filesystem IO. */
public record MigrationStatus(
    Optional<MigrationInspection> source,
    Optional<UUID> activeOperation,
    boolean canPreview,
    boolean canCommit,
    boolean canReconcile,
    boolean canRestore,
    Optional<MigrationReceipt<?>> lastReceipt,
    List<RecoveryPointSummary> recoveryPoints,
    ValidationReport report) {
  public MigrationStatus {
    Objects.requireNonNull(source);
    Objects.requireNonNull(activeOperation);
    Objects.requireNonNull(lastReceipt);
    Objects.requireNonNull(report);
    recoveryPoints = List.copyOf(recoveryPoints);
    if (recoveryPoints.size() > 9)
      throw new IllegalArgumentException("Recovery history exceeds its bound");
  }
}
