package design.inherent.reform.presentation.ui;

import java.util.List;
import java.util.Objects;

/**
 * A bounded historical metadata observation, not a value snapshot or an action capability. Keys,
 * captions, values, reports, causes and callbacks are deliberately absent. Capture performs no
 * source refresh. The library retains no sampling task or snapshot history.
 */
public final class UiInspectionSnapshot {
  public record Limits(int maximumScopes, int maximumNodes, int maximumEdges) {
    public static final Limits STANDARD = new Limits(256, 512, 2048);

    public Limits {
      if (maximumScopes < 1
          || maximumScopes > 4096
          || maximumNodes < 1
          || maximumNodes > 4096
          || maximumEdges < 1
          || maximumEdges > 16384)
        throw new IllegalArgumentException("Use bounded inspection allowances");
    }
  }

  public enum Kind {
    LOCAL,
    SOURCE,
    PROJECTION
  }

  public enum State {
    AVAILABLE,
    UNAVAILABLE
  }

  /** Numeric identities are local to one borrowed kernel; zero means no included parent. */
  public record Scope(long identity, long parent) {}

  public record Node(long identity, long scope, Kind kind, State state, long revision) {}

  public record Dependency(long input, long dependent) {}

  public record Metadata(
      long revision,
      List<Scope> scopes,
      List<Node> nodes,
      List<Dependency> dependencies,
      boolean truncated,
      int redactedNodes) {
    public Metadata {
      scopes = List.copyOf(scopes);
      nodes = List.copyOf(nodes);
      dependencies = List.copyOf(dependencies);
    }
  }

  private final Metadata metadata;
  private final UiDisclosure admission;

  UiInspectionSnapshot(Metadata metadata, UiDisclosure admission) {
    this.metadata = Objects.requireNonNull(metadata);
    this.admission = Objects.requireNonNull(admission);
  }

  /**
   * Rechecks the captured lifetime/READ guards on the owner thread. Previously returned metadata
   * remains a historical observation, never evidence that its target is still current.
   */
  public Metadata metadata() {
    admission
        .refusal()
        .ifPresent(
            failed -> {
              throw failed;
            });
    return metadata;
  }

  @Override
  public String toString() {
    return "UiInspectionSnapshot[redacted metadata]";
  }
}
