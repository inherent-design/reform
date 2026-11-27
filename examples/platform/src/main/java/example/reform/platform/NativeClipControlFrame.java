package example.reform.platform;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** An admitted native wrapper with local layout gestures and the original field input. */
final class NativeClipControlFrame extends NativeControlFrame {
  private final Button move;
  boolean alignedRight = true;
  int moves;

  NativeClipControlFrame(AbstractWidget input) {
    super(input);
    move = Button.builder(Component.literal("Move input"), ignored -> moveInput()).build();
    setWidth(300);
    setHeight(52);
    place();
  }

  private void moveInput() {
    alignedRight = !alignedRight;
    moves++;
    place();
  }

  @Override
  protected boolean beforeKey(int key) {
    if (key != InputConstants.KEY_F6) return false;
    moveInput();
    return true;
  }

  @Override
  protected void place() {
    if (child == null) return;
    int width = Math.min(64, Math.max(1, getWidth() - 8));
    child.setWidth(width);
    child.setHeight(20);
    child.setPosition(getX() + (alignedRight ? getWidth() - width - 4 : 4), getY() + 4);
    if (move != null) {
      int buttonWidth = Math.min(80, Math.max(1, getWidth() - 8));
      move.setWidth(buttonWidth);
      move.setHeight(20);
      move.setPosition(getX() + getWidth() - buttonWidth - 4, getY() + 28);
    }
  }

  @Override
  public List<? extends GuiEventListener> children() {
    return move == null ? List.of(child) : List.of(child, move);
  }

  @Override
  protected void updateWidgetNarration(NarrationElementOutput output) {
    if (getFocused() instanceof AbstractWidget current) current.updateNarration(output.nest());
    else output.add(NarratedElementType.TITLE, getMessage());
    output.add(
        NarratedElementType.USAGE,
        Component.literal("F6 moves the native input without editing its value."));
  }
}
