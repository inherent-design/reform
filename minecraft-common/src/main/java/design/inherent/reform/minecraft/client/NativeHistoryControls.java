package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ThemeValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Glyph-only history actions with native activation, focus, and accessible captions. */
final class NativeHistoryControls {
  private static Component glyph(boolean forward, ClientTheme theme) {
    return theme.text(ClientTheme.TextRole.VALUE, Component.literal(forward ? "→" : "←"));
  }

  static int width(Font font, ClientTheme theme) {
    return Math.max(
        theme.values().value(ThemeValues.Role.CONTROL_HEIGHT),
        Math.max(font.width(glyph(false, theme)), font.width(glyph(true, theme)))
            + 2 * theme.values().value(ThemeValues.Role.SPACE_INLINE));
  }

  static Button create(boolean forward, Component label, Runnable action, ClientTheme theme) {
    var button =
        new NativeNavigationButton(
            label.copy(), width(Minecraft.getInstance().font, theme), action) {
          @Override
          protected void renderNavigation(FormCanvas canvas, int mouseX, int mouseY, float delta) {
            var font = Minecraft.getInstance().font;
            var text = glyph(forward, theme).copy().withStyle(s -> s.withUnderlined(isFocused()));
            int color =
                theme.color(
                    !active
                        ? ClientTheme.TextRole.SUPPORT
                        : isHoveredOrFocused()
                            ? ClientTheme.TextRole.ACTIVE
                            : ClientTheme.TextRole.VALUE);
            canvas.enableScissor(getX(), getY(), getRight(), getBottom());
            try {
              canvas.drawArgb(
                  font,
                  text.getVisualOrderText(),
                  getX() + (getWidth() - font.width(text)) / 2,
                  WorkspaceHeader.textY(font, getY(), getHeight()),
                  color,
                  true);
            } finally {
              canvas.disableScissor();
            }
          }
        };
    button.setHeight(theme.values().value(ThemeValues.Role.CONTROL_HEIGHT));
    return button;
  }

  private NativeHistoryControls() {}
}
