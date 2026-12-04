package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ThemeValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Focusable read-only supporting text. Hover and focus never select an Information subject. */
final class EntryFactWidget extends NativeChoiceWidget {
  private Component subject = Component.empty();
  private Component explanation = Component.empty();
  private ClientEntryFacts.Icon icon = ClientEntryFacts.Icon.NONE;
  private boolean failure;
  private ClientTheme theme = ClientTheme.standard();

  EntryFactWidget() {
    super(Component.empty());
  }

  void fact(
      Component subject,
      ClientEntryFacts.Fact value,
      ClientEntryFacts.Mode mode,
      ClientTheme theme) {
    this.subject = subject.copy();
    this.explanation = value.explanation();
    this.icon = value.icon();
    this.failure = false;
    this.theme = theme;
    setMessage(theme.text(ClientTheme.TextRole.INFORMATION, value.caption(mode)));
    setTooltip(Tooltip.create(explanation));
  }

  void status(Component subject, ClientEntryFacts.Status value, ClientTheme theme) {
    this.subject = subject.copy();
    this.explanation = value.explanation();
    this.icon = ClientEntryFacts.Icon.NONE;
    this.failure = value.failure();
    this.theme = theme;
    setMessage(
        theme.text(
            failure ? ClientTheme.TextRole.ERROR : ClientTheme.TextRole.INFORMATION, value.text()));
    setTooltip(Tooltip.create(explanation));
  }

  int iconWidth() {
    return icon == ClientEntryFacts.Icon.NONE || getWidth() < 14 ? 0 : 10;
  }

  int preferredWidth() {
    return Minecraft.getInstance().font.width(getMessage())
        + (icon == ClientEntryFacts.Icon.NONE ? 0 : 10)
        + 2;
  }

  void measure(int offeredWidth) {
    setWidth(Math.max(1, offeredWidth));
    int textWidth = Math.max(1, offeredWidth - iconWidth() - 2);
    setHeight(
        Math.max(1, Minecraft.getInstance().font.split(getMessage(), textWidth).size())
                * Minecraft.getInstance().font.lineHeight
            + 2);
  }

  @Override
  protected void drawList(FormCanvas canvas) {
    var client = Minecraft.getInstance();
    int color =
        theme.color(failure ? ClientTheme.TextRole.ERROR : ClientTheme.TextRole.INFORMATION);
    int x = getX() + 1;
    int y = getY() + 1;
    if (iconWidth() > 0) drawIcon(canvas, x, y, color);
    var lines = client.font.split(getMessage(), Math.max(1, getWidth() - iconWidth() - 2));
    for (int i = 0; i < lines.size(); i++)
      canvas.drawArgb(
          client.font, lines.get(i), x + iconWidth(), y + i * client.font.lineHeight, color, true);
    if (isFocused())
      canvas.fill(
          getX(),
          getY() + getHeight() - 1,
          getX() + getWidth(),
          getY() + getHeight(),
          theme.values().value(ThemeValues.Role.FOCUS));
  }

  private void drawIcon(FormCanvas canvas, int x, int y, int color) {
    // Small native strokes, never an icon-only meaning or a dependence on a Unicode glyph/font.
    switch (icon) {
      case CLIENT -> {
        outline(canvas, x, y, 7, 5, color);
        canvas.fill(x + 3, y + 5, x + 4, y + 7, color);
        canvas.fill(x + 1, y + 7, x + 6, y + 8, color);
      }
      case SERVER, DEDICATED_SERVER -> {
        outline(canvas, x + 1, y, 5, 8, color);
        canvas.fill(x + 2, y + 2, x + 5, y + 3, color);
        canvas.fill(x + 2, y + 5, x + 5, y + 6, color);
      }
      case CLIENT_AND_SERVER -> {
        outline(canvas, x, y + 1, 5, 5, color);
        outline(canvas, x + 5, y, 3, 8, color);
        canvas.fill(x + 1, y + 7, x + 4, y + 8, color);
      }
      case NEW_WORLDS -> {
        outline(canvas, x, y + 1, 7, 7, color);
        canvas.fill(x + 2, y + 4, x + 5, y + 5, color);
        canvas.fill(x + 3, y + 3, x + 4, y + 6, color);
      }
      case RESTART, RELOAD -> {
        outline(canvas, x + 1, y + 1, 6, 6, color);
        canvas.fill(x, y, x + 4, y + 1, color);
        canvas.fill(x, y, x + 1, y + 4, color);
      }
      case REOPEN, JOIN -> {
        outline(canvas, x + 2, y, 5, 8, color);
        canvas.fill(x, y + 3, x + 5, y + 4, color);
        canvas.fill(x + 4, y + 2, x + 5, y + 5, color);
      }
      case IMMEDIATE -> {
        canvas.fill(x + 1, y + 4, x + 3, y + 6, color);
        canvas.fill(x + 3, y + 2, x + 5, y + 5, color);
        canvas.fill(x + 5, y, x + 7, y + 3, color);
      }
      case UNKNOWN -> {
        outline(canvas, x + 1, y, 5, 4, color);
        canvas.fill(x + 3, y + 3, x + 4, y + 6, color);
        canvas.fill(x + 3, y + 7, x + 4, y + 8, color);
      }
      case NONE -> {}
    }
  }

  private static void outline(FormCanvas canvas, int x, int y, int width, int height, int color) {
    canvas.fill(x, y, x + width, y + 1, color);
    canvas.fill(x, y + height - 1, x + width, y + height, color);
    canvas.fill(x, y, x + 1, y + height, color);
    canvas.fill(x + width - 1, y, x + width, y + height, color);
  }

  @Override
  protected boolean listKey(int key) {
    return false;
  }

  @Override
  protected boolean listClick(double x, double y, int button) {
    return button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        && active
        && visible
        && isMouseOver(x, y);
  }

  @Override
  protected boolean listDrag(double x, double y, int button) {
    return false;
  }

  @Override
  protected boolean listRelease() {
    return false;
  }

  @Override
  protected Component listNarration() {
    return subject.getString().isBlank()
        ? explanation.copy()
        : subject.copy().append(": ").append(explanation);
  }

  @Override
  protected Component listUsage() {
    return Component.translatableWithFallback(
        "reform.settings.facts.read_only_help",
        "Read-only setting information. Use Information for full details.");
  }
}
