package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;

/** A guarded local construction/projection diagnostic, never an operation or rollback receipt. */
public record UiViewFailure(
    ValidationReport report, Throwable cause, UiDisclosure disclosure, Kind kind) {
  public enum Kind {
    VIEW("ui.view_failed", "This view could not be shown. Reset the view to try again."),
    PROJECTION("ui.projection_failed", "This view could not update. Try again."),
    CLEANUP(
        "ui.cleanup_failed",
        "This view could not release its resources. Close the workspace or screen before trying again.");
    private final ValidationReport summary;

    Kind(String code, String message) {
      summary = new PolicyRefusal(code, message).report();
    }
  }

  /** Nonprivate classification, independent of the guarded report and original cause. */
  public ValidationReport summary() {
    return kind.summary;
  }

  public UiViewFailure(ValidationReport report, Throwable cause, UiDisclosure disclosure) {
    this(report, cause, disclosure, Kind.VIEW);
  }

  /**
   * For authored nonprivate diagnostics; service-derived diagnostics must carry actual admission.
   */
  public UiViewFailure(ValidationReport report, Throwable cause) {
    this(report, cause, UiDisclosure.OPEN);
  }

  public UiViewFailure {
    Objects.requireNonNull(report);
    Objects.requireNonNull(cause);
    Objects.requireNonNull(disclosure);
    Objects.requireNonNull(kind);
    if (report.valid()) throw new IllegalArgumentException("A view failure needs a useful report");
  }

  @Override
  public ValidationReport report() {
    disclosure
        .refusal()
        .ifPresent(
            failed -> {
              throw failed;
            });
    return report;
  }

  @Override
  public Throwable cause() {
    disclosure
        .refusal()
        .ifPresent(
            failed -> {
              throw failed;
            });
    return cause;
  }

  @Override
  public String toString() {
    return "UiViewFailure[admitted=" + disclosure.allowed() + "]";
  }
}
