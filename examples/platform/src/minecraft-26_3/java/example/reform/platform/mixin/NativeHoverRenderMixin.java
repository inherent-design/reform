package example.reform.platform.mixin;

import example.reform.platform.PlatformClipOverlayObservations;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive actual native render coordinates; does not modify hover or tooltip scheduling. */
@Mixin(AbstractWidget.class)
abstract class NativeHoverRenderMixin {
  @Shadow @Final private WidgetTooltipHolder tooltip;

  @Inject(method = "extractRenderState", at = @At("HEAD"))
  private void reform$rendering(
      GuiGraphicsExtractor graphics, int x, int y, float delta, CallbackInfo callback) {
    PlatformClipOverlayObservations.rendering(
        this, tooltip, ((AbstractWidget) (Object) this).getMessage().getString());
  }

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
