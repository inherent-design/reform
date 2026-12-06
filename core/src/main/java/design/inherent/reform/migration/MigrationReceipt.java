package design.inherent.reform.migration;

import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.storage.OwnedFile;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/** Independent actual persistence/publication observations; cancellation is not rollback. */
public record MigrationReceipt<T>(
    UUID operationId,
    MigrationKind kind,
    MigrationPhase phase,
    OwnedFile.Persistence persistence,
    Optional<RecoveryPointRef> recoveryPoint,
    boolean recoveryCreated,
    Optional<CommitReceipt<T>> originalReceipt,
    ValidationReport report) {
  public MigrationReceipt {
    Objects.requireNonNull(operationId);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(phase);
    Objects.requireNonNull(persistence);
    Objects.requireNonNull(recoveryPoint);
    Objects.requireNonNull(originalReceipt);
    Objects.requireNonNull(report);
    if (recoveryPoint.isPresent() && !recoveryCreated)
      throw new IllegalArgumentException("A recovery point must have actual retained material");
  }
}
