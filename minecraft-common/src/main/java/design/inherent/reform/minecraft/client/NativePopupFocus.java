package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;

/** Native Tab order, including wrap, within one admitted modal subtree. */
final class NativePopupFocus {
  static boolean tab(ContainerEventHandler host, boolean forward) {
    var event = new FocusNavigationEvent.TabNavigation(forward);
    var path = host.nextFocusPath(event);
    if (path == null) {
      var current = host.getCurrentFocusPath();
      if (current != null) current.applyFocus(false);
      host.setFocused(null);
      path = host.nextFocusPath(event);
    }
    if (path == null || !admitted(host, path)) return false;
    path.applyFocus(true);
    return true;
  }

  private static boolean admitted(ContainerEventHandler host, ComponentPath path) {
    if (path.component() != host) return false;
    for (int depth = 0; depth < 64; depth++) {
      if (path.component() instanceof AbstractWidget widget && (!widget.active || !widget.visible))
        return false;
      if (!(path instanceof ComponentPath.Path branch)) return path.component() != host;
      if (!(branch.component() instanceof ContainerEventHandler parent)
          || !parent.children().contains(branch.childPath().component())) return false;
      path = branch.childPath();
    }
    return false;
  }

  private NativePopupFocus() {}
}
