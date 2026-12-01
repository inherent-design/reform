package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.TimeCurve.Domain;
import design.inherent.reform.authoring.TimeCurve.Interpolation;
import design.inherent.reform.authoring.TimeCurve.Key;
import design.inherent.reform.authoring.TimeCurve.Sample;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TimeCurveTest {
  private static final Domain REPLAY = new Domain("example:replay_ticks");
  private static final Set<Interpolation> ALL = EnumSet.allOf(Interpolation.class);

  private static TimeCurve curve(Key... keys) {
    return TimeCurve.compile(REPLAY, List.of(keys), ALL);
  }

  private static double sample(TimeCurve curve, double tick) {
    return curve.sample(new Sample(REPLAY, tick)).orElseThrow();
  }

  @Test
  void emptyAndBeforeFirstAreUnavailableRatherThanInventedDefaults() {
    assertTrue(curve().sample(new Sample(REPLAY, 10)).isEmpty());
    var curve = curve(new Key(10, 7, Interpolation.STEP));
    assertTrue(curve.sample(new Sample(REPLAY, 9.999)).isEmpty());
    assertEquals(7, sample(curve, 10));
    assertEquals(7, sample(curve, Double.MAX_VALUE));
  }

  @Test
  void exactKeysAndOutgoingStepsPreserveTheirOriginalValues() {
    var curve = curve(new Key(0, -0.0, Interpolation.STEP), new Key(10, 25, Interpolation.LINEAR));
    assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(sample(curve, 0)));
    assertEquals(-0.0, sample(curve, 9.999));
    assertEquals(25, sample(curve, 10));
  }

  @Test
  void linearAndCubicSmoothRetainDistinctFractionalMeanings() {
    var linear = curve(new Key(0, 0, Interpolation.LINEAR), new Key(8, 100, Interpolation.STEP));
    var smooth = curve(new Key(0, 0, Interpolation.SMOOTH), new Key(8, 100, Interpolation.STEP));
    assertEquals(25, sample(linear, 2));
    assertEquals(15.625, sample(smooth, 2));
    assertEquals(50, sample(smooth, 4));
  }

  @Test
  void positiveLogMappingIsExplicitAndDoesNotWrapAngles() {
    var log = curve(new Key(0, 1, Interpolation.LOG), new Key(2, 100, Interpolation.STEP));
    assertEquals(10, sample(log, 1), 1e-12);
    var angle =
        curve(new Key(0, -720, Interpolation.LINEAR), new Key(10, 1080, Interpolation.STEP));
    assertEquals(180, sample(angle, 5));
    assertEquals(1080, sample(angle, 10));
  }

  @Test
  void constantLogSegmentsRetainTheOriginalAcceptedValueExactly() {
    for (double value : new double[] {Double.MIN_VALUE, 1, Double.MAX_VALUE}) {
      var curve =
          curve(new Key(0, value, Interpolation.LOG), new Key(10, value, Interpolation.STEP));
      for (double time : new double[] {0, 0.001, 2.5, 5, 9.999, 10})
        assertEquals(
            Double.doubleToRawLongBits(value), Double.doubleToRawLongBits(sample(curve, time)));
    }
  }

  @Test
  void repeatedBackwardFractionalAndFrozenOrderDoesNotAdvanceState() {
    var curve = curve(new Key(0, 10, Interpolation.SMOOTH), new Key(10, 50, Interpolation.STEP));
    double expected = sample(curve, 2.25);
    for (double time : new double[] {9, 1, 10, 0, 2.25, 2.25, 8, 2.25}) {
      sample(curve, time);
      assertEquals(Double.doubleToLongBits(expected), Double.doubleToLongBits(sample(curve, 2.25)));
    }
  }

  @Test
  void timeDomainMismatchRefusesEvenWhenNumbersAreEqual() {
    var curve = curve(new Key(0, 1, Interpolation.STEP));
    for (String id : List.of("example:world_ticks", "example:seconds", "example:output_frames"))
      assertThrows(
          IllegalArgumentException.class, () -> curve.sample(new Sample(new Domain(id), 0)));
    assertEquals(1, curve.sample(new Sample(new Domain(REPLAY.id()), 0)).orElseThrow());
  }

  @Test
  void duplicateAndUnorderedTimesRefuseWithoutMutatingAuthoredData() {
    for (double second : new double[] {0, -0.0, -1}) {
      var keys =
          List.of(new Key(0, 1, Interpolation.LINEAR), new Key(second, 2, Interpolation.STEP));
      assertThrows(IllegalArgumentException.class, () -> TimeCurve.compile(REPLAY, keys, ALL));
      assertEquals(second, keys.get(1).time());
    }
  }

  @Test
  void originalInputAndPublishedKeysCannotMutateTheCompiledProgram() {
    var input = new ArrayList<>(List.of(new Key(0, 1, Interpolation.STEP)));
    var modes = EnumSet.of(Interpolation.STEP);
    var curve = TimeCurve.compile(REPLAY, input, modes);
    input.set(0, new Key(0, 99, Interpolation.STEP));
    modes.clear();
    assertEquals(1, sample(curve, 0));
    assertThrows(UnsupportedOperationException.class, () -> curve.keys().clear());
  }

  @Test
  void modesAndLogEndpointValidityAreCheckedAtCompilation() {
    var keys = List.of(new Key(0, 1, Interpolation.LINEAR));
    assertThrows(IllegalArgumentException.class, () -> TimeCurve.compile(REPLAY, keys, Set.of()));
    assertThrows(
        IllegalArgumentException.class,
        () -> TimeCurve.compile(REPLAY, keys, Set.of(Interpolation.STEP)));
    for (double bad : new double[] {0, -1}) {
      assertThrows(IllegalArgumentException.class, () -> curve(new Key(0, bad, Interpolation.LOG)));
      assertThrows(
          IllegalArgumentException.class,
          () -> curve(new Key(0, 1, Interpolation.LOG), new Key(10, bad, Interpolation.STEP)));
    }
  }

  @Test
  void nonfiniteDataAndOversizedDomainsRefuseBeforeEvaluation() {
    for (double bad :
        new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
      assertThrows(IllegalArgumentException.class, () -> new Key(bad, 1, Interpolation.STEP));
      assertThrows(IllegalArgumentException.class, () -> new Key(0, bad, Interpolation.STEP));
      assertThrows(IllegalArgumentException.class, () -> new Sample(REPLAY, bad));
    }
    assertThrows(IllegalArgumentException.class, () -> new Domain("x".repeat(129)));
  }

  @Test
  void finiteExtremeTimesValuesAndTinyPositiveLogEndpointsRemainFinite() {
    var curve =
        curve(
            new Key(-Double.MAX_VALUE, -Double.MAX_VALUE, Interpolation.LINEAR),
            new Key(Double.MAX_VALUE, Double.MAX_VALUE, Interpolation.STEP));
    assertEquals(0, sample(curve, 0));
    assertEquals(Double.MAX_VALUE, sample(curve, Double.MAX_VALUE));
    var log =
        curve(
            new Key(0, Double.MIN_VALUE, Interpolation.LOG),
            new Key(10, Double.MAX_VALUE, Interpolation.STEP));
    assertTrue(Double.isFinite(sample(log, 5)));
    assertTrue(sample(log, 5) > 0);
  }

  @Test
  void fullBoundedTrackPreservesEveryExactKeyAndRejectsOneExtra() {
    var keys =
        IntStream.range(0, TimeCurve.MAXIMUM_KEYS)
            .mapToObj(i -> new Key(i, i * 2, Interpolation.LINEAR))
            .toList();
    var curve = TimeCurve.compile(REPLAY, keys, ALL);
    for (int i = keys.size() - 1; i >= 0; i--) {
      assertEquals(i * 2, sample(curve, i));
      if (i > 0) assertEquals(i * 2 - 1, sample(curve, i - 0.5));
    }
    var excess = new ArrayList<>(keys);
    excess.add(new Key(TimeCurve.MAXIMUM_KEYS, 0, Interpolation.STEP));
    assertThrows(IllegalArgumentException.class, () -> TimeCurve.compile(REPLAY, excess, ALL));
  }

  @Test
  void acceptedExtremeSegmentsStayFiniteAndWithinTheirEndpointRange() {
    double[] values = {
      -Double.MAX_VALUE, -1, -Double.MIN_VALUE, 0, Double.MIN_VALUE, 1, Double.MAX_VALUE
    };
    for (double first : values)
      for (double second : values)
        for (var mode : List.of(Interpolation.LINEAR, Interpolation.SMOOTH, Interpolation.LOG)) {
          if (mode == Interpolation.LOG && (first <= 0 || second <= 0)) continue;
          var curve = curve(new Key(0, first, mode), new Key(1, second, Interpolation.STEP));
          for (double time : new double[] {0, 0.0001, 0.25, 0.5, 0.75, 0.9999, 1}) {
            double value = sample(curve, time);
            assertTrue(Double.isFinite(value));
            assertTrue(value >= Math.min(first, second) && value <= Math.max(first, second));
          }
        }
  }
}
