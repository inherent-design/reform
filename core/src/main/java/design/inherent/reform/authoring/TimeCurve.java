package design.inherent.reform.authoring;

import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;

/** Immutable numeric evaluation at an explicit time; not a clock, document, or history owner. */
public final class TimeCurve {
  public static final int MAXIMUM_KEYS = 4096;

  public enum Interpolation {
    STEP,
    LINEAR,
    SMOOTH,
    LOG
  }

  /** Caller-declared time meaning, never inferred from a numeric value or display caption. */
  public record Domain(String id) {
    public Domain {
      if (!Objects.requireNonNull(id).matches("[a-z0-9][a-z0-9_.:/-]{0,127}"))
        throw new IllegalArgumentException("Expected a bounded time-domain identity");
    }
  }

  /** The caller supplies the current sample; repeated evaluation advances no state. */
  public record Sample(Domain domain, double time) {
    public Sample {
      Objects.requireNonNull(domain);
      finite(time);
    }
  }

  /** Interpolation applies from this key toward the next key; exact keys retain exact values. */
  public record Key(double time, double value, Interpolation interpolation) {
    public Key {
      finite(time);
      finite(value);
      Objects.requireNonNull(interpolation);
    }
  }

  private final Domain domain;
  private final List<Key> keys;

  private TimeCurve(Domain domain, List<Key> keys) {
    this.domain = domain;
    this.keys = keys;
  }

  /**
   * Compile outside rendering after original parameter validation. Refuses conflicts without
   * sorting, merging, clipping, or changing the caller's authored data.
   */
  public static TimeCurve compile(Domain domain, List<Key> keys, Set<Interpolation> admitted) {
    Objects.requireNonNull(domain);
    Objects.requireNonNull(keys);
    Objects.requireNonNull(admitted);
    if (keys.size() > MAXIMUM_KEYS)
      throw new IllegalArgumentException("A time curve accepts at most 4096 keys");
    var modes = Set.copyOf(admitted);
    if (modes.isEmpty())
      throw new IllegalArgumentException("Declare at least one admitted interpolation mode");
    var frozen = List.copyOf(keys);
    for (int i = 0; i < frozen.size(); i++) {
      var key = frozen.get(i);
      if (!modes.contains(key.interpolation()))
        throw new IllegalArgumentException("The parameter does not admit this interpolation mode");
      if (i > 0 && key.time() <= frozen.get(i - 1).time())
        throw new IllegalArgumentException("Time keys must be strictly increasing and unique");
      if (key.interpolation() == Interpolation.LOG
          && (key.value() <= 0 || i + 1 < frozen.size() && frozen.get(i + 1).value() <= 0))
        throw new IllegalArgumentException("Log interpolation requires positive endpoint values");
    }
    return new TimeCurve(domain, frozen);
  }

  public Domain domain() {
    return domain;
  }

  public List<Key> keys() {
    return keys;
  }

  /** Before the first key is unavailable; after the last key its value holds. */
  public OptionalDouble sample(Sample sample) {
    Objects.requireNonNull(sample);
    if (!domain.equals(sample.domain()))
      throw new IllegalArgumentException("The sample belongs to a different time domain");
    int low = 0, high = keys.size() - 1;
    while (low <= high) {
      int middle = (low + high) >>> 1;
      double time = keys.get(middle).time();
      if (time < sample.time()) low = middle + 1;
      else if (time > sample.time()) high = middle - 1;
      else return OptionalDouble.of(keys.get(middle).value());
    }
    if (high < 0) return OptionalDouble.empty();
    var first = keys.get(high);
    if (low == keys.size() || first.interpolation() == Interpolation.STEP)
      return OptionalDouble.of(first.value());
    var second = keys.get(low);
    if (first.value() == second.value()) return OptionalDouble.of(first.value());
    double span = second.time() - first.time();
    // Halving keeps the ratio finite even when two finite endpoint times span overflow.
    double t =
        Double.isFinite(span)
            ? (sample.time() - first.time()) / span
            : (sample.time() / 2 - first.time() / 2) / (second.time() / 2 - first.time() / 2);
    if (first.interpolation() == Interpolation.SMOOTH) t = t * t * (3 - 2 * t);
    double value =
        first.interpolation() == Interpolation.LOG
            ? StrictMath.exp(
                blend(StrictMath.log(first.value()), StrictMath.log(second.value()), t))
            : blend(first.value(), second.value(), t);
    finite(value);
    return OptionalDouble.of(value);
  }

  private static double blend(double first, double second, double t) {
    // Opposite signs can overflow their difference even though every convex result is finite.
    return first < 0 && second > 0 || first > 0 && second < 0
        ? first * (1 - t) + second * t
        : first + (second - first) * t;
  }

  private static void finite(double value) {
    if (!Double.isFinite(value))
      throw new IllegalArgumentException("Time-curve values and times must be finite");
  }
}
