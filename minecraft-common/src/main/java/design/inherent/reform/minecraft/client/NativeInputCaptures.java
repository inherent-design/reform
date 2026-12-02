package design.inherent.reform.minecraft.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** Follow only the current admitted focus path; never search unrelated controls or owners. */
final class NativeInputCaptures {
  static boolean cancelFocused(ContainerEventHandler root) {
    return offer(root, NativeCapturedInput::cancelCapturedInteraction, true);
  }

  static boolean escapeFocused(ContainerEventHandler root) {
    return offer(root, NativeCapturedInput::escapeCapturedInteraction, true);
  }

  static boolean hasPointerCapture(ContainerEventHandler root) {
    return offer(root, NativeCapturedInput::hasPointerCapture, false);
  }

  static boolean drag(
      ContainerEventHandler root, double x, double y, int button, double dx, double dy) {
    return offer(root, input -> input.dragCapturedPointer(x, y, button, dx, dy), false);
  }

  static boolean release(ContainerEventHandler root, int button) {
    return offer(root, input -> input.releaseCapturedPointer(button), true);
  }

  /** Clear native drag flags only while this exact child still owns the admitted focus path. */
  static void clearDragging(ContainerEventHandler root, GuiEventListener target) {
    if (root.getFocused() == null) {
      root.setDragging(false);
      return;
    }
    var path = new ArrayList<ContainerEventHandler>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<GuiEventListener, Boolean>());
    var current = root;
    for (int depth = 0; depth < 64 && seen.add(current); depth++) {
      path.add(current);
      var child = current.getFocused();
      if (child == null || !current.children().contains(child)) return;
      if (child == target) {
        for (var host : path) host.setDragging(false);
        return;
      }
      if (!(child instanceof ContainerEventHandler nested)) return;
      current = nested;
    }
  }

  static boolean focused(ContainerEventHandler root, GuiEventListener target) {
    var seen = Collections.newSetFromMap(new IdentityHashMap<GuiEventListener, Boolean>());
    var current = root;
    for (int depth = 0; depth < 64 && seen.add(current); depth++) {
      var child = current.getFocused();
      if (child == null || !current.children().contains(child)) return false;
      if (child == target) return true;
      if (!(child instanceof ContainerEventHandler nested)) return false;
      current = nested;
    }
    return false;
  }

  private static boolean offer(
      ContainerEventHandler root,
      java.util.function.Predicate<NativeCapturedInput> action,
      boolean clearDragging) {
    var path = new ArrayList<ContainerEventHandler>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<GuiEventListener, Boolean>());
    var current = root;
    for (int depth = 0; depth < 64 && seen.add(current); depth++) {
      path.add(current);
      var child = current.getFocused();
      if (child == null || !current.children().contains(child)) return false;
      if (child instanceof NativeCapturedInput captured && action.test(captured)) {
        if (clearDragging) for (var host : path) host.setDragging(false);
        return true;
      }
      if (!(child instanceof ContainerEventHandler nested)) return false;
      current = nested;
    }
    return false;
  }

  private NativeInputCaptures() {}
}
