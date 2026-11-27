package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the original extracted blit's recorded native scissor without replacing render state. */
@Mixin(BlitRenderState.class)
abstract class NativeGraphicClipMixin {
  @Inject(
      method =
          "<init>(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/client/gui/render/TextureSetup;Lorg/joml/Matrix3x2fc;IIIIFFFFILnet/minecraft/client/gui/navigation/ScreenRectangle;Lnet/minecraft/client/gui/navigation/ScreenRectangle;)V",
      at = @At("RETURN"))
  private void reform$compositeClip(CallbackInfo callback) {
    if (!PlatformSubjectPreviewChecks.nativeClipActive()) return;
    var box = ((BlitRenderState) (Object) this).scissorArea();
    PlatformSubjectPreviewChecks.observeNativeClip(
        "native-extracted-blit",
        false,
        box != null,
        box == null ? 0 : box.left(),
        box == null ? 0 : box.top(),
        box == null ? 0 : box.width(),
        box == null ? 0 : box.height());
  }
}
