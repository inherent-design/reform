package design.inherent.reform.presentation.graphics;

import design.inherent.reform.presentation.UiLayout;
import java.util.Optional;

/** Native raster fitting inside an unchanged logical widget; no ledger reservation or layout. */
public record GraphicRasterViewport(int x, int y, int width, int height) {
  public static Optional<GraphicRasterViewport> fit(
      int width, int height, double scale, long pixels) {
    if (width < 1
        || height < 1
        || width > UiLayout.LIMIT
        || height > UiLayout.LIMIT
        || !Double.isFinite(scale)
        || scale <= 0
        || scale > UiLayout.LIMIT
        || pixels < 0)
      throw new IllegalArgumentException(
          "Use finite logical bounds, raster scale and nonnegative image allowance");
    if (pixels == 0) return Optional.empty();
    int basis = Math.max(width, height), low = 1, high = basis, best = 0;
    while (low <= high) {
      int size = low + (high - low) / 2;
      int w = Math.max(1, (int) ((long) width * size / basis));
      int h = Math.max(1, (int) ((long) height * size / basis));
      long physicalWidth = Math.round(w * scale), physicalHeight = Math.round(h * scale);
      if (physicalHeight == 0 || physicalWidth <= pixels / physicalHeight) {
        best = size;
        low = size + 1;
      } else high = size - 1;
    }
    if (best == 0) return Optional.empty();
    int w = Math.max(1, (int) ((long) width * best / basis)),
        h = Math.max(1, (int) ((long) height * best / basis));
    if (Math.round(w * scale) < 1 || Math.round(h * scale) < 1) return Optional.empty();
    return Optional.of(new GraphicRasterViewport((width - w) / 2, (height - h) / 2, w, h));
  }
}
