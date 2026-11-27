package example.reform.platform.mixin;

import example.reform.platform.PlatformSubjectPreviewChecks;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe actual framebuffer scissor immediately before the unchanged native composite. */
@Mixin(targets = "design.inherent.reform.minecraft.client.NativeMeshGraphic", remap = false)
abstract class NativeGraphicClipMixin {
  @Inject(method = "composite", at = @At("HEAD"))
  private void reform$compositeClip(CallbackInfo callback) {
    if (!PlatformSubjectPreviewChecks.nativeClipActive()) return;
    var box = new int[4];
    GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
    PlatformSubjectPreviewChecks.observeNativeClip(
        "native-gl-composite",
        true,
        GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
        box[0],
        box[1],
        box[2],
        box[3]);
  }
}
