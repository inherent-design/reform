package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

final class NativeMultilineFactory {
  static MultiLineEditBox create(
      Font font, int width, int height, Component label, ClientTheme theme) {
    return MultiLineEditBox.builder()
        .setTextColor(theme.color(ClientTheme.TextRole.VALUE))
        .setShowDecorations(false)
        .build(font, width, height, label);
  }

  private NativeMultilineFactory() {}
}
