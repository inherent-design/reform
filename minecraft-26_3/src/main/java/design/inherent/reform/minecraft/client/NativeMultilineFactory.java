package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;

final class NativeMultilineFactory {
  static MultiLineEditBox create(
      Font font, int width, int height, Component label, ClientTheme theme) {
    int gutter = AbstractScrollArea.defaultSettings(0).scrollbarWidth();
    var widget =
        MultiLineEditBox.builder()
            .setTextColor(theme.color(ClientTheme.TextRole.VALUE))
            .setShowDecorations(false)
            .build(font, Math.max(1, width - gutter), height, label);
    ((NativeMultilineAccess) widget).reform$boundedGeometry();
    return widget;
  }

  private NativeMultilineFactory() {}

  static double scroll(MultiLineEditBox widget) {
    return widget.scrollAmount();
  }

  static void scroll(MultiLineEditBox widget, double amount) {
    widget.setScrollAmount(amount);
  }
}
