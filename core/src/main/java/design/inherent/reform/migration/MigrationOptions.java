package design.inherent.reform.migration;

import java.util.Objects;

/** An immutable source policy; it grants no IO or runtime authority. */
public record MigrationOptions(
    MigrationPolicy policy, MigrationLimits limits, RecoveryRetention retention) {
  public MigrationOptions {
    Objects.requireNonNull(policy);
    Objects.requireNonNull(limits);
    Objects.requireNonNull(retention);
  }

  public static MigrationOptions reviewed() {
    return new MigrationOptions(
        MigrationPolicy.REQUIRE_CONFIRMATION,
        MigrationLimits.standard(),
        RecoveryRetention.standard());
  }

  public static MigrationOptions automatic() {
    return new MigrationOptions(
        MigrationPolicy.AUTO_DECLARED, MigrationLimits.standard(), RecoveryRetention.standard());
  }
}
