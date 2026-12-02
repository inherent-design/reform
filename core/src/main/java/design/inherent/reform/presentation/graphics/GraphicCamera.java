package design.inherent.reform.presentation.graphics;

/** View-only orthographic orbit, fit zoom, and pan. It never changes the captured subject. */
public record GraphicCamera(double yaw, double pitch, double zoom, double panX, double panY) {
  public static final GraphicCamera STANDARD = new GraphicCamera(135, 30, 0.8, 0, 0);
  public static final double MINIMUM_ZOOM = 1.0 / 64;
  public static final double MAXIMUM_ZOOM = 64;

  public GraphicCamera {
    if (!Double.isFinite(yaw)
        || !Double.isFinite(pitch)
        || !Double.isFinite(zoom)
        || !Double.isFinite(panX)
        || !Double.isFinite(panY)
        || zoom <= 0)
      throw new IllegalArgumentException(
          "A graphic camera needs finite angles/pan and positive finite zoom");
  }

  /** View-only angular deltas; retain the original up direction and avoid the pole. */
  public GraphicCamera orbit(double yawDelta, double pitchDelta) {
    finite(yawDelta);
    finite(pitchDelta);
    return new GraphicCamera(
        yaw + yawDelta, Math.clamp(pitch + pitchDelta, -89, 89), zoom, panX, panY);
  }

  /** Screen-space normalized deltas, independent of subject geometry and display scaling. */
  public GraphicCamera pan(double x, double y) {
    finite(x);
    finite(y);
    return new GraphicCamera(yaw, pitch, zoom, panX + x, panY + y);
  }

  /** Fit-relative zoom using the existing native preview limits; retain the current pan. */
  public GraphicCamera zoom(double factor) {
    if (!Double.isFinite(factor) || factor <= 0)
      throw new IllegalArgumentException("Zoom factor must be finite and positive");
    double next = Math.clamp(zoom * factor, MINIMUM_ZOOM, MAXIMUM_ZOOM);
    return next == zoom ? this : new GraphicCamera(yaw, pitch, next, panX, panY);
  }

  /**
   * Zoom around a normalized screen-space point, retaining the subject point underneath it. Use the
   * actual clipped raster's coordinates, not a larger logical widget or window rectangle.
   */
  public GraphicCamera zoomAt(double factor, double x, double y) {
    finite(x);
    finite(y);
    var scaled = zoom(factor);
    if (scaled == this) return this;
    double ratio = scaled.zoom / zoom;
    finite(ratio);
    return new GraphicCamera(
        yaw,
        pitch,
        scaled.zoom,
        Math.fma(x - panX, 1 - ratio, panX),
        Math.fma(y - panY, 1 - ratio, panY));
  }

  /** Center the normalized subject and restore fit zoom, retaining the chosen orientation. */
  public GraphicCamera framed() {
    return new GraphicCamera(yaw, pitch, STANDARD.zoom, 0, 0);
  }

  private static void finite(double value) {
    if (!Double.isFinite(value))
      throw new IllegalArgumentException("Camera navigation needs a finite coordinate");
  }
}
