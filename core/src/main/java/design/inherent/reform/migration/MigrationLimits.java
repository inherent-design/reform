package design.inherent.reform.migration;

/** Finite declaration and recovery metadata bounds; source and owner limits remain independent. */
public record MigrationLimits(
    int maximumVersions,
    int maximumSteps,
    int maximumChanges,
    int maximumDiagnostics,
    int maximumMetadataBytes,
    int maximumStateRecords) {
  public MigrationLimits {
    if (maximumVersions < 1
        || maximumVersions > 32
        || maximumSteps < 1
        || maximumSteps > 31
        || maximumChanges < 1
        || maximumChanges > 128
        || maximumDiagnostics < 1
        || maximumDiagnostics > 64
        || maximumMetadataBytes < 1
        || maximumMetadataBytes > 65_536
        || maximumStateRecords < 8
        || maximumStateRecords > 32)
      throw new IllegalArgumentException(
          "Migration limits must tighten the supported finite bounds");
  }

  public static MigrationLimits standard() {
    return new MigrationLimits(32, 31, 128, 64, 65_536, 32);
  }
}
