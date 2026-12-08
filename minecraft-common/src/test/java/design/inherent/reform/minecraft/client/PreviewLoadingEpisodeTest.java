package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class PreviewLoadingEpisodeTest {
  @Test
  void oneVisibleUnresolvedEpisodeReachesItsThresholdWithoutPerFrameRestarts() {
    var clock = new AtomicLong(123);
    try (var episode = new PreviewLoadingEpisode(clock::get)) {
      assertFalse(episode.observe(true, true).indicator());
      for (int frame = 1; frame < 800; frame++) {
        clock.addAndGet(1_000_000);
        assertFalse(episode.observe(true, true).indicator());
      }
      clock.addAndGet(1_000_000);
      assertTrue(episode.observe(true, true).indicator());
      clock.addAndGet(5_000_000_000L);
      assertTrue(episode.observe(true, true).indicator());
    }
  }

  @Test
  void completionClearsAnIndicatorImmediatelyWithoutAMinimumDisplayDuration() {
    var clock = new AtomicLong();
    try (var episode = new PreviewLoadingEpisode(clock::get)) {
      episode.observe(true, true);
      clock.set(800_000_000L);
      assertTrue(episode.observe(true, true).indicator());
      assertFalse(episode.observe(true, false).indicator());
      assertFalse(episode.observe(true, true).indicator());
      clock.addAndGet(799_999_999L);
      assertFalse(episode.observe(true, true).indicator());
    }
  }

  @Test
  void hiddenTimeAndSuspendedAttachmentsCannotAgeTheNextVisibleEpisode() {
    var clock = new AtomicLong();
    try (var episode = new PreviewLoadingEpisode(clock::get)) {
      episode.observe(true, true);
      clock.set(799_000_000L);
      assertFalse(episode.observe(false, true).indicator());
      clock.set(9_000_000_000L);
      assertFalse(episode.observe(true, true).indicator());
      clock.addAndGet(800_000_000L);
      assertTrue(episode.observe(true, true).indicator());
      episode.suspend();
      assertFalse(episode.observe(true, true).indicator());
    }
  }

  @Test
  void closeCannotBeRevivedByLateObservations() {
    var clock = new AtomicLong();
    var episode = new PreviewLoadingEpisode(clock::get);
    episode.observe(true, true);
    episode.close();
    clock.set(20_000_000_000L);
    assertFalse(episode.observe(true, true).indicator());
    episode.close();
  }

  @Test
  void monotonicClockSignedWrapRetainsTheElapsedThreshold() {
    var clock = new AtomicLong(Long.MAX_VALUE - 100);
    try (var episode = new PreviewLoadingEpisode(clock::get)) {
      episode.observe(true, true);
      clock.addAndGet(800_000_000L);
      var observed = episode.observe(true, true);
      assertTrue(observed.indicator());
      assertEquals(800_000_000L, observed.elapsedNanos());
    }
  }
}
