package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.TimeCurve.Domain;
import design.inherent.reform.authoring.TimeCurve.Interpolation;
import design.inherent.reform.authoring.TimeCurve.Key;
import design.inherent.reform.authoring.TimeLane.Entry;
import design.inherent.reform.authoring.TimeLane.Plane;
import design.inherent.reform.authoring.TimeLane.PointMatches;
import design.inherent.reform.authoring.TimeLane.Viewport;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TimeLanePlaneTest {
  private static final Domain TICKS = new Domain("example:replay_ticks");

  private static Entry entry(String id, double time, double value) {
    return new Entry(id, new Key(time, value, Interpolation.STEP));
  }

  private static TimeLane lane(Entry... entries) {
    return TimeLane.prepare(TICKS, List.of(entries), Set.of(Interpolation.STEP));
  }

  private static Plane plane() {
    return new Plane(new Viewport(TICKS, 0, 10, 100), 0, 10, 100);
  }

  @Test
  void timeAndValueShareMeasuredCoordinatesWithoutChangingOriginalKeys() {
    var low = entry("low", 0, -2);
    var middle = entry("middle", 5, 1);
    var high = entry("high", 10, 4);
    var lane = lane(low, middle, high);
    var plane = new Plane(new Viewport(TICKS, 0, 10, 100), -2, 4, 120);
    var points = lane.visiblePoints(plane, 3);
    assertEquals(3, points.total());
    assertEquals(
        List.of(0.0, 50.0, 100.0), points.candidates().stream().map(TimeLane.Point::x).toList());
    assertEquals(
        List.of(120.0, 60.0, 0.0), points.candidates().stream().map(TimeLane.Point::y).toList());
    assertSame(middle, lane.project("middle", plane).orElseThrow().entry());
    assertEquals(List.of(low, middle, high), lane.entries());
    for (var point : points.candidates()) {
      var hits = lane.hitPoints(plane, point.x(), point.y(), 0, 1);
      assertEquals(1, hits.total());
      assertEquals(point, hits.candidates().getFirst());
    }
  }

  @Test
  void bothAxesClipWithoutInventingEdgeKeysOrAcceptingAnOutsidePointer() {
    var lane =
        lane(
            entry("before", -1, 5),
            entry("left", 0, 0),
            entry("above", 1, 11),
            entry("below", 2, -1),
            entry("right", 10, 10),
            entry("after", 11, 5));
    var plane = plane();
    assertEquals(2, lane.visiblePoints(plane, 1).total());
    assertEquals("left", lane.visiblePoints(plane, 1).candidates().getFirst().entry().id());
    for (var id : List.of("before", "above", "below", "after"))
      assertTrue(lane.project(id, plane).isEmpty());
    assertEquals(0, lane.hitPoints(plane, 10, 0, 0, 1).total());
    assertEquals(0, lane.hitPoints(plane, 20, 100, 0, 1).total());
    assertEquals(1, lane.hitPoints(plane, 0, 100, 0, 1).total());
    assertEquals(0, lane.hitPoints(plane, -1, 100, 2, 1).total());
    assertEquals(0, lane.hitPoints(plane, 0, 101, 2, 1).total());
    assertEquals(11, lane.find("above").orElseThrow().key().value());
    assertEquals(-1, lane.find("below").orElseThrow().key().value());
  }

  @Test
  void hitRadiusIsCircularAndUsesSubpixelGeometry() {
    var lane = lane(entry("key", 5, 5));
    var plane = plane();
    assertEquals(1, lane.hitPoints(plane, 53, 54, 5, 1).total());
    assertEquals(0, lane.hitPoints(plane, 53.01, 54, 5, 1).total());
    assertEquals(1, lane.hitPoints(plane, 50.125, 50, .125, 1).total());
    assertEquals(0, lane.hitPoints(plane, 50.126, 50, .125, 1).total());
    assertEquals(0, lane.hitPoints(plane, 50, 50.126, .125, 1).total());
  }

  @Test
  void denseOverlapCountsEveryKeyWhileKeepingAnImmutableBoundedPrefix() {
    var entries =
        IntStream.range(0, TimeCurve.MAXIMUM_KEYS).mapToObj(i -> entry("key:" + i, i, 0)).toList();
    var lane = TimeLane.prepare(TICKS, entries, Set.of(Interpolation.STEP));
    var plane = new Plane(new Viewport(TICKS, 0, 4095, 1), -1, 1, 1);
    var hits = lane.hitPoints(plane, .5, .5, .5, 64);
    assertEquals(4096, hits.total());
    assertEquals(64, hits.candidates().size());
    assertEquals("key:0", hits.candidates().getFirst().entry().id());
    assertEquals("key:63", hits.candidates().getLast().entry().id());
    assertThrows(UnsupportedOperationException.class, () -> hits.candidates().clear());
    assertEquals(4096, lane.visiblePoints(plane, 3).total());
    assertEquals(3, lane.visiblePoints(plane, 3).candidates().size());
    assertEquals(4096, lane.entries().size());
    assertThrows(IllegalArgumentException.class, () -> new PointMatches(0, hits.candidates()));
  }

  @Test
  void hugeAndSubnormalWindowsKeepFiniteEndpointGeometry() {
    var lane =
        lane(
            entry("low", -Double.MAX_VALUE, -Double.MAX_VALUE),
            entry("middle", 0, 0),
            entry("high", Double.MAX_VALUE, Double.MAX_VALUE));
    var plane =
        new Plane(
            new Viewport(TICKS, -Double.MAX_VALUE, Double.MAX_VALUE, 200),
            -Double.MAX_VALUE,
            Double.MAX_VALUE,
            100);
    assertEquals(0, lane.project("low", plane).orElseThrow().x());
    assertEquals(100, lane.project("low", plane).orElseThrow().y());
    assertEquals(100, lane.project("middle", plane).orElseThrow().x());
    assertEquals(50, lane.project("middle", plane).orElseThrow().y());
    assertEquals(200, lane.project("high", plane).orElseThrow().x());
    assertEquals(0, lane.project("high", plane).orElseThrow().y());
    var tiny = lane(entry("zero", 0, 0), entry("tiny", Double.MIN_VALUE, Double.MIN_VALUE));
    var tinyPlane = new Plane(new Viewport(TICKS, 0, Double.MIN_VALUE, 16), 0, Double.MIN_VALUE, 8);
    assertEquals(8, tiny.project("zero", tinyPlane).orElseThrow().y());
    assertEquals(16, tiny.project("tiny", tinyPlane).orElseThrow().x());
    assertEquals(0, tiny.project("tiny", tinyPlane).orElseThrow().y());
  }

  @Test
  void emptyAndStaleKeysRemainDistinctFromWrongDomainsAndInvalidBounds() {
    assertEquals(0, lane().visiblePoints(plane(), 1).total());
    assertEquals(0, lane().hitPoints(plane(), 0, 0, 100, 1).total());
    var lane = lane(entry("key", 5, 5));
    assertThrows(IllegalArgumentException.class, () -> lane.project("missing", plane()));
    var foreign = new Plane(new Viewport(new Domain("example:seconds"), 0, 10, 100), 0, 10, 100);
    assertThrows(IllegalArgumentException.class, () -> lane.project("key", foreign));
    assertThrows(IllegalArgumentException.class, () -> lane.visiblePoints(foreign, 1));
    assertThrows(IllegalArgumentException.class, () -> lane.hitPoints(foreign, 0, 0, 0, 1));
    assertThrows(IllegalArgumentException.class, () -> new Plane(plane().viewport(), 1, 1, 10));
    assertThrows(
        IllegalArgumentException.class, () -> new Plane(plane().viewport(), 0, Double.NaN, 10));
    assertThrows(IllegalArgumentException.class, () -> new Plane(plane().viewport(), 0, 1, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Plane(plane().viewport(), 0, 1, Double.POSITIVE_INFINITY));
    assertThrows(IllegalArgumentException.class, () -> lane.visiblePoints(plane(), 0));
    assertThrows(IllegalArgumentException.class, () -> lane.hitPoints(plane(), 0, 0, 0, 65));
    assertThrows(
        IllegalArgumentException.class, () -> lane.hitPoints(plane(), Double.NaN, 0, 0, 1));
    assertThrows(
        IllegalArgumentException.class,
        () -> lane.hitPoints(plane(), 0, Double.POSITIVE_INFINITY, 0, 1));
    assertThrows(IllegalArgumentException.class, () -> lane.hitPoints(plane(), 0, 0, -1, 1));
  }
}
