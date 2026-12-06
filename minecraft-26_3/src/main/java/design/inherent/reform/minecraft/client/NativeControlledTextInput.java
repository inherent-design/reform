package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class NativeControlledTextInput extends ControlledTextInput {
  NativeControlledTextInput(Font font, Component label) {
    super(font, label);
  }

  @Override
  public boolean keyPressed(KeyEvent event) {
    if (active && isFocused() && event.key() == InputConstants.KEY_RETURN) {
      submit.run();
      return true;
    }
    if (active
        && isFocused()
        && acceptsInput()
        && (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN)
        && step.test(event.key() == InputConstants.KEY_UP ? 1 : -1)) return true;
    return nativeEvent(() -> super.keyPressed(event));
  }

  @Override
  public boolean charTyped(CharacterEvent event) {
    return nativeEvent(() -> super.charTyped(event));
  }

  @Override
  public void onClick(MouseButtonEvent event, boolean doubleClick) {
    nativeEvent(() -> super.onClick(event, doubleClick));
  }

  @Override
  protected void onDrag(MouseButtonEvent event, double dx, double dy) {
    nativeEvent(() -> super.onDrag(event, dx, dy));
  }
}
