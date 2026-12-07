package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Native rendering boundary; form behavior retains the same canvas and native children. */
public abstract class NativeFormScreen extends Screen {
  private NativeInputReflow inputReflow;

  /** Consume Escape only for an actual focused local gesture; no service operation is cancelled. */
  public final boolean cancelCapturedInteraction() {
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    return NativeInputCaptures.escapeFocused(this);
  }

  @Override
  public boolean keyPressed(int key, int scan, int modifiers) {
    if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE && cancelCapturedInteraction())
      return true;
    return super.keyPressed(key, scan, modifiers);
  }

  @Override
  public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
    return NativeInputCaptures.hasPointerCapture(this)
            && ClientInputCaptures.dragCaptured(this, x, y, button, dx, dy)
        || super.mouseDragged(x, y, button, dx, dy);
  }

  @Override
  public boolean mouseReleased(double x, double y, int button) {
    return NativeInputCaptures.hasPointerCapture(this)
            && ClientInputCaptures.releaseCaptured(this, button)
        || super.mouseReleased(x, y, button);
  }

  private ClientTheme theme = ClientTheme.standard();
  private design.inherent.reform.presentation.TaskPresentation tasks =
      design.inherent.reform.presentation.TaskPresentation.standard();
  private boolean tasksBound, parentTasks;
  private boolean themeBound, parentTheme;

  protected NativeFormScreen(Component title) {
    super(title);
  }

  protected final boolean popupMouseClicked(ClientPopupHost host, double x, double y, int button) {
    return host.mouseClicked(x, y, button);
  }

  protected final boolean popupMouseReleased(ClientPopupHost host, double x, double y, int button) {
    return host.mouseReleased(x, y, button);
  }

  protected final boolean popupMouseDragged(
      ClientPopupHost host, double x, double y, int button, double dx, double dy) {
    return host.mouseDragged(x, y, button, dx, dy);
  }

  protected final boolean popupKeyPressed(ClientPopupHost host, int key, int scan, int modifiers) {
    return host.keyPressed(key, scan, modifiers);
  }

  protected final boolean popupKeyReleased(ClientPopupHost host, int key, int scan, int modifiers) {
    return host.keyReleased(key, scan, modifiers);
  }

  protected final boolean popupCharacterTyped(ClientPopupHost host, int codepoint, int modifiers) {
    return host.charTyped(codepoint, modifiers);
  }

  protected NativeFormScreen(Component title, Screen parent) {
    super(title);
    if (parent instanceof NativeFormScreen form) {
      theme = form.theme();
      tasks = form.taskPresentation();
      parentTasks = true;
      parentTheme = true;
    }
  }

  public final ClientTheme theme() {
    return theme;
  }

  public final design.inherent.reform.presentation.TaskPresentation taskPresentation() {
    return tasks;
  }

  public final NativeFormScreen withTaskPresentation(
      design.inherent.reform.presentation.TaskPresentation presentation) {
    if (themeMounted())
      throw new IllegalStateException("Declare task presentation before mounting");
    tasks = java.util.Objects.requireNonNull(presentation);
    tasksBound = true;
    return this;
  }

  final void inheritFallbackTasks(NativeFormScreen parent) {
    if (!tasksBound && !parentTasks && !themeMounted()) {
      tasks = parent.taskPresentation();
      parentTasks = true;
    }
  }

  protected boolean presentationSealed() {
    return false;
  }

  private boolean themeMounted() {
    return presentationSealed()
        || ((design.inherent.reform.minecraft.mixin.ScreenMountStateAccessor) this)
            .reform$initialized()
        || NativeScreens.current(net.minecraft.client.Minecraft.getInstance()) == this;
  }

  public final NativeFormScreen withTheme(ClientTheme theme) {
    if (themeMounted()) throw new IllegalStateException("Declare a theme before native mounting");
    this.theme = java.util.Objects.requireNonNull(theme);
    themeBound = true;
    return this;
  }

  final void inheritTheme(ClientTheme theme) {
    if (!themeBound && !themeMounted()) withTheme(theme);
  }

  final void inheritFallbackTheme(ClientTheme theme) {
    if (!themeBound && !parentTheme && !themeMounted()) {
      this.theme = theme;
      parentTheme = true;
    }
  }

  @Override
  public final void resize(net.minecraft.client.Minecraft client, int width, int height) {
    beforeResize();
    if (inputReflow != null) {
      super.resize(client, width, height);
      return;
    }
    var retained = NativeInputReflow.begin(this);
    inputReflow = retained;
    try {
      retained.run(() -> super.resize(client, width, height));
    } finally {
      inputReflow = null;
    }
  }

  protected void beforeResize() {}

  @Override
  public void clearFocus() {
    if (inputReflow == null || !inputReflow.retaining()) super.clearFocus();
  }

  @Override
  protected void setInitialFocus() {
    if (inputReflow == null || !inputReflow.retaining()) super.setInitialFocus();
  }

  @Override
  public final void render(GuiGraphics graphics, int x, int y, float delta) {
    var canvas = new NativeCanvas(graphics);
    render(canvas, x, y, delta);
    renderTopLayer(canvas, x, y, delta);
  }

  protected void renderTopLayer(FormCanvas canvas, int x, int y, float delta) {}

  public void render(FormCanvas canvas, int x, int y, float delta) {
    super.render(((NativeCanvas) canvas).graphics(), x, y, delta);
  }

  protected void renderBackground(FormCanvas canvas, int x, int y, float delta) {
    super.renderBackground(((NativeCanvas) canvas).graphics(), x, y, delta);
  }

  @Override
  public final boolean charTyped(char character, int modifiers) {
    return charTyped((int) character, modifiers);
  }

  public boolean charTyped(int codepoint, int modifiers) {
    return codepoint >= Character.MIN_VALUE
        && codepoint <= Character.MAX_VALUE
        && super.charTyped((char) codepoint, modifiers);
  }

  @Override
  public void setFocused(GuiEventListener listener) {
    if (inputReflow != null) inputReflow.focusChanged(listener);
    if (listener != null && !children().contains(listener)) return;
    if (getFocused() != listener) super.setFocused(listener);
  }
}
