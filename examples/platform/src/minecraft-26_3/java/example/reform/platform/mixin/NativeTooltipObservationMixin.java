package example.reform.platform.mixin;

import example.reform.platform.PlatformClipOverlayObservations;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the original scheduling branch without changing hover, delay, or tooltip contents. */
@Mixin(WidgetTooltipHolder.class)
abstract class NativeTooltipObservationMixin {
  @Inject(method = "refreshTooltipForNextRenderPass", at = @At("HEAD"))
  private void reform$refresh(
      GuiGraphicsExtractor graphics,
      int x,
      int y,
      boolean hovered,
      boolean focused,
      ScreenRectangle rectangle,
      CallbackInfo callback) {
    example.reform.platform.PlatformHelpObservations.refresh(this, hovered, focused);
  }

  @Inject(
      method = "refreshTooltipForNextRenderPass",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;IIZLnet/minecraft/resources/Identifier;)V"))
  private void reform$scheduled(
      GuiGraphicsExtractor graphics,
      int x,
      int y,
      boolean hovered,
      boolean focused,
      ScreenRectangle rectangle,
      CallbackInfo callback) {
    PlatformClipOverlayObservations.scheduled(this);
  }
}
