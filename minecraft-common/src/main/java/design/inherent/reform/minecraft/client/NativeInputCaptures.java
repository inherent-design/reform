package design.inherent.reform.minecraft.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** Follow only the current admitted focus path; never search unrelated controls or owners. */
final class NativeInputCaptures {
  static boolean cancelFocused(ContainerEventHandler root) {
    var path = new ArrayList<ContainerEventHandler>();
    var seen = Collections.newSetFromMap(new IdentityHashMap<GuiEventListener, Boolean>());
    var current = root;
    for (int depth = 0; depth < 64 && seen.add(current); depth++) {
      path.add(current);
      var child = current.getFocused();
      if (child == null || !current.children().contains(child)) return false;
      if (child instanceof NativeCapturedInput captured && captured.cancelCapturedInteraction()) {
        for (var host : path) host.setDragging(false);
        return true;
      }
      if (!(child instanceof ContainerEventHandler nested)) return false;
      current = nested;
    }
    return false;
  }

  private NativeInputCaptures() {}
}
