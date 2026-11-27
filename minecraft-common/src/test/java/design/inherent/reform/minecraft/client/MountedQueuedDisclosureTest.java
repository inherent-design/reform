package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MountedQueuedDisclosureTest {
  private static final class Source implements UiRead<String> {
    final AtomicBoolean allowed = new AtomicBoolean(true);
    final ViewStateKey<String> key;
    final UiDisclosure admission =
        UiDisclosure.capture(
            () -> {
              if (!allowed.get()) throw new PolicyRefusal("test.read_denied", "Read access ended.");
            });
    final String value;
    int polls;

    Source(String name) {
      key = new ViewStateKey<>(DocumentId.parse("test:queued_" + name), ValueTypes.text(128));
      value = "Private " + name;
    }

    public UiObservation<String> snapshot() {
      polls++;
      return new UiObservation.Available<>(key.capture(value), 1);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private static OwnerContext owner() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (Thread.currentThread() != thread)
            throw new IllegalStateException("Owner thread required");
        },
        OwnerContext.Limits.STANDARD);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static MountedUiTree statusTree(
      OwnerContext owner, Source source, boolean publicSibling) {
    return MountedUiTree.open(
        ClientViewContext.borrow(owner),
        UiLimits.STANDARD,
        (scope, ignored) -> {
          var read = scope.observe(source.key, source);
          var stamp =
              scope.derive(
                  UiStatusStamp.key(DocumentId.parse("test:queued_stamp")),
                  List.of(read),
                  inputs -> new UiStatusStamp("test:request", 1, "ready"));
          var privateStatus =
              Views.liveStatus(
                  "private",
                  stamp,
                  UiText.from(read, Component::literal),
                  UiText.of(Component.empty()));
          if (!publicSibling) return privateStatus;
          var publicStamp =
              scope.derive(
                  UiStatusStamp.key(DocumentId.parse("test:public_stamp")),
                  List.of(),
                  inputs -> new UiStatusStamp("test:public", 1, "ready"));
          return Views.column(
              "all",
              List.of(
                  privateStatus,
                  Views.liveStatus(
                      "public",
                      publicStamp,
                      UiText.of(text("Public status")),
                      UiText.of(Component.empty()))));
        },
        "fixed");
  }

  private static void observe(StatusAnnouncements queue, MountedUiTree tree, long now) {
    queue.observe(tree.announcementOffers(), now);
  }

  @Test
  void queuedStatusCannotOutliveItsCapturedReadAdmission() {
    var source = new Source("status");
    try (var owner = owner();
        var tree = statusTree(owner, source, false)) {
      var queue = new StatusAnnouncements(2);
      observe(queue, tree, 0);
      int polls = source.polls;
      source.allowed.set(false);
      assertTrue(
          queue.poll(250, false).isEmpty(),
          "A settled queued status needs its original current admission even without another observe");
      assertEquals(polls, source.polls, "Delivery cannot poll a source");
      source.allowed.set(true);
      assertTrue(
          queue.poll(1250, false).isEmpty(), "Restoring a predicate cannot revive the old status");
    }
  }

  @Test
  void deniedPendingStatusDoesNotConsumeTheIndependentRegionsDeliverySlot() {
    var source = new Source("first");
    try (var owner = owner();
        var tree = statusTree(owner, source, true)) {
      var queue = new StatusAnnouncements(2);
      observe(queue, tree, 0);
      int polls = source.polls;
      source.allowed.set(false);
      var messages = new java.util.ArrayList<Component>();
      assertTrue(queue.poll(250, false).orElseThrow().deliver(messages::add));
      assertEquals("Public status", messages.getFirst().getString());
      assertEquals(polls, source.polls);
    }
  }

  @Test
  void queuedStatusCannotOutliveTheActualMountedScope() {
    var source = new Source("closed");
    try (var owner = owner()) {
      var tree = statusTree(owner, source, false);
      var queue = new StatusAnnouncements(2);
      observe(queue, tree, 0);
      tree.close();
      assertTrue(
          queue.poll(250, false).isEmpty(),
          "The queue cannot borrow a still-readable foreign source after its owned UI scope closes");
    }
  }

  @Test
  void reentrantPacketCannotBorrowALaterSuppressedCausesAdmission() {
    var a = new Source("cleanup_a");
    var b = new Source("cleanup_b");
    var first = new IllegalStateException("Private cleanup a");
    var second = new IllegalStateException("Private cleanup b");
    var current = new AtomicReference<MountedUiTree>();
    var retained = new AtomicReference<UiViewFailure>();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var ra = scope.observe(a.key, a);
                  var rb = scope.observe(b.key, b);
                  return Views.column(
                      "all",
                      List.of(
                          Views.section(
                              "a",
                              UiText.from(ra, Component::literal),
                              List.of(
                                  Views.managed(
                                      "interest",
                                      new UiMountLifecycle() {
                                        public void update() {}

                                        public void suspend() {
                                          throw first;
                                        }
                                      },
                                      Views.text(
                                          "body", Component.empty(), text("First interest"))))),
                          Views.section(
                              "b",
                              UiText.from(rb, Component::literal),
                              List.of(
                                  Views.managed(
                                      "interest",
                                      new UiMountLifecycle() {
                                        public void update() {}

                                        public void suspend() {
                                          retained.set(current.get().viewFailure().orElseThrow());
                                          throw second;
                                        }
                                      },
                                      Views.text(
                                          "body", Component.empty(), text("Second interest")))))));
                },
                "fixed")) {
      current.set(tree);
      tree.snapshot().stream()
          .filter(row -> row.kind() == MountedUiTree.Kind.OPEN)
          .map(MountedUiTree.Row::node)
          .forEach(MountedUiTree.Node::beforeObserve);
      assertSame(first, assertThrows(IllegalStateException.class, tree::hide));
      var early = retained.get();
      assertNotNull(
          early, "A later cleanup actually retained a packet before joining the aggregate");
      assertTrue(List.of(first.getSuppressed()).contains(second));
      var latest = tree.viewFailure().orElseThrow();
      assertSame(first, latest.cause(), "A completed admitted aggregate remains useful");
      int polls = a.polls + b.polls;
      b.allowed.set(false);
      assertThrows(
          PolicyRefusal.class,
          early::cause,
          "A prior packet cannot expose a newly attached private cause through the same mutable Throwable");
      assertThrows(PolicyRefusal.class, early::report);
      assertThrows(PolicyRefusal.class, latest::cause);
      assertEquals(polls, a.polls + b.polls);
      assertEquals("ui.cleanup_failed", early.summary().issues().getFirst().code());
      b.allowed.set(true);
      assertThrows(PolicyRefusal.class, early::cause);
    }
  }
}
