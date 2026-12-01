package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.ExactTime.Domain;
import design.inherent.reform.authoring.ExactTime.FrameRate;
import design.inherent.reform.authoring.ExactTime.Unit;
import java.math.BigInteger;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class ExactTimeTest {
  private static final Domain SECONDS = domain(Unit.SECONDS, "example:output");
  private static final Domain TICKS = domain(Unit.REPLAY_TICKS, "example:replay");
  private static final FrameRate NTSC = new FrameRate(30000, 1001);

  private static Domain domain(Unit unit, String identity) {
    return new Domain(unit, new TimeCurve.Domain(identity));
  }

  @Test
  void canonicalFractionsRetainSignZeroAndValueIdentity() {
    var half = ExactTime.of(TICKS, 2, 4);
    assertEquals(ExactTime.of(TICKS, -3, -6), half);
    assertEquals(BigInteger.ONE, half.numerator());
    assertEquals(BigInteger.TWO, half.denominator());
    assertEquals(ExactTime.of(TICKS, 0, 1), ExactTime.of(TICKS, 0, Long.MIN_VALUE));
    assertEquals(1, new HashSet<>(java.util.List.of(half, ExactTime.of(TICKS, 4, 8))).size());
    assertEquals(-3, ExactTime.of(TICKS, 6, -2).wholeUnitsExact());
  }

  @Test
  void axesAndUnitsRemainDistinctEvenForEqualCoordinates() {
    var replay = ExactTime.of(TICKS, 1, 1);
    for (var other :
        new Domain[] {
          domain(Unit.WORLD_TICKS, "example:replay"),
          domain(Unit.OUTPUT_FRAMES, "example:replay"),
          domain(Unit.REPLAY_TICKS, "example:other_recording"),
          domain(Unit.UI_MONOTONIC_NANOS, "example:replay"),
          SECONDS
        }) {
      var equalNumber = ExactTime.of(other, 1, 1);
      assertNotEquals(replay, equalNumber);
      assertThrows(IllegalArgumentException.class, () -> replay.compareTo(equalNumber));
      assertThrows(IllegalArgumentException.class, () -> replay.add(equalNumber));
      assertThrows(IllegalArgumentException.class, () -> replay.subtract(equalNumber));
    }
  }

  @Test
  void commonRationalRatesPreserveExactFrameBoundaries() {
    assertEquals(new FrameRate(30000, 1001), new FrameRate(60000, 2002));
    assertEquals(ExactTime.of(SECONDS, 1001, 30000), ExactTime.frameBoundary(SECONDS, 1, NTSC));
    assertEquals(1001, ExactTime.frameBoundary(SECONDS, 30000, NTSC).wholeUnitsExact());
    assertEquals(
        ExactTime.of(SECONDS, 1001, 24000),
        ExactTime.frameBoundary(SECONDS, 1, new FrameRate(24000, 1001)));
    assertEquals(ExactTime.of(SECONDS, 0, 1), ExactTime.frameBoundary(SECONDS, 0, NTSC));
  }

  @Test
  void repeatedBackwardAndFrozenFrameQueriesHaveNoMutablePlayhead() {
    var expected = ExactTime.frameBoundary(SECONDS, 127, NTSC);
    for (long index : new long[] {127, 2, 6000, 0, 127, 127, 100, 127}) {
      var time = ExactTime.frameBoundary(SECONDS, index, NTSC);
      assertEquals(index, time.frameIndexExact(NTSC));
      if (index == 127) assertEquals(expected, time);
    }
  }

  @Test
  void adjacentLargeOutputIndicesStayDistinctBeyondDoubleIntegerPrecision() {
    var later = ExactTime.frameBoundary(SECONDS, Long.MAX_VALUE, NTSC);
    var earlier = ExactTime.frameBoundary(SECONDS, Long.MAX_VALUE - 1, NTSC);
    assertTrue(earlier.compareTo(later) < 0);
    assertNotEquals(earlier, later);
    assertEquals(ExactTime.frameBoundary(SECONDS, 1, NTSC), later.subtract(earlier));
    assertEquals(Long.MAX_VALUE, later.frameIndexExact(NTSC));
  }

  @Test
  void everyLongFrameAndRateComponentCanReachItsExactBoundary() {
    for (var rate :
        new FrameRate[] {
          new FrameRate(1, Long.MAX_VALUE),
          new FrameRate(Long.MAX_VALUE, 1),
          new FrameRate(Long.MAX_VALUE, Long.MAX_VALUE - 1),
          NTSC
        }) {
      var boundary = ExactTime.frameBoundary(SECONDS, Long.MAX_VALUE, rate);
      assertEquals(Long.MAX_VALUE, boundary.frameIndexExact(rate));
      assertTrue(boundary.numerator().bitLength() <= ExactTime.MAXIMUM_COMPONENT_BITS);
    }
  }

  @Test
  void frameAdmissionRefusesNearestRoundingNegativeAndOverflow() {
    assertThrows(
        ArithmeticException.class, () -> ExactTime.of(SECONDS, 1, 2).frameIndexExact(NTSC));
    assertThrows(
        ArithmeticException.class, () -> ExactTime.of(SECONDS, -1001, 30000).frameIndexExact(NTSC));
    var tooMany = ExactTime.of(SECONDS, BigInteger.ONE.shiftLeft(70), BigInteger.ONE);
    assertThrows(ArithmeticException.class, () -> tooMany.frameIndexExact(new FrameRate(1, 1)));
    assertThrows(IllegalArgumentException.class, () -> ExactTime.frameBoundary(SECONDS, -1, NTSC));
  }

  @Test
  void frameConversionRequiresSecondsRatherThanRelabellingAnotherClock() {
    assertThrows(IllegalArgumentException.class, () -> ExactTime.frameBoundary(TICKS, 1, NTSC));
    assertThrows(
        IllegalArgumentException.class, () -> ExactTime.of(TICKS, 1, 1).frameIndexExact(NTSC));
    assertThrows(IllegalArgumentException.class, () -> new FrameRate(0, 1));
    assertThrows(IllegalArgumentException.class, () -> new FrameRate(1, 0));
    assertThrows(IllegalArgumentException.class, () -> new FrameRate(-1, 1));
    assertThrows(IllegalArgumentException.class, () -> new FrameRate(1, -1));
  }

  @Test
  void explicitArithmeticPreservesRationalCoordinatesAndAxis() {
    var a = ExactTime.of(TICKS, 1, 3);
    var b = ExactTime.of(TICKS, 1, 6);
    assertEquals(ExactTime.of(TICKS, 1, 2), a.add(b));
    assertEquals(b, a.subtract(b));
    assertEquals(ExactTime.of(TICKS, -1, 2), a.scale(3, -2));
    assertEquals(ExactTime.of(TICKS, 0, 1), a.subtract(a));
    assertEquals(TICKS, a.scale(2, 1).domain());
    assertEquals(ExactTime.of(TICKS, 1, 3), a);
  }

  @Test
  void integerAdmissionNeverRoundsFractionalTicksOrWrapsLongExtremes() {
    assertEquals(Long.MIN_VALUE, ExactTime.of(TICKS, Long.MIN_VALUE, 1).wholeUnitsExact());
    var positiveOverflow = ExactTime.of(TICKS, Long.MIN_VALUE, -1);
    assertEquals(BigInteger.ONE.shiftLeft(63), positiveOverflow.numerator());
    assertThrows(ArithmeticException.class, positiveOverflow::wholeUnitsExact);
    assertThrows(ArithmeticException.class, () -> ExactTime.of(TICKS, 1, 2).wholeUnitsExact());
    assertThrows(IllegalArgumentException.class, () -> ExactTime.of(TICKS, 1, 0));
    assertThrows(IllegalArgumentException.class, () -> ExactTime.of(TICKS, 1, 1).scale(1, 0));
  }

  @Test
  void oversizedCallerComponentsRefuseBeforeReducingEvenAnEqualFraction() {
    var oversized = BigInteger.ONE.shiftLeft(ExactTime.MAXIMUM_COMPONENT_BITS);
    assertThrows(IllegalArgumentException.class, () -> ExactTime.of(TICKS, oversized, oversized));
    assertThrows(
        IllegalArgumentException.class,
        () -> ExactTime.of(TICKS, oversized.negate(), BigInteger.ONE));
    assertThrows(
        IllegalArgumentException.class, () -> ExactTime.of(TICKS, BigInteger.ONE, oversized));
  }

  @Test
  void boundedArithmeticRefusesOversizedResultsWithoutChangingPriorCoordinates() {
    var largest =
        BigInteger.ONE.shiftLeft(ExactTime.MAXIMUM_COMPONENT_BITS).subtract(BigInteger.ONE);
    var original = ExactTime.of(TICKS, largest, BigInteger.ONE);
    assertThrows(ArithmeticException.class, () -> original.add(ExactTime.of(TICKS, 1, 1)));
    assertThrows(ArithmeticException.class, () -> original.scale(2, 1));
    assertEquals(largest, original.numerator());
    assertEquals(BigInteger.ONE, original.denominator());
    assertEquals(ExactTime.of(TICKS, 0, 1), original.subtract(original));
    assertEquals(original, original.scale(Long.MAX_VALUE, Long.MAX_VALUE));
  }
}
