package design.inherent.reform.migration;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.SchemaHistory;
import design.inherent.reform.storage.TextStore;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/**
 * A service-minted immutable source observation. Its private basis is not transferable authority.
 */
public final class MigrationInspection {
  final Object issuer;
  final long epoch;
  final TextStore.Read<?> observed;
  final Optional<RecoveryPointRef> restoreHold;
  private final DocumentId document;
  private final SchemaHistory.Classification classification;
  private final int expected;

  private MigrationInspection(
      Object issuer,
      long epoch,
      DocumentId document,
      int expected,
      TextStore.Read<?> observed,
      SchemaHistory.Classification classification,
      Optional<RecoveryPointRef> restoreHold) {
    this.issuer = Objects.requireNonNull(issuer);
    this.epoch = epoch;
    this.document = Objects.requireNonNull(document);
    this.expected = expected;
    this.observed = observed;
    this.classification = Objects.requireNonNull(classification);
    this.restoreHold = Objects.requireNonNull(restoreHold);
    if (expected < 1) throw new IllegalArgumentException("Expected version must be positive");
  }

  static MigrationInspection observed(
      Object issuer,
      long epoch,
      DocumentId document,
      int expected,
      TextStore.Read<?> observed,
      SchemaHistory.Classification classification,
      Optional<RecoveryPointRef> restoreHold) {
    return new MigrationInspection(
        issuer, epoch, document, expected, observed, classification, restoreHold);
  }

  public DocumentId documentId() {
    return document;
  }

  public SourceSchemaState state() {
    return classification.state();
  }

  public OptionalInt observedVersion() {
    return classification.observedVersion();
  }

  public int expectedVersion() {
    return expected;
  }

  public Optional<String> sourceRevision() {
    return observed == null ? Optional.empty() : Optional.of(observed.source().revision());
  }

  public ValidationReport report() {
    return classification.report();
  }
}
