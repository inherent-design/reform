package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;

/** A content-boundary failure; its expansion trigger remains independently usable. */
public record UiDisclosureFailure(
    String componentId,
    ValidationReport report,
    Optional<Throwable> cause,
    UiDisclosure disclosure) {
  private static final ValidationReport SUMMARY =
      new PolicyRefusal(
              "ui.disclosure_failed",
              "This content could not be shown. Close and reopen it to try again.")
          .report();

  /** For authored nonprivate diagnostics; service-derived failures need their actual admission. */
  public UiDisclosureFailure(
      String componentId, ValidationReport report, Optional<Throwable> cause) {
    this(componentId, report, cause, UiDisclosure.OPEN);
  }

  public UiDisclosureFailure {
    Objects.requireNonNull(componentId);
    Objects.requireNonNull(report);
    Objects.requireNonNull(cause);
    Objects.requireNonNull(disclosure);
  }

  public ValidationReport summary() {
    return SUMMARY;
  }

  private void requireDetails() {
    disclosure
        .refusal()
        .ifPresent(
            refused -> {
              throw refused;
            });
  }

  @Override
  public String componentId() {
    requireDetails();
    return componentId;
  }

  @Override
  public ValidationReport report() {
    requireDetails();
    return report;
  }

  @Override
  public Optional<Throwable> cause() {
    requireDetails();
    return cause;
  }

  @Override
  public String toString() {
    return "UiDisclosureFailure[admitted=" + disclosure.allowed() + "]";
  }
}
