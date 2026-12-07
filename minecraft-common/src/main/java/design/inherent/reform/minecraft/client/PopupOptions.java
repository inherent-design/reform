package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.PopupLayout;
import design.inherent.reform.presentation.UiLayout;
import java.util.Objects;

/** Immutable placement and user-dismissal policy; a popup creates no document or owner. */
public record PopupOptions(
    Presentation presentation,
    FormGeometry.Size preferredSize,
    FormGeometry.Size minimumSize,
    boolean dismissOnOutsideClick,
    boolean dismissOnEscape,
    PopupDismissGuard dismissGuard) {
  public sealed interface Presentation permits Dialog, Popover {}

  public record Dialog() implements Presentation {}

  public record Popover(PopupAnchor anchor, PopupLayout.Side side, PopupLayout.Alignment alignment)
      implements Presentation {
    public Popover {
      Objects.requireNonNull(anchor);
      Objects.requireNonNull(side);
      Objects.requireNonNull(alignment);
    }
  }

  public PopupOptions {
    Objects.requireNonNull(presentation);
    Objects.requireNonNull(preferredSize);
    Objects.requireNonNull(minimumSize);
    Objects.requireNonNull(dismissGuard);
    if (preferredSize.width() > UiLayout.LIMIT
        || preferredSize.height() > UiLayout.LIMIT
        || minimumSize.width() > preferredSize.width()
        || minimumSize.height() > preferredSize.height())
      throw new IllegalArgumentException("Use finite popup extents with minimum <= preferred");
  }

  public static PopupOptions dialog() {
    return new PopupOptions(
        new Dialog(),
        new FormGeometry.Size(320, 240),
        new FormGeometry.Size(120, 64),
        false,
        true,
        PopupDismissGuard.ALLOW);
  }

  public static PopupOptions popover(PopupAnchor anchor) {
    return new PopupOptions(
        new Popover(anchor, PopupLayout.Side.BELOW, PopupLayout.Alignment.START),
        new FormGeometry.Size(280, 200),
        new FormGeometry.Size(120, 64),
        true,
        true,
        PopupDismissGuard.ALLOW);
  }

  public PopupOptions withPreferredSize(int width, int height) {
    return new PopupOptions(
        presentation,
        new FormGeometry.Size(width, height),
        minimumSize,
        dismissOnOutsideClick,
        dismissOnEscape,
        dismissGuard);
  }

  public PopupOptions withMinimumSize(int width, int height) {
    return new PopupOptions(
        presentation,
        preferredSize,
        new FormGeometry.Size(width, height),
        dismissOnOutsideClick,
        dismissOnEscape,
        dismissGuard);
  }

  public PopupOptions withPlacement(PopupLayout.Side side, PopupLayout.Alignment alignment) {
    if (!(presentation instanceof Popover popover))
      throw new IllegalStateException("Only an anchored popover has a side and alignment");
    return new PopupOptions(
        new Popover(popover.anchor(), side, alignment),
        preferredSize,
        minimumSize,
        dismissOnOutsideClick,
        dismissOnEscape,
        dismissGuard);
  }

  public PopupOptions withDismissOnOutsideClick(boolean value) {
    return new PopupOptions(
        presentation, preferredSize, minimumSize, value, dismissOnEscape, dismissGuard);
  }

  public PopupOptions withDismissOnEscape(boolean value) {
    return new PopupOptions(
        presentation, preferredSize, minimumSize, dismissOnOutsideClick, value, dismissGuard);
  }

  public PopupOptions withDismissGuard(PopupDismissGuard guard) {
    return new PopupOptions(
        presentation, preferredSize, minimumSize, dismissOnOutsideClick, dismissOnEscape, guard);
  }
}
