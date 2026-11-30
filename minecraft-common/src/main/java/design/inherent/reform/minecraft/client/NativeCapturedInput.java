package design.inherent.reform.minecraft.client;

/** One actual focused control can release its local capture before the enclosing window closes. */
interface NativeCapturedInput {
  boolean cancelCapturedInteraction();
}
