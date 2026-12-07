package design.inherent.reform.minecraft.client;

/** Popup keyboard normalization preserves this game's actual native event route. */
abstract class NativePopupViewport extends NativeViewport {
  protected final boolean shiftModifier(int modifiers) {
    return (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0;
  }

  @Override
  public abstract boolean keyPressed(int key, int scan, int modifiers);

  @Override
  public abstract boolean keyReleased(int key, int scan, int modifiers);

  protected final boolean forwardKey(int key, int scan, int modifiers) {
    return super.keyPressed(key, scan, modifiers);
  }

  protected final boolean forwardKeyRelease(int key, int scan, int modifiers) {
    return super.keyReleased(key, scan, modifiers);
  }

  @Override
  public final boolean charTyped(char character, int modifiers) {
    return charTyped((int) character, modifiers);
  }

  public abstract boolean charTyped(int codepoint, int modifiers);

  protected final boolean forwardCharacter(int codepoint, int modifiers) {
    return codepoint >= Character.MIN_VALUE
        && codepoint <= Character.MAX_VALUE
        && super.charTyped((char) codepoint, modifiers);
  }
}
