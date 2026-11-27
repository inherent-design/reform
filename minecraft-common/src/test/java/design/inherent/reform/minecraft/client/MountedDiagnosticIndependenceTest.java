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
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MountedDiagnosticIndependenceTest {
  private static final class Source implements UiRead<List<String>> {
    final ViewStateKey<List<String>> key;
    final AtomicBoolean allowed = new AtomicBoolean(true);
    final UiDisclosure admission =
        UiDisclosure.capture(
            () -> {
              if (!allowed.get()) throw new PolicyRefusal("test.read_denied", "Read access ended.");
            });
    List<String> values;
    long revision = 1;
    int polls;

    Source(String name) {
      key =
          new ViewStateKey<>(
              DocumentId.parse("test:independent_" + name),
              ValueTypes.list(ValueTypes.text(64), 2));
      values = List.of("Private " + name + " failed");
    }

    public UiObservation<List<String>> snapshot() {
      polls++;
      return new UiObservation.Available<>(key.capture(values), revision);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private static ViewSpec list(UiScope scope, String key, Source source) {
    return Views.forEach(
        key,
        scope.observe(source.key, source),
        ValueTypes.text(64),
        2,
        value -> {
          if (value.endsWith("failed"))
            throw new PolicyRefusal("test.key_failed", "Cannot identify " + value);
          return value;
        },
        (child, id, item, index) ->
            Views.text("body", Component.empty(), Component.literal(item.snapshot().value())));
  }

  @Test
  void anotherCurrentCollectionFailureDoesNotGateAnAuthorizedRetainedCause() {
    var thread = Thread.currentThread();
    var a = new Source("a");
    var b = new Source("b");
    try (var owner =
            new OwnerContext(
                Runnable::run,
                Runnable::run,
                () -> {
                  if (Thread.currentThread() != thread)
                    throw new IllegalStateException("Owner thread required");
                },
                OwnerContext.Limits.STANDARD);
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column("all", List.of(list(scope, "a", a), list(scope, "b", b))),
                "fixed")) {
      var first = tree.viewFailure().orElseThrow();
      assertTrue(first.cause().getMessage().contains("Private a failed"));
      // Repair only A's list; its original READ authority remains admitted for retained
      // diagnostics.
      a.values = List.of("Private a repaired");
      a.revision++;
      tree.refresh(true);
      var second = tree.viewFailure().orElseThrow();
      assertTrue(second.cause().getMessage().contains("Private b failed"));
      int polls = a.polls + b.polls;
      assertTrue(
          first.cause().getMessage().contains("Private a failed"),
          "An unrelated current error cannot replace this retained packet's actual source admission");
      a.allowed.set(false);
      assertThrows(PolicyRefusal.class, first::cause);
      assertTrue(
          second.cause().getMessage().contains("Private b failed"),
          "Independent B remains readable");
      assertEquals(polls, a.polls + b.polls);
    }
  }

  @Test
  void anUnrelatedCleanupAggregateDoesNotGateAnUnchangedEarlierCause() {
    var thread = Thread.currentThread();
    var a = new Source("retained_a");
    var b = new Source("cleanup_b");
    var cleanup = new IllegalStateException("Private cleanup b");
    try (var owner =
            new OwnerContext(
                Runnable::run,
                Runnable::run,
                () -> {
                  if (Thread.currentThread() != thread)
                    throw new IllegalStateException("Owner thread required");
                },
                OwnerContext.Limits.STANDARD);
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var read = scope.observe(b.key, b);
                  return Views.column(
                      "all",
                      List.of(
                          list(scope, "a", a),
                          Views.section(
                              "b",
                              UiText.from(read, values -> Component.literal(values.getFirst())),
                              List.of(
                                  Views.managed(
                                      "interest",
                                      new UiMountLifecycle() {
                                        public void update() {}

                                        public void suspend() {
                                          throw cleanup;
                                        }
                                      },
                                      Views.text(
                                          "body",
                                          Component.empty(),
                                          Component.literal("Managed B")))))));
                },
                "fixed")) {
      var first = tree.viewFailure().orElseThrow();
      var original = first.cause();
      assertTrue(original.getMessage().contains("Private retained_a failed"));
      tree.snapshot().stream()
          .filter(row -> row.kind() == MountedUiTree.Kind.OPEN)
          .map(MountedUiTree.Row::node)
          .forEach(MountedUiTree.Node::beforeObserve);
      assertSame(cleanup, assertThrows(IllegalStateException.class, tree::hide));
      var latest = tree.viewFailure().orElseThrow();
      assertSame(cleanup, latest.cause());
      assertSame(
          original,
          first.cause(),
          "A different primary aggregate did not mutate or gain authority over this cause");
      assertEquals(0, original.getSuppressed().length);
      int polls = a.polls + b.polls;
      b.allowed.set(false);
      assertThrows(PolicyRefusal.class, latest::cause);
      assertSame(original, first.cause(), "Denied cleanup B cannot gate retained cause A");
      a.allowed.set(false);
      assertThrows(PolicyRefusal.class, first::cause);
      assertEquals(polls, a.polls + b.polls);
    }
  }
}
