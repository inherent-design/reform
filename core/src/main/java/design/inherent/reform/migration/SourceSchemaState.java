package design.inherent.reform.migration;

/** The observed source schema, separate from owner initialization or active publication. */
public enum SourceSchemaState {
  MISSING,
  CURRENT,
  UPGRADE_AVAILABLE,
  UNVERSIONED,
  UNSUPPORTED,
  TOO_NEW,
  INVALID,
  UNAVAILABLE
}
