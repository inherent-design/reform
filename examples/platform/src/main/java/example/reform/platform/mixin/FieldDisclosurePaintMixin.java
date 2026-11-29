package example.reform.platform.mixin;

import example.reform.platform.PlatformCompletionFeedbackObservations;
import example.reform.platform.PlatformFieldDisclosureChecks;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Passive original canvas observations, enabled only by the owned field-disclosure scene. */
@Mixin(targets = "design.inherent.reform.minecraft.client.NativeCanvas", remap = false)
abstract class FieldDisclosurePaintMixin {
  @Inject(method = "enableScissor", at = @At("HEAD"))
  private void clip(int left, int top, int right, int bottom, CallbackInfo callback) {
    PlatformFieldDisclosureChecks.observeClip(left, top, right, bottom);
    PlatformCompletionFeedbackObservations.clip(left, top, right, bottom);
  }

  @Inject(method = "disableScissor", at = @At("HEAD"))
  private void unclip(CallbackInfo callback) {
    PlatformFieldDisclosureChecks.observeUnclip();
    PlatformCompletionFeedbackObservations.unclip();
  }

  @Inject(method = "drawArgb", at = @At("HEAD"))
  private void text(
      Font font,
      FormattedCharSequence text,
      int x,
      int y,
      int argb,
      boolean shadow,
      CallbackInfo callback) {
    PlatformFieldDisclosureChecks.observeText(font, text, x, y);
  }

  @Inject(
      target =
          @Desc(
              value = "drawString",
              args = {Font.class, FormattedCharSequence.class, int.class, int.class, int.class}),
      at = @At("HEAD"))
  private void completionLine(
      Font font, FormattedCharSequence text, int x, int y, int color, CallbackInfo callback) {
    PlatformCompletionFeedbackObservations.text(font, text, x, y, color);
  }

  @Inject(
      target =
          @Desc(
              value = "drawString",
              args = {Font.class, String.class, int.class, int.class, int.class}),
      at = @At("HEAD"))
  private void completionText(
      Font font, String text, int x, int y, int color, CallbackInfo callback) {
    PlatformCompletionFeedbackObservations.text(font, text, x, y, color);
  }
}
