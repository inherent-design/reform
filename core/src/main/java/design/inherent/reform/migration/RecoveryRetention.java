package design.inherent.reform.migration;

/** Per-source recovery retention; an operation must fit before its first effect. */
public record RecoveryRetention(int maximumSettledPoints, long maximumBytes) {
  public RecoveryRetention {
    if (maximumSettledPoints < 1
        || maximumSettledPoints > 8
        || maximumBytes < 1
        || maximumBytes > 8L * 1024 * 1024)
      throw new IllegalArgumentException("Recovery retention exceeds the supported finite bounds");
  }

  public static RecoveryRetention standard() {
    return new RecoveryRetention(8, 8L * 1024 * 1024);
  }
}
