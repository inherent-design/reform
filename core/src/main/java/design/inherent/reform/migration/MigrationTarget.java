package design.inherent.reform.migration;

import design.inherent.reform.definition.Schema;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.serialization.JsonInputException;
import design.inherent.reform.serialization.JsonLimits;
import java.util.Objects;

/** The exact destination of one step. It admits values, never a file path or an envelope. */
public final class MigrationTarget<B> {
  private final Schema<B> schema;
  private final JsonLimits jsonLimits;
  private final DraftLimits draftLimits;
  private final MigrationLimits migrationLimits;

  private MigrationTarget(
      Schema<B> schema,
      JsonLimits jsonLimits,
      DraftLimits draftLimits,
      MigrationLimits migrationLimits) {
    this.schema = schema;
    this.jsonLimits = jsonLimits;
    this.draftLimits = draftLimits;
    this.migrationLimits = migrationLimits;
  }

  static <B> MigrationTarget<B> of(
      Schema<B> schema,
      JsonLimits jsonLimits,
      DraftLimits draftLimits,
      MigrationLimits migrationLimits) {
    return new MigrationTarget<>(schema, jsonLimits, draftLimits, migrationLimits);
  }

  DraftLimits draftLimits() {
    return draftLimits;
  }

  public Schema<B> schema() {
    return schema;
  }

  public MigratedValue<B> fromDraft(DraftTree draft) {
    final DraftTree bounded;
    try {
      bounded = new DraftTree(Objects.requireNonNull(draft).root(), draftLimits);
    } catch (RuntimeException refused) {
      throw new PolicyRefusal(
          "migration.draft_limit", "The migrated draft exceeds its admission limits.");
    }
    var inspection = bounded.inspect(schema, jsonLimits);
    if (inspection.report().issues().size() > migrationLimits.maximumDiagnostics())
      throw new PolicyRefusal(
          "migration.diagnostic_limit",
          "Migration diagnostics exceed their admission limit.",
          false);
    if (!inspection.report().valid()) throw new PolicyRefusal(inspection.report());
    return MigratedValue.of(this, inspection.candidate().orElseThrow());
  }

  public MigratedValue<B> decodeValues(String boundedValueJson) {
    try {
      return fromDraft(
          DraftTree.fromParsed(
              schema.type(), JsonInput.read(boundedValueJson, jsonLimits), draftLimits));
    } catch (JsonInputException refused) {
      throw new PolicyRefusal(refused.code(), refused.getMessage());
    }
  }
}
