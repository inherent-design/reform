package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormTokens;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** Only native event signatures differ; interaction policy belongs to ScalarSliderWidget. */
abstract class NativeScalarSlider extends AbstractSliderButton {
  NativeScalarSlider(Component label) {
    super(0, 0, FormTokens.Control.SLIDER_PREFERRED, FormTokens.Control.HEIGHT, label, 0);
  }

  protected abstract void press(double x, boolean fine);

  protected abstract boolean drag(double x, boolean fine);

  protected abstract boolean release();

  protected abstract boolean key(int key, boolean pressed, boolean fine, boolean shortcut);

  protected abstract boolean wheel(double x, double y, double amount, boolean fine);

  @Override
  protected final void applyValue() {}

  @Override
  protected final void updateMessage() {}

  @Override
  public final void onClick(net.minecraft.client.input.MouseButtonEvent event, boolean twice) {
    press(event.x(), event.hasShiftDown());
  }

  @Override
  public final boolean mouseDragged(
      net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
    return event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        && drag(event.x(), event.hasShiftDown());
  }

  @Override
  public final boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    return event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        && release();
  }

  @Override
  public final boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
    return key(
        event.key(),
        true,
        event.hasShiftDown(),
        event.hasControlDown()
            || event.hasAltDown()
            || (event.modifiers() & com.mojang.blaze3d.platform.InputConstants.MOD_SUPER) != 0);
  }

  @Override
  public final boolean keyReleased(net.minecraft.client.input.KeyEvent event) {
    return key(
        event.key(),
        false,
        event.hasShiftDown(),
        event.hasControlDown()
            || event.hasAltDown()
            || (event.modifiers() & com.mojang.blaze3d.platform.InputConstants.MOD_SUPER) != 0);
  }

  @Override
  public final boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return wheel(x, y, vertical, false);
  }
}
