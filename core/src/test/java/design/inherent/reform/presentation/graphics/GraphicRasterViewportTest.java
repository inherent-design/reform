package design.inherent.reform.presentation.graphics;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class GraphicRasterViewportTest {
  @Test
  void rasterBudgetCapsTheDrawRegionWithoutChangingLogicalBounds() {
    assertEquals(
        new GraphicRasterViewport(0, 0, 220, 120),
        GraphicRasterViewport.fit(220, 120, 1, 65536).orElseThrow());
    var region = GraphicRasterViewport.fit(1124, 600, 1, 524000).orElseThrow();
    assertTrue(region.width() > 220 && region.width() < 1124);
    assertTrue(region.height() < 600);
    assertEquals((1124 - region.width()) / 2, region.x());
    assertTrue((long) region.width() * region.height() <= 524000);
    assertTrue(GraphicRasterViewport.fit(20, 20, 2, 3).isEmpty());
    assertTrue(GraphicRasterViewport.fit(20, 20, 1, 0).isEmpty());
    assertThrows(
        IllegalArgumentException.class, () -> GraphicRasterViewport.fit(20, 20, Double.NaN, 100));
  }

  @Test
  void roundedPhysicalPixelsStayInsideTheActualAllowanceAcrossScales() {
    var random = new Random(16);
    for (int i = 0; i < 10000; i++) {
      int width = 1 + random.nextInt(5000), height = 1 + random.nextInt(2000);
      double scale = .5 + random.nextInt(32) * .5;
      long pixels = 1 + random.nextInt(1000000);
      var fitted = GraphicRasterViewport.fit(width, height, scale, pixels);
      fitted.ifPresent(
          r -> {
            long w = Math.round(r.width() * scale), h = Math.round(r.height() * scale);
            assertTrue(w > 0 && h > 0 && w <= pixels / h);
            assertTrue(
                r.x() >= 0
                    && r.y() >= 0
                    && r.x() + r.width() <= width
                    && r.y() + r.height() <= height);
          });
    }
  }
}
