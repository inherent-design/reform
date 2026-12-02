package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

abstract class NativeGraphicWidget extends AbstractWidget implements NativeCapturedInput {
  private ClientTheme theme = ClientTheme.standard();
  private boolean flexibleRaster;
  private GraphicViewportInput navigation;

  void navigation(GraphicViewportInput input) {
    if (navigation != null) throw new IllegalStateException("This viewport already has input");
    navigation = java.util.Objects.requireNonNull(input);
    setTooltip(net.minecraft.client.gui.components.Tooltip.create(GraphicViewportInput.help()));
  }

  @Override
  public boolean hasPointerCapture() {
    return navigation != null && navigation.hasPointerCapture();
  }

  @Override
  public boolean cancelCapturedInteraction() {
    return navigation != null && navigation.cancel();
  }

  @Override
  public boolean dragCapturedPointer(double x, double y, int button, double dx, double dy) {
    return navigation != null && navigation.drag(x, y, button);
  }

  @Override
  public boolean releaseCapturedPointer(int button) {
    return navigation != null && navigation.release(button);
  }

  @Override
  public void setFocused(boolean focused) {
    if (!focused && navigation != null) navigation.focusLost();
    super.setFocused(focused);
  }

  @Override
  public boolean mouseClicked(double x, double y, int button) {
    return navigation == null
        ? super.mouseClicked(x, y, button)
        : navigation.press(
            x,
            y,
            button,
            net.minecraft.client.gui.screens.Screen.hasShiftDown() || panShortcutDown());
  }

  private static boolean panShortcutDown() {
    long window = net.minecraft.client.Minecraft.getInstance().getWindow().getWindow();
    return com.mojang.blaze3d.platform.InputConstants.isKeyDown(
            window, com.mojang.blaze3d.platform.InputConstants.KEY_LCONTROL)
        || com.mojang.blaze3d.platform.InputConstants.isKeyDown(
            window, com.mojang.blaze3d.platform.InputConstants.KEY_RCONTROL)
        || com.mojang.blaze3d.platform.InputConstants.isKeyDown(
            window, com.mojang.blaze3d.platform.InputConstants.KEY_LWIN)
        || com.mojang.blaze3d.platform.InputConstants.isKeyDown(
            window, com.mojang.blaze3d.platform.InputConstants.KEY_RWIN);
  }

  @Override
  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return navigation == null
        ? super.mouseDragged(x, y, button, dx, dy)
        : navigation.drag(x, y, button);
  }

  @Override
  public boolean mouseReleased(double x, double y, int button) {
    return navigation == null ? super.mouseReleased(x, y, button) : navigation.release(button);
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return navigation == null
        ? super.mouseScrolled(x, y, horizontal, vertical)
        : navigation.wheel(x, y, horizontal, vertical);
  }

  @Override
  public boolean keyPressed(int key, int scan, int modifiers) {
    return navigation != null && navigation.key(key, (modifiers & 1) != 0, (modifiers & 14) != 0)
        || super.keyPressed(key, scan, modifiers);
  }

  void flexibleRaster() {
    flexibleRaster = true;
  }

  protected boolean hasFlexibleRaster() {
    return flexibleRaster;
  }

  void theme(ClientTheme theme) {
    this.theme = theme;
  }

  NativeGraphicWidget(Component description) {
    super(0, 0, 20, 20, description.copy());
  }

  @Override
  protected final void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
    var canvas = new NativeCanvas(graphics);
    drawGraphic(canvas);
    if (navigation != null)
      navigation.drawFeedback(
          canvas,
          theme.values().value(design.inherent.reform.presentation.ThemeValues.Role.TEXT_ERROR));
    if (isFocused()) {
      int color = theme.values().value(design.inherent.reform.presentation.ThemeValues.Role.FOCUS);
      int edge = Math.min(2, Math.min(getWidth(), getHeight()));
      canvas.fill(getX(), getY(), getRight(), getY() + edge, color);
      canvas.fill(getX(), getBottom() - edge, getRight(), getBottom(), color);
      canvas.fill(getX(), getY(), getX() + edge, getBottom(), color);
      canvas.fill(getRight() - edge, getY(), getRight(), getBottom(), color);
    }
  }

  protected abstract void drawGraphic(FormCanvas canvas);

  protected Component graphicNarration() {
    return getMessage().copy();
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput output) {
    var title = graphicNarration();
    if (navigation != null && navigation.problem() != null)
      title = title.copy().append("\n").append(navigation.problem());
    output.add(NarratedElementType.TITLE, title);
    output.add(
        NarratedElementType.HINT,
        navigation == null
            ? Component.translatableWithFallback("reform.preview.read_only", "Read-only preview.")
            : GraphicViewportInput.help());
  }
}
