package example.reform.platform.mixin;

import example.reform.platform.PlatformHistoryObservation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Read-only bookmark values at the original bounded history store. */
@Mixin(targets = "design.inherent.reform.minecraft.client.WorkspaceNavigation", remap = false)
abstract class HistoryPositionObservationMixin {
  @Inject(method = "remember", at = @At("HEAD"))
  private void reform$historyRemember(
      @Coerce Object key, @Coerce Object position, CallbackInfo ignored) {
    PlatformHistoryObservation.observe(this, "remember " + key, position);
  }
}
