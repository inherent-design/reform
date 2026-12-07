package design.inherent.reform.minecraft.client;

/** Logical presentation lifetime; CLOSED does not certify that external work has drained. */
public enum HostState {
  CREATED,
  ACTIVE,
  SUSPENDED,
  CLOSED
}
