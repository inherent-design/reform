package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.minecraft.client.ui.TimeLaneParts;
import org.junit.jupiter.api.Test;

class TimeLaneWindowCaptureTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:window_ticks");

  private static TimeLaneParts.Window window(double first, double last, int height) {
    return new TimeLaneParts.Window(TICKS, first, last, 0, 10, height);
  }

  @Test
  void ownAppliedPanCanAwaitObservationWithoutAdmittingAnotherWindow() {
    var original = window(0, 10, 160);
    var requested = window(-6.58560794044665, 3.4143920595533506, 160);
    assertTrue(TimeLaneWidget.retainsPanWindow(original, original, original));
    assertTrue(
        TimeLaneWidget.retainsPanWindow(original, original, requested),
        "The pre-observation poll still sees the original cached window after its own Applied pan");
    assertTrue(TimeLaneWidget.retainsPanWindow(requested, original, requested));
    var nextRequest = window(-7, 3, 160);
    assertTrue(TimeLaneWidget.retainsPanWindow(requested, requested, nextRequest));
    assertFalse(
        TimeLaneWidget.retainsPanWindow(original, requested, nextRequest),
        "After observing the first pan, returning to its older window is not an acknowledgement");
    assertFalse(TimeLaneWidget.retainsPanWindow(window(20, 30, 160), original, requested));
    assertTrue(TimeLaneWidget.retainsPanWindow(window(0, 10, 180), original, requested));
    assertFalse(
        TimeLaneWidget.retainsPanWindow(
            new TimeLaneParts.Window(new TimeCurve.Domain("test:other_ticks"), 0, 10, 0, 10, 160),
            original,
            requested));
    assertFalse(
        TimeLaneWidget.retainsPanWindow(
            new TimeLaneParts.Window(TICKS, 0, 10, -1, 10, 160), original, requested));
  }
}
