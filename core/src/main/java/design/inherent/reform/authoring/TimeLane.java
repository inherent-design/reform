package design.inherent.reform.authoring;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * Immutable prepared key geometry and navigation. Original owners retain selection, disclosure, key
 * admission, commands, history, and persistence; this snapshot grants no authority.
 */
public final class TimeLane {
  public static final int MAXIMUM_HIT_CANDIDATES = 64;

  /** Exact lane-local owner identity, independent of time, caption, or list position. */
  public record Entry(String id, TimeCurve.Key key) {
    public Entry {
      if (!Objects.requireNonNull(id).matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}"))
        throw new IllegalArgumentException("Expected a bounded lane key identity");
      Objects.requireNonNull(key);
    }
  }

  public enum Direction {
    PREVIOUS,
    NEXT
  }

  /**
   * One inclusive time window and its local measured width, shared by projection and hit testing.
   */
  public record Viewport(TimeCurve.Domain domain, double first, double last, double width) {
    public Viewport {
      Objects.requireNonNull(domain);
      finite(first);
      finite(last);
      finite(width);
      if (first >= last || width <= 0)
        throw new IllegalArgumentException(
            "A lane viewport requires increasing time and positive width");
    }

    /**
     * Move displayed content by local GUI pixels, keeping this domain and width. Positive deltas
     * move keys right and the time window earlier. This is finite display arithmetic, not a key
     * edit, integer-time conversion, selection, or seek.
     */
    public Viewport pan(double deltaPixels) {
      finite(deltaPixels);
      if (deltaPixels == 0) return this;
      double shift = -deltaPixels / width;
      finite(shift);
      var moved =
          new Viewport(
              domain, interpolate(first, last, shift), interpolate(first, last, 1 + shift), width);
      if (moved.first() == first && moved.last() == last)
        throw new IllegalArgumentException("The requested lane pan is not representable");
      return moved;
    }

    /**
     * Scale the visible span about a local visible cursor. A scale below one zooms in; a scale
     * above one zooms out. The anchor retains its original displayed time within ordinary double
     * precision. Neither the source keys nor any transport sample changes.
     */
    public Viewport zoom(double anchorX, double spanScale) {
      finite(anchorX);
      finite(spanScale);
      if (anchorX < 0 || anchorX > width || spanScale <= 0)
        throw new IllegalArgumentException("A lane zoom needs a visible anchor and positive scale");
      if (spanScale == 1) return this;
      double anchor = sampleAt(anchorX).time();
      var zoomed =
          new Viewport(
              domain,
              interpolate(anchor, first, spanScale),
              interpolate(anchor, last, spanScale),
              width);
      if (zoomed.first() == first && zoomed.last() == last)
        throw new IllegalArgumentException("The requested lane zoom is not representable");
      return zoomed;
    }

    /** Offscreen samples stay offscreen; they are never clamped onto a visible endpoint. */
    public OptionalDouble project(TimeCurve.Sample sample) {
      sameDomain(domain, sample.domain());
      if (sample.time() < first || sample.time() > last) return OptionalDouble.empty();
      return OptionalDouble.of(fraction(sample.time(), first, last) * width);
    }

    /** A local visible coordinate, not a native integer key or an acknowledged transport sample. */
    public TimeCurve.Sample sampleAt(double x) {
      finite(x);
      if (x < 0 || x > width)
        throw new IllegalArgumentException("The coordinate is outside the lane viewport");
      if (x == 0) return new TimeCurve.Sample(domain, first);
      if (x == width) return new TimeCurve.Sample(domain, last);
      double t = x / width;
      double time = first < 0 && last > 0 ? first * (1 - t) + last * t : first + (last - first) * t;
      return new TimeCurve.Sample(domain, time);
    }
  }

  public record Projected(Entry entry, double x) {
    public Projected {
      Objects.requireNonNull(entry);
      finite(x);
    }
  }

  /** Total includes every matching key; the bounded prefix does not silently select a winner. */
  public record Matches(int total, List<Projected> candidates) {
    public Matches {
      candidates = List.copyOf(candidates);
      if (total < candidates.size() || total > TimeCurve.MAXIMUM_KEYS || total < 0)
        throw new IllegalArgumentException("Invalid lane match count");
    }
  }

  /**
   * One local time/value plane. Increasing values project upward. These display bounds neither
   * constrain authored values nor convert their units or time domain.
   */
  public record Plane(Viewport viewport, double minimumValue, double maximumValue, double height) {
    public Plane {
      Objects.requireNonNull(viewport);
      finite(minimumValue);
      finite(maximumValue);
      finite(height);
      if (minimumValue >= maximumValue || height <= 0)
        throw new IllegalArgumentException(
            "A lane plane needs increasing values and positive height");
    }

    /** Project an original-unit position without clipping an active captured proposal. */
    public Coordinates coordinates(Position position) {
      Objects.requireNonNull(position);
      sameDomain(viewport.domain(), position.sample().domain());
      return new Coordinates(
          fraction(position.sample().time(), viewport.first(), viewport.last()) * viewport.width(),
          (1 - fraction(position.value(), minimumValue, maximumValue)) * height);
    }

    /**
     * Convert measured local coordinates without clamping or converting authored time units.
     * Captured input may continue outside the plane. The original owner must explicitly admit the
     * resulting time/value, including integer-key snapping or refusal.
     */
    public Position positionAt(double x, double y) {
      finite(x);
      finite(y);
      double time = interpolate(viewport.first(), viewport.last(), x / viewport.width());
      double value = interpolate(maximumValue, minimumValue, y / height);
      return new Position(new TimeCurve.Sample(viewport.domain(), time), value);
    }
  }

  /** Finite measured coordinates; captured proposals may remain outside the displayed plane. */
  public record Coordinates(double x, double y) {
    public Coordinates {
      finite(x);
      finite(y);
    }
  }

  /** Display/sample coordinates only, never an accepted owner key or a time-domain conversion. */
  public record Position(TimeCurve.Sample sample, double value) {
    public Position {
      Objects.requireNonNull(sample);
      finite(value);
    }
  }

  private static double interpolate(double first, double last, double fraction) {
    if (fraction == 0) return first;
    if (fraction == 1) return last;
    double span = last - first;
    double value =
        Double.isFinite(span)
            ? Math.fma(span, fraction, first)
            : first * (1 - fraction) + last * fraction;
    finite(value);
    return value;
  }

  /** A visible original key and its local coordinates, shared by drawing and hit testing. */
  public record Point(Entry entry, double x, double y) {
    public Point {
      Objects.requireNonNull(entry);
      finite(x);
      finite(y);
    }
  }

  /** Counts every matching visible key; a bounded result never selects an overlap winner. */
  public record PointMatches(int total, List<Point> candidates) {
    public PointMatches {
      Objects.requireNonNull(candidates);
      if (total < 0 || total > TimeCurve.MAXIMUM_KEYS || candidates.size() > total)
        throw new IllegalArgumentException("Invalid lane point match count");
      candidates = List.copyOf(candidates);
    }
  }

  private final TimeCurve curve;
  private final List<Entry> entries;
  private final Map<String, Integer> indices;

  private TimeLane(TimeCurve curve, List<Entry> entries, Map<String, Integer> indices) {
    this.curve = curve;
    this.entries = entries;
    this.indices = Map.copyOf(indices);
  }

  /**
   * Prepare outside painting after complete original-owner validation. Uses the existing curve's
   * key/mode/time bounds without sorting, merging, or assigning replacement identities.
   */
  public static TimeLane prepare(
      TimeCurve.Domain domain, List<Entry> entries, Set<TimeCurve.Interpolation> admitted) {
    Objects.requireNonNull(entries);
    if (entries.size() > TimeCurve.MAXIMUM_KEYS)
      throw new IllegalArgumentException("A time lane accepts at most 4096 keys");
    var owned = List.copyOf(entries);
    var indices = new HashMap<String, Integer>();
    for (int i = 0; i < owned.size(); i++)
      if (indices.put(owned.get(i).id(), i) != null)
        throw new IllegalArgumentException("Lane key identities must be unique");
    var curve = TimeCurve.compile(domain, owned.stream().map(Entry::key).toList(), admitted);
    return new TimeLane(curve, owned, indices);
  }

  public TimeCurve curve() {
    return curve;
  }

  public List<Entry> entries() {
    return entries;
  }

  public Optional<Entry> find(String id) {
    Integer index = indices.get(Objects.requireNonNull(id));
    return index == null ? Optional.empty() : Optional.of(entries.get(index));
  }

  /** Stale IDs refuse; reaching an end returns empty rather than wrapping or changing selection. */
  public Optional<Entry> neighbor(String id, Direction direction) {
    int next = requireIndex(id) + (Objects.requireNonNull(direction) == Direction.NEXT ? 1 : -1);
    return next < 0 || next >= entries.size() ? Optional.empty() : Optional.of(entries.get(next));
  }

  /** Projects only the bounded prefix; the full inclusive visible count remains available. */
  public Matches visible(Viewport viewport, int maximumCandidates) {
    requireViewport(viewport);
    limit(maximumCandidates, TimeCurve.MAXIMUM_KEYS);
    int first = lower(viewport.first());
    int last = upper(viewport.last());
    var result = new ArrayList<Projected>();
    for (int i = first; i < last && result.size() < maximumCandidates; i++)
      result.add(projected(viewport, entries.get(i)));
    return new Matches(last - first, result);
  }

  /**
   * Counts all visible keys in the pixel radius using the same projected coordinates as drawing.
   * Work is at most 4096 projections; at most 64 candidates are retained in authored time order.
   */
  public Matches hit(Viewport viewport, double x, double radius, int maximumCandidates) {
    requireViewport(viewport);
    finite(x);
    finite(radius);
    if (radius < 0) throw new IllegalArgumentException("A hit radius must be nonnegative");
    limit(maximumCandidates, MAXIMUM_HIT_CANDIDATES);
    int count = 0;
    var result = new ArrayList<Projected>();
    int last = upper(viewport.last());
    for (int i = lower(viewport.first()); i < last; i++) {
      var entry = entries.get(i);
      double projected =
          viewport.project(new TimeCurve.Sample(curve.domain(), entry.key().time())).orElseThrow();
      if (Math.abs(projected - x) <= radius) {
        count++;
        if (result.size() < maximumCandidates) result.add(new Projected(entry, projected));
      }
    }
    return new Matches(count, result);
  }

  /** Stale IDs refuse; keys outside either display axis remain offscreen rather than clamped. */
  public Optional<Point> project(String id, Plane plane) {
    requireViewport(plane.viewport());
    var entry = entries.get(requireIndex(id));
    return plane
                .viewport()
                .project(new TimeCurve.Sample(curve.domain(), entry.key().time()))
                .isEmpty()
            || !visibleValue(plane, entry)
        ? Optional.empty()
        : Optional.of(point(plane, entry));
  }

  /** Inclusive rectangular clipping with complete counts and a bounded authored-order prefix. */
  public PointMatches visiblePoints(Plane plane, int maximumCandidates) {
    requireViewport(plane.viewport());
    limit(maximumCandidates, TimeCurve.MAXIMUM_KEYS);
    int total = 0;
    var points = new ArrayList<Point>();
    int last = upper(plane.viewport().last());
    for (int i = lower(plane.viewport().first()); i < last; i++) {
      var entry = entries.get(i);
      if (!visibleValue(plane, entry)) continue;
      total++;
      if (points.size() < maximumCandidates) points.add(point(plane, entry));
    }
    return new PointMatches(total, points);
  }

  /**
   * Circular hits use the same visible points as drawing. A pointer outside the plane hits nothing,
   * even when its radius overlaps an edge. At most 4096 keys are examined and 64 retained.
   */
  public PointMatches hitPoints(
      Plane plane, double x, double y, double radius, int maximumCandidates) {
    return hitPoints(plane, x, y, radius, 0, maximumCandidates);
  }

  /**
   * One explicit page of the same ordered hit group. Counts at most 4096 keys and retains at most
   * 64; an exhausted page is empty with the full hit count, never wrapped or silently substituted.
   */
  public PointMatches hitPoints(
      Plane plane, double x, double y, double radius, int offset, int maximumCandidates) {
    requireViewport(plane.viewport());
    finite(x);
    finite(y);
    finite(radius);
    if (radius < 0) throw new IllegalArgumentException("A hit radius must be nonnegative");
    if (offset < 0 || offset > TimeCurve.MAXIMUM_KEYS)
      throw new IllegalArgumentException("A hit page offset must be within the lane key bound");
    limit(maximumCandidates, MAXIMUM_HIT_CANDIDATES);
    if (x < 0 || x > plane.viewport().width() || y < 0 || y > plane.height())
      return new PointMatches(0, List.of());
    int total = 0;
    var points = new ArrayList<Point>();
    int last = upper(plane.viewport().last());
    for (int i = lower(plane.viewport().first()); i < last; i++) {
      var entry = entries.get(i);
      if (!visibleValue(plane, entry)) continue;
      var point = point(plane, entry);
      if (Math.hypot(point.x() - x, point.y() - y) > radius) continue;
      if (total >= offset && points.size() < maximumCandidates) points.add(point);
      total++;
    }
    return new PointMatches(total, points);
  }

  private static boolean visibleValue(Plane plane, Entry entry) {
    return entry.key().value() >= plane.minimumValue()
        && entry.key().value() <= plane.maximumValue();
  }

  private Point point(Plane plane, Entry entry) {
    return new Point(
        entry,
        plane
            .viewport()
            .project(new TimeCurve.Sample(curve.domain(), entry.key().time()))
            .orElseThrow(),
        (1 - fraction(entry.key().value(), plane.minimumValue(), plane.maximumValue()))
            * plane.height());
  }

  private static double fraction(double value, double first, double last) {
    double span = last - first;
    return Double.isFinite(span)
        ? (value - first) / span
        : (value / 2 - first / 2) / (last / 2 - first / 2);
  }

  /**
   * Reveal the actual key without selecting it. Preserves width and time span or refuses an
   * unrepresentable shift; it never rounds a native key, edits the curve, or clamps another key.
   */
  public Viewport reveal(String id, Viewport viewport) {
    requireViewport(viewport);
    double time = entries.get(requireIndex(id)).key().time();
    if (time >= viewport.first() && time <= viewport.last()) return viewport;
    double span = viewport.last() - viewport.first();
    finite(span);
    var revealed =
        time < viewport.first()
            ? new Viewport(curve.domain(), time, time + span, viewport.width())
            : new Viewport(curve.domain(), time - span, time, viewport.width());
    if (revealed.last() - revealed.first() != span)
      throw new IllegalArgumentException("The shifted lane span is not exactly representable");
    return revealed;
  }

  /** Reveal the original point on both axes, preserving the two spans or refusing overflow. */
  public Plane revealPoint(String id, Plane plane) {
    Objects.requireNonNull(plane);
    requireViewport(plane.viewport());
    var entry = entries.get(requireIndex(id));
    var viewport = reveal(id, plane.viewport());
    double minimum = plane.minimumValue(), maximum = plane.maximumValue();
    double value = entry.key().value();
    if (value < minimum || value > maximum) {
      double span = maximum - minimum;
      finite(span);
      if (value < minimum) {
        minimum = value;
        maximum = value + span;
      } else {
        minimum = value - span;
        maximum = value;
      }
      if (maximum - minimum != span)
        throw new IllegalArgumentException("The shifted value span is not exactly representable");
    }
    if (viewport == plane.viewport()
        && minimum == plane.minimumValue()
        && maximum == plane.maximumValue()) return plane;
    return new Plane(viewport, minimum, maximum, plane.height());
  }

  private Projected projected(Viewport viewport, Entry entry) {
    return new Projected(
        entry,
        viewport.project(new TimeCurve.Sample(curve.domain(), entry.key().time())).orElseThrow());
  }

  private int requireIndex(String id) {
    Integer index = indices.get(Objects.requireNonNull(id));
    if (index == null) throw new IllegalArgumentException("The lane key is unavailable");
    return index;
  }

  private void requireViewport(Viewport viewport) {
    sameDomain(curve.domain(), viewport.domain());
  }

  private int lower(double time) {
    int low = 0, high = entries.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (entries.get(middle).key().time() < time) low = middle + 1;
      else high = middle;
    }
    return low;
  }

  private int upper(double time) {
    int low = 0, high = entries.size();
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (entries.get(middle).key().time() <= time) low = middle + 1;
      else high = middle;
    }
    return low;
  }

  private static void sameDomain(TimeCurve.Domain first, TimeCurve.Domain second) {
    if (!first.equals(second)) throw new IllegalArgumentException("The lane time domain differs");
  }

  private static void limit(int value, int maximum) {
    if (value < 1 || value > maximum)
      throw new IllegalArgumentException("The lane candidate limit is outside its declared bound");
  }

  private static void finite(double value) {
    if (!Double.isFinite(value))
      throw new IllegalArgumentException("Lane coordinates must be finite");
  }
}
