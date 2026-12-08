package example.reform.platform;

import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.SubjectForms;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;

/**
 * Advanced component recipes: callers supply their real scope, admitted host, subjects, and
 * sources.
 */
public final class ComposedPreviewExample {
  /** Share the original controls once, with required pane diagnostics and no pane title/buttons. */
  public static ViewSpec customContent(
      PreviewController.Composition<?> composition, PreviewPresentation presentation) {
    return Views.column(
        "comparison",
        List.of(
            composition.subjectControls(),
            composition.panes("panes", presentation.withSections(Set.of())),
            composition.cameraControls(),
            composition.navigationHelp()));
  }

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
   * Deliver complete frames from an admitted update, never painting or narration. Capture each
   * ready port's stamp before sampling; retain that stamp and revision in its GraphicFrame.
   * Delivery must not relabel an older mesh with a replacement preparation's current stamp.
   */
  public static PreviewFrameBatch.Outcome sampledPhase(
      PreviewController.Composition<?> composition,
      long capturedPhase,
      Map<String, GraphicFrame> capturedFrames) {
    return composition.offerFrames(new PreviewFrameBatch(capturedPhase, capturedFrames));
  }

  private ComposedPreviewExample() {}
}
