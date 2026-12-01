package example;

import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import java.util.List;
import java.util.Set;

/** Packaged API consumer of an immutable explicit-time curve, without a game or clock owner. */
final class TimeCurves {
  static void verify() {
    var ticks = new TimeCurve.Domain("example:replay_ticks");
    var curve =
        TimeCurve.compile(
            ticks,
            List.of(
                new TimeCurve.Key(10, 0, TimeCurve.Interpolation.LINEAR),
                new TimeCurve.Key(20, 100, TimeCurve.Interpolation.STEP)),
            Set.of(TimeCurve.Interpolation.LINEAR, TimeCurve.Interpolation.STEP));
    if (curve.sample(new TimeCurve.Sample(ticks, 9)).isPresent())
      throw new AssertionError("Before-first evaluation invented an authored value");
    for (double time : new double[] {15, 19, 12.5, 15, 15}) {
      double expected = (time - 10) * 10;
      if (curve.sample(new TimeCurve.Sample(ticks, time)).orElseThrow() != expected)
        throw new AssertionError("Explicit backward or repeated evaluation changed meaning");
    }
    try {
      curve.sample(new TimeCurve.Sample(new TimeCurve.Domain("example:output_frames"), 15));
      throw new AssertionError("An output-frame index was treated as a replay tick");
    } catch (IllegalArgumentException differentDomain) {
      // The owner must supply an explicit conversion, not an equal-looking number.
    }
    var seconds =
        new ExactTime.Domain(ExactTime.Unit.SECONDS, new TimeCurve.Domain("example:output"));
    var rate = new ExactTime.FrameRate(30000, 1001);
    var boundary = ExactTime.frameBoundary(seconds, 30000, rate);
    if (boundary.wholeUnitsExact() != 1001 || boundary.frameIndexExact(rate) != 30000)
      throw new AssertionError("Rational frame boundaries changed the exact output index");
    var adjacent = ExactTime.frameBoundary(seconds, Long.MAX_VALUE - 1, rate);
    var last = ExactTime.frameBoundary(seconds, Long.MAX_VALUE, rate);
    if (adjacent.compareTo(last) >= 0 || last.frameIndexExact(rate) != Long.MAX_VALUE)
      throw new AssertionError("Distinct large frame indices collapsed or overflowed");
  }

  private TimeCurves() {}
}
