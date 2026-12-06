package design.inherent.reform.owner;

import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** A projection of one original publication, with no independent value or publication state. */
public final class ValueObservation<T> {
  private final Optional<SettingsHandle.View<T>> actual;

  private ValueObservation(Optional<SettingsHandle.View<T>> actual) {
    this.actual = actual;
  }

  public static <T> ValueObservation<T> capture(Optional<SettingsHandle.View<T>> actual) {
    return new ValueObservation<>(Objects.requireNonNull(actual));
  }

  public SettingsHandle.Availability availability() {
    return actual
        .map(SettingsHandle.View::availability)
        .orElse(SettingsHandle.Availability.UNINITIALIZED);
  }

  public Optional<T> value() {
    return actual.flatMap(SettingsHandle.View::value);
  }

  public Optional<UUID> context() {
    return actual
        .filter(view -> view.availability() == SettingsHandle.Availability.AVAILABLE)
        .map(SettingsHandle.View::context);
  }

  public Optional<SettingsHandle.Revision> effectiveRevision() {
    return actual
        .filter(view -> view.availability() == SettingsHandle.Availability.AVAILABLE)
        .map(SettingsHandle.View::revision);
  }

  public ValidationReport observationReport() {
    return actual.map(SettingsHandle.View::observationReport).orElse(ValidationReport.VALID);
  }
}
