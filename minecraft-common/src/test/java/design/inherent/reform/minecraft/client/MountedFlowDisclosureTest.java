package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MountedFlowDisclosureTest {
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

  private static final class Source<T> implements UiRead<T> {
    final ViewStateKey<T> key;
    final T value;
    final AtomicBoolean allowed = new AtomicBoolean(true);
    UiDisclosure admission = capture();
    int polls;
    long revision = 1;

    private UiDisclosure capture() {
      return UiDisclosure.capture(
          () -> {
            if (!allowed.get()) throw new PolicyRefusal("test.read_denied", "Read access ended.");
          });
    }

    void readmit() {
      allowed.set(true);
      admission = capture();
      revision++;
    }

    Source(String name, ValueType<T> type, T value) {
      this.key = new ViewStateKey<>(DocumentId.parse("test:" + name), type);
      this.value = value;
    }

    public UiObservation<T> snapshot() {
      polls++;
      return new UiObservation.Available<>(key.capture(value), revision);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private static ViewSpec text(String key, String value) {
    return Views.text(key, Component.empty(), Component.literal(value));
  }

  private static void privateContentWithdraws(
      MountedUiTree tree, Source<?> source, String privateText) {
    assertTrue(tree.readingContent().narrationMessage().getString().contains(privateText));
    int polls = source.polls;
    source.allowed.set(false);
    var reading = tree.readingContent().narrationMessage().getString();
    assertFalse(
        reading.contains(privateText),
        "A current read must guard copied conditional/row content before update");
    assertTrue(reading.contains("Public sibling"), "Independent public content stays available");
    assertEquals(polls, source.polls, "Current disclosure cannot poll its source");
  }

  @Test
  void showCopiedBranchRetainsTheActualConditionAdmission() {
    var source = new Source<>("show_flag", ValueTypes.bool(), true);
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            Views.show(
                                "conditional",
                                scope.observe(source.key, source),
                                child -> text("yes", "Private selected branch"),
                                child -> text("no", "Private other branch")),
                            text("public", "Public sibling"))),
                "fixed")) {
      privateContentWithdraws(tree, source, "Private selected branch");
      tree.refresh(true);
      source.allowed.set(true);
      tree.refresh(true);
      assertFalse(
          tree.readingContent().narrationMessage().getString().contains("Private selected branch"),
          "A restored predicate is not a new admission");
      source.readmit();
      tree.refresh(true);
      assertTrue(
          tree.readingContent().narrationMessage().getString().contains("Private selected branch"),
          "A fresh admitted source can rebuild the same selected key");
    }
  }

  @Test
  void revokedSameKeyBranchRetiresItsExclusiveCapabilityBeforeReadmission() {
    var source = new Source<>("exclusive_flag", ValueTypes.bool(), true);
    var borrowed = new AtomicBoolean();
    var built = new AtomicInteger();
    var retired = new AtomicInteger();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            Views.show(
                                "conditional",
                                scope.observe(source.key, source),
                                child -> {
                                  if (!borrowed.compareAndSet(false, true))
                                    throw new IllegalStateException(
                                        "The capability is already attached");
                                  built.incrementAndGet();
                                  child.onRetire(
                                      () -> {
                                        borrowed.set(false);
                                        retired.incrementAndGet();
                                      });
                                  return text("borrowed", "Private borrowed child");
                                },
                                child -> text("other", "Other branch")),
                            text("public", "Public sibling"))),
                "fixed")) {
      tree.refresh(true);
      assertEquals(1, built.get(), "An unchanged admission retains its existing attachment");
      privateContentWithdraws(tree, source, "Private borrowed child");
      assertTrue(borrowed.get(), "Withholding content alone does not prove actual retirement");
      source.readmit();
      tree.refresh(true);
      assertTrue(tree.viewFailure().isEmpty(), () -> tree.viewFailure().toString());
      assertEquals(2, built.get());
      assertEquals(1, retired.get());
      assertTrue(borrowed.get());
      assertTrue(
          tree.readingContent().narrationMessage().getString().contains("Private borrowed child"));
    }
    assertFalse(borrowed.get());
    assertEquals(2, retired.get());
  }

  @Test
  void orderedSwitchDoesNotInspectAnUnvisitedDeniedTest() {
    var first = new Source<>("first_flag", ValueTypes.bool(), true);
    var later = new Source<>("unvisited_flag", ValueTypes.bool(), true);
    later.allowed.set(false);
    var laterBuilds = new AtomicInteger();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            Views.switchOn(
                                "choice",
                                List.of(
                                    new ViewSpec.Case(
                                        "first",
                                        scope.observe(first.key, first),
                                        child -> text("first", "First selected branch")),
                                    new ViewSpec.Case(
                                        "later",
                                        scope.observe(later.key, later),
                                        child -> {
                                          laterBuilds.incrementAndGet();
                                          return text("later", "Unvisited branch");
                                        })),
                                child -> text("fallback", "Fallback"),
                                false),
                            text("public", "Public sibling"))),
                "fixed")) {
      assertTrue(
          tree.readingContent().narrationMessage().getString().contains("First selected branch"));
      assertEquals(0, laterBuilds.get());
      assertTrue(tree.failure().isEmpty());
    }
  }

  @Test
  void anUnvisitedReadableSwitchSourceDoesNotGuardTheSelectedBranch() {
    var first = new Source<>("selected_first_flag", ValueTypes.bool(), true);
    var later = new Source<>("unused_readable_flag", ValueTypes.bool(), true);
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.switchOn(
                        "choice",
                        List.of(
                            new ViewSpec.Case(
                                "first",
                                scope.observe(first.key, first),
                                child -> text("first", "First selected branch")),
                            new ViewSpec.Case(
                                "later",
                                scope.observe(later.key, later),
                                child -> {
                                  throw new AssertionError("Unvisited factory");
                                })),
                        child -> text("fallback", "Fallback"),
                        false),
                "fixed")) {
      assertTrue(
          tree.readingContent().narrationMessage().getString().contains("First selected branch"));
      int polls = first.polls + later.polls;
      later.allowed.set(false);
      assertTrue(
          tree.readingContent().narrationMessage().getString().contains("First selected branch"),
          "An unvisited source must not become a global admission gate");
      assertEquals(polls, first.polls + later.polls);
    }
  }

  @Test
  void selectedSwitchBranchRetainsEveryEvaluatedFalsePrefix() {
    var first = new Source<>("false_prefix", ValueTypes.bool(), false);
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var yes =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:public_yes"), ValueTypes.bool()),
                          true);
                  return Views.column(
                      "all",
                      List.of(
                          Views.switchOn(
                              "choice",
                              List.of(
                                  new ViewSpec.Case(
                                      "first",
                                      scope.observe(first.key, first),
                                      child -> text("first", "First")),
                                  new ViewSpec.Case(
                                      "second",
                                      yes,
                                      child -> text("second", "Private prefix-selected branch"))),
                              child -> text("fallback", "Fallback"),
                              false),
                          text("public", "Public sibling")));
                },
                "fixed")) {
      privateContentWithdraws(tree, first, "Private prefix-selected branch");
    }
  }

  @Test
  void keyedLiteralCopiesRetainTheAdmittedVector() {
    var source =
        new Source<>(
            "private_items",
            ValueTypes.list(ValueTypes.text(64), 4),
            List.of("Private row a", "Private row b"));
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            Views.forEach(
                                "rows",
                                scope.observe(source.key, source),
                                ValueTypes.text(64),
                                4,
                                value -> value,
                                (child, key, item, index) ->
                                    text("literal", item.snapshot().value())),
                            text("public", "Public sibling"))),
                "fixed")) {
      privateContentWithdraws(tree, source, "Private row a");
      tree.refresh(true);
      source.allowed.set(true);
      tree.refresh(true);
      assertFalse(tree.readingContent().narrationMessage().getString().contains("Private row a"));
      source.readmit();
      tree.refresh(true);
      assertTrue(tree.readingContent().narrationMessage().getString().contains("Private row a"));
    }
  }

  @Test
  void failedRowKeyAndCauseRemainGuardedAfterPartialRetirement() {
    var source =
        new Source<>(
            "failed_private_items",
            ValueTypes.list(ValueTypes.text(64), 4),
            List.of("Private key"));
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.forEach(
                        "rows",
                        scope.observe(source.key, source),
                        ValueTypes.text(64),
                        4,
                        value -> value,
                        (child, key, item, index) -> {
                          throw new IllegalArgumentException(
                              "Failure for " + item.snapshot().value());
                        }),
                "fixed")) {
      var packet = tree.rowFailures().getFirst();
      assertEquals("Private key", packet.rowKey());
      assertTrue(packet.cause().orElseThrow().getMessage().contains("Private key"));
      int polls = source.polls;
      source.allowed.set(false);
      assertThrows(PolicyRefusal.class, packet::cause);
      assertThrows(PolicyRefusal.class, packet::rowKey);
      assertThrows(PolicyRefusal.class, packet::report);
      assertTrue(
          tree.rowFailures().isEmpty(),
          "Current enumeration cannot expose a private failed-row count");
      assertEquals(polls, source.polls);
      tree.refresh(true);
      source.allowed.set(true);
      assertThrows(PolicyRefusal.class, packet::cause);
      source.readmit();
      tree.refresh(true);
      assertTrue(
          tree.rowFailures().getFirst().cause().orElseThrow().getMessage().contains("Private key"));
      assertThrows(
          PolicyRefusal.class,
          packet::cause,
          "Fresh current failure cannot upgrade a retained old packet");
    }
  }

  @Test
  void failedKeyProjectionKeepsItsViewFailurePacketAndReadingGuarded() {
    var source =
        new Source<>(
            "failed_key_items",
            ValueTypes.list(ValueTypes.text(64), 4),
            List.of("Private key payload"));
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            Views.forEach(
                                "rows",
                                scope.observe(source.key, source),
                                ValueTypes.text(64),
                                4,
                                value -> {
                                  throw new PolicyRefusal("test.key_failed", "Cannot key " + value);
                                },
                                (child, key, item, index) -> text("row", "Unused")),
                            text("public", "Public sibling"))),
                "fixed")) {
      tree.snapshot();
      var packet = tree.viewFailure().orElseThrow();
      assertTrue(packet.cause().getMessage().contains("Private key payload"));
      int polls = source.polls;
      source.allowed.set(false);
      assertThrows(PolicyRefusal.class, packet::cause);
      assertThrows(PolicyRefusal.class, packet::report);
      var reading = tree.readingContent().narrationMessage().getString();
      assertFalse(reading.contains("Private key payload"));
      assertTrue(reading.contains("Public sibling"));
      assertEquals(polls, source.polls);
    }
  }

  @Test
  void failedDisclosureKeepsPrivateFeedbackGuardedAndItsPublicTriggerAvailable() {
    var source = new Source<>("disclosure_private", ValueTypes.text(64), "Private detail");
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var expanded =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:open_private_detail"), ValueTypes.bool()),
                          true);
                  var read = scope.observe(source.key, source);
                  return Views.column(
                      "all",
                      List.of(
                          Views.disclosure(
                              "details",
                              UiBindings.local(expanded),
                              DisclosureParts.retained(
                                  UiText.of(Component.literal("Public details trigger")),
                                  UiText.of(Component.empty()),
                                  UiText.of(Component.empty()),
                                  child ->
                                      Views.text(
                                          "failed",
                                          UiText.of(Component.empty()),
                                          UiText.from(
                                              read,
                                              value -> {
                                                throw new PolicyRefusal(
                                                    "test.private_problem", "Failed for " + value);
                                              })))),
                          text("public", "Public sibling")));
                },
                "fixed")) {
      var packet = tree.disclosureFailures().getFirst();
      assertTrue(packet.report().issues().getFirst().fallback().contains("Private detail"));
      int polls = source.polls;
      source.allowed.set(false);
      assertThrows(PolicyRefusal.class, packet::cause);
      assertThrows(PolicyRefusal.class, packet::report);
      var reading = tree.readingContent().narrationMessage().getString();
      assertFalse(reading.contains("Private detail"));
      assertTrue(reading.contains("Public sibling"));
      var trigger =
          tree.snapshot().stream()
              .filter(row -> row.kind() == MountedUiTree.Kind.DISCLOSURE)
              .toList();
      assertEquals(
          1,
          trigger.size(),
          "Native action semantics are intentionally separate from cached reading text");
      assertTrue(trigger.getFirst().label().getString().contains("Public details trigger"));
      assertTrue(trigger.getFirst().availability().available());
      assertTrue(trigger.getFirst().disclosure().allowed());
      assertEquals(polls, source.polls);
    }
  }
}
