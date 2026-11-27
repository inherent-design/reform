package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class FormClipGeometryTest {
  @Test
  void nestedIntersectionKeepsPlacementAndUsesHalfOpenHitBounds() {
    var child = new FormGeometry.Placement(0, 50, 80, 80);
    var parent = new FormGeometry.Placement(10, 20, 100, 80);
    var clipped = FormGeometry.intersection(child, parent).orElseThrow();
    assertEquals(new FormGeometry.Placement(10, 50, 70, 50), clipped);
    assertEquals(new FormGeometry.Placement(0, 50, 80, 80), child);
    assertTrue(clipped.contains(10.0, 50.0));
    assertTrue(clipped.contains(79.999, 99.999));
    assertFalse(clipped.contains(80.0, 50.0));
    assertFalse(clipped.contains(10.0, 100.0));
    assertFalse(clipped.contains(9.999, 50.0));
    assertEquals(clipped, FormGeometry.intersection(clipped, parent).orElseThrow());
    assertEquals(clipped, FormGeometry.intersection(parent, child).orElseThrow());
  }

  @Test
  void zeroAreaAndTouchingEdgesAreNotAVisibleOrInputRegion() {
    var first = new FormGeometry.Placement(-5, -5, 10, 10);
    for (var other :
        List.of(
            new FormGeometry.Placement(5, -5, 10, 10),
            new FormGeometry.Placement(-5, 5, 10, 10),
            new FormGeometry.Placement(100, 100, 10, 10),
            new FormGeometry.Placement(0, 0, 0, 10),
            new FormGeometry.Placement(0, 0, 10, 0))) {
      assertTrue(FormGeometry.intersection(first, other).isEmpty());
    }
    assertFalse(new FormGeometry.Placement(0, 0, 0, 10).contains(0.0, 1.0));
    assertTrue(FormGeometry.intersection(first, first).orElseThrow().contains(0.0, 0.0));
  }

  @Test
  void extremeCoordinatesDoNotOverflowAndMalformedRectanglesRefuse() {
    var left = new FormGeometry.Placement(Integer.MIN_VALUE, 0, Integer.MAX_VALUE, 1);
    var across = new FormGeometry.Placement(-10, 0, Integer.MAX_VALUE, 1);
    assertEquals(
        new FormGeometry.Placement(-10, 0, 9, 1),
        FormGeometry.intersection(left, across).orElseThrow());
    var empty = new FormGeometry.Placement(0, 0, 0, 0);
    for (var bad :
        List.of(
            new FormGeometry.Placement(0, 0, -1, 1),
            new FormGeometry.Placement(0, 0, 1, -1),
            new FormGeometry.Placement(Integer.MAX_VALUE, 0, 1, 1),
            new FormGeometry.Placement(0, Integer.MAX_VALUE, 1, 1))) {
      assertThrows(IllegalArgumentException.class, () -> FormGeometry.intersection(empty, bad));
      assertThrows(IllegalArgumentException.class, () -> FormGeometry.intersection(bad, empty));
    }
    var target = new FormGeometry.Placement(-5, -5, 10, 10);
    for (double pointer :
        new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
      assertFalse(target.contains(pointer, 0.0));
      assertFalse(target.contains(0.0, pointer));
    }
    assertThrows(NullPointerException.class, () -> FormGeometry.intersection(null, empty));
    assertThrows(NullPointerException.class, () -> FormGeometry.intersection(empty, null));
  }

  @Test
  void seededNestedClipsPreserveEveryCoveredIntegerPoint() {
    var random = new Random(4601);
    for (int sample = 0; sample < 1000; sample++) {
      var a = rectangle(random);
      var b = rectangle(random);
      var c = rectangle(random);
      var ab = FormGeometry.intersection(a, b);
      assertEquals(ab, FormGeometry.intersection(b, a));
      assertEquals(
          ab.flatMap(at -> FormGeometry.intersection(at, c)),
          FormGeometry.intersection(b, c).flatMap(at -> FormGeometry.intersection(a, at)));
      ab.ifPresent(
          at -> {
            assertTrue(a.contains(at));
            assertTrue(b.contains(at));
          });
      for (int y = -11; y <= 21; y++)
        for (int x = -11; x <= 21; x++) {
          double px = x, py = y;
          assertEquals(
              a.contains(px, py) && b.contains(px, py),
              ab.map(at -> at.contains(px, py)).orElse(false));
        }
    }
  }

  private static FormGeometry.Placement rectangle(Random random) {
    return new FormGeometry.Placement(
        random.nextInt(21) - 10, random.nextInt(21) - 10, random.nextInt(11), random.nextInt(11));
  }
}
