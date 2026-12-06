package design.inherent.reform.migration;

/** Journal observations; a phase alone never proves whether a native effect entered or retired. */
public enum MigrationPhase {
  PREPARING,
  PREPARED,
  WRITE_ENTERED,
  SOURCE_CONFIRMED,
  PUBLICATION_PENDING,
  SETTLED,
  CANCELLED,
  HELD
}
