package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Passive actual mounted-action support formatting, not a paint or pixel witness. */
@Mixin(targets = "design.inherent.reform.minecraft.client.ActionHelp", remap = false)
abstract class ActionHelpObservationMixin {
  @Inject(method = "summarize", at = @At("RETURN"))
  private static void observe(List<?> parts, CallbackInfoReturnable<Component> callback) {
    PlatformSubjectPreviewChecks.observeActionHelp(callback.getReturnValue());
  }
}
