package design.inherent.reform.authoring;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.TimeCurve.Domain;
import design.inherent.reform.authoring.TimeCurve.Interpolation;
import design.inherent.reform.authoring.TimeCurve.Key;
import design.inherent.reform.authoring.TimeCurve.Sample;
import design.inherent.reform.authoring.TimeLane.Direction;
import design.inherent.reform.authoring.TimeLane.Entry;
import design.inherent.reform.authoring.TimeLane.Viewport;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TimeLaneTest {
  private static final Domain TICKS = new Domain("example:replay_ticks");

  private static Entry entry(String id, double time) {
    return new Entry(id, new Key(time, time * 2, Interpolation.STEP));
  }

  private static TimeLane lane(Entry... entries) {
    return TimeLane.prepare(TICKS, List.of(entries), Set.of(Interpolation.STEP));
  }

  @Test
  void fullPointRevealMovesBothDisplayAxesAndPreservesTheOriginalKeys() {
    var selected = new Entry("far", new Key(50, 25, Interpolation.STEP));
    var source = lane(selected, new Entry("other", new Key(55, 30, Interpolation.STEP)));
    var before = new TimeLane.Plane(new Viewport(TICKS, 0, 10, 200), 0, 10, 100);
    assertTrue(source.project("far", before).isEmpty());
    var shown = source.revealPoint("far", before);
    assertEquals(40, shown.viewport().first());
    assertEquals(50, shown.viewport().last());
    assertEquals(15, shown.minimumValue());
    assertEquals(25, shown.maximumValue());
    assertEquals(200, shown.viewport().width());
    assertEquals(100, shown.height());
    var position = source.project("far", shown).orElseThrow();
    assertEquals(200, position.x());
    assertEquals(0, position.y());
    assertEquals(selected, source.find("far").orElseThrow());
    assertSame(shown, source.revealPoint("far", shown));
    assertThrows(IllegalArgumentException.class, () -> source.revealPoint("missing", before));
  }

  @Test
  void fullPointRevealDoesNotClampAnUnrepresentableValueWindowOrChangeDomains() {
    var source = lane(new Entry("extreme", new Key(0, Double.MAX_VALUE, Interpolation.STEP)));
    var before = new TimeLane.Plane(new Viewport(TICKS, -1, 1, 100), 0, 1, 100);
    assertThrows(IllegalArgumentException.class, () -> source.revealPoint("extreme", before));
    var foreign =
        new TimeLane.Plane(new Viewport(new Domain("test:other_time"), -1, 1, 100), 0, 1, 100);
    assertThrows(IllegalArgumentException.class, () -> source.revealPoint("extreme", foreign));
    assertEquals(Double.MAX_VALUE, source.find("extreme").orElseThrow().key().value());
    assertEquals(0, before.minimumValue());
    assertEquals(1, before.maximumValue());
  }

  @Test
  void identitySurvivesNewSnapshotOrderAndDoesNotInferAReplacementForMissingSelection() {
    var original = lane(entry("a", 10), entry("b", 20));
    var moved = lane(entry("b", 20), entry("a", 30));
    assertEquals(30, moved.find("a").orElseThrow().key().time());
    assertEquals("a", moved.neighbor("b", Direction.NEXT).orElseThrow().id());
    assertEquals("b", original.neighbor("a", Direction.NEXT).orElseThrow().id());
    assertTrue(moved.neighbor("a", Direction.NEXT).isEmpty());
    assertTrue(moved.neighbor("b", Direction.PREVIOUS).isEmpty());
    var removed = lane(entry("b", 20));
    assertTrue(removed.find("a").isEmpty());
    assertThrows(IllegalArgumentException.class, () -> removed.neighbor("a", Direction.NEXT));
    assertThrows(
        IllegalArgumentException.class, () -> removed.reveal("a", new Viewport(TICKS, 0, 10, 100)));
  }

  @Test
  void emptyLaneDoesNotInventAKeyOrAnEvaluatedDefault() {
    var empty = lane();
    var viewport = new Viewport(TICKS, 0, 10, 100);
    assertEquals(0, empty.visible(viewport, 10).total());
    assertEquals(0, empty.hit(viewport, 0, 10, 10).total());
    assertTrue(empty.find("missing").isEmpty());
    assertTrue(empty.curve().sample(new Sample(TICKS, 0)).isEmpty());
  }

  @Test
  void projectionAndSampleUseOneMeasuredTransformWithInclusiveEndpoints() {
    var viewport = new Viewport(TICKS, 10, 20, 240);
    for (double x : new double[] {0, 0.5, 60, 120, 239.5, 240}) {
      var sample = viewport.sampleAt(x);
      assertEquals(TICKS, sample.domain());
      assertEquals(x, viewport.project(sample).orElseThrow(), 1e-10);
    }
    assertEquals(10, viewport.sampleAt(0).time());
    assertEquals(20, viewport.sampleAt(240).time());
    assertTrue(viewport.project(new Sample(TICKS, 9)).isEmpty());
    assertTrue(viewport.project(new Sample(TICKS, 21)).isEmpty());
    assertThrows(IllegalArgumentException.class, () -> viewport.sampleAt(-0.1));
    assertThrows(IllegalArgumentException.class, () -> viewport.sampleAt(240.1));
  }

  @Test
  void clippingDoesNotClampOffscreenKeysIntoEndpointHitTargets() {
    var lane = lane(entry("before", 9), entry("left", 10), entry("right", 20), entry("after", 21));
    var viewport = new Viewport(TICKS, 10, 20, 200);
    var visible = lane.visible(viewport, 1);
    assertEquals(2, visible.total());
    assertEquals(List.of("left"), visible.candidates().stream().map(p -> p.entry().id()).toList());
    assertEquals(0, visible.candidates().getFirst().x());
    var right = lane.hit(viewport, 200, 0, 10);
    assertEquals(1, right.total());
    assertEquals("right", right.candidates().getFirst().entry().id());
    assertEquals(1, lane.hit(viewport, -1, 1, 10).total());
    assertEquals(0, lane.hit(viewport, -2, 1, 10).total());
  }

  @Test
  void denseOverlapReportsEveryActualKeyWithAnExplicitBoundedPrefix() {
    var entries =
        IntStream.range(0, TimeCurve.MAXIMUM_KEYS).mapToObj(i -> entry("key:" + i, i)).toList();
    var lane = TimeLane.prepare(TICKS, entries, Set.of(Interpolation.STEP));
    var viewport = new Viewport(TICKS, 0, TimeCurve.MAXIMUM_KEYS - 1, 1);
    var hits = lane.hit(viewport, 0.5, 0.5, 64);
    assertEquals(4096, hits.total());
    assertEquals(64, hits.candidates().size());
    assertEquals("key:0", hits.candidates().getFirst().entry().id());
    assertEquals("key:63", hits.candidates().getLast().entry().id());
    assertEquals(4096, lane.visible(viewport, 4096).candidates().size());
    for (int i = 0; i < entries.size(); i++) {
      var id = "key:" + i;
      assertEquals(i, lane.find(id).orElseThrow().key().time());
      if (i + 1 < entries.size())
        assertEquals("key:" + (i + 1), lane.neighbor(id, Direction.NEXT).orElseThrow().id());
    }
    var excess = new ArrayList<>(entries);
    excess.add(entry("excess", 4096));
    assertThrows(
        IllegalArgumentException.class,
        () -> TimeLane.prepare(TICKS, excess, Set.of(Interpolation.STEP)));
  }

  @Test
  void densePointHitPagesReachEveryOriginalKeyWithinTheExistingBound() {
    var entries =
        IntStream.range(0, TimeCurve.MAXIMUM_KEYS).mapToObj(i -> entry("key:" + i, i)).toList();
    var lane = TimeLane.prepare(TICKS, entries, Set.of(Interpolation.STEP));
    var plane = new TimeLane.Plane(new Viewport(TICKS, 0, 4095, 1), 0, 8190, 1);
    var visited = new ArrayList<String>();
    for (int offset = 0; offset < entries.size(); offset += 8) {
      var page = lane.hitPoints(plane, .5, .5, 1, offset, 8);
      assertEquals(4096, page.total());
      assertEquals(8, page.candidates().size());
      page.candidates().forEach(point -> visited.add(point.entry().id()));
    }
    assertEquals(entries.stream().map(Entry::id).toList(), visited);
    assertEquals(lane.hitPoints(plane, .5, .5, 1, 64), lane.hitPoints(plane, .5, .5, 1, 0, 64));
    var exhausted = lane.hitPoints(plane, .5, .5, 1, 4096, 8);
    assertEquals(4096, exhausted.total());
    assertTrue(exhausted.candidates().isEmpty());
    assertEquals(0, lane.hitPoints(plane, -1, .5, 2, 8, 8).total());
    assertEquals(0, lane.hitPoints(plane, .5, 2, 2, 8, 8).total());
    for (int offset : new int[] {-1, 4097, Integer.MAX_VALUE})
      assertThrows(
          IllegalArgumentException.class, () -> lane.hitPoints(plane, .5, .5, 1, offset, 8));
    for (int count : new int[] {0, 65, Integer.MAX_VALUE})
      assertThrows(
          IllegalArgumentException.class, () -> lane.hitPoints(plane, .5, .5, 1, 0, count));
  }

  @Test
  void subpixelHitEdgesUseTheExactSameProjectionAsVisibleGeometry() {
    var lane = lane(entry("one", 0.1), entry("two", 0.2), entry("three", 0.3));
    var viewport = new Viewport(TICKS, 0, 1, 73.25);
    for (var projected : lane.visible(viewport, 10).candidates()) {
      var exact = lane.hit(viewport, projected.x(), 0, 10);
      assertEquals(1, exact.total());
      assertEquals(projected, exact.candidates().getFirst());
    }
  }

  @Test
  void revealKeepsSpanWidthAndIdentityWithoutChangingKeysOrSelection() {
    var lane = lane(entry("early", -10), entry("visible", 5), entry("late", 30));
    var viewport = new Viewport(TICKS, 0, 10, 200);
    assertSame(viewport, lane.reveal("visible", viewport));
    var left = lane.reveal("early", viewport);
    assertEquals(new Viewport(TICKS, -10, 0, 200), left);
    var right = lane.reveal("late", viewport);
    assertEquals(new Viewport(TICKS, 20, 30, 200), right);
    assertEquals("late", lane.hit(right, 200, 0, 1).candidates().getFirst().entry().id());
    assertEquals(-10, lane.find("early").orElseThrow().key().time());
    assertEquals(new Viewport(TICKS, 0, 10, 200), viewport);
  }

  @Test
  void revealRefusesOverflowAndPrecisionLossWithoutChangingThePriorViewport() {
    var lane =
        TimeLane.prepare(
            TICKS,
            List.of(new Entry("far", new Key(Double.MAX_VALUE, 1, Interpolation.STEP))),
            Set.of(Interpolation.STEP));
    var viewport = new Viewport(TICKS, 0, 10, 100);
    assertThrows(IllegalArgumentException.class, () -> lane.reveal("far", viewport));
    assertEquals(0, viewport.first());
    assertEquals(10, viewport.last());
  }

  @Test
  void extremeFiniteAndTinyWindowsStillProjectVisibleKeysWithoutSpanOverflow() {
    var wide = new Viewport(TICKS, -Double.MAX_VALUE, Double.MAX_VALUE, 100);
    assertEquals(0, wide.sampleAt(50).time());
    assertEquals(50, wide.project(new Sample(TICKS, 0)).orElseThrow());
    assertEquals(-Double.MAX_VALUE, wide.sampleAt(0).time());
    assertEquals(Double.MAX_VALUE, wide.sampleAt(100).time());
    var tiny = new Viewport(TICKS, 0, Double.MIN_VALUE, 100);
    assertEquals(0, tiny.project(new Sample(TICKS, 0)).orElseThrow());
    assertEquals(100, tiny.project(new Sample(TICKS, Double.MIN_VALUE)).orElseThrow());
  }

  @Test
  void snapshotsAndReturnedCandidateListsCannotMutatePreparedKeys() {
    var input = new ArrayList<>(List.of(entry("a", 1)));
    var modes = new java.util.HashSet<>(Set.of(Interpolation.STEP));
    var lane = TimeLane.prepare(TICKS, input, modes);
    input.clear();
    modes.clear();
    assertEquals(1, lane.entries().size());
    assertEquals(2, lane.curve().sample(new Sample(TICKS, 1)).orElseThrow());
    assertThrows(UnsupportedOperationException.class, () -> lane.entries().clear());
    var hits = lane.hit(new Viewport(TICKS, 0, 10, 100), 10, 0, 1);
    assertThrows(UnsupportedOperationException.class, () -> hits.candidates().clear());
  }

  @Test
  void conflictingIdsTimesAndInterpolationRefuseWithoutSortingOrDroppingKeys() {
    assertThrows(IllegalArgumentException.class, () -> lane(entry("a", 1), entry("a", 2)));
    assertThrows(IllegalArgumentException.class, () -> lane(entry("a", 1), entry("b", 1)));
    var unordered = List.of(entry("a", 2), entry("b", 1));
    assertThrows(
        IllegalArgumentException.class,
        () -> TimeLane.prepare(TICKS, unordered, Set.of(Interpolation.STEP)));
    assertEquals("a", unordered.getFirst().id());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            TimeLane.prepare(
                TICKS,
                List.of(new Entry("a", new Key(0, 1, Interpolation.LINEAR))),
                Set.of(Interpolation.STEP)));
  }

  @Test
  void foreignTimeDomainsCannotProjectPickOrRevealEqualLookingCoordinates() {
    var lane = lane(entry("a", 1));
    var foreign = new Viewport(new Domain("example:seconds"), 0, 10, 100);
    assertThrows(IllegalArgumentException.class, () -> lane.visible(foreign, 1));
    assertThrows(IllegalArgumentException.class, () -> lane.hit(foreign, 10, 1, 1));
    assertThrows(IllegalArgumentException.class, () -> lane.reveal("a", foreign));
    assertThrows(IllegalArgumentException.class, () -> foreign.project(new Sample(TICKS, 1)));
  }

  @Test
  void malformedGeometryIdsAndWorkBudgetsRefuseBeforeQueries() {
    var lane = lane(entry("a", 1));
    var viewport = new Viewport(TICKS, 0, 10, 100);
    for (double bad :
        new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
      assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, bad, 10, 100));
      assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, 0, bad, 100));
      assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, 0, 10, bad));
      assertThrows(IllegalArgumentException.class, () -> viewport.sampleAt(bad));
      assertThrows(IllegalArgumentException.class, () -> lane.hit(viewport, bad, 1, 1));
      assertThrows(IllegalArgumentException.class, () -> lane.hit(viewport, 1, bad, 1));
    }
    assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, 1, 1, 100));
    assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, 2, 1, 100));
    assertThrows(IllegalArgumentException.class, () -> new Viewport(TICKS, 0, 1, 0));
    assertThrows(IllegalArgumentException.class, () -> entry("", 0));
    assertThrows(IllegalArgumentException.class, () -> entry("x".repeat(256), 0));
    assertThrows(IllegalArgumentException.class, () -> lane.hit(viewport, 1, -1, 1));
    for (int limit : new int[] {0, 65, Integer.MAX_VALUE})
      assertThrows(IllegalArgumentException.class, () -> lane.hit(viewport, 1, 1, limit));
    for (int limit : new int[] {0, 4097})
      assertThrows(IllegalArgumentException.class, () -> lane.visible(viewport, limit));
  }
}
