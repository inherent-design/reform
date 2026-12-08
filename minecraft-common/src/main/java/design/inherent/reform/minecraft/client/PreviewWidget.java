package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.UiHostEnvironment;
import java.util.Objects;
import java.util.function.LongSupplier;
import net.minecraft.network.chat.Component;

/**
 * A native preview's presentation, borrowing its original graphic owner. Custom native hosts use
 * {@link #setVisible(boolean)} for visibility changes; the raw native field has no hide callback.
 * Hiding this widget starts no preparation and does not release its owner's retained graphic.
 */
public abstract class PreviewWidget extends NativeGraphicWidget {
  private static final int[][] DOTS = {
    {0, -3}, {2, -2}, {3, 0}, {2, 2}, {0, 3}, {-2, 2}, {-3, 0}, {-2, -2}
  };

  static final int DOT_SIZE = 2;
  static final long REVOLUTION_NANOS = 6_000_000_000L;

  private final PreviewPresentation presentation;
  private final PreviewLoadingEpisode loading;
  private boolean showingLoading;

  PreviewWidget(
      Component description, PreviewPresentation presentation, LongSupplier monotonicNanos) {
    super(description);
    this.presentation = Objects.requireNonNull(presentation);
    loading = new PreviewLoadingEpisode(monotonicNanos);
  }

  /** Client-thread visibility; hidden time never ages the next visible loading episode. */
  public final void setVisible(boolean value) {
    if (!value) {
      setFocused(false);
      suspendLoading();
    }
    visible = value;
  }

  final void suspendLoading() {
    loading.suspend();
    showingLoading = false;
  }

  /** Call for the current observation, including resolved, failed, and withdrawn observations. */
  final void loadingFeedback(FormCanvas canvas, boolean admittedVisible, boolean unresolved) {
    var observation = loading.observe(visible && admittedVisible, unresolved);
    showingLoading = observation.indicator();
    if (!showingLoading) return;
    int step = spinnerStep(observation.elapsedNanos());
    int centerX = getX() + getWidth() / 2, centerY = getY() + getHeight() / 2;
    canvas.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
    try {
      for (int i = 0; i < DOTS.length; i++) {
        int color =
            presentation.motion() == UiHostEnvironment.Motion.REDUCED || i == step
                ? 0xffbbbbbb
                : 0xff555555;
        int x = centerX + DOT_SIZE * DOTS[i][0], y = centerY + DOT_SIZE * DOTS[i][1];
        canvas.fill(x, y, x + DOT_SIZE, y + DOT_SIZE, color);
      }
    } finally {
      canvas.disableScissor();
    }
  }

  /** Eight authored positions run clockwise from north; one complete cycle takes six seconds. */
  static int spinnerStep(long elapsedNanos) {
    long visibleNanos = Math.max(0, elapsedNanos - PreviewLoadingEpisode.DELAY_NANOS);
    return (int) ((visibleNanos / (REVOLUTION_NANOS / DOTS.length)) % DOTS.length);
  }

  final Component loadingNarration(boolean stillUnresolved) {
    if (!visible || !stillUnresolved) suspendLoading();
    return showingLoading
        ? Component.translatableWithFallback("reform.preview.loading", "Loading preview")
        : Component.empty();
  }
}
