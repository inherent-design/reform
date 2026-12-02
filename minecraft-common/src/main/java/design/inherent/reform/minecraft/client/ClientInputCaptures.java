package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Explicit native-event forwarding for caller-owned screens. These offers reach only an already
 * captured control on the current screen's admitted focus path; they never begin an interaction.
 */
public final class ClientInputCaptures {
  public static boolean dragCaptured(
      Screen host, double x, double y, int button, double dx, double dy) {
    return current(host) && NativeInputCaptures.drag(host, x, y, button, dx, dy);
  }

  public static boolean releaseCaptured(Screen host, int button) {
    return current(host) && NativeInputCaptures.release(host, button);
  }

  /** Cancel a local proposal, without closing a screen or claiming an external-effect rollback. */
  public static boolean cancelCaptured(Screen host) {
    return current(host) && NativeInputCaptures.cancelFocused(host);
  }

  /** Offer explicit Escape, including an authored raw-text discard, before closing the screen. */
  public static boolean escapeCaptured(Screen host) {
    return current(host) && NativeInputCaptures.escapeFocused(host);
  }

  /**
   * Wrap the caller's synchronous native resize. Retain only the same admitted child and current
   * screen; replacement, failed resize, or changed focus cancels the original local proposal.
   */
  public static void reflow(Screen host, Runnable resize) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(host);
    Objects.requireNonNull(resize);
    NativeInputReflow.begin(host).run(resize);
  }

  private static boolean current(Screen host) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(host);
    return NativeScreens.current(Minecraft.getInstance()) == host;
  }

  private ClientInputCaptures() {}
}
