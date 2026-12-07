package design.inherent.reform.minecraft.client.ui;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Read-only provenance of one subject's accepted basis and bounded transient projection. */
public record SubjectPresentation(
    UUID incarnation,
    long acceptedRevision,
    long epoch,
    Optional<UUID> control,
    Optional<Promotion> promotion) {
  public SubjectPresentation {
    Objects.requireNonNull(incarnation);
    Objects.requireNonNull(control);
    Objects.requireNonNull(promotion);
  }

  /** A confirmed original gesture submission, not an inference from equal values. */
  public record Promotion(
      long basisRevision, long proposalEpoch, UUID control, long acceptedRevision) {
    public Promotion {
      Objects.requireNonNull(control);
    }
  }

  /** Whether a captured display input still names this exact proposal or its confirmed release. */
  public boolean retains(SubjectPresentation captured) {
    if (!incarnation.equals(captured.incarnation)) return false;
    if (captured.control.isEmpty())
      return control.isEmpty() && acceptedRevision == captured.acceptedRevision;
    if (control.isPresent())
      return acceptedRevision == captured.acceptedRevision
          && epoch == captured.epoch
          && control.equals(captured.control);
    return promotion
        .filter(
            p ->
                p.acceptedRevision == acceptedRevision
                    && p.basisRevision == captured.acceptedRevision
                    && p.proposalEpoch == captured.epoch
                    && p.control.equals(captured.control.orElseThrow()))
        .isPresent();
  }
}
