package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.graphics.GraphicSceneData;
import design.inherent.reform.presentation.graphics.GraphicSourceStamp;
import java.util.List;
import java.util.Optional;

/** Cached metadata only. No scene, draft, writer, frame payload, or native lease is retained. */
public record PreviewCompositionState(
    List<Branch> branches,
    long admittedPhase,
    long installedPhase,
    boolean pendingPhase,
    design.inherent.reform.validation.ValidationReport frameReport,
    boolean closed) {
  public enum Equality {
    EQUAL,
    DIFFERENT,
    UNKNOWN
  }

  public enum Visibility {
    DRAWABLE,
    NO_CURRENT_RESULT,
    WAITING_PHASE,
    EQUAL_HIDDEN,
    CLOSED
  }

  public PreviewCompositionState {
    branches = List.copyOf(branches);
  }

  public record Branch(
      String key,
      PreviewBranch.Role role,
      String title,
      PreviewController.State preparation,
      Visibility visibility,
      Optional<GraphicSourceStamp> stamp,
      List<GraphicSceneData.Fact> facts) {
    public Branch {
      facts = List.copyOf(facts);
    }
  }
}
