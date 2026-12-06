package design.inherent.reform.migration;

import java.util.*;

/** Bounded history selector facts, without local paths or raw private values. */
public record RecoveryPointSummary(
    RecoveryPointRef point,
    MigrationKind kind,
    OptionalInt fromVersion,
    OptionalInt toVersion,
    long storedBytes,
    boolean settled,
    boolean held) {
  public RecoveryPointSummary {
    Objects.requireNonNull(point);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(fromVersion);
    Objects.requireNonNull(toVersion);
    if (storedBytes < 0 || settled && held)
      throw new IllegalArgumentException("Invalid recovery point state");
  }
}
