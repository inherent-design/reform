package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;

/**
 * A local view-construction or projection failure, never an operation outcome or rollback receipt.
 */
public record UiViewFailure(ValidationReport report, Throwable cause) {
  public UiViewFailure {
    Objects.requireNonNull(report);
    Objects.requireNonNull(cause);
    if (report.valid()) throw new IllegalArgumentException("A view failure needs a useful report");
  }
}
