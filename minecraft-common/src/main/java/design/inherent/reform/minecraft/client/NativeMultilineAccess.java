package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.components.MultilineTextField;

/** Internal pinned native-buffer seam; consumers use the adapter's text capability. */
public interface NativeMultilineAccess {
  MultilineTextField reform$buffer();

  void reform$buffer(MultilineTextField value);

  void reform$revealCaret();

  /** Only the built-in factory opts into its pinned native gutter geometry. */
  default void reform$boundedGeometry() {}

  /** Internal presentation-only notification; retirement replaces it with an inert callback. */
  default void reform$onResize(Runnable callback) {}

  default void reform$resized() {}
}
