package example.reform.platform.mixin;

import example.reform.platform.PlatformQueuedStatusChecks;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test-only cached authority fault between real queue capture, poll, and native handoff. */
@Mixin(targets = "design.inherent.reform.minecraft.client.StatusAnnouncements", remap = false)
abstract class QueuedStatusObservationMixin {
  @Inject(method = "observe", at = @At("RETURN"))
  private void reform$observed(@Coerce Object offers, long now, CallbackInfo callback) {
    PlatformQueuedStatusChecks.observedQueue(now);
  }

  @Inject(method = "poll", at = @At("RETURN"))
  private void reform$polled(
      long now, boolean editing, CallbackInfoReturnable<Optional<?>> callback) {
    PlatformQueuedStatusChecks.polledQueue(now, callback.getReturnValue().isPresent());
  }
}
