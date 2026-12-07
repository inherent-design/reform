package example.reform.platform;

import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.SubjectForms;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

/**
 * Advanced component recipes: callers supply their real scope, admitted host, subjects, and
 * sources.
 */
public final class ComposedPreviewExample {
  /** No settings document is opened or manufactured for this resource-only path. */
  public static <S> PreviewController.Composition<S> loaded(
      UiScope scope,
      ClientGraphicHost graphics,
      SubjectForms.Form<S> subjects,
      ClientLoadedGraphicProvider<S> resources,
      Component title) {
    return PreviewController.composition(
        scope,
        graphics,
        subjects,
        title,
        List.of(
            new PreviewBranch<>(
                "loaded",
                title,
                PreviewSource.loaded(resources),
                PreviewBranch.Role.BASELINE,
                PreviewBranch.Entry.EXPLICIT)));
  }

  /** Admit two interests on the same host; this creates no owner, draft, or writer. */
  public static <T, S> PreviewController.Composition<S> settings(
      UiScope scope,
      ClientGraphicHost graphics,
      ClientEditor<T> originalEditor,
      SubjectForms.Form<S> subjects,
      ClientLoadedGraphicProvider<S> applied,
      ClientGraphicProvider<T, S> edited,
      Component title) {
    return PreviewController.composition(
        scope,
        graphics,
        subjects,
        title,
        List.of(
            new PreviewBranch<>(
                "applied",
                Component.literal("Applied"),
                PreviewSource.loaded(applied),
                PreviewBranch.Role.BASELINE,
                PreviewBranch.Entry.WHEN_READY_ONCE),
            new PreviewBranch<>(
                "edited",
                Component.literal("Edited preview"),
                PreviewSource.draft(originalEditor, edited),
                PreviewBranch.Role.CANDIDATE,
                PreviewBranch.Entry.WHEN_READY_ONCE)));
  }

  /**
   * Call from an admitted update after sampling frozen inputs, never from painting or narration.
   */
  public static PreviewFrameBatch.Outcome sampledPhase(
      PreviewController.Composition<?> composition,
      long capturedPhase,
      Map<String, GraphicMesh> sampledMeshes) {
    var frames = new LinkedHashMap<String, GraphicFrame>();
    for (var entry : composition.framePorts().entrySet()) {
      var mesh = sampledMeshes.get(entry.getKey());
      if (mesh == null)
        throw new IllegalArgumentException("Sample every drawable branch at the same phase");
      frames.put(entry.getKey(), new GraphicFrame(entry.getValue().stamp(), capturedPhase, mesh));
    }
    return composition.offerFrames(new PreviewFrameBatch(capturedPhase, frames));
  }

  private ComposedPreviewExample() {}
}
