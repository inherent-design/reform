package example.reform.platform.mixin;

import design.inherent.reform.minecraft.client.PreviewController;
import design.inherent.reform.owner.PolicyRefusal;
import example.reform.platform.PlatformSubjectPreviewChecks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Read-only white-box diagnostics for the exact ordinary-return fixture controller. */
@Mixin(value = PreviewController.class, remap = false)
abstract class PreviewReturnPolicyObservationMixin {
  @Shadow private boolean mounted;
  @Shadow private boolean explicitRequired;
  @Shadow private long inspectionGesture;

  @Inject(method = "update", at = @At("HEAD"))
  private void beforeUpdate(CallbackInfo callback) {
    observe("update-before");
  }

  @Inject(method = "update", at = @At("RETURN"))
  private void afterUpdate(CallbackInfo callback) {
    observe("update-after");
  }

  @Inject(method = "hide", at = @At("HEAD"))
  private void beforeHide(CallbackInfo callback) {
    observe("hide-before");
  }

  @Inject(method = "hide", at = @At("RETURN"))
  private void afterHide(CallbackInfo callback) {
    observe("hide-after");
  }

  @Inject(method = "refuse", at = @At("RETURN"))
  private void refused(PolicyRefusal failure, CallbackInfoReturnable<?> callback) {
    observe("refuse:" + failure.report().issues().stream().map(i -> i.code()).toList());
  }

  private void observe(String point) {
    PlatformSubjectPreviewChecks.observeReturnPolicy(
        this, point, mounted, explicitRequired, inspectionGesture);
  }
}
