package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.presentation.ui.UiStatusStamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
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

  private static List<StatusAnnouncements.Offer> offers(UiReadingContent.Entry... entries) {
    return java.util.Arrays.stream(entries)
        .map(entry -> new StatusAnnouncements.Offer(entry, UiDisclosure.OPEN))
        .toList();
  }

  private static Component request(StatusAnnouncements queue, long now) {
    var messages = new ArrayList<Component>();
    assertTrue(queue.poll(now, false).orElseThrow().deliver(messages::add));
    assertEquals(1, messages.size());
    return messages.getFirst();
  }

  private static String message(UiReadingContent.Entry entry) {
    return new UiReadingContent(List.of(entry)).narrationMessage().getString();
  }

  @Test
  void deduplicatesProgressAndCoalescesTheLatestStateWithoutInterruptingEditing() {
    var queue = new StatusAnnouncements(2);
    var running = entry("status", "request", 1, "running");
    queue.observe(offers(running), 0);
    assertTrue(queue.poll(249, false).isEmpty());
    assertTrue(queue.poll(500, true).isEmpty());
    assertEquals(message(running), request(queue, 500).getString());
    queue.observe(offers(entry("status", "request", 2, "running")), 600);
    assertTrue(
        queue.poll(1600, false).isEmpty(),
        "Ordinary same-state progress does not narrate every revision");
    queue.observe(offers(entry("status", "request", 3, "failed")), 1600);
    var completed = entry("status", "request", 4, "completed");
    queue.observe(offers(completed), 1700);
    assertTrue(queue.poll(1800, false).isEmpty());
    assertEquals(message(completed), request(queue, 1950).getString());
    queue.observe(offers(completed), 3000);
    assertTrue(queue.poll(4000, false).isEmpty());
    var replacement = entry("status", "other-request", 0, "completed");
    queue.observe(offers(replacement), 4000);
    assertEquals(message(replacement), request(queue, 4250).getString());
  }

  @Test
  void withdrawnAndStaleUpdatesCannotDeliverPrivateOrObsoleteStatus() {
    var queue = new StatusAnnouncements(2);
    queue.observe(offers(entry("status", "request", 5, "ready")), 0);
    queue.observe(offers(entry("status", "request", 4, "failed")), 100);
    assertEquals("Status ready\nRevision 5", request(queue, 250).getString());
    queue.observe(offers(entry("status", "request", 1, "failed")), 400);
    assertTrue(queue.poll(1500, false).isEmpty());
    queue.observe(offers(entry("status", "private", 0, "ready")), 1600);
    queue.observe(List.of(), 1700);
    assertTrue(queue.poll(4000, false).isEmpty());
    queue.observe(offers(entry("status", "new", 0, "ready")), 4100);
    queue.clear();
    assertTrue(queue.poll(5000, false).isEmpty());
  }

  @Test
  void rateLimitsAcrossRegionsAndRejectsAmbiguousOrOverBudgetOffers() {
    var queue = new StatusAnnouncements(2);
    var a = entry("a", "request-a", 0, "ready");
    var b = entry("b", "request-b", 0, "ready");
    queue.observe(offers(a, b), 0);
    assertEquals(message(a), request(queue, 250).getString());
    assertTrue(queue.poll(1249, false).isEmpty());
    assertEquals(message(b), request(queue, 1250).getString());
    assertThrows(IllegalArgumentException.class, () -> queue.observe(offers(a, a), 2000));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            queue.observe(
                offers(entry("a", "request-a", 1, "failed"), b, entry("c", "c", 0, "ready")),
                2000));
    assertTrue(
        queue.poll(10000, false).isEmpty(), "A refused offer cannot publish partial queued status");
  }

  @Test
  void nativeHandoffChecksItsExactAdmissionAndDoesNotConsumeASlotWhenDenied() {
    var queue = new StatusAnnouncements(2);
    var allowed = new java.util.concurrent.atomic.AtomicBoolean(true);
    var gate =
        UiDisclosure.capture(
            () -> {
              if (!allowed.get())
                throw new design.inherent.reform.owner.PolicyRefusal(
                    "test.read_denied", "Read access ended.");
            });
    var a = entry("a", "request-a", 0, "ready");
    var b = entry("b", "request-b", 0, "ready");
    queue.observe(
        List.of(
            new StatusAnnouncements.Offer(a, gate),
            new StatusAnnouncements.Offer(b, UiDisclosure.OPEN)),
        0);
    var delivery = queue.poll(250, false).orElseThrow();
    allowed.set(false);
    assertFalse(delivery.deliver(message -> fail("Denied content reached the native request")));
    assertEquals(
        message(b),
        request(queue, 250).getString(),
        "A denied request did not consume the public delivery interval");
    allowed.set(true);
    assertFalse(delivery.deliver(message -> fail("A stale delivery revived")));
  }

  @Test
  void clearingOrReobservingInvalidatesAPolledDeliveryAndANativeFailureIsNotRetried() {
    var queue = new StatusAnnouncements(2);
    var a = entry("a", "request", 0, "ready");
    queue.observe(offers(a), 0);
    var polled = queue.poll(250, false).orElseThrow();
    queue.clear();
    assertFalse(polled.deliver(message -> fail("Hidden status reached native request")));
    queue.observe(offers(a), 1000);
    polled = queue.poll(1250, false).orElseThrow();
    queue.observe(offers(entry("a", "request", 1, "failed")), 1250);
    assertFalse(polled.deliver(message -> fail("An obsolete polled offer reached native request")));
    var nativeFailure = new IllegalStateException("Native request outcome uncertain");
    var next = queue.poll(1500, false).orElseThrow();
    assertSame(
        nativeFailure,
        assertThrows(
            IllegalStateException.class,
            () ->
                next.deliver(
                    message -> {
                      throw nativeFailure;
                    })));
    assertFalse(next.deliver(message -> fail("An uncertain native request repeated")));
    queue.observe(offers(entry("a", "request", 1, "failed")), 1600);
    assertTrue(queue.poll(3000, false).isEmpty());
  }
}
