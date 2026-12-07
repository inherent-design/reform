package design.inherent.reform.presentation;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Pure modal placement in logical GUI units; no native, state, or source ownership. */
public final class PopupLayout {
  public enum Side {
    BELOW,
    ABOVE,
    START,
    END
  }

  public enum Alignment {
    START,
    CENTER,
    END
  }

  public sealed interface Result permits Placed, Refused {}

  /** The actual side remains logical (start/end), including in a right-to-left host. */
  public record Placed(FormGeometry.Placement bounds, Optional<Side> side) implements Result {
    public Placed {
      Objects.requireNonNull(bounds);
      Objects.requireNonNull(side);
    }
  }

  public record Refused(String code, String fallback) implements Result {}

  /** Explicit measured border and effective clip; an absent clip has no visible anchor. */
  public record Anchor(FormGeometry.Placement border, Optional<FormGeometry.Placement> clip) {
    public Anchor {
      check(Objects.requireNonNull(border));
      Objects.requireNonNull(clip).ifPresent(PopupLayout::check);
    }
  }

  public record Offer(
      FormGeometry.Placement viewport,
      FormGeometry.Size preferred,
      FormGeometry.Size minimum,
      int margin,
      int gap) {
    public Offer {
      check(Objects.requireNonNull(viewport));
      Objects.requireNonNull(preferred);
      Objects.requireNonNull(minimum);
      if (margin < 0
          || gap < 0
          || margin > UiLayout.LIMIT
          || gap > UiLayout.LIMIT
          || preferred.width() > UiLayout.LIMIT
          || preferred.height() > UiLayout.LIMIT
          || minimum.width() > preferred.width()
          || minimum.height() > preferred.height())
        throw new IllegalArgumentException("Use finite popup extents with minimum <= preferred");
    }
  }

  public static Result dialog(Offer offer) {
    Objects.requireNonNull(offer);
    var inner = interior(offer);
    if (inner.isEmpty()) return noSpace();
    var box = inner.orElseThrow();
    int width = Math.min(box.width(), offer.preferred().width());
    int height = Math.min(box.height(), offer.preferred().height());
    return new Placed(
        new FormGeometry.Placement(
            box.x() + (box.width() - width) / 2,
            box.y() + (box.height() - height) / 2,
            width,
            height),
        Optional.empty());
  }

  public static Result popover(
      Offer offer, Anchor anchor, Side preferredSide, Alignment alignment, boolean rightToLeft) {
    Objects.requireNonNull(offer);
    Objects.requireNonNull(anchor);
    Objects.requireNonNull(preferredSide);
    Objects.requireNonNull(alignment);
    var inner = interior(offer);
    if (inner.isEmpty()) return noSpace();
    var box = inner.orElseThrow();
    var visible =
        anchor
            .clip()
            .flatMap(clip -> FormGeometry.intersection(anchor.border(), clip))
            .flatMap(clip -> FormGeometry.intersection(clip, box));
    if (visible.isEmpty())
      return new Refused("popup.anchor_unavailable", "The popup anchor is no longer visible.");
    var border = visible.orElseThrow();
    var order = order(preferredSide);
    // Prefer a full-sized placement, including a flip, before reducing its extent.
    for (boolean fullSize : List.of(true, false)) {
      for (var side : order) {
        var room = sideRoom(box, border, side, offer.gap(), rightToLeft);
        int width = Math.min(room.width(), offer.preferred().width());
        int height = Math.min(room.height(), offer.preferred().height());
        if (width < offer.minimum().width()
            || height < offer.minimum().height()
            || fullSize
                && (width != offer.preferred().width() || height != offer.preferred().height()))
          continue;
        boolean vertical = side == Side.BELOW || side == Side.ABOVE;
        int x, y;
        if (vertical) {
          x = aligned(border.x(), border.width(), width, alignment, rightToLeft);
          x = clamp(x, room.x(), (long) room.x() + room.width() - width);
          y = side == Side.BELOW ? room.y() : room.y() + room.height() - height;
        } else {
          y = aligned(border.y(), border.height(), height, alignment, false);
          y = clamp(y, room.y(), (long) room.y() + room.height() - height);
          boolean left = side == Side.START != rightToLeft;
          x = left ? room.x() + room.width() - width : room.x();
        }
        return new Placed(new FormGeometry.Placement(x, y, width, height), Optional.of(side));
      }
    }
    return noSpace();
  }

  private static Optional<FormGeometry.Placement> interior(Offer offer) {
    var outer = offer.viewport();
    long width = (long) outer.width() - 2L * offer.margin();
    long height = (long) outer.height() - 2L * offer.margin();
    if (width < offer.minimum().width() || height < offer.minimum().height())
      return Optional.empty();
    return Optional.of(
        new FormGeometry.Placement(
            Math.addExact(outer.x(), offer.margin()),
            Math.addExact(outer.y(), offer.margin()),
            (int) width,
            (int) height));
  }

  private static FormGeometry.Placement sideRoom(
      FormGeometry.Placement box, FormGeometry.Placement anchor, Side side, int gap, boolean rtl) {
    long right = (long) box.x() + box.width(), bottom = (long) box.y() + box.height();
    return switch (side) {
      case BELOW -> {
        long top = Math.min(bottom, (long) anchor.y() + anchor.height() + gap);
        yield new FormGeometry.Placement(box.x(), (int) top, box.width(), (int) (bottom - top));
      }
      case ABOVE ->
          new FormGeometry.Placement(
              box.x(), box.y(), box.width(), (int) Math.max(0L, (long) anchor.y() - gap - box.y()));
      case START, END -> {
        if (side == Side.START != rtl) {
          yield new FormGeometry.Placement(
              box.x(),
              box.y(),
              (int) Math.max(0L, (long) anchor.x() - gap - box.x()),
              box.height());
        }
        long left = Math.min(right, (long) anchor.x() + anchor.width() + gap);
        yield new FormGeometry.Placement((int) left, box.y(), (int) (right - left), box.height());
      }
    };
  }

  private static int aligned(int start, int span, int extent, Alignment alignment, boolean rtl) {
    long offset =
        switch (alignment) {
          case START -> rtl ? (long) span - extent : 0;
          case CENTER -> Math.floorDiv((long) span - extent, 2);
          case END -> rtl ? 0 : (long) span - extent;
        };
    return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, start + offset));
  }

  private static int clamp(int value, long lower, long upper) {
    return (int) Math.max(lower, Math.min(upper, value));
  }

  private static List<Side> order(Side side) {
    return switch (side) {
      case BELOW -> List.of(Side.BELOW, Side.ABOVE, Side.END, Side.START);
      case ABOVE -> List.of(Side.ABOVE, Side.BELOW, Side.END, Side.START);
      case START -> List.of(Side.START, Side.END, Side.BELOW, Side.ABOVE);
      case END -> List.of(Side.END, Side.START, Side.BELOW, Side.ABOVE);
    };
  }

  private static void check(FormGeometry.Placement box) {
    if (box.width() < 0
        || box.height() < 0
        || (long) box.x() + box.width() > Integer.MAX_VALUE
        || (long) box.y() + box.height() > Integer.MAX_VALUE)
      throw new IllegalArgumentException("Use a finite logical GUI rectangle");
  }

  private static Refused noSpace() {
    return new Refused("popup.no_space", "There is not enough room to open this popup.");
  }

  private PopupLayout() {}
}
