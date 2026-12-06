package design.inherent.reform.migration;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.definition.SchemaException;
import design.inherent.reform.edit.Candidate;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.value.ValueTypes;
import java.util.Objects;
import java.util.function.Function;

/** Pure validated step machinery used by schema histories; it grants no persistence authority. */
public final class MigrationStep<A, B> {
  public enum Kind {
    DRAFT_AWARE,
    VALUE_ONLY
  }

  public record Descriptor(DocumentId id, int revision, int fromVersion, int toVersion, Kind kind) {
    public Descriptor {
      Objects.requireNonNull(id);
      Objects.requireNonNull(kind);
      if (revision < 1 || fromVersion < 1 || toVersion <= fromVersion)
        throw new SchemaException(
            "migration.step_declaration",
            "A migration needs a positive revision and a forward version edge.");
    }
  }

  private final Schema<A> from;
  private final Schema<B> to;
  private final Descriptor descriptor;
  private final MigrationTransform<A, B> transform;

  private MigrationStep(
      Schema<A> from,
      Schema<B> to,
      DocumentId id,
      int revision,
      Kind kind,
      MigrationTransform<A, B> transform) {
    this.from = Objects.requireNonNull(from);
    this.to = Objects.requireNonNull(to);
    if (!from.id().equals(to.id()))
      throw new SchemaException(
          "migration.foreign_document", "A migration step must retain the document identity.");
    descriptor = new Descriptor(id, revision, from.schemaVersion(), to.schemaVersion(), kind);
    this.transform = Objects.requireNonNull(transform);
  }

  public static <A, B> MigrationStep<A, B> drafts(
      Schema<A> from,
      Schema<B> to,
      DocumentId id,
      int revision,
      MigrationTransform<A, B> transform) {
    return new MigrationStep<>(from, to, id, revision, Kind.DRAFT_AWARE, transform);
  }

  public static <A, B> MigrationStep<A, B> values(
      Schema<A> from, Schema<B> to, DocumentId id, int revision, Function<A, B> transform) {
    Objects.requireNonNull(transform);
    if (!ValueTypes.supportsValueOnlyMigration(from.type())
        || !ValueTypes.supportsValueOnlyMigration(to.type()))
      throw new SchemaException(
          "migration.draft_required",
          "Use a draft-aware step for presence-sensitive or opaque types.");
    return new MigrationStep<>(
        from,
        to,
        id,
        revision,
        Kind.VALUE_ONLY,
        (input, target) ->
            target.fromDraft(
                DraftTree.from(to.type(), transform.apply(input.value()), target.draftLimits())));
  }

  public Schema<A> from() {
    return from;
  }

  public Schema<B> to() {
    return to;
  }

  public Descriptor descriptor() {
    return descriptor;
  }

  public Candidate<B> apply(
      Candidate<A> input,
      JsonLimits jsonLimits,
      DraftLimits draftLimits,
      MigrationLimits migrationLimits) {
    Objects.requireNonNull(input);
    if (input.schema() != from)
      throw new PolicyRefusal(
          "migration.foreign_input", "The migration input belongs to another schema declaration.");
    var target =
        MigrationTarget.of(
            to,
            Objects.requireNonNull(jsonLimits),
            Objects.requireNonNull(draftLimits),
            Objects.requireNonNull(migrationLimits));
    try {
      var result = transform.transform(MigrationInput.of(input), target);
      if (result == null)
        throw new PolicyRefusal(
            "migration.missing_result",
            "The transform did not return a validated migration result.");
      // Only this invocation's already inspected result is accepted; equal schemas are
      // insufficient.
      return result.from(target);
    } catch (PolicyRefusal refused) {
      if (refused.report().issues().size() > migrationLimits.maximumDiagnostics())
        throw new PolicyRefusal(
            "migration.diagnostic_limit",
            "Migration diagnostics exceed their admission limit.",
            false);
      throw refused;
    } catch (RuntimeException failed) {
      throw new PolicyRefusal(
          new design.inherent.reform.validation.ValidationReport(
              java.util.List.of(
                  new design.inherent.reform.validation.Issue(
                      "migration.transform_unavailable",
                      design.inherent.reform.validation.Issue.Severity.ERROR,
                      design.inherent.reform.definition.FieldPath.ROOT,
                      java.util.List.of(),
                      java.util.Map.of("cause", failed.getClass().getName()),
                      "The migration transform could not finish.")),
              false));
    }
  }
}
