package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class TimeLaneViewportTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:authored_ticks");

  @Test
  void contentPanUsesMeasuredPixelsAndPreservesTheDomainAndWidth() {
    var before = new TimeLane.Viewport(TICKS, 0, 100, 200);
    var after = before.pan(20);
    assertEquals(-10, after.first());
    assertEquals(90, after.last());
    assertEquals(200, after.width());
    assertSame(TICKS, after.domain());
    var key = new TimeCurve.Sample(TICKS, 40);
    assertEquals(20, after.project(key).orElseThrow() - before.project(key).orElseThrow());
    assertEquals(25, before.pan(-50).first());
    assertEquals(125, before.pan(-50).last());
    assertSame(before, before.pan(0));
  }

  @Test
  void zoomKeepsTheCursorTimeAndUsesAnExplicitSpanScale() {
    var before = new TimeLane.Viewport(TICKS, 0, 100, 200);
    var after = before.zoom(50, 0.5);
    assertEquals(12.5, after.first());
    assertEquals(62.5, after.last());
    assertEquals(before.sampleAt(50), after.sampleAt(50));
    assertEquals(before, after.zoom(50, 2));
    assertEquals(0, before.zoom(0, 0.5).first());
    assertEquals(100, before.zoom(200, 0.5).last());
    assertSame(before, before.zoom(30, 1));
  }

  @Test
  void fractionalDeltasRemainUsefulAcrossOrdinaryWindows() {
    var random = new Random(41);
    for (int i = 0; i < 512; i++) {
      double first = random.nextDouble(-1000, 1000);
      double span = random.nextDouble(0.25, 1000);
      double width = random.nextDouble(40, 2000);
      var before = new TimeLane.Viewport(TICKS, first, first + span, width);
      double anchor = width * random.nextDouble(0.05, 0.95);
      double scale = random.nextDouble(0.1, 4);
      var after = before.zoom(anchor, scale);
      assertEquals(before.sampleAt(anchor).time(), after.sampleAt(anchor).time(), 1e-10);
      double pixels = random.nextDouble(-0.1, 0.1);
      var shifted = before.pan(pixels);
      assertEquals(span, shifted.last() - shifted.first(), 1e-10);
      assertEquals(
          pixels, shifted.project(before.sampleAt(width / 2)).orElseThrow() - width / 2, 1e-8);
    }
  }

  @Test
  void finiteExtremeWindowsCanZoomWithoutOverflowingTheirIntermediateSpan() {
    var before = new TimeLane.Viewport(TICKS, -Double.MAX_VALUE, Double.MAX_VALUE, 400);
    var after = before.zoom(200, 0.5);
    assertEquals(-Double.MAX_VALUE / 2, after.first());
    assertEquals(Double.MAX_VALUE / 2, after.last());
    assertEquals(0, after.sampleAt(200).time());
    assertSame(before, before.pan(0));
    assertThrows(IllegalArgumentException.class, () -> before.pan(1));
  }

  @Test
  void invalidOrUnrepresentableRequestsRefuseInsteadOfClampingTheView() {
    var before = new TimeLane.Viewport(TICKS, 0, 100, 200);
    for (double value :
        new double[] {Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
      assertThrows(IllegalArgumentException.class, () -> before.pan(value));
      assertThrows(IllegalArgumentException.class, () -> before.zoom(value, 1));
      assertThrows(IllegalArgumentException.class, () -> before.zoom(20, value));
    }
    for (double anchor : new double[] {-1, 201})
      assertThrows(IllegalArgumentException.class, () -> before.zoom(anchor, 0.5));
    for (double scale : new double[] {0, -1, Double.MIN_VALUE})
      assertThrows(IllegalArgumentException.class, () -> before.zoom(20, scale));
    var tiny = new TimeLane.Viewport(TICKS, 1e100, Math.nextUp(1e100), 200);
    assertThrows(IllegalArgumentException.class, () -> tiny.pan(Double.MIN_VALUE));
    assertThrows(IllegalArgumentException.class, () -> tiny.zoom(100, Double.MIN_VALUE));
    assertEquals(0, before.first());
    assertEquals(100, before.last());
  }
}
