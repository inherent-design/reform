package design.inherent.reform.migration;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.SchemaException;
import java.util.Objects;

/** Persistable declared step identity, distinct from an executable transform or approval. */
public record MigrationStepDescriptor(
    DocumentId id, int revision, int fromVersion, int toVersion, MigrationStep.Kind kind) {
  public MigrationStepDescriptor {
    Objects.requireNonNull(id);
    Objects.requireNonNull(kind);
    if (revision < 1 || fromVersion < 1 || toVersion <= fromVersion)
      throw new SchemaException(
          "migration.step_declaration",
          "A migration needs a positive revision and a forward version edge.");
  }
}
