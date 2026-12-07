package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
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
  public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean twice) {
    return navigation == null
        ? super.mouseClicked(event, twice)
        : navigation.press(
            event.x(),
            event.y(),
            event.button(),
            event.hasShiftDown()
                || event.hasControlDown()
                || (event.modifiers() & com.mojang.blaze3d.platform.InputConstants.MOD_SUPER) != 0);
  }

  @Override
  public boolean mouseDragged(
      net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
    return navigation == null
        ? super.mouseDragged(event, dx, dy)
        : navigation.drag(event.x(), event.y(), event.button());
  }

  @Override
  public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
    return navigation == null ? super.mouseReleased(event) : navigation.release(event.button());
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    return navigation == null
        ? super.mouseScrolled(x, y, horizontal, vertical)
        : navigation.wheel(
            x,
            y,
            horizontal,
            vertical,
            (com.mojang.blaze3d.platform.InputConstants.isKeyDown(
                    com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT)
                || com.mojang.blaze3d.platform.InputConstants.isKeyDown(
                    com.mojang.blaze3d.platform.InputConstants.KEY_RSHIFT)));
  }

  @Override
  public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
    return navigation != null
            && navigation.key(
                event.key(),
                event.hasShiftDown(),
                event.hasControlDown()
                    || event.hasAltDown()
                    || (event.modifiers() & com.mojang.blaze3d.platform.InputConstants.MOD_SUPER)
                        != 0)
        || super.keyPressed(event);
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
  protected final void extractWidgetRenderState(
      GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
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
