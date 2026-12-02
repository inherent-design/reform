package design.inherent.reform.minecraft.client;

/** One actual focused control can release its local capture before the enclosing window closes. */
interface NativeCapturedInput {
  boolean cancelCapturedInteraction();

  default boolean escapeCapturedInteraction() {
    return cancelCapturedInteraction();
  }

  default boolean hasPointerCapture() {
    return false;
  }

  default boolean dragCapturedPointer(double x, double y, int button, double dx, double dy) {
    return false;
  }

  default boolean releaseCapturedPointer(int button) {
    return false;
  }
}
