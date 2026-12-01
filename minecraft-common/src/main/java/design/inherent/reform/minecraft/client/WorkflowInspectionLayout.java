package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormGeometry;
import java.util.Objects;
import java.util.Optional;

/** Two nonoverlapping scrollports inside the existing workflow content offer. */
final class WorkflowInspectionLayout {
  record Regions(FormGeometry.Placement body, Optional<FormGeometry.Placement> inspector) {}

  static Regions offer(
      FormGeometry.Placement area, FormGeometry.WorkspaceMetrics metrics, int controlHeight) {
    Objects.requireNonNull(area);
    Objects.requireNonNull(metrics);
    if (area.width() < 1 || area.height() < 1 || controlHeight < 1)
      throw new IllegalArgumentException("Use a positive content offer and control height");
    if (area.height() < controlHeight) return new Regions(area, Optional.empty());
    int bodyMinimum =
        (int)
            Math.min(
                Integer.MAX_VALUE,
                (long) metrics.navigationMinimum() + metrics.gap() + metrics.editorMinimum());
    var columns =
        FormGeometry.columns(
            area.width(),
            bodyMinimum,
            metrics.editorMinimum(),
            area.width() - area.width() / 3,
            metrics.gap());
    if (columns.isPresent()) {
      var at = columns.orElseThrow();
      return new Regions(
          new FormGeometry.Placement(area.x(), area.y(), at.firstWidth(), area.height()),
          Optional.of(
              new FormGeometry.Placement(
                  Math.addExact(area.x(), at.secondX()),
                  area.y(),
                  at.secondWidth(),
                  area.height())));
    }
    if ((long) controlHeight * 2 > area.height()) return new Regions(area, Optional.empty());
    int gap = Math.min(metrics.gap(), area.height() - controlHeight * 2);
    int first = (area.height() - gap) / 2;
    return new Regions(
        new FormGeometry.Placement(area.x(), area.y(), area.width(), first),
        Optional.of(
            new FormGeometry.Placement(
                area.x(),
                Math.addExact(area.y(), first + gap),
                area.width(),
                area.height() - first - gap)));
  }

  private WorkflowInspectionLayout() {}
}
