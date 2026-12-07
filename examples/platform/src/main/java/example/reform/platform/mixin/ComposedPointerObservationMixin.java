package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passive dispatch witness; never changes native input or its result. */
@Mixin(targets = "design.inherent.reform.minecraft.client.NativeGraphicWidget", remap = false)
abstract class ComposedPointerObservationMixin {
  @Inject(method = "mouseClicked", at = @At("RETURN"))
  private void observe(CallbackInfoReturnable<Boolean> callback) {
    PlatformSubjectPreviewChecks.observeComposedPointer(this, callback.getReturnValue());
  }
}
