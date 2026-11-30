package design.inherent.reform.minecraft.client;

import java.util.Objects;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** One synchronous native resize, retaining only its original admitted caller mount. */
final class NativeInputReflow {
  @FunctionalInterface
  interface Retention {
    boolean finish(boolean keep);
  }

  private final ContainerEventHandler host;
  private final GuiEventListener target;
  private final Retention retention;
  private final boolean dragging;
  private boolean finished;

  NativeInputReflow(ContainerEventHandler host, GuiEventListener target, Retention retention) {
    this.host = Objects.requireNonNull(host);
    this.target = target;
    this.retention = Objects.requireNonNull(retention);
    dragging = host.isDragging();
  }

  static NativeInputReflow begin(ContainerEventHandler host) {
    var child = host.getFocused();
    if (child instanceof ClientUiMount mount
        && host.children().contains(child)
        && mount.beginInputReflow())
      return new NativeInputReflow(host, mount, mount::finishInputReflow);
    return new NativeInputReflow(host, null, ignored -> false);
  }

  boolean retaining() {
    return !finished && target != null;
  }

  void focusChanged(GuiEventListener next) {
    if (retaining() && next != null && next != target && host.children().contains(next))
      finish(false);
  }

  void run(Runnable resize) {
    try {
      resize.run();
      finish(true);
    } catch (RuntimeException | Error failure) {
      try {
        finish(false);
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failure) failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }

  private void finish(boolean completed) {
    if (finished) return;
    finished = true;
    if (target == null) return;
    boolean keep =
        completed
            && host.children().contains(target)
            && (host.getFocused() == null || host.getFocused() == target);
    boolean retained;
    try {
      retained = retention.finish(keep);
    } catch (RuntimeException | Error failure) {
      host.setDragging(false);
      try {
        if (host.getFocused() == target) host.setFocused(null);
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failure) failure.addSuppressed(cleanup);
      }
      throw failure;
    }
    if (retained && keep) {
      host.setFocused(target);
      host.setDragging(dragging);
    } else {
      if (host.getFocused() == target) host.setFocused(null);
      host.setDragging(false);
    }
  }
}
