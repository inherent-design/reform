package example.reform.platform.mixin;

import design.inherent.reform.presentation.ui.UiScope;
import example.reform.platform.PlatformSubjectPreviewChecks;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passive actual owner observation boundary for the exact component scope. */
@Mixin(targets = "design.inherent.reform.minecraft.client.MountedUiTree", remap = false)
abstract class HostUpdateObservationMixin {
  @Shadow @Final private UiScope root;

  @Inject(method = "refresh(ZZ)Z", at = @At("RETURN"))
  private void reform$observed(
      boolean force, boolean observe, CallbackInfoReturnable<Boolean> callback) {
    PlatformSubjectPreviewChecks.observedHostUpdate(root, observe);
  }
}
