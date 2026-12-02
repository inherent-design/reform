package design.inherent.reform.presentation.graphics;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class GraphicCameraTest {
  @Test
  void orbitRetainsPanAndZoomAndKeepsTheOriginalPolePolicy() {
    var original = new GraphicCamera(135, 30, 2, .3, -.2);
    assertEquals(new GraphicCamera(165, 89, 2, .3, -.2), original.orbit(30, 100));
    assertEquals(-89, original.orbit(0, -200).pitch());
    assertEquals(30, original.pitch());
    assertThrows(IllegalArgumentException.class, () -> original.orbit(Double.NaN, 0));
    assertThrows(IllegalArgumentException.class, () -> original.orbit(0, Double.POSITIVE_INFINITY));
  }

  @Test
  void panOnlyChangesNormalizedScreenCoordinates() {
    var original = GraphicCamera.STANDARD;
    assertEquals(new GraphicCamera(135, 30, .8, .25, -.5), original.pan(.25, -.5));
    assertEquals(0, original.panX());
    assertThrows(IllegalArgumentException.class, () -> original.pan(Double.NaN, 0));
    assertThrows(IllegalArgumentException.class, () -> original.pan(0, Double.NEGATIVE_INFINITY));
  }

  @Test
  void fitRelativeZoomPreservesPanAndClampsToTheExistingLimits() {
    var camera = new GraphicCamera(20, -10, 2, .25, -.5);
    assertEquals(new GraphicCamera(20, -10, 4, .25, -.5), camera.zoom(2));
    assertEquals(GraphicCamera.MAXIMUM_ZOOM, camera.zoom(Double.MAX_VALUE).zoom());
    assertEquals(GraphicCamera.MINIMUM_ZOOM, camera.zoom(Double.MIN_VALUE).zoom());
    assertSame(camera, camera.zoom(1));
    for (double value : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY})
      assertThrows(IllegalArgumentException.class, () -> camera.zoom(value));
  }

  @Test
  void anchoredZoomKeepsTheSameSubjectPointUnderThePointer() {
    var original = new GraphicCamera(135, 30, .8, .2, -.1);
    double x = .7, y = .45;
    double subjectX = (x - original.panX()) / original.zoom();
    double subjectY = (y - original.panY()) / original.zoom();
    for (double factor : new double[] {.001, .5, 1.2, 2, 1000}) {
      var result = original.zoomAt(factor, x, y);
      assertEquals(x, subjectX * result.zoom() + result.panX(), 1e-12);
      assertEquals(y, subjectY * result.zoom() + result.panY(), 1e-12);
      assertEquals(original.yaw(), result.yaw());
      assertEquals(original.pitch(), result.pitch());
    }
  }

  @Test
  void wheelAtZoomLimitDoesNotDriftThePan() {
    var maximum = new GraphicCamera(30, 10, GraphicCamera.MAXIMUM_ZOOM, .3, -.4);
    var minimum = new GraphicCamera(30, 10, GraphicCamera.MINIMUM_ZOOM, .3, -.4);
    assertSame(maximum, maximum.zoomAt(2, .9, -.9));
    assertSame(minimum, minimum.zoomAt(.5, .9, -.9));
    assertThrows(IllegalArgumentException.class, () -> maximum.zoomAt(2, Double.NaN, 0));
  }

  @Test
  void zoomCanReturnToTheSameViewWithoutChangingTheSubjectOrOrientation() {
    var original = new GraphicCamera(100, -30, 1.5, .25, -.4);
    var returned = original.zoomAt(1.2, -.4, .6).zoomAt(1 / 1.2, -.4, .6);
    assertEquals(original.zoom(), returned.zoom(), 1e-12);
    assertEquals(original.panX(), returned.panX(), 1e-12);
    assertEquals(original.panY(), returned.panY(), 1e-12);
  }

  @Test
  void frameFitsTheSubjectWhileResetRemainsTheOwnersSeparateChoice() {
    var original = new GraphicCamera(20, -60, 20, 100, -100);
    assertEquals(
        new GraphicCamera(20, -60, GraphicCamera.STANDARD.zoom(), 0, 0), original.framed());
    assertNotEquals(GraphicCamera.STANDARD, original.framed());
  }

  @Test
  void unrepresentableNavigationRefusesInsteadOfInstallingAnInvalidCamera() {
    var original = new GraphicCamera(0, 0, 1, Double.MAX_VALUE, 0);
    assertThrows(IllegalArgumentException.class, () -> original.pan(Double.MAX_VALUE, 0));
    assertEquals(Double.MAX_VALUE, original.panX());
    var tiny = new GraphicCamera(0, 0, Double.MIN_VALUE, 0, 0);
    assertThrows(IllegalArgumentException.class, () -> tiny.zoomAt(2, .5, .5));
  }
}
