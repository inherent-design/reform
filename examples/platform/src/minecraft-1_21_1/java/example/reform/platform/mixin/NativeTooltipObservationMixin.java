package example.reform.platform.mixin;

import example.reform.platform.PlatformClipOverlayObservations;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the original scheduling branch without changing hover, delay, or tooltip contents. */
@Mixin(WidgetTooltipHolder.class)
abstract class NativeTooltipObservationMixin {
  @Shadow private Tooltip tooltip;

  @Inject(
      method = "refreshTooltipForNextRenderPass",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/screens/Screen;setTooltipForNextRenderPass(Lnet/minecraft/client/gui/components/Tooltip;Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Z)V"))
  private void reform$scheduled(
      boolean hovered, boolean focused, ScreenRectangle rectangle, CallbackInfo callback) {
    PlatformClipOverlayObservations.scheduled(tooltip);
  }
}
