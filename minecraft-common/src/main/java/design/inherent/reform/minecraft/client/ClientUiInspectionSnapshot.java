package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.presentation.ui.UiInspectionSnapshot;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Read-only metadata from an existing local mount; never opens or refreshes a view. */
public final class ClientUiInspectionSnapshot {
  public enum Observation {
    UNOBSERVED
  }

  /** Availability is the already committed offer, not permission to invoke its command. */
  public record Part(long scope, String kind, boolean available, List<String> refusalCodes) {
    public Part {
      refusalCodes = List.copyOf(refusalCodes);
    }
  }

  /**
   * Layout bounds and effective local clip, in GUI units. Focus/capture describe only this owned
   * panel's direct child. They do not infer the enclosing screen's focus or physical key state.
   */
  public record Control(
      long scope,
      int ordinal,
      FormGeometry.Placement bounds,
      Optional<FormGeometry.Placement> clip,
      boolean visible,
      boolean active,
      boolean panelFocused,
      boolean panelPointerCaptured) {}

  public record Metadata(
      UiInspectionSnapshot.Metadata graph,
      long attachment,
      boolean locallyAttached,
      List<Part> parts,
      List<Control> controls,
      int unobservedControls,
      boolean truncated,
      Observation drawn,
      Observation extracted,
      Observation presented) {
    public Metadata {
      parts = List.copyOf(parts);
      controls = List.copyOf(controls);
    }
  }

  private final UiInspectionSnapshot graph;
  private final Metadata metadata;
  private final UiDisclosure admission;

  ClientUiInspectionSnapshot(
      UiInspectionSnapshot graph, Metadata metadata, UiDisclosure admission) {
    this.graph = Objects.requireNonNull(graph);
    this.metadata = Objects.requireNonNull(metadata);
    this.admission = Objects.requireNonNull(admission);
  }

  /**
   * Captured metadata stays historical; replacement/suspension or READ withdrawal revokes access.
   */
  public Metadata metadata() {
    admission
        .refusal()
        .ifPresent(
            failed -> {
              throw failed;
            });
    graph.metadata();
    return metadata;
  }

  boolean originContains(design.inherent.reform.presentation.ui.UiScope scope) {
    metadata();
    return graph.originContains(scope);
  }

  @Override
  public String toString() {
    return "ClientUiInspectionSnapshot[redacted metadata]";
  }
}
