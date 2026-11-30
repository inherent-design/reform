package design.inherent.reform.minecraft.client;

import net.minecraft.client.gui.components.MultilineTextField;

/** Internal pinned native-buffer seam; consumers use the adapter's text capability. */
public interface NativeMultilineAccess {
  MultilineTextField reform$buffer();

  void reform$buffer(MultilineTextField value);

  void reform$revealCaret();
}
