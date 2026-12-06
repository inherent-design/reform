package design.inherent.reform.migration;

/** Source evolution selection, independent of actor WRITE permission. */
public enum MigrationPolicy {
  DISABLED,
  REQUIRE_CONFIRMATION,
  AUTO_DECLARED
}
