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
  public final void onClick(double x, double y) {
    press(x, net.minecraft.client.gui.screens.Screen.hasShiftDown());
  }

  @Override
  public final boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        && drag(x, net.minecraft.client.gui.screens.Screen.hasShiftDown());
  }

  @Override
  public final boolean mouseReleased(double x, double y, int button) {
    return button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && release();
  }

  @Override
  public final boolean keyPressed(int key, int scan, int modifiers) {
    return key(key, true, (modifiers & 1) != 0, (modifiers & (2 | 4 | 8)) != 0);
  }

  @Override
  public final boolean keyReleased(int key, int scan, int modifiers) {
    return key(key, false, (modifiers & 1) != 0, (modifiers & (2 | 4 | 8)) != 0);
  }

  @Override
  public final boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return wheel(x, y, vertical, net.minecraft.client.gui.screens.Screen.hasShiftDown());
  }
}
