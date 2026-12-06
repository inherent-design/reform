package design.inherent.reform.migration;

import design.inherent.reform.edit.Candidate;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/** Read-authorized result; its candidate is not persistence or application authority. */
public record MigrationPreview<T>(
    MigrationInspection inspection,
    Optional<MigrationPlan<T>> plan,
    Optional<Candidate<T>> candidate,
    ValidationReport report) {
  public MigrationPreview {
    Objects.requireNonNull(inspection);
    Objects.requireNonNull(plan);
    Objects.requireNonNull(candidate);
    Objects.requireNonNull(report);
    if (candidate.filter(value -> !value.schema().id().equals(inspection.documentId())).isPresent()
        || plan.isPresent() && (candidate.isEmpty() || !report.valid()))
      throw new IllegalArgumentException("Preview must retain its actual valid document candidate");
  }
}
