package design.inherent.reform.minecraft.client;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Minecraft 26.3 extraction and typed pointer dispatch for native child controls. */
public abstract class NativeViewport extends AbstractContainerEventHandler
    implements Renderable, NarratableEntry {
  static net.minecraft.client.gui.navigation.ScreenRectangle focusBorder(
      net.minecraft.client.gui.components.events.GuiEventListener target,
      net.minecraft.client.gui.navigation.ScreenDirection direction) {
    return target.getBorderForArrowNavigation(direction);
  }

  private MouseButtonEvent pointer;
  private boolean doubleClick;

  @Override
  public final void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {
    render(new NativeCanvas(graphics), x, y, delta);
  }

  public abstract void render(FormCanvas canvas, int x, int y, float delta);

  @Override
  public final boolean mouseClicked(MouseButtonEvent event, boolean twice) {
    return dispatch(event, twice, () -> mouseClicked(event.x(), event.y(), event.button()));
  }

  public boolean mouseClicked(double x, double y, int button) {
    var event = pointer(x, y, button);
    return hasPointerBounds()
        ? new PointerDispatch(x, y).mouseClicked(event, event == pointer && doubleClick)
        : super.mouseClicked(event, event == pointer && doubleClick);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return hasPointerBounds()
        ? new PointerDispatch(x, y).mouseScrolled(x, y, horizontal, vertical)
        : super.mouseScrolled(x, y, horizontal, vertical);
  }

  @Override
  public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
    return dispatch(event, false, () -> mouseDragged(event.x(), event.y(), event.button(), dx, dy));
  }

  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return super.mouseDragged(pointer(x, y, button), dx, dy);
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
    return getFocused() != null && getFocused().mouseDragged(pointer(x, y, button), dx, dy);
  }

  @Override
  public final boolean mouseReleased(MouseButtonEvent event) {
    return dispatch(event, false, () -> mouseReleased(event.x(), event.y(), event.button()));
  }

  public boolean mouseReleased(double x, double y, int button) {
    return super.mouseReleased(pointer(x, y, button));
  }

  private boolean dispatch(MouseButtonEvent event, boolean twice, BooleanSupplier action) {
    var old = pointer;
    boolean oldTwice = doubleClick;
    pointer = event;
    doubleClick = twice;
    try {
      return action.getAsBoolean();
    } finally {
      pointer = old;
      doubleClick = oldTwice;
    }
  }

  private MouseButtonEvent pointer(double x, double y, int button) {
    return pointer != null && pointer.x() == x && pointer.y() == y && pointer.button() == button
        ? pointer
        : new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
  }
}
