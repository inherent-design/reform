package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormGeometry;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenDirection;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * Operation-local native focus geometry. No widget, owner, or policy is retained after traversal.
 */
public final class NativeClipFocus {
  private static final ThreadLocal<FormGeometry.Placement> CURRENT = new ThreadLocal<>();

  public static boolean visible(GuiEventListener target) {
    var clip = CURRENT.get();
    return clip == null || visible(target, clip);
  }

  static boolean visible(GuiEventListener target, FormGeometry.Placement clip) {
    var bounds = target.getRectangle();
    return FormGeometry.intersection(
            clip,
            new FormGeometry.Placement(
                bounds.left(), bounds.top(), bounds.width(), bounds.height()))
        .isPresent();
  }

  static ComponentPath within(FormGeometry.Placement clip, Supplier<ComponentPath> action) {
    var prior = CURRENT.get();
    if (prior != null)
      clip = FormGeometry.intersection(prior, clip).orElse(new FormGeometry.Placement(0, 0, 0, 0));
    CURRENT.set(clip);
    try {
      var original = action.get();
      var path = original;
      // A custom native focus override may return a path without calling AbstractWidget's method.
      // Check its actual leaf too; never install a hidden native focus through that route.
      for (int depth = 0; path != null && depth < 64; depth++) {
        if (path instanceof ComponentPath.Path branch) path = branch.childPath();
        else return visible(path.component(), clip) ? original : null;
      }
      return null;
    } finally {
      if (prior == null) CURRENT.remove();
      else CURRENT.set(prior);
    }
  }

  /**
   * Keep the native container's sorting and directional search, offering the actual native paths.
   */
  static ComponentPath next(
      ContainerEventHandler owner,
      FocusNavigationEvent event,
      Function<GuiEventListener, ComponentPath> offer) {
    var targets = new IdentityHashMap<GuiEventListener, FocusTarget>();
    var nativeChildren = owner.children();
    for (var child : nativeChildren) targets.put(child, new FocusTarget(child, offer));
    var children = nativeChildren.stream().map(targets::get).toList();
    var nativeOffer =
        new ContainerEventHandler() {
          public List<? extends GuiEventListener> children() {
            return children;
          }

          public GuiEventListener getFocused() {
            return targets.get(owner.getFocused());
          }

          public void setFocused(GuiEventListener target) {
            owner.setFocused(target == null ? null : ((FocusTarget) target).target());
          }

          public boolean isDragging() {
            return owner.isDragging();
          }

          public void setDragging(boolean dragging) {
            owner.setDragging(dragging);
          }

          public ScreenRectangle getRectangle() {
            return owner.getRectangle();
          }
        };
    var path = nativeOffer.nextFocusPath(event);
    return path instanceof ComponentPath.Path branch
        ? ComponentPath.path(owner, branch.childPath())
        : null;
  }

  private record FocusTarget(
      GuiEventListener target, Function<GuiEventListener, ComponentPath> offer)
      implements GuiEventListener {
    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
      return offer.apply(target);
    }

    public ScreenRectangle getRectangle() {
      return target.getRectangle();
    }

    public ScreenRectangle getBorderForArrowNavigation(ScreenDirection direction) {
      return NativeViewport.focusBorder(target, direction);
    }

    public int getTabOrderGroup() {
      return target.getTabOrderGroup();
    }

    public void setFocused(boolean focused) {
      target.setFocused(focused);
    }

    public boolean isFocused() {
      return target.isFocused();
    }
  }

  private NativeClipFocus() {}
}
