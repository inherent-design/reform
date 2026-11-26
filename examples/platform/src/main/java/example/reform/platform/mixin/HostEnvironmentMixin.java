package example.reform.platform.mixin;

import design.inherent.reform.presentation.UiHostEnvironment;
import example.reform.platform.PlatformEnvironmentObservations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UiHostEnvironment.class, remap = false)
abstract class HostEnvironmentMixin {
  @Inject(method = "<init>", at = @At("RETURN"))
  private void reform$environmentConstructed(CallbackInfo callback) {
    PlatformEnvironmentObservations.constructed();
  }
}
