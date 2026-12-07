package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PopupLayoutTest {
  private static PopupLayout.Offer offer(int width, int height) {
    return new PopupLayout.Offer(
        new FormGeometry.Placement(0, 0, width, height),
        new FormGeometry.Size(160, 120),
        new FormGeometry.Size(64, 48),
        8,
        4);
  }

  private static PopupLayout.Anchor anchor(int x, int y, int width, int height) {
    var bounds = new FormGeometry.Placement(x, y, width, height);
    return new PopupLayout.Anchor(bounds, Optional.of(bounds));
  }

  @Test
  void dialogCentersThenConstrictsOnlyToTheMeasuredOffer() {
    var wide = (PopupLayout.Placed) PopupLayout.dialog(offer(640, 480));
    assertEquals(new FormGeometry.Placement(240, 180, 160, 120), wide.bounds());
    assertEquals(Optional.empty(), wide.side());
    assertEquals(
        new FormGeometry.Placement(8, 8, 84, 64),
        ((PopupLayout.Placed) PopupLayout.dialog(offer(100, 80))).bounds());
    assertEquals(
        "popup.no_space", ((PopupLayout.Refused) PopupLayout.dialog(offer(79, 64))).code());
  }

  @Test
  void popoverFlipsBeforeReducingAFullSizeBody() {
    var plan =
        (PopupLayout.Placed)
            PopupLayout.popover(
                offer(400, 300),
                anchor(180, 250, 30, 20),
                PopupLayout.Side.BELOW,
                PopupLayout.Alignment.CENTER,
                false);
    assertEquals(Optional.of(PopupLayout.Side.ABOVE), plan.side());
    assertEquals(new FormGeometry.Placement(115, 126, 160, 120), plan.bounds());
  }

  @Test
  void alignmentClampsAlongTheOtherAxisWithoutCoveringTheAnchor() {
    var plan =
        (PopupLayout.Placed)
            PopupLayout.popover(
                offer(400, 300),
                anchor(360, 20, 24, 20),
                PopupLayout.Side.BELOW,
                PopupLayout.Alignment.START,
                false);
    assertEquals(new FormGeometry.Placement(232, 44, 160, 120), plan.bounds());
    assertEquals(Optional.of(PopupLayout.Side.BELOW), plan.side());
    assertTrue(
        FormGeometry.intersection(plan.bounds(), new FormGeometry.Placement(360, 20, 24, 20))
            .isEmpty());
  }

  @Test
  void logicalSideAndHorizontalAlignmentFollowTextDirection() {
    var target = anchor(190, 140, 20, 20);
    var end =
        (PopupLayout.Placed)
            PopupLayout.popover(
                offer(640, 480), target, PopupLayout.Side.END, PopupLayout.Alignment.START, true);
    assertEquals(26, end.bounds().x());
    assertEquals(140, end.bounds().y());
    var below =
        (PopupLayout.Placed)
            PopupLayout.popover(
                offer(640, 480), target, PopupLayout.Side.BELOW, PopupLayout.Alignment.START, true);
    assertEquals(50, below.bounds().x());
    assertEquals(164, below.bounds().y());
  }

  @Test
  void partialClipUsesTheVisibleAnchorAndMissingClipHasNoTarget() {
    var clipped =
        new PopupLayout.Anchor(
            new FormGeometry.Placement(180, -20, 40, 40),
            Optional.of(new FormGeometry.Placement(0, 0, 400, 300)));
    var plan =
        (PopupLayout.Placed)
            PopupLayout.popover(
                offer(400, 300),
                clipped,
                PopupLayout.Side.BELOW,
                PopupLayout.Alignment.START,
                false);
    assertEquals(24, plan.bounds().y());
    var hidden = new PopupLayout.Anchor(clipped.border(), Optional.empty());
    assertEquals(
        "popup.anchor_unavailable",
        ((PopupLayout.Refused)
                PopupLayout.popover(
                    offer(400, 300),
                    hidden,
                    PopupLayout.Side.BELOW,
                    PopupLayout.Alignment.START,
                    false))
            .code());
    assertInstanceOf(
        PopupLayout.Refused.class,
        PopupLayout.popover(
            offer(400, 300),
            anchor(500, 500, 10, 10),
            PopupLayout.Side.BELOW,
            PopupLayout.Alignment.START,
            false));
  }

  @Test
  void fullSizeAnchorDoesNotProduceAnOverlappingPretendPopover() {
    assertEquals(
        "popup.no_space",
        ((PopupLayout.Refused)
                PopupLayout.popover(
                    offer(200, 160),
                    anchor(0, 0, 200, 160),
                    PopupLayout.Side.BELOW,
                    PopupLayout.Alignment.CENTER,
                    false))
            .code());
  }

  @Test
  void invalidDimensionsAndOverflowRefuseBeforeNativePlacement() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new PopupLayout.Anchor(
                new FormGeometry.Placement(Integer.MAX_VALUE, 0, 10, 10), Optional.empty()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new PopupLayout.Offer(
                new FormGeometry.Placement(0, 0, 100, 100),
                new FormGeometry.Size(100, 20),
                new FormGeometry.Size(101, 20),
                0,
                0));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new PopupLayout.Offer(
                new FormGeometry.Placement(0, 0, 100, 100),
                new FormGeometry.Size(100, 20),
                new FormGeometry.Size(1, 1),
                -1,
                0));
    var offset =
        new PopupLayout.Offer(
            new FormGeometry.Placement(Integer.MAX_VALUE - 200, Integer.MIN_VALUE, 200, 160),
            new FormGeometry.Size(160, 120),
            new FormGeometry.Size(64, 48),
            8,
            4);
    assertTrue(
        offset.viewport().contains(((PopupLayout.Placed) PopupLayout.dialog(offset)).bounds()));
  }

  @Test
  void varyingViewportAnchorDirectionAndScaleAlwaysPreserveContainmentAndMinimums() {
    var random = new Random(0x504f505550L);
    for (int index = 0; index < 2000; index++) {
      var offer = offer(random.nextInt(800) + 1, random.nextInt(600) + 1);
      var anchor =
          anchor(
              random.nextInt(900) - 50,
              random.nextInt(700) - 50,
              random.nextInt(100) + 1,
              random.nextInt(60) + 1);
      var side = PopupLayout.Side.values()[random.nextInt(4)];
      var alignment = PopupLayout.Alignment.values()[random.nextInt(3)];
      boolean rtl = random.nextBoolean();
      var result = PopupLayout.popover(offer, anchor, side, alignment, rtl);
      assertEquals(result, PopupLayout.popover(offer, anchor, side, alignment, rtl));
      if (result instanceof PopupLayout.Placed plan) {
        assertTrue(offer.viewport().contains(plan.bounds()));
        assertTrue(plan.bounds().width() >= offer.minimum().width());
        assertTrue(plan.bounds().height() >= offer.minimum().height());
        assertTrue(FormGeometry.intersection(plan.bounds(), anchor.border()).isEmpty());
      }
    }
  }
}
