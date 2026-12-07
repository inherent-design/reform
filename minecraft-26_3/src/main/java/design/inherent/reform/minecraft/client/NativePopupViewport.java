package design.inherent.reform.minecraft.client;

import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

/** Popup keyboard normalization retains the original typed key, scan code, and modifiers. */
abstract class NativePopupViewport extends NativeViewport {
  private KeyEvent keyboard;

  protected final boolean shiftModifier(int modifiers) {
    return (keyboard != null ? keyboard : new KeyEvent(0, 0, modifiers)).hasShiftDown();
  }

  @Override
  public final boolean keyPressed(KeyEvent event) {
    var previous = keyboard;
    keyboard = event;
    try {
      return keyPressed(event.key(), event.keycode(), event.modifiers());
    } finally {
      keyboard = previous;
    }
  }

  public abstract boolean keyPressed(int key, int scan, int modifiers);

  protected final boolean forwardKey(int key, int scan, int modifiers) {
    return super.keyPressed(keyboard != null ? keyboard : new KeyEvent(key, scan, modifiers));
  }

  @Override
  public final boolean keyReleased(KeyEvent event) {
    var previous = keyboard;
    keyboard = event;
    try {
      return keyReleased(event.key(), event.keycode(), event.modifiers());
    } finally {
      keyboard = previous;
    }
  }

  public abstract boolean keyReleased(int key, int scan, int modifiers);

  protected final boolean forwardKeyRelease(int key, int scan, int modifiers) {
    return super.keyReleased(keyboard != null ? keyboard : new KeyEvent(key, scan, modifiers));
  }

  @Override
  public final boolean charTyped(CharacterEvent event) {
    return charTyped(event.codepoint(), 0);
  }

  public abstract boolean charTyped(int codepoint, int modifiers);

  protected final boolean forwardCharacter(int codepoint, int modifiers) {
    return Character.isValidCodePoint(codepoint) && super.charTyped(new CharacterEvent(codepoint));
  }
}
