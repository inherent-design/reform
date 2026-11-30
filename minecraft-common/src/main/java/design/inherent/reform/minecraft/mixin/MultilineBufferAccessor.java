package design.inherent.reform.minecraft.mixin;

import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only native wrapping and directed-selection metadata. */
@Mixin(MultilineTextField.class)
public interface MultilineBufferAccessor {
  @Accessor("width")
  int reform$width();

  @Accessor("selectCursor")
  int reform$anchor();
}
