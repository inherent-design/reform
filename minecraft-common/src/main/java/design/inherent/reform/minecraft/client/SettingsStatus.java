package design.inherent.reform.minecraft.client;

import design.inherent.reform.migration.MigrationStatus;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;

/** One captured owner-lifecycle observation, independent of source validity and active values. */
public final class SettingsStatus<T> {
  private final ClientFileSettings.Lifecycle lifecycle;
  private final ValidationReport report;
  private final Optional<CommitReceipt<T>> receipt;
  private final boolean retry;
  private final Optional<MigrationStatus> migration;

  private SettingsStatus(
      ClientFileSettings.Status<T> actual, Optional<CommitReceipt<T>> receipt, boolean retry) {
    migration = actual.migration();
    lifecycle = actual.lifecycle();
    report = actual.report();
    this.receipt = Objects.requireNonNull(receipt);
    this.retry = retry && lifecycle == ClientFileSettings.Lifecycle.UNAVAILABLE;
  }

  static <T> SettingsStatus<T> capture(
      ClientFileSettings.Status<T> actual, Optional<CommitReceipt<T>> receipt, boolean retry) {
    return new SettingsStatus<>(actual, receipt, retry);
  }

  public ClientFileSettings.Lifecycle lifecycle() {
    return lifecycle;
  }

  public ValidationReport report() {
    return report;
  }

  public Optional<CommitReceipt<T>> lastReceipt() {
    return receipt;
  }

  public Optional<MigrationStatus> migration() {
    return migration;
  }

  public boolean canRetryInitialization() {
    return retry;
  }
}
