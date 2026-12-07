package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.validation.ValidationReport;
import java.util.function.Function;
import net.minecraft.client.gui.screens.Screen;

/** One owned component host; document owners, executors, and child resources remain borrowed. */
public interface ManagedScreen extends AutoCloseable {
  Screen screen();

  void open();

  UiActionResult openChild(Function<Screen, Screen> childFactory);

  /** Modal layers within this live screen; not another native screen or settings owner. */
  default ClientPopupHost popups() {
    throw new design.inherent.reform.owner.PolicyRefusal(
        "popup.host_unavailable", "This host does not expose managed popup layers.");
  }

  void back();

  boolean isOpen();

  HostState state();

  ValidationReport lifecycleReport();

  @Override
  void close();
}
