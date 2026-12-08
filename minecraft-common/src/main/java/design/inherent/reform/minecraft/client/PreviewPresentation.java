package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.UiHostEnvironment;
import design.inherent.reform.presentation.UiLayout;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable preview geometry and loading feedback. These choices do not capture inputs, start
 * preparation, change a camera, or create another preview interest.
 */
public record PreviewPresentation(
    PaneLayout layout,
    Optional<UiLayout.Offer> viewportHeight,
    UiHostEnvironment.Motion motion,
    Set<Section> sections) {
  /** Optional visual sections; required status and viewport accessibility cannot be disabled. */
  public enum Section {
    SUBJECT_CONTROLS,
    CAMERA_ACTIONS,
    NAVIGATION_HELP,
    TITLE,
    PREPARATION_ACTIONS
  }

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
    sections = Set.copyOf(sections);
  }

  /** Standard measured layout and delayed animated feedback; no ambient OS preference lookup. */
  public static PreviewPresentation standard() {
    return new PreviewPresentation(
        PaneLayout.AUTOMATIC,
        Optional.empty(),
        UiHostEnvironment.Motion.NORMAL,
        Set.of(Section.values()));
  }

  public PreviewPresentation withLayout(PaneLayout value) {
    return new PreviewPresentation(value, viewportHeight, motion, sections);
  }

  /** A finite logical height offer, independent of camera zoom and source geometry. */
  public PreviewPresentation withViewportHeight(UiLayout.Offer value) {
    return new PreviewPresentation(
        layout, Optional.of(Objects.requireNonNull(value)), motion, sections);
  }

  /** Borrow the host's existing motion policy; reduced motion uses a stationary loading mark. */
  public PreviewPresentation withMotion(UiHostEnvironment.Motion value) {
    return new PreviewPresentation(layout, viewportHeight, value, sections);
  }

  /** Replace optional sections before mounting; this changes no owner, command, or admission. */
  public PreviewPresentation withSections(Set<Section> value) {
    return new PreviewPresentation(layout, viewportHeight, motion, value);
  }
}
