package example.reform.platform.mixin;

import example.reform.platform.PlatformClipOverlayObservations;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive actual native render coordinates; does not modify hover or tooltip scheduling. */
@Mixin(AbstractWidget.class)
abstract class NativeHoverRenderMixin {
  @Inject(method = "extractRenderState", at = @At("RETURN"))
  private void reform$rendered(
      GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo callback) {
    PlatformClipOverlayObservations.rendered(
        this,
        x,
        y,
        graphics.containsPointInScissor(x, y),
        ((AbstractWidget) (Object) this).isHovered());
  }
}
