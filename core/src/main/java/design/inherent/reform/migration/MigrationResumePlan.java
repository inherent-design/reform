package design.inherent.reform.migration;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.SettingsHandle;
import design.inherent.reform.storage.RecoveryJournal;
import design.inherent.reform.validation.ValidationReport;
import java.util.*;

/** A fresh service-minted continuation; saved journal JSON cannot construct this selection. */
public final class MigrationResumePlan<T> {
  final Object issuer;
  final MigrationInspection inspection;
  final RecoveryJournal.Entry retained;
  final SettingsHandle.Revision ownerRevision;
  final SourceRelation relation;
  boolean consumed;

  private MigrationResumePlan(
      Object issuer,
      MigrationInspection inspection,
      RecoveryJournal.Entry retained,
      SettingsHandle.Revision ownerRevision,
      SourceRelation relation) {
    this.issuer = Objects.requireNonNull(issuer);
    this.inspection = Objects.requireNonNull(inspection);
    this.retained = Objects.requireNonNull(retained);
    this.ownerRevision = Objects.requireNonNull(ownerRevision);
    this.relation = Objects.requireNonNull(relation);
    if (relation != SourceRelation.ORIGINAL && relation != SourceRelation.TARGET)
      throw new IllegalArgumentException(
          "A continuation requires an exact retained source relation");
  }

  static <T> MigrationResumePlan<T> issue(
      Object issuer,
      MigrationInspection inspection,
      RecoveryJournal.Entry retained,
      SettingsHandle.Revision ownerRevision,
      SourceRelation relation) {
    return new MigrationResumePlan<>(issuer, inspection, retained, ownerRevision, relation);
  }

  public DocumentId documentId() {
    return inspection.documentId();
  }

  public UUID operationId() {
    return retained.operationId();
  }

  public SourceRelation relation() {
    return relation;
  }

  public ValidationReport report() {
    return inspection.report();
  }
}
