package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.presentation.ui.UiStatusStamp;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StatusAnnouncementsTest {
  private static UiReadingContent.Entry entry(
      String node, String request, long revision, String state) {
    return new UiReadingContent.Entry(
        node,
        UiReadingContent.Role.STATUS,
        "Status " + state,
        "Revision " + revision,
        true,
        Optional.of(new UiStatusStamp(request, revision, state)));
  }

  @Test
  void deduplicatesProgressAndCoalescesTheLatestStateWithoutInterruptingEditing() {
    var queue = new StatusAnnouncements(2);
    var running = entry("status", "request", 1, "running");
    queue.observe(new UiReadingContent(List.of(running)), 0);
    assertTrue(queue.poll(249, false).isEmpty());
    assertTrue(queue.poll(500, true).isEmpty());
    assertEquals(running, queue.poll(500, false).orElseThrow());
    queue.observe(new UiReadingContent(List.of(entry("status", "request", 2, "running"))), 600);
    assertTrue(
        queue.poll(1600, false).isEmpty(),
        "Ordinary same-state progress does not narrate every revision");
    queue.observe(new UiReadingContent(List.of(entry("status", "request", 3, "failed"))), 1600);
    var completed = entry("status", "request", 4, "completed");
    queue.observe(new UiReadingContent(List.of(completed)), 1700);
    assertTrue(queue.poll(1800, false).isEmpty());
    assertEquals(completed, queue.poll(1950, false).orElseThrow());
    queue.observe(new UiReadingContent(List.of(completed)), 3000);
    assertTrue(queue.poll(4000, false).isEmpty());
    var replacement = entry("status", "other-request", 0, "completed");
    queue.observe(new UiReadingContent(List.of(replacement)), 4000);
    assertEquals(replacement, queue.poll(4250, false).orElseThrow());
  }

  @Test
  void withdrawnAndStaleUpdatesCannotDeliverPrivateOrObsoleteStatus() {
    var queue = new StatusAnnouncements(2);
    queue.observe(new UiReadingContent(List.of(entry("status", "request", 5, "ready"))), 0);
    queue.observe(new UiReadingContent(List.of(entry("status", "request", 4, "failed"))), 100);
    assertEquals(
        "ready", queue.poll(250, false).orElseThrow().announcement().orElseThrow().state());
    queue.observe(new UiReadingContent(List.of(entry("status", "request", 1, "failed"))), 400);
    assertTrue(queue.poll(1500, false).isEmpty());
    queue.observe(new UiReadingContent(List.of(entry("status", "private", 0, "ready"))), 1600);
    queue.observe(UiReadingContent.EMPTY, 1700);
    assertTrue(queue.poll(4000, false).isEmpty());
    queue.observe(new UiReadingContent(List.of(entry("status", "new", 0, "ready"))), 4100);
    queue.clear();
    assertTrue(queue.poll(5000, false).isEmpty());
  }

  @Test
  void rateLimitsAcrossRegionsAndRejectsAmbiguousOrOverBudgetOffers() {
    var queue = new StatusAnnouncements(2);
    var a = entry("a", "request-a", 0, "ready");
    var b = entry("b", "request-b", 0, "ready");
    queue.observe(new UiReadingContent(List.of(a, b)), 0);
    assertEquals(a, queue.poll(250, false).orElseThrow());
    assertTrue(queue.poll(1249, false).isEmpty());
    assertEquals(b, queue.poll(1250, false).orElseThrow());
    assertThrows(
        IllegalArgumentException.class,
        () -> queue.observe(new UiReadingContent(List.of(a, a)), 2000));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            queue.observe(
                new UiReadingContent(
                    List.of(entry("a", "request-a", 1, "failed"), b, entry("c", "c", 0, "ready"))),
                2000));
    assertTrue(
        queue.poll(10000, false).isEmpty(), "A refused offer cannot publish partial queued status");
  }
}
