package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

final class NativeMultilineFactory {
  static MultiLineEditBox create(
      Font font, int width, int height, Component label, ClientTheme theme) {
    // This native version draws its scrollbar eight units outside its content width.
    // Include that gutter in the actual owned offer and hit area.
    return new MultiLineEditBox(font, 0, 0, width - 8, height, Component.empty(), label) {
      @Override
      public int getWidth() {
        return super.getWidth() + 8;
      }

      @Override
      public void setWidth(int value) {
        super.setWidth(Math.max(1, value - 8));
      }

      @Override
      public boolean isMouseOver(double x, double y) {
        return active
            && visible
            && x >= getX()
            && x < getX() + getWidth()
            && y >= getY()
            && y < getY() + getHeight();
      }
    };
  }

  private NativeMultilineFactory() {}
}
