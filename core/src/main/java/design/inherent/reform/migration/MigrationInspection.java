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
  private final DocumentId document;
  private final SchemaHistory.Classification classification;
  private final int expected;

  private MigrationInspection(
      Object issuer,
      long epoch,
      DocumentId document,
      int expected,
      TextStore.Read<?> observed,
      SchemaHistory.Classification classification) {
    this.issuer = Objects.requireNonNull(issuer);
    this.epoch = epoch;
    this.document = Objects.requireNonNull(document);
    this.expected = expected;
    this.observed = observed;
    this.classification = Objects.requireNonNull(classification);
    if (expected < 1) throw new IllegalArgumentException("Expected version must be positive");
  }

  static MigrationInspection observed(
      Object issuer,
      long epoch,
      DocumentId document,
      int expected,
      TextStore.Read<?> observed,
      SchemaHistory.Classification classification) {
    return new MigrationInspection(issuer, epoch, document, expected, observed, classification);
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
