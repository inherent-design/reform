package example.reform.platform.mixin;

import design.inherent.reform.presentation.FormTarget;
import example.reform.platform.PlatformHistoryObservation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Read-only observation of the existing standalone navigation callback. */
@Mixin(targets = "design.inherent.reform.minecraft.client.SettingsScreen", remap = false)
abstract class HistoryScreenObservationMixin {
  @Inject(
      method =
          "navigate(Ldesign/inherent/reform/presentation/FormTarget;Ldesign/inherent/reform/minecraft/client/WorkspaceNavigation$Position;Ldesign/inherent/reform/minecraft/client/WorkspaceNavigation$Position;)V",
      at = @At("HEAD"))
  private void reform$historyNavigate(
      FormTarget target, @Coerce Object position, @Coerce Object departure, CallbackInfo ignored) {
    PlatformHistoryObservation.observe(this, "navigate " + target, position);
    PlatformHistoryObservation.observe(this, "departure " + target, departure);
  }

  @Inject(method = "beforeRebuild", at = @At("HEAD"))
  private void reform$historyRebuildHead(CallbackInfo ignored) {
    PlatformHistoryObservation.observe(this, "beforeRebuild HEAD", "");
  }

  @Inject(method = "beforeRebuild", at = @At("RETURN"))
  private void reform$historyRebuildReturn(CallbackInfo ignored) {
    PlatformHistoryObservation.observe(this, "beforeRebuild RETURN", "");
  }
}
