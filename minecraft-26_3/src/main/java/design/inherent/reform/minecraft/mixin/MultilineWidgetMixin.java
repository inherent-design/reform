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
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Native editing/rendering stay intact; only explicitly owned inputs use these guards. */
@Mixin(MultiLineEditBox.class)
abstract class MultilineWidgetMixin extends AbstractWidget implements NativeMultilineAccess {
  @Shadow @Final @Mutable private MultilineTextField textField;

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

  private boolean reform$unavailable() {
    return ((NativeControlStyle) this).reform$controlOwner() != null && (!active || !visible);
  }

  @Inject(
      method = {"keyPressed", "charTyped"},
      at = @At("HEAD"),
      cancellable = true)
  private void reform$guardKeys(CallbackInfoReturnable<Boolean> callback) {
    if (reform$unavailable()) callback.setReturnValue(false);
  }

  @Inject(
      method = {"onClick", "onDrag"},
      at = @At("HEAD"),
      cancellable = true)
  private void reform$guardPointer(CallbackInfo callback) {
    if (reform$unavailable()) callback.cancel();
  }
}
