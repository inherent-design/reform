package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

abstract class NativeColorSwatch extends AbstractWidget {
  NativeColorSwatch(Component label) {
    super(0, 0, 80, 20, label);
  }

  protected abstract void paint(FormCanvas canvas);

  @Override
  protected final void extractWidgetRenderState(
      GuiGraphicsExtractor graphics, int x, int y, float delta) {
    paint(new NativeCanvas(graphics));
  }

  @Override
  protected final void updateWidgetNarration(NarrationElementOutput output) {
    defaultButtonNarrationText(output);
  }
}
