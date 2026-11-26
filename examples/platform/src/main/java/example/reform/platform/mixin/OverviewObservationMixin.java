package example.reform.platform.mixin;

import design.inherent.reform.minecraft.client.FormCanvas;
import example.reform.platform.PlatformSubjectPreviewChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive completed common-screen draw boundary, not a GPU/presentation fence. */
@Mixin(
    targets = "design.inherent.reform.minecraft.client.ClientEditingWorkflow$Overview",
    remap = false)
abstract class OverviewObservationMixin {
  @Inject(method = "render", at = @At("RETURN"))
  private void reform$observed(
      FormCanvas canvas, int x, int y, float delta, CallbackInfo callback) {
    PlatformSubjectPreviewChecks.observedOverviewRender(this);
  }
}
