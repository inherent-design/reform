package design.inherent.reform.presentation.ui;

import design.inherent.reform.operation.OperationSnapshot;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * A bounded historical metadata observation, not a value snapshot or an action capability. Keys,
 * captions, values, reports, causes and callbacks are deliberately absent. Capture performs no
 * source refresh. The library retains no sampling task or snapshot history.
 */
public final class UiInspectionSnapshot {
  public static final int FORMAT_VERSION = 1;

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

  /**
   * Existing published state only; no operation identity, target, result, report, or progress text.
   */
  public record OperationState(
      long revision,
      OperationSnapshot.State state,
      boolean started,
      boolean cancellationRequested) {
    public OperationState {
      if (revision < 0) throw new IllegalArgumentException("Use an observed operation revision");
      Objects.requireNonNull(state);
    }
  }

  /** One admitted source node, not an enumeration or count of unique service jobs. */
  public record Operation(long node, OperationState current, Optional<OperationState> previous) {
    public Operation {
      Objects.requireNonNull(current);
      Objects.requireNonNull(previous);
    }
  }

  public record Metadata(
      int formatVersion,
      long revision,
      List<Scope> scopes,
      List<Node> nodes,
      List<Dependency> dependencies,
      boolean truncated,
      int redactedNodes,
      OptionalLong includedStateBytes,
      List<Operation> operations) {
    /** Earlier authored metadata has unknown charge/operation coverage, never an invented total. */
    public Metadata(
        long revision,
        List<Scope> scopes,
        List<Node> nodes,
        List<Dependency> dependencies,
        boolean truncated,
        int redactedNodes) {
      this(
          FORMAT_VERSION,
          revision,
          scopes,
          nodes,
          dependencies,
          truncated,
          redactedNodes,
          OptionalLong.empty(),
          List.of());
    }

    public Metadata {
      if (formatVersion != FORMAT_VERSION)
        throw new IllegalArgumentException("Unsupported inspection metadata version");
      scopes = List.copyOf(scopes);
      nodes = List.copyOf(nodes);
      dependencies = List.copyOf(dependencies);
      Objects.requireNonNull(includedStateBytes);
      if (includedStateBytes.isPresent() && includedStateBytes.getAsLong() < 0)
        throw new IllegalArgumentException("Included payload charges cannot be negative");
      operations = List.copyOf(operations);
    }
  }

  private final Metadata metadata;
  private final UiDisclosure admission;
  private final UiScope origin;

  UiInspectionSnapshot(Metadata metadata, UiDisclosure admission, UiScope origin) {
    this.metadata = Objects.requireNonNull(metadata);
    this.admission = Objects.requireNonNull(admission);
    this.origin = Objects.requireNonNull(origin);
  }

  /**
   * Whether the capture originated at this scope or an ancestor, even if traversal omitted it. Uses
   * actual scope identity, never kernel-local numbers from different roots. An inspection
   * presentation can reject inspecting its own source tree to avoid retaining prior captures
   * through their disclosure checks. This grants no access or mutation capability.
   */
  public boolean originContains(UiScope candidate) {
    Objects.requireNonNull(candidate);
    metadata();
    candidate.requireCurrent();
    return candidate.within(origin);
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
