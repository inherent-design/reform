package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;

/**
 * A failed row declaration, identified within its actual mounted collection. No domain effect is
 * implied.
 */
public record UiRowFailure(
    String collectionId,
    String rowKey,
    ValidationReport report,
    Optional<Throwable> cause,
    UiDisclosure disclosure) {
  private static final ValidationReport SUMMARY =
      new PolicyRefusal(
              "ui.row_failed", "This item could not be shown. Update the list to try again.")
          .report();

  /** For authored nonprivate diagnostics; service-derived failures need their actual admission. */
  public UiRowFailure(
      String collectionId, String rowKey, ValidationReport report, Optional<Throwable> cause) {
    this(collectionId, rowKey, report, cause, UiDisclosure.OPEN);
  }

  public UiRowFailure {
    Objects.requireNonNull(collectionId);
    Objects.requireNonNull(rowKey);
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
  public String collectionId() {
    requireDetails();
    return collectionId;
  }

  @Override
  public String rowKey() {
    requireDetails();
    return rowKey;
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
    return "UiRowFailure[admitted=" + disclosure.allowed() + "]";
  }
}
