package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

final class NativeMultilineFactory {
  static MultiLineEditBox create(
      Font font, int width, int height, Component label, ClientTheme theme) {
    return new MultiLineEditBox(font, 0, 0, width, height, Component.empty(), label) {
      @Override
      protected void renderDecorations(net.minecraft.client.gui.GuiGraphics graphics) {}
    };
  }

  private NativeMultilineFactory() {}
}
