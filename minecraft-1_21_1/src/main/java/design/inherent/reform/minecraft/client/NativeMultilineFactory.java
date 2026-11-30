package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

final class NativeMultilineFactory {
  static MultiLineEditBox create(
      Font font, int width, int height, Component label, ClientTheme theme) {
    // This native version draws its scrollbar eight units outside its content width.
    // Include that gutter in the actual owned offer and hit area.
    return new Bounded(font, width, height, label);
  }

  static double scroll(MultiLineEditBox widget) {
    return ((Bounded) widget).readScroll();
  }

  static void scroll(MultiLineEditBox widget, double amount) {
    ((Bounded) widget).writeScroll(amount);
  }

  private static final class Bounded extends MultiLineEditBox {
    Bounded(Font font, int width, int height, Component label) {
      super(font, 0, 0, width - 8, height, Component.empty(), label);
    }

    double readScroll() {
      return scrollAmount();
    }

    void writeScroll(double amount) {
      setScrollAmount(amount);
    }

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
  }

  private NativeMultilineFactory() {}
}
