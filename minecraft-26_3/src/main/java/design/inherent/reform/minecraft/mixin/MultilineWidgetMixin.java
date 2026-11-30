package design.inherent.reform.minecraft.mixin;

import design.inherent.reform.minecraft.client.NativeControlStyle;
import design.inherent.reform.minecraft.client.NativeMultilineAccess;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.input.MouseButtonEvent;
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
  @Unique private boolean reform$bounded;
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

  public void reform$boundedGeometry() {
    reform$bounded = true;
  }

  public void reform$onResize(Runnable callback) {
    reform$onResize = java.util.Objects.requireNonNull(callback);
  }

  public void reform$resized() {
    if (reform$onResize != null) reform$onResize.run();
  }

  private int reform$gutter() {
    return ((MultiLineEditBox) (Object) this).scrollbarWidth();
  }

  @Override
  public int getWidth() {
    return super.getWidth() + (reform$bounded ? reform$gutter() : 0);
  }

  @Override
  public void setWidth(int value) {
    super.setWidth(reform$bounded ? Math.max(1, value - reform$gutter()) : value);
  }

  // Overrides the pinned text area's inherited gutter position, only for our factory.
  protected int scrollBarX() {
    return reform$bounded ? getX() + width : getRight();
  }

  @Override
  public boolean isMouseOver(double x, double y) {
    return active
        && visible
        && x >= getX()
        && y >= getY()
        && x < getRight() + (reform$bounded ? 0 : reform$gutter())
        && y < getBottom();
  }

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

  @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
  private void reform$scrollbarKeepsCaret(
      MouseButtonEvent event, boolean doubleClick, CallbackInfo callback) {
    // Native updateScrolling has already admitted the thumb before this callback.
    // A scrollbar gesture scrolls; it does not choose another text caret position.
    if (reform$bounded && event.x() >= scrollBarX() && event.x() <= scrollBarX() + reform$gutter())
      callback.cancel();
  }
}
