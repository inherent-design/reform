package example.reform.platform.mixin;

import design.inherent.reform.minecraft.client.ClientTheme;
import design.inherent.reform.minecraft.client.FormCanvas;
import example.reform.platform.PlatformFieldDisclosureChecks;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retain the original theme's wrap proposal; do not replace layout, text, or drawing. */
@Mixin(value = ClientTheme.class, remap = false)
abstract class FieldDisclosureWrapMixin {
  @Inject(method = "wrap", at = @At("HEAD"))
  private void wrap(
      FormCanvas canvas,
      Font font,
      ClientTheme.TextRole role,
      Component source,
      int x,
      int y,
      int width,
      CallbackInfo callback) {
    PlatformFieldDisclosureChecks.observeWrap(
        (ClientTheme) (Object) this, font, role, source, x, y, width);
  }
}
