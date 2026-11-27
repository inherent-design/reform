package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.narration.NarratableEntry;

/** Minecraft 1.21.1 render and pointer dispatch for a form's native child controls. */
public abstract class NativeViewport extends AbstractContainerEventHandler
    implements Renderable, NarratableEntry {
  @Override
  public final void render(GuiGraphics graphics, int x, int y, float delta) {
    render(new NativeCanvas(graphics), x, y, delta);
  }

  public abstract void render(FormCanvas canvas, int x, int y, float delta);

  static net.minecraft.client.gui.navigation.ScreenRectangle focusBorder(
      net.minecraft.client.gui.components.events.GuiEventListener target,
      net.minecraft.client.gui.navigation.ScreenDirection direction) {
    return target.getRectangle().getBorder(direction);
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    return hasPointerBounds()
        ? new PointerDispatch(x, y).mouseClicked(x, y, button)
        : super.mouseClicked(x, y, button);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return hasPointerBounds()
        ? new PointerDispatch(x, y).mouseScrolled(x, y, horizontal, vertical)
        : super.mouseScrolled(x, y, horizontal, vertical);
  }

  /** Only hosts with explicit per-target bounds need a filtered native pointer offer. */
  protected boolean hasPointerBounds() {
    return false;
  }

  protected java.util.List<? extends net.minecraft.client.gui.components.events.GuiEventListener>
      pointerTargets(double x, double y) {
    return children();
  }

  // This delegates the native interface's actual pointer algorithm, not focus or a widget tree.
  // In particular, 26.3's getChildAt/shouldTakeFocusAfterInteraction policy remains native.
  private final class PointerDispatch
      implements net.minecraft.client.gui.components.events.ContainerEventHandler {
    private final double x, y;

    PointerDispatch(double x, double y) {
      this.x = x;
      this.y = y;
    }

    public java.util.List<? extends net.minecraft.client.gui.components.events.GuiEventListener>
        children() {
      return pointerTargets(x, y);
    }

    public net.minecraft.client.gui.components.events.GuiEventListener getFocused() {
      return NativeViewport.this.getFocused();
    }

    public void setFocused(net.minecraft.client.gui.components.events.GuiEventListener value) {
      NativeViewport.this.setFocused(value);
    }

    public boolean isDragging() {
      return NativeViewport.this.isDragging();
    }

    public void setDragging(boolean value) {
      NativeViewport.this.setDragging(value);
    }
  }

  protected final boolean dragFocused(double x, double y, int button, double dx, double dy) {
    return getFocused() != null && getFocused().mouseDragged(x, y, button, dx, dy);
  }
}
