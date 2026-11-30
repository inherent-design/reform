package design.inherent.reform.minecraft.mixin;

import design.inherent.reform.minecraft.client.NativeControlStyle;
import design.inherent.reform.minecraft.client.NativeMultilineAccess;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native editing/rendering stay intact; only explicitly owned inputs use these guards. */
@Mixin(MultiLineEditBox.class)
abstract class MultilineWidgetMixin extends AbstractWidget implements NativeMultilineAccess {
  @Shadow @Final @Mutable private MultilineTextField textField;
  @Unique private Runnable reform$onResize;

  protected MultilineWidgetMixin(int x, int y, int width, int height, Component label) {
    super(x, y, width, height, label);
  }

  public MultilineTextField reform$buffer() {
    return textField;
  }

  public void reform$buffer(MultilineTextField value) {
    textField = value;
  }

  @Invoker("scrollToCursor")
  public abstract void reform$revealCaret();

  public void reform$onResize(Runnable callback) {
    reform$onResize = java.util.Objects.requireNonNull(callback);
  }

  public void reform$resized() {
    if (reform$onResize != null) reform$onResize.run();
  }

  private boolean reform$unavailable() {
    return ((NativeControlStyle) this).reform$controlOwner() != null && (!active || !visible);
  }

  @Inject(
      method = "renderDecorations",
      at =
          @At(
              value = "INVOKE",
              target =
                  "Lnet/minecraft/client/gui/components/MultilineTextField;hasCharacterLimit()Z"),
      cancellable = true)
  private void reform$ownedCounter(CallbackInfo callback) {
    // Native super decorations (including the scrollbar) have already been drawn.
    // The form owns feedback; this counter would draw below its admitted bounds.
    if (((NativeControlStyle) this).reform$controlOwner() != null) callback.cancel();
  }

  @Inject(
      method = {"keyPressed", "charTyped"},
      at = @At("HEAD"),
      cancellable = true)
  private void reform$guardKeys(CallbackInfoReturnable<Boolean> callback) {
    if (reform$unavailable()) callback.setReturnValue(false);
  }

  @Inject(
      method = {"mouseClicked", "mouseDragged"},
      at = @At("HEAD"),
      cancellable = true)
  private void reform$guardPointer(CallbackInfoReturnable<Boolean> callback) {
    if (reform$unavailable()) callback.setReturnValue(false);
  }
}
