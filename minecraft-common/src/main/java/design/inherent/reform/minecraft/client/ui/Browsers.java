package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.minecraft.client.PreviewController;
import design.inherent.reform.minecraft.client.PreviewPresentation;
import design.inherent.reform.presentation.UiLayout;
import design.inherent.reform.presentation.ui.ReferencePicker;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Optional;

/** Standard task assembly over supplied bindings. It opens no owner or renderer of its own. */
public final class Browsers {
  public static <T, V> ViewSpec profileTask(
      UiScope scope,
      ReferencePicker<T, V> picker,
      ReferencePickerView.Presentation<T> presentation,
      ViewSpec roleActions,
      PreviewController<T, ?> preview) {
    var choices =
        ReferencePickerView.build(
            scope, picker, presentation, Optional.empty(), new UiLayout.Offer(80, 120, 240, 1, 1));
    return withPreview(
        "profile-task", Views.column("choices", List.of(roleActions, choices)), preview);
  }

  /** One retained adaptive browser, with no replacement picker, task, or viewport controller. */
  public static ViewSpec withPreview(
      String key, ViewSpec choices, PreviewController<?, ?> preview) {
    return Views.browser(
        key,
        12,
        16,
        List.of(
            Views.frame(
                "choices",
                new UiLayout.Frame(UiLayout.Offer.flexible(180, 280), 4, UiLayout.Alignment.START),
                choices),
            Views.frame(
                "preview",
                new UiLayout.Frame(UiLayout.Offer.flexible(220, 280), 4, UiLayout.Alignment.START),
                preview.content(
                    PreviewPresentation.standard()
                        .withViewportHeight(new UiLayout.Offer(120, 220, 600, 1, 1))))));
  }

  private Browsers() {}
}
