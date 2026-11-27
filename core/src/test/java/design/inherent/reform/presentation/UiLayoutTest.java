package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class UiLayoutTest {
  @Test
  void asymmetricPaddingUsesEachEdgeOnceAndPreservesVerticalOverflow() {
    var edges = new UiLayout.Insets(3, 7, 11, 13);
    assertEquals(new UiLayout.Padded(13, 3, 80, 36, false), UiLayout.padding(edges, 100, 50, 40));
    assertEquals(new UiLayout.Padded(13, 3, 80, 1, true), UiLayout.padding(edges, 100, 10, 40));
    assertEquals(44, edges.outerHeight(30));
    assertEquals(
        new UiLayout.Padded(0, 0, 1, 1, false), UiLayout.padding(UiLayout.Insets.all(0), 1, 1, 1));
    assertEquals(new UiLayout.PaddingRefused(60, 59), UiLayout.padding(edges, 59, 50, 40));
    assertEquals(new UiLayout.Padded(13, 3, 40, 36, false), UiLayout.padding(edges, 60, 50, 40));
  }

  @Test
  void paddingAndFrameOrderChangeContentWithoutChangingTheirAcceptedEdges() {
    var edges = UiLayout.Insets.all(10);
    var fixed = new UiLayout.Frame(UiLayout.Offer.fixed(100), 0, UiLayout.Alignment.START);
    var innerFrame = UiLayout.frame(fixed, 180);
    var padInside = (UiLayout.Padded) UiLayout.padding(edges, innerFrame.width(), 100, 40);
    var padOutside = (UiLayout.Padded) UiLayout.padding(edges, 200, 100, 100);
    var outerFrame = UiLayout.frame(fixed, padOutside.contentWidth());
    assertEquals(80, padInside.contentWidth());
    assertEquals(100, outerFrame.contentWidth());
    assertEquals(UiLayout.Offer.fixed(120), UiLayout.paddedOffer(edges, fixed.width()));
    assertEquals(
        new UiLayout.Offer(60, 100, UiLayout.LIMIT, 1, 1),
        UiLayout.paddedOffer(edges, UiLayout.Offer.flexible(40, 80)));
    assertThrows(
        IllegalArgumentException.class,
        () -> UiLayout.paddedOffer(edges, UiLayout.Offer.fixed(UiLayout.LIMIT)));
  }

  @Test
  void paddingRefusesInvalidGeometryAndDoesNotHideIntegerOverflow() {
    assertThrows(IllegalArgumentException.class, () -> new UiLayout.Insets(-1, 0, 0, 0));
    assertThrows(IllegalArgumentException.class, () -> new UiLayout.Insets(0, 1025, 0, 0));
    assertThrows(
        IllegalArgumentException.class, () -> UiLayout.padding(UiLayout.Insets.all(0), 0, 10, 1));
    assertThrows(
        IllegalArgumentException.class, () -> UiLayout.padding(UiLayout.Insets.all(0), 10, 0, 1));
    assertThrows(
        IllegalArgumentException.class, () -> UiLayout.padding(UiLayout.Insets.all(0), 10, 10, 0));
    assertThrows(IllegalArgumentException.class, () -> UiLayout.Insets.all(1).outerHeight(-1));
    assertThrows(
        ArithmeticException.class, () -> UiLayout.Insets.all(1).outerHeight(Integer.MAX_VALUE));
  }

  @Test
  void weightedGrowthRedistributesAfterSaturationAndGapsStayBounded() {
    var row = new UiLayout.Row(8, 16);
    var result =
        UiLayout.row(
            row,
            List.of(new UiLayout.Offer(40, 80, 100, 1, 1), new UiLayout.Offer(40, 80, 400, 3, 1)),
            308);
    assertFalse(result.stacked());
    assertEquals(List.of(100, 200), result.widths());
    assertEquals(8, result.gap());
    var fixed =
        UiLayout.row(row, List.of(UiLayout.Offer.fixed(40), UiLayout.Offer.fixed(40)), 1000);
    assertEquals(List.of(40, 40), fixed.widths());
    assertEquals(16, fixed.gap(), "Spare width must not separate related actions arbitrarily");
  }

  @Test
  void minimaAndUnshrinkableOffersSelectStackingWithoutChangingOrderOrDomain() {
    var row = new UiLayout.Row(8, 8);
    var children =
        List.of(new UiLayout.Offer(60, 100, 120, 1, 0), new UiLayout.Offer(40, 80, 120, 1, 1));
    assertEquals(List.of(100, 40), UiLayout.row(row, children, 148).widths());
    assertTrue(UiLayout.row(row, children, 128).stacked());
    var compact = UiLayout.row(row, children, 50);
    assertTrue(compact.stacked());
    assertTrue(compact.minimumUnmet());
    assertEquals(List.of(50, 50), compact.widths());
  }

  @Test
  void frameHasOnePaddingInsetAndExplicitNarrowOffer() {
    var spec =
        new UiLayout.Frame(new UiLayout.Offer(80, 100, 120, 0, 1), 8, UiLayout.Alignment.CENTER);
    var frame = UiLayout.frame(spec, 200);
    assertEquals(new UiLayout.Framed(50, 100, 58, 84, 8, false), frame);
    var tiny = UiLayout.frame(spec, 10);
    assertTrue(tiny.minimumUnmet());
    assertTrue(tiny.contentWidth() > 0);
    assertTrue(tiny.contentX() + tiny.contentWidth() <= 10);
  }

  @Test
  void browserUsesMeasuredHeightAndBodyOfferWithoutChangingOrdinaryRows() {
    var offers = List.of(UiLayout.Offer.flexible(80, 100), UiLayout.Offer.flexible(80, 100));
    var browser = new UiLayout.Browser(new UiLayout.Row(8, 16));
    var adjacent = UiLayout.row(browser, offers, 308);
    assertFalse(adjacent.stacked());
    assertSame(adjacent, UiLayout.fitHeight(browser, offers, 308, 120, 120, adjacent));
    var shortBody = UiLayout.fitHeight(browser, offers, 308, 119, 120, adjacent);
    assertTrue(shortBody.stacked());
    assertEquals(List.of(308, 308), shortBody.widths());
    assertFalse(shortBody.minimumUnmet());
    var narrow = UiLayout.row(browser, offers, 100);
    assertSame(narrow, UiLayout.fitHeight(browser, offers, 100, 200, 100, narrow));
    assertThrows(
        IllegalArgumentException.class,
        () -> UiLayout.fitHeight(browser, offers, 308, 0, 120, adjacent));
    assertThrows(
        IllegalArgumentException.class,
        () -> UiLayout.fitHeight(browser, offers, 308, 120, -1, adjacent));
  }

  @Test
  void verticalFramesReserveAndAlignSpareHeightButNeverClipNaturalContent() {
    var fixed = UiLayout.Offer.fixed(80);
    var frame = new UiLayout.Frame(UiLayout.Offer.fixed(100), 4, UiLayout.Alignment.START);
    var end = frame.withHeight(fixed, UiLayout.Alignment.END);
    assertEquals(
        new UiLayout.VerticalFrame(80, 56, false, false), UiLayout.frameHeight(end, 200, 20, 4));
    var center = frame.withHeight(fixed, UiLayout.Alignment.CENTER);
    assertEquals(
        new UiLayout.VerticalFrame(80, 30, false, false), UiLayout.frameHeight(center, 200, 20, 4));
    assertEquals(
        new UiLayout.VerticalFrame(108, 4, false, true), UiLayout.frameHeight(end, 200, 100, 4));
    assertEquals(
        new UiLayout.VerticalFrame(28, 4, true, true), UiLayout.frameHeight(end, 12, 20, 4));
    assertEquals(
        new UiLayout.VerticalFrame(28, 4, false, false), UiLayout.frameHeight(frame, 200, 20, 4));
    assertThrows(IllegalArgumentException.class, () -> UiLayout.frameHeight(end, 0, 20, 4));
    assertThrows(IllegalArgumentException.class, () -> UiLayout.frameHeight(end, 200, -1, 4));
  }

  @Test
  void originalPublicRecordPatternsRemainUsableWithoutAdoptingHeightOrBrowserPolicy() {
    var frame = new UiLayout.Frame(UiLayout.Offer.fixed(100), 4, UiLayout.Alignment.START);
    int padding =
        switch (frame) {
          case UiLayout.Frame(var width, var value, var alignment) -> value;
        };
    int gap =
        switch (new UiLayout.Row(8, 16)) {
          case UiLayout.Row(var minimumGap, var maximumGap) -> minimumGap;
        };
    assertEquals(4, padding);
    assertEquals(8, gap);
    assertEquals(frame, frame.withHeight(UiLayout.Offer.fixed(80), UiLayout.Alignment.END).frame());
  }

  @Test
  void verticalViewportsShareRemainingHeightAndPreserveUsableMinimaInOverflow() {
    var offers =
        List.of(new UiLayout.Offer(40, 80, 100, 1, 1), new UiLayout.Offer(60, 100, 400, 3, 1));
    assertEquals(
        new UiLayout.VerticalAllocation(List.of(100, 200), false, 0), UiLayout.column(offers, 300));
    var shortPlan = UiLayout.column(offers, 80);
    assertEquals(List.of(40, 60), shortPlan.heights());
    assertTrue(shortPlan.overflow());
    assertEquals(List.of(40, 60), UiLayout.column(offers, 0).heights());
    assertEquals(List.of(50, 70), UiLayout.column(offers, 120).heights());
    var fixed = UiLayout.column(List.of(UiLayout.Offer.fixed(40), UiLayout.Offer.fixed(60)), 180);
    assertEquals(80, fixed.unused());
    assertFalse(fixed.overflow());
    var unshrinkable =
        UiLayout.column(
            List.of(new UiLayout.Offer(20, 80, 100, 0, 0), UiLayout.Offer.fixed(30)), 60);
    assertEquals(List.of(80, 30), unshrinkable.heights());
    assertTrue(unshrinkable.overflow());
    assertThrows(IllegalArgumentException.class, () -> UiLayout.column(offers, -1));
    assertThrows(IllegalArgumentException.class, () -> UiLayout.column(List.of(), 100));
  }

  @Test
  void boundedSweepKeepsEveryAdjacentTrackInItsOfferAndInsideParent() {
    var random = new Random(135);
    for (int run = 0; run < 1000; run++) {
      var children =
          java.util.stream.IntStream.range(0, 1 + random.nextInt(16))
              .mapToObj(
                  i -> {
                    int min = 1 + random.nextInt(40), pref = min + random.nextInt(60);
                    return new UiLayout.Offer(
                        min, pref, pref + random.nextInt(80), random.nextInt(4), random.nextInt(4));
                  })
              .toList();
      int width = 1 + random.nextInt(1000);
      var result = UiLayout.row(new UiLayout.Row(3, 9), children, width);
      assertEquals(children.size(), result.widths().size());
      if (!result.stacked()) {
        int sum = result.gap() * (children.size() - 1);
        for (int i = 0; i < children.size(); i++) {
          int actual = result.widths().get(i);
          assertTrue(actual >= children.get(i).minimum());
          assertTrue(actual <= children.get(i).maximum());
          sum += actual;
        }
        assertTrue(sum <= width);
      }
    }
    assertThrows(IllegalArgumentException.class, () -> new UiLayout.Offer(5, 4, 10, 1, 1));
    assertThrows(
        IllegalArgumentException.class, () -> UiLayout.row(new UiLayout.Row(0, 0), List.of(), 20));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            UiLayout.frame(
                new UiLayout.Frame(UiLayout.Offer.fixed(1), 0, UiLayout.Alignment.START), 0));
  }
}
