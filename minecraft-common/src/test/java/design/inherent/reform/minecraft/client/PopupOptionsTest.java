package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.PopupLayout;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import org.junit.jupiter.api.Test;

class PopupOptionsTest {
  @Test
  void immutablePolicyKeepsDialogAndPopoverDefaultsDistinct() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      PopupAnchor anchor;
      try (var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
        anchor = PopupAnchor.create(scope);
        var dialog = PopupOptions.dialog();
        var popover = PopupOptions.popover(anchor);
        assertFalse(dialog.dismissOnOutsideClick());
        assertTrue(popover.dismissOnOutsideClick());
        assertTrue(dialog.dismissOnEscape());
        var changed =
            popover
                .withPlacement(PopupLayout.Side.ABOVE, PopupLayout.Alignment.END)
                .withPreferredSize(300, 250)
                .withDismissOnOutsideClick(false);
        assertSame(anchor, ((PopupOptions.Popover) changed.presentation()).anchor());
        assertEquals(
            PopupLayout.Side.ABOVE, ((PopupOptions.Popover) changed.presentation()).side());
        assertEquals(
            PopupLayout.Side.BELOW, ((PopupOptions.Popover) popover.presentation()).side());
        assertTrue(popover.dismissOnOutsideClick());
        assertFalse(changed.dismissOnOutsideClick());
        assertTrue(anchor.capture().isEmpty(), "An unbound declaration has no invented geometry");
      }
      assertTrue(anchor.capture().isEmpty(), "A retired declaration cannot expose old geometry");
    }
  }

  @Test
  void invalidOptionsRefuseWithoutSilentlyChangingTheirMeaning() {
    var dialog = PopupOptions.dialog();
    assertThrows(IllegalArgumentException.class, () -> dialog.withPreferredSize(0, 100));
    assertThrows(IllegalArgumentException.class, () -> dialog.withPreferredSize(10, 10));
    assertThrows(IllegalArgumentException.class, () -> dialog.withMinimumSize(1000, 1000));
    assertThrows(
        IllegalStateException.class,
        () -> dialog.withPlacement(PopupLayout.Side.BELOW, PopupLayout.Alignment.START));
    assertThrows(NullPointerException.class, () -> dialog.withDismissGuard(null));
  }

  @Test
  void anchorConstructionRespectsPurePhaseAndFiniteOriginalRootAdmission() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var usage = scope.usage();
      var refused =
          assertThrows(
              PolicyRefusal.class, () -> scope.project(List.of(), () -> PopupAnchor.create(scope)));
      assertEquals("ui.write_in_pure_phase", refused.report().issues().getFirst().code());
      assertEquals(usage, scope.usage());
    }
  }
}
