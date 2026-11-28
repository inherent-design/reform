package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive observation of the exact fixture viewport's original native fallback draw. */
@Mixin(targets = "design.inherent.reform.minecraft.client.NativeCanvas", remap = false)
abstract class PreviewFeedbackObservationMixin {
  @Inject(method = "drawWordWrap", at = @At("HEAD"))
  private void observe(
      Font font, FormattedText text, int x, int y, int width, int color, CallbackInfo callback) {
    PlatformSubjectPreviewChecks.observeFeedback(text, x, y, width);
  }
}
