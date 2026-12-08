package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.UiHostEnvironment;
import design.inherent.reform.presentation.UiLayout;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable preview geometry and loading feedback. These choices do not capture inputs, start
 * preparation, change a camera, or create another preview interest.
 */
public record PreviewPresentation(
    PaneLayout layout, Optional<UiLayout.Offer> viewportHeight, UiHostEnvironment.Motion motion) {
  public enum PaneLayout {
    /** Place panes beside each other only when their measured content fits. */
    AUTOMATIC,
    /** Keep panes in their authored vertical order at every available width. */
    STACKED
  }

  public PreviewPresentation {
    Objects.requireNonNull(layout);
    Objects.requireNonNull(viewportHeight);
    Objects.requireNonNull(motion);
  }

  /** Standard measured layout and delayed animated feedback; no ambient OS preference lookup. */
  public static PreviewPresentation standard() {
    return new PreviewPresentation(
        PaneLayout.AUTOMATIC, Optional.empty(), UiHostEnvironment.Motion.NORMAL);
  }

  public PreviewPresentation withLayout(PaneLayout value) {
    return new PreviewPresentation(value, viewportHeight, motion);
  }

  /** A finite logical height offer, independent of camera zoom and source geometry. */
  public PreviewPresentation withViewportHeight(UiLayout.Offer value) {
    return new PreviewPresentation(layout, Optional.of(Objects.requireNonNull(value)), motion);
  }

  /** Borrow the host's existing motion policy; reduced motion uses a stationary loading mark. */
  public PreviewPresentation withMotion(UiHostEnvironment.Motion value) {
    return new PreviewPresentation(layout, viewportHeight, value);
  }
}
