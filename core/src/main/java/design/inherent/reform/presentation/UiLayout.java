package design.inherent.reform.presentation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Finite intrinsic width allocation. Layout has no input, source, effect, or native ownership. */
public final class UiLayout {
  public static final int LIMIT = 1_000_000;

  public enum Alignment {
    START,
    CENTER,
    END
  }

  public record Offer(int minimum, int preferred, int maximum, int grow, int shrink) {
    public Offer {
      if (minimum < 1
          || minimum > preferred
          || preferred > maximum
          || maximum > LIMIT
          || grow < 0
          || grow > 1000
          || shrink < 0
          || shrink > 1000)
        throw new IllegalArgumentException(
            "Use finite ordered layout offers and nonnegative weights");
    }

    public static Offer flexible(int minimum, int preferred) {
      return new Offer(minimum, preferred, LIMIT, 1, 1);
    }

    public static Offer fixed(int width) {
      return new Offer(width, width, width, 0, 0);
    }
  }

  /** Ordinary rows preserve the original two-component public record shape. */
  public record Row(int minimumGap, int maximumGap) {
    public Row {
      if (minimumGap < 0 || minimumGap > maximumGap || maximumGap > 1024)
        throw new IllegalArgumentException("Use bounded ordered layout gaps");
    }
  }

  public record Browser(Row row) {
    public Browser {
      Objects.requireNonNull(row);
    }
  }

  public record Height(Offer offer, Alignment alignment) {
    public Height {
      Objects.requireNonNull(offer);
      Objects.requireNonNull(alignment);
    }
  }

  public sealed interface FrameSpec permits Frame, HeightFrame {
    Frame frame();

    java.util.Optional<Height> heightSpec();
  }

  /** The original width-frame shape remains usable in existing record patterns. */
  public record Frame(Offer width, int padding, Alignment alignment) implements FrameSpec {
    public Frame {
      Objects.requireNonNull(width);
      Objects.requireNonNull(alignment);
      if (padding < 0 || padding > 1024)
        throw new IllegalArgumentException("Use bounded nonnegative frame padding");
    }

    public Frame frame() {
      return this;
    }

    public java.util.Optional<Height> heightSpec() {
      return java.util.Optional.empty();
    }

    public HeightFrame withHeight(Offer height, Alignment vertical) {
      return new HeightFrame(this, new Height(height, vertical));
    }
  }

  public record HeightFrame(Frame frame, Height height) implements FrameSpec {
    public HeightFrame {
      Objects.requireNonNull(frame);
      Objects.requireNonNull(height);
    }

    public java.util.Optional<Height> heightSpec() {
      return java.util.Optional.of(height);
    }
  }

  /** Widths remain in authored order. Stacked children receive individual vertical placements. */
  public record Allocation(List<Integer> widths, int gap, boolean stacked, boolean minimumUnmet) {
    public Allocation {
      widths = List.copyOf(widths);
    }
  }

  public record Framed(
      int x, int width, int contentX, int contentWidth, int padding, boolean minimumUnmet) {}

  public static Framed frame(FrameSpec spec, int available) {
    return frame(spec.frame(), available);
  }

  public static Framed frame(Frame spec, int available) {
    finite(available);
    int width = Math.min(available, spec.width().maximum());
    if (spec.width().grow() == 0) width = Math.min(width, spec.width().preferred());
    int x =
        switch (spec.alignment()) {
          case START -> 0;
          case CENTER -> (available - width) / 2;
          case END -> available - width;
        };
    int padding = Math.min(spec.padding(), (width - 1) / 2);
    return new Framed(
        x,
        width,
        x + padding,
        width - padding * 2,
        padding,
        width < spec.width().minimum() || padding != spec.padding());
  }

  /**
   * Natural content overflows into the existing scroll extent; a frame never clips its controls.
   */
  public record VerticalFrame(int height, int contentY, boolean minimumUnmet, boolean overflow) {}

  public static VerticalFrame frameHeight(FrameSpec spec, int available, int natural, int padding) {
    finite(available);
    if (natural < 0 || padding < 0 || padding > 1024)
      throw new IllegalArgumentException("Use finite natural content and resolved frame padding");
    int required = Math.addExact(natural, Math.multiplyExact(2, padding));
    if (spec.heightSpec().isEmpty()) return new VerticalFrame(required, padding, false, false);
    var height = spec.heightSpec().orElseThrow();
    var offer = height.offer();
    int proposed = Math.min(available, offer.maximum());
    if (offer.grow() == 0) proposed = Math.min(proposed, offer.preferred());
    int actual = Math.max(required, proposed);
    int spare = actual - required;
    int offset =
        switch (height.alignment()) {
          case START -> 0;
          case CENTER -> spare / 2;
          case END -> spare;
        };
    return new VerticalFrame(
        actual, padding + offset, proposed < offer.minimum(), required > proposed);
  }

  /** Complete the width plan using actual wrapped adjacent height, never window pixel density. */
  public static Allocation fitHeight(
      Browser spec,
      List<Offer> offers,
      int width,
      int bodyHeight,
      int measuredHeight,
      Allocation adjacent) {
    finite(width);
    finite(bodyHeight);
    if (measuredHeight < 0) throw new IllegalArgumentException("Use a nonnegative measured height");
    Objects.requireNonNull(spec);
    Objects.requireNonNull(adjacent);
    if (offers.isEmpty() || offers.size() > 64 || adjacent.widths().size() != offers.size())
      throw new IllegalArgumentException("Height planning needs the original finite row offers");
    if (adjacent.stacked() || measuredHeight <= bodyHeight) return adjacent;
    return new Allocation(
        offers.stream().map(offer -> Math.min(width, offer.maximum())).toList(),
        spec.row().minimumGap(),
        true,
        offers.stream().anyMatch(offer -> offer.minimum() > width));
  }

  public static Allocation row(Browser spec, List<Offer> offers, int available) {
    return row(spec.row(), offers, available);
  }

  public static Allocation row(Row spec, List<Offer> offers, int available) {
    finite(available);
    Objects.requireNonNull(spec);
    Objects.requireNonNull(offers);
    if (offers.isEmpty() || offers.size() > 64)
      throw new IllegalArgumentException("A row needs one to 64 finite children");
    offers = List.copyOf(offers);
    long gaps = (long) spec.minimumGap() * (offers.size() - 1);
    long minimum = gaps;
    for (var offer : offers) minimum += offer.minimum();
    if (minimum > available) {
      var widths = new ArrayList<Integer>();
      boolean unmet = false;
      for (var offer : offers) {
        widths.add(Math.min(available, offer.maximum()));
        unmet |= offer.minimum() > available;
      }
      return new Allocation(widths, spec.minimumGap(), true, unmet);
    }
    int usable = available - (int) gaps;
    int[] widths = new int[offers.size()];
    long total = 0;
    for (int i = 0; i < widths.length; i++) total += widths[i] = offers.get(i).preferred();
    boolean grow = total < usable;
    long remaining = Math.abs(usable - total);
    // Each incomplete pass saturates a bound; a complete nonsaturating pass consumes the delta.
    for (int pass = 0; remaining > 0 && pass <= widths.length; pass++) {
      long weights = 0;
      for (int i = 0; i < widths.length; i++) {
        var offer = offers.get(i);
        if (grow ? widths[i] < offer.maximum() : widths[i] > offer.minimum())
          weights += grow ? offer.grow() : offer.shrink();
      }
      if (weights == 0) break;
      long budget = remaining, moved = 0;
      for (int i = 0; i < widths.length; i++) {
        var offer = offers.get(i);
        int capacity = grow ? offer.maximum() - widths[i] : widths[i] - offer.minimum();
        int weight = grow ? offer.grow() : offer.shrink();
        long share = Math.min(capacity, budget * weight / weights);
        widths[i] += grow ? (int) share : -(int) share;
        moved += share;
      }
      remaining -= moved;
      // Integral rounding residue is bounded by child count, never by viewport pixels.
      for (int i = 0; i < widths.length && remaining > 0; i++) {
        var offer = offers.get(i);
        if ((grow ? offer.grow() : offer.shrink()) > 0
            && (grow ? widths[i] < offer.maximum() : widths[i] > offer.minimum())) {
          widths[i] += grow ? 1 : -1;
          remaining--;
          moved++;
        }
      }
      if (moved == 0) break;
    }
    if (!grow && remaining > 0)
      return new Allocation(
          offers.stream().map(o -> Math.min(available, o.maximum())).toList(),
          spec.minimumGap(),
          true,
          false);
    var result = new ArrayList<Integer>();
    int used = 0;
    for (int width : widths) {
      result.add(width);
      used += width;
    }
    int gap =
        widths.length == 1
            ? 0
            : Math.min(
                spec.maximumGap(),
                spec.minimumGap()
                    + Math.max(0, available - used - (int) gaps) / (widths.length - 1));
    return new Allocation(result, gap, false, false);
  }

  /** Vertical flow never squeezes a viewport below its usable minimum. */
  public record VerticalAllocation(List<Integer> heights, boolean overflow, int unused) {
    public VerticalAllocation {
      heights = List.copyOf(heights);
    }
  }

  public static VerticalAllocation column(List<Offer> offers, int available) {
    if (available < 0 || available > LIMIT)
      throw new IllegalArgumentException("Use a finite nonnegative vertical remainder");
    Objects.requireNonNull(offers);
    if (offers.isEmpty() || offers.size() > 64)
      throw new IllegalArgumentException("A column needs one to 64 finite viewport offers");
    offers = List.copyOf(offers);
    long minimum = offers.stream().mapToLong(Offer::minimum).sum();
    List<Integer> heights;
    if (minimum > available) heights = offers.stream().map(Offer::minimum).toList();
    else {
      var plan = row(new Row(0, 0), offers, Math.max(1, available));
      heights = plan.stacked() ? offers.stream().map(Offer::preferred).toList() : plan.widths();
    }
    long used = heights.stream().mapToLong(Integer::longValue).sum();
    return new VerticalAllocation(heights, used > available, (int) Math.max(0, available - used));
  }

  private static void finite(int value) {
    if (value < 1 || value > LIMIT)
      throw new IllegalArgumentException("Use a finite positive layout proposal");
  }

  private UiLayout() {}
}
