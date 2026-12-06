package design.inherent.reform.owner;

import design.inherent.reform.edit.Candidate;
import design.inherent.reform.storage.TextStore;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;

/** Captured source facts. A retained qualified value is never attributed to a failed newer read. */
public final class SavedObservation<T> {
  private final TextStore.State state;
  private final Optional<TextStore.Read<T>> qualified;
  private final Optional<String> observedRevision;
  private final ValidationReport report;

  private SavedObservation(
      TextStore.State state,
      Optional<TextStore.Read<T>> qualified,
      Optional<String> observedRevision,
      ValidationReport report) {
    this.state = Objects.requireNonNull(state);
    this.qualified = Objects.requireNonNull(qualified);
    this.observedRevision = Objects.requireNonNull(observedRevision);
    this.report = Objects.requireNonNull(report);
  }

  /** No source observation has occurred. This constructs no value or invented revision. */
  public static <T> SavedObservation<T> unobserved() {
    return new SavedObservation<>(
        TextStore.State.UNAVAILABLE, Optional.empty(), Optional.empty(), ValidationReport.VALID);
  }

  SavedObservation<T> observed(TextStore.Read<T> actual) {
    var next =
        actual.source().present()
                && actual.state() == TextStore.State.READY
                && actual.candidate().isPresent()
            ? Optional.of(actual)
            : qualified;
    return new SavedObservation<>(
        actual.state(), next, Optional.of(actual.revision()), actual.report());
  }

  SavedObservation<T> failed(ValidationReport report) {
    return new SavedObservation<>(TextStore.State.UNAVAILABLE, qualified, Optional.empty(), report);
  }

  public TextStore.State state() {
    return state;
  }

  public Optional<T> value() {
    return qualified.flatMap(TextStore.Read::candidate).map(Candidate::value);
  }

  public Optional<String> sourceRevision() {
    return qualified.map(TextStore.Read::revision);
  }

  public Optional<String> observedSourceRevision() {
    return observedRevision;
  }

  public ValidationReport observationReport() {
    return report;
  }
}
