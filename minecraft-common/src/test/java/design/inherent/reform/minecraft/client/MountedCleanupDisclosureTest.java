package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MountedCleanupDisclosureTest {
  private static final class Source implements UiRead<String> {
    final AtomicBoolean readable = new AtomicBoolean(true);
    final AtomicInteger checks = new AtomicInteger();
    final ViewStateKey<String> key;
    final UiDisclosure admission;
    final String value;
    int polls;

    Source(String name, int guards, int maximum) {
      value = "Private " + name;
      key = new ViewStateKey<>(DocumentId.parse("test:cleanup_" + name), ValueTypes.text(128));
      var checks = new ArrayList<UiDisclosure>();
      for (int i = 0; i < guards; i++)
        checks.add(
            UiDisclosure.capture(
                () -> {
                  this.checks.incrementAndGet();
                  if (!readable.get())
                    throw new PolicyRefusal("test.read_denied", "Read access ended.");
                }));
      admission = UiDisclosure.all(checks, maximum);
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

  private enum Trigger {
    HIDE,
    ROWS,
    BEFORE_RECONCILE,
    KEYED_HIDE
  }

  @Test
  void simultaneousReadWithdrawalsRetainEveryFailedCleanupAdmission() {
    aggregate(Trigger.ROWS, 0, false);
  }

  @Test
  void firstSourceStillGuardsAnInitiallyReadableHiddenCleanupAggregate() {
    aggregate(Trigger.HIDE, 0, false);
  }

  @Test
  void suppressedSourceStillGuardsAnInitiallyReadableHiddenCleanupAggregate() {
    aggregate(Trigger.HIDE, 1, false);
  }

  @Test
  void aggregateMetadataBudgetRefusalDoesNotSkipCleanupOrExposeCauses() {
    aggregate(Trigger.HIDE, 0, true);
  }

  @Test
  void anEarlyFailedWithdrawalCannotSkipAnUnvisitedSibling() {
    aggregate(Trigger.BEFORE_RECONCILE, 0, false);
  }

  @Test
  void keyedRowCleanupParticipatesInHideAndFailureAdmission() {
    aggregate(Trigger.KEYED_HIDE, 1, false);
  }

  private void aggregate(Trigger trigger, int revoked, boolean smallBudget) {
    var limits = smallBudget ? new UiLimits(32, 16, 16, 16, 4, 64, 65536) : UiLimits.STANDARD;
    var a = new Source("a", smallBudget ? 30 : 1, 52);
    var b = new Source("b", smallBudget ? 30 : 1, 52);
    var sources = List.of(a, b);
    var failures =
        List.of(
            new IllegalStateException("Cleanup A: Private a"),
            new IllegalStateException("Cleanup B: Private b"));
    var publicFailure = new IllegalArgumentException("Independent projection failed");
    var step = new AtomicReference<UiLocal<Integer>>();
    int[] updates = new int[2], closes = new int[2];
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                limits,
                (scope, ignored) -> {
                  step.set(
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:cleanup_step"), ValueTypes.integer(0, 1)),
                          0));
                  var children = new ArrayList<ViewSpec>();
                  children.add(
                      Views.text(
                          "transition",
                          UiText.of(Component.empty()),
                          UiText.from(
                              step.get(),
                              value -> {
                                // Controlled cached-authority injection, not a source operation.
                                if (value == 1)
                                  sources.forEach(source -> source.readable.set(false));
                                return text("Independent context");
                              })));
                  var sections = new ArrayList<ViewSpec>();
                  for (int i = 0; i < sources.size(); i++) {
                    int index = i;
                    var source = sources.get(i);
                    var read = scope.observe(source.key, source);
                    sections.add(
                        Views.section(
                            "section" + i,
                            UiText.from(read, Component::literal),
                            List.of(
                                Views.managed(
                                    "interest",
                                    new UiMountLifecycle() {
                                      public void update() {
                                        updates[index]++;
                                      }

                                      public void suspend() {
                                        closes[index]++;
                                        throw failures.get(index);
                                      }
                                    },
                                    Views.text("body", text("Interest"), Component.empty())))));
                  }
                  if (trigger == Trigger.KEYED_HIDE) {
                    var items =
                        scope.local(
                            new ViewStateKey<>(
                                DocumentId.parse("test:cleanup_items"),
                                ValueTypes.list(ValueTypes.text(8), 2)),
                            List.of("a", "b"));
                    children.add(
                        Views.forEach(
                            "keyed",
                            items,
                            ValueTypes.text(8),
                            2,
                            value -> value,
                            (child, key, item, index) -> sections.get(key.equals("a") ? 0 : 1)));
                  } else children.addAll(sections);
                  children.add(
                      Views.text(
                          "public",
                          UiText.of(Component.empty()),
                          UiText.from(
                              step.get(),
                              value -> {
                                if (value == 1) throw publicFailure;
                                return text("Public ready");
                              })));
                  return Views.column("all", children);
                },
                "fixed")) {
      tree.snapshot().stream()
          .filter(row -> row.kind() == MountedUiTree.Kind.OPEN)
          .map(MountedUiTree.Row::node)
          .forEach(MountedUiTree.Node::beforeObserve);
      assertArrayEquals(new int[] {1, 1}, updates);
      if (trigger == Trigger.ROWS) {
        step.get().replace(1);
        tree.refresh(false);
      } else if (trigger == Trigger.BEFORE_RECONCILE) {
        sources.forEach(source -> source.readable.set(false));
        tree.refresh(true);
      } else assertSame(failures.getFirst(), assertThrows(IllegalStateException.class, tree::hide));
      assertArrayEquals(new int[] {1, 1}, closes, "Every failed release is attempted exactly once");
      assertTrue(Arrays.asList(failures.getFirst().getSuppressed()).contains(failures.get(1)));
      var diagnostic = tree.viewFailure().orElseThrow();
      assertEquals("ui.cleanup_failed", diagnostic.summary().issues().getFirst().code());
      if ((trigger == Trigger.HIDE || trigger == Trigger.KEYED_HIDE) && !smallBudget) {
        assertSame(failures.getFirst(), diagnostic.cause(), "An admitted failure stays useful");
        sources.get(revoked).readable.set(false);
      }
      int polls = a.polls + b.polls, checks = a.checks.get() + b.checks.get();
      assertFalse(
          diagnostic.disclosure().allowed(),
          "The retained aggregate must keep both original and suppressed source guards");
      if (smallBudget) {
        assertEquals(
            "ui.budget_exceeded",
            diagnostic.disclosure().refusal().orElseThrow().report().issues().getFirst().code());
        assertEquals(
            checks, a.checks.get() + b.checks.get(), "Denied metadata cannot call source guards");
      }
      assertThrows(PolicyRefusal.class, diagnostic::cause);
      assertThrows(PolicyRefusal.class, diagnostic::report);
      assertEquals(polls, a.polls + b.polls, "Diagnostic access cannot poll sources");
      sources.forEach(source -> source.readable.set(true));
      for (int i = 0; i < 3; i++) {
        tree.refresh(true);
        var later = tree.viewFailure().orElseThrow();
        assertFalse(later.disclosure().allowed());
        assertThrows(PolicyRefusal.class, later::cause);
      }
      assertArrayEquals(new int[] {1, 1}, closes);
      assertArrayEquals(new int[] {1, 1}, updates);
    }
  }

  @Test
  void cleanupErrorsRetainTheActualMountedContributionAdmission() {
    var source = new Source("fatal_cleanup", 1, 52);
    var failure = new AssertionError("Private cleanup error");
    var updates = new AtomicInteger();
    var closes = new AtomicInteger();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var read = scope.observe(source.key, source);
                  return Views.section(
                      "private",
                      UiText.from(read, Component::literal),
                      List.of(
                          Views.managed(
                              "interest",
                              new UiMountLifecycle() {
                                public void update() {
                                  updates.incrementAndGet();
                                }

                                public void suspend() {
                                  closes.incrementAndGet();
                                  throw failure;
                                }
                              },
                              Views.text("body", text("Interest"), Component.empty()))));
                },
                "fixed")) {
      tree.snapshot().getFirst().node().beforeObserve();
      assertSame(failure, assertThrows(AssertionError.class, tree::hide));
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
      source.readable.set(false);
      assertThrows(PolicyRefusal.class, tree.viewFailure().orElseThrow()::cause);
      assertSame(failure, assertThrows(AssertionError.class, () -> tree.refresh(true)));
      assertThrows(PolicyRefusal.class, tree.viewFailure().orElseThrow()::cause);
      assertEquals(1, updates.get());
      assertEquals(1, closes.get());
    }
  }

  @Test
  void aPublicProjectionFailureDoesNotAcquireAnUnrelatedPrivateGuard() {
    var source = new Source("unrelated", 1, 52);
    var state = new AtomicReference<UiLocal<Integer>>();
    var failure = new IllegalArgumentException("Public projection failed");
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var read = scope.observe(source.key, source);
                  state.set(
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:public_step"), ValueTypes.integer(0, 1)),
                          0));
                  return Views.column(
                      "all",
                      List.of(
                          Views.text(
                              "private",
                              UiText.of(Component.empty()),
                              UiText.from(read, Component::literal)),
                          Views.text(
                              "public",
                              UiText.of(Component.empty()),
                              UiText.from(
                                  state.get(),
                                  value -> {
                                    if (value == 1) throw failure;
                                    return text("Public ready");
                                  }))));
                },
                "fixed")) {
      state.get().replace(1);
      tree.refresh(false);
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
      source.readable.set(false);
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
      tree.refresh(true);
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
    }
  }

  @Test
  void aPublicCleanupFailureDoesNotAcquireAnUnrelatedPrivateGuard() {
    var source = new Source("healthy_sibling", 1, 52);
    var failure = new IllegalArgumentException("Public cleanup failed");
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var read = scope.observe(source.key, source);
                  return Views.column(
                      "all",
                      List.of(
                          Views.text(
                              "private",
                              UiText.of(Component.empty()),
                              UiText.from(read, Component::literal)),
                          Views.section(
                              "public",
                              UiText.of(text("Public context")),
                              List.of(
                                  Views.managed(
                                      "interest",
                                      new UiMountLifecycle() {
                                        public void update() {}

                                        public void suspend() {
                                          throw failure;
                                        }
                                      },
                                      Views.text(
                                          "body", text("Public interest"), Component.empty()))))));
                },
                "fixed")) {
      tree.snapshot().stream()
          .filter(row -> row.kind() == MountedUiTree.Kind.OPEN)
          .findFirst()
          .orElseThrow()
          .node()
          .beforeObserve();
      assertSame(failure, assertThrows(IllegalArgumentException.class, tree::hide));
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
      source.readable.set(false);
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
      tree.refresh(true);
      assertSame(failure, tree.viewFailure().orElseThrow().cause());
    }
  }
}
