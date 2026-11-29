package example.reform.platform.mixin;

import design.inherent.reform.minecraft.client.FormCanvas;
import example.reform.platform.PlatformCompletionFeedbackObservations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Count the actual original root render/extraction without visiting or measuring its glyphs. */
@Mixin(targets = "design.inherent.reform.minecraft.client.SettingsView", remap = false)
abstract class CompletionRootPaintMixin {
  @Inject(method = "render", at = @At("RETURN"))
  private void painted(FormCanvas canvas, int x, int y, float delta, CallbackInfo callback) {
    PlatformCompletionFeedbackObservations.completedRootPaint();
  }
}
