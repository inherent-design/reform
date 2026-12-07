package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class NativeFieldLeaseTest {
  @Test
  void onlyTheExactControlInTheActiveOriginalHostCanEdit() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var active = new AtomicBoolean();
      var control = new Object();
      var lease = new NativeFieldLease(root, control, active::get);
      assertFalse(lease.admits(control));
      active.set(true);
      assertTrue(lease.admits(control));
      assertFalse(lease.admits(new Object()));
      active.set(false);
      assertFalse(lease.admits(control));
      active.set(true);
      lease.revoke();
      assertFalse(lease.isOpen());
      assertFalse(lease.admits(control));
    }
  }

  @Test
  void closingOnePresentationDoesNotRetireTheOriginalOwnerOrAnotherField() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var firstScope = root.child();
      var secondScope = root.child();
      var firstControl = new Object();
      var secondControl = new Object();
      var first = new NativeFieldLease(firstScope, firstControl, () -> true);
      var second = new NativeFieldLease(secondScope, secondControl, () -> true);
      assertTrue(first.admits(firstControl));
      assertTrue(second.admits(secondControl));
      firstScope.close();
      assertFalse(first.admits(firstControl));
      assertTrue(root.isOpen());
      assertTrue(second.admits(secondControl));
      assertFalse(second.admits(firstControl));
    }
  }
}
