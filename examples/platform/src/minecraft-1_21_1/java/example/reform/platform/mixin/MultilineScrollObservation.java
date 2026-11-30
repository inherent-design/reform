package example.reform.platform.mixin;

import net.minecraft.client.gui.components.AbstractScrollWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only native scroll facts; the fixture still dispatches through its real root. */
@Mixin(AbstractScrollWidget.class)
public interface MultilineScrollObservation {
  @Accessor("scrollAmount")
  double reformProbe$scroll();

  @Accessor("scrolling")
  boolean reformProbe$dragging();

  /** The pinned implementation renders its scrollbar at native content width. */
  default int reformProbe$barX() {
    var widget = (AbstractScrollWidget) (Object) this;
    return widget.getX() + widget.getWidth() - widget.scrollbarWidth();
  }
}
