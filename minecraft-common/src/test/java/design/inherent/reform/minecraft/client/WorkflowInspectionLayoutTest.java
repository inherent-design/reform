package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.FormGeometry;
import org.junit.jupiter.api.Test;

class WorkflowInspectionLayoutTest {
  private static final FormGeometry.WorkspaceMetrics METRICS =
      new FormGeometry.WorkspaceMetrics(100, 200, 120, 120, 160, 8);

  @Test
  void wideOfferKeepsBothViewportsBoundedAndDisjoint() {
    var area = new FormGeometry.Placement(11, 23, 900, 360);
    var result = WorkflowInspectionLayout.offer(area, METRICS, 20);
    var inspector = result.inspector().orElseThrow();
    assertTrue(area.contains(result.body()));
    assertTrue(area.contains(inspector));
    assertTrue(result.body().width() >= 308);
    assertTrue(inspector.width() >= 200);
    assertTrue(FormGeometry.intersection(result.body(), inspector).isEmpty());
    assertEquals(result.body().y(), inspector.y());
    assertEquals(area.height(), inspector.height());
  }

  @Test
  void narrowOfferStacksIndependentScrollportsWithoutOverlayingTheBody() {
    var area = new FormGeometry.Placement(7, 17, 300, 220);
    var result = WorkflowInspectionLayout.offer(area, METRICS, 20);
    var inspector = result.inspector().orElseThrow();
    assertTrue(area.contains(result.body()));
    assertTrue(area.contains(inspector));
    assertEquals(area.width(), result.body().width());
    assertEquals(area.width(), inspector.width());
    assertTrue(inspector.y() >= result.body().y() + result.body().height());
    assertTrue(FormGeometry.intersection(result.body(), inspector).isEmpty());
  }

  @Test
  void insufficientHeightKeepsTheWholeOriginalBodyAndWithholdsTheInspector() {
    for (var area :
        new FormGeometry.Placement[] {
          new FormGeometry.Placement(2, 3, 900, 19), new FormGeometry.Placement(2, 3, 300, 39)
        }) {
      var result = WorkflowInspectionLayout.offer(area, METRICS, 20);
      assertEquals(area, result.body());
      assertTrue(result.inspector().isEmpty());
    }
    var exact =
        WorkflowInspectionLayout.offer(new FormGeometry.Placement(2, 3, 300, 40), METRICS, 20);
    assertEquals(20, exact.body().height());
    assertEquals(20, exact.inspector().orElseThrow().height());
  }

  @Test
  void invalidExtentsRefuseBeforeProducingNativePlacements() {
    assertThrows(
        IllegalArgumentException.class,
        () -> WorkflowInspectionLayout.offer(new FormGeometry.Placement(0, 0, 0, 20), METRICS, 20));
    assertThrows(
        IllegalArgumentException.class,
        () -> WorkflowInspectionLayout.offer(new FormGeometry.Placement(0, 0, 20, 20), METRICS, 0));
  }
}
