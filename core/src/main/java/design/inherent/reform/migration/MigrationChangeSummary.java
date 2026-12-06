package design.inherent.reform.migration;

import design.inherent.reform.definition.FieldPath;
import java.util.*;

/** Structural paths only; a public summary does not contain raw source values. */
public record MigrationChangeSummary(
    List<FieldPath> paths, int retainedCount, int omittedCount, boolean complete) {
  public MigrationChangeSummary {
    paths = List.copyOf(paths);
    if (retainedCount != paths.size()
        || retainedCount > 128
        || omittedCount < 0
        || new HashSet<>(paths).size() != paths.size()
        || complete && omittedCount != 0)
      throw new IllegalArgumentException("Invalid bounded change summary");
  }
}
