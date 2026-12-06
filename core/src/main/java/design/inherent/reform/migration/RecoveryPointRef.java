package design.inherent.reform.migration;

import java.util.Objects;
import java.util.UUID;

/** Source-local selection, with no filesystem path or authority grant. */
public record RecoveryPointRef(UUID operationId, String originalHash) {
  public RecoveryPointRef {
    Objects.requireNonNull(operationId);
    if (!Objects.requireNonNull(originalHash).matches("[a-f0-9]{64}"))
      throw new IllegalArgumentException("Expected a complete original-source SHA-256 digest");
  }
}
