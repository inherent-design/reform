package design.inherent.reform.migration;

import design.inherent.reform.definition.Schema;
import design.inherent.reform.edit.Candidate;
import design.inherent.reform.edit.DraftTree;

/** A validated result sealed to the exact target invocation that minted it. */
public final class MigratedValue<B> {
  private final MigrationTarget<B> target;
  private final Candidate<B> candidate;

  private MigratedValue(MigrationTarget<B> target, Candidate<B> candidate) {
    this.target = target;
    this.candidate = candidate;
  }

  static <B> MigratedValue<B> of(MigrationTarget<B> target, Candidate<B> candidate) {
    return new MigratedValue<>(target, candidate);
  }

  Candidate<B> from(MigrationTarget<B> expected) {
    if (target != expected)
      throw new design.inherent.reform.owner.PolicyRefusal(
          "migration.foreign_result", "The migration result belongs to another target invocation.");
    return candidate;
  }

  public Schema<B> schema() {
    return candidate.schema();
  }

  public B value() {
    return candidate.value();
  }

  public DraftTree draft() {
    return candidate.draft();
  }
}
