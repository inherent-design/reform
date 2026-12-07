package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ui.UiAvailability;
import design.inherent.reform.presentation.ui.UiRead;
import java.util.List;

/** Cached, pure user-dismissal admission; never a hidden Save hook or source refresh. */
@FunctionalInterface
public interface PopupDismissGuard {
  PopupDismissGuard ALLOW = reason -> UiAvailability.READY;

  UiAvailability availability(PopupCloseReason reason);

  default List<UiRead<?>> dependencies() {
    return List.of();
  }
}
