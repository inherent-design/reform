package example.reform.platform.mixin;

import net.minecraft.client.gui.components.AbstractScrollArea;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Read-only native scroll facts; the fixture still dispatches through its real root. */
@Mixin(AbstractScrollArea.class)
public interface MultilineScrollObservation {
  @Accessor("scrollAmount")
  double reformProbe$scroll();

  @Accessor("scrolling")
  boolean reformProbe$dragging();

  @Invoker("scrollBarX")
  int reformProbe$barX();
}
