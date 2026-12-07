package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Test-owned delay of actual use retirement. Never creates, retires, or refunds a native use. */
@Mixin(targets = "design.inherent.reform.minecraft.client.NativeMeshGraphicRuntime", remap = false)
abstract class ComposedRetirementHoldMixin {
  @Inject(
      method = "poll",
      at =
          @At(
              value = "INVOKE",
              target = "Lcom/mojang/blaze3d/systems/RenderSystem;assertOnRenderThread()V",
              shift = At.Shift.AFTER),
      cancellable = true)
  private static void retainActualUse(CallbackInfo callback) {
    if (PlatformSubjectPreviewChecks.holdComposedRetirement()) callback.cancel();
  }
}
