package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

final class NativeControlledTextInput extends ControlledTextInput {
  NativeControlledTextInput(Font font, Component label) {
    super(font, label);
  }

  @Override
  public boolean keyPressed(int key, int code, int modifiers) {
    if (active && isFocused() && key == InputConstants.KEY_RETURN) {
      submit.run();
      return true;
    }
    if (active
        && isFocused()
        && acceptsInput()
        && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)
        && step.test(key == InputConstants.KEY_UP ? 1 : -1)) return true;
    return nativeEvent(() -> super.keyPressed(key, code, modifiers));
  }

  @Override
  public boolean charTyped(char character, int modifiers) {
    return nativeEvent(() -> super.charTyped(character, modifiers));
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    return nativeEvent(() -> super.mouseClicked(x, y, button));
  }
}
