package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ui.UiScope;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** One exact original scalar control, admitted by an actual active borrowing host. */
final class NativeFieldLease {
  private final UiScope lifetime;
  private Object control;
  private BooleanSupplier active;

  NativeFieldLease(UiScope lifetime, Object control, BooleanSupplier active) {
    lifetime.requireCurrent();
    this.lifetime = lifetime;
    this.control = Objects.requireNonNull(control);
    this.active = Objects.requireNonNull(active);
  }

  boolean isOpen() {
    return active != null && lifetime.isOpen();
  }

  boolean admits(Object actualControl) {
    if (!isOpen() || actualControl != control) return false;
    lifetime.requireCurrent();
    return active.getAsBoolean();
  }

  void revoke() {
    active = null;
    control = null;
  }
}
