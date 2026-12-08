package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PreviewSpinnerTest {
  @Test
  void doublesTheOriginalOnePixelDotsWithoutChangingTheLoadingDelay() {
    assertEquals(2, PreviewWidget.DOT_SIZE);
    assertEquals(800_000_000L, PreviewLoadingEpisode.DELAY_NANOS);
    assertEquals(0, PreviewWidget.spinnerStep(PreviewLoadingEpisode.DELAY_NANOS));
  }

  @Test
  void advancesThroughAllEightClockwisePositionsOnceEverySixSeconds() {
    long start = PreviewLoadingEpisode.DELAY_NANOS;
    for (int step = 0; step < 8; step++) {
      assertEquals(step, PreviewWidget.spinnerStep(start + step * 750_000_000L));
      assertEquals(step, PreviewWidget.spinnerStep(start + (step + 1) * 750_000_000L - 1));
    }
    assertEquals(0, PreviewWidget.spinnerStep(start + 6_000_000_000L));
    assertEquals(1, PreviewWidget.spinnerStep(start + 6_750_000_000L));
  }

  @Test
  void elapsedTimeRatherThanPaintCountKeepsTheSamePositionAcrossLongEpisodes() {
    long sample = PreviewLoadingEpisode.DELAY_NANOS + 3_000_000_000L;
    assertEquals(4, PreviewWidget.spinnerStep(sample));
    for (int cycles : new int[] {1, 20, 10_000})
      assertEquals(4, PreviewWidget.spinnerStep(sample + cycles * 6_000_000_000L));
  }
}
