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
    setTooltip(Tooltip.create(value.tooltip()));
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
    return icon == ClientEntryFacts.Icon.NONE || getWidth() < 15 ? 0 : 11;
  }

  int preferredWidth() {
    return Minecraft.getInstance().font.width(getMessage())
        + (icon == ClientEntryFacts.Icon.NONE ? 0 : 11)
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
    if (iconWidth() > 0) drawIcon(canvas, x, y - 1, color);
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
    for (var stroke : EntryFactIcons.strokes(icon))
      canvas.fill(
          x + stroke.x(),
          y + stroke.y(),
          x + stroke.x() + stroke.width(),
          y + stroke.y() + 1,
          color);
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
