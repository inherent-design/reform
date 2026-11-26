package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.LoadingParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.operation.OperationSnapshot;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual mounted lifecycle and cached projection under each game classpath, not native paint. */
class LoadingViewTest {
  @Test
  void privateResultReadDoesNotOccupyTheAuthorsLocalStateNamespace() {
    try (var owner = host()) {
      var resultKey = key();
      var current =
          operation(
              UUID.randomUUID(),
              owner.id(),
              OperationSnapshot.State.COMPLETED,
              Optional.of("Value"));
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.loading(
                      "loading",
                      UiOperations.observe(
                          scope,
                          DocumentId.parse("example:private_read"),
                          resultKey,
                          () -> current,
                          Optional::empty,
                          () -> {}),
                      resultKey,
                      LoadingParts.standard(
                          (child, value) -> {
                            var authored =
                                child.local(
                                    new design.inherent.reform.presentation.ViewStateKey<>(
                                        resultKey.id(),
                                        design.inherent.reform.value.ValueTypes.bool()),
                                    true);
                            return Views.text(
                                "value",
                                UiText.from(authored, local -> Component.literal("Local " + local)),
                                UiText.from(value, Component::literal));
                          }),
                      UiAsyncState.PreviousPolicy.HIDE),
              "fixed")) {
        var value =
            tree.snapshot().stream()
                .filter(row -> row.label().getString().equals("Local true"))
                .findFirst()
                .orElseThrow();
        assertEquals("Value", value.body().getString());
        assertTrue(
            tree.readingContent().entries().stream()
                .anyMatch(
                    entry ->
                        entry.title().equals("Result available")
                            && entry.announcement().orElseThrow().state().equals("COMPLETED")));
      }
    }
  }

  private static OwnerContext host() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (thread != Thread.currentThread())
            throw new IllegalStateException("Owner thread required");
        },
        OwnerContext.Limits.STANDARD);
  }

  private static UiReadKey<String> key() {
    return new UiReadKey<>(
        DocumentId.parse("example:result"),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        4096,
        value -> 2L * value.length());
  }

  private static OperationSnapshot<String> operation(
      UUID id, UUID context, OperationSnapshot.State phase, Optional<String> result) {
    return new OperationSnapshot<>(
        id,
        DocumentId.parse("example:load"),
        context,
        Optional.empty(),
        1,
        phase,
        true,
        phase == OperationSnapshot.State.CANCELLATION_REQUESTED,
        OperationSnapshot.Progress.QUEUED,
        result,
        phase == OperationSnapshot.State.FAILED
            ? new PolicyRefusal("example.failed", "Source failed.").report()
            : ValidationReport.VALID);
  }

  @Test
  void previousResultRetainsItsScopeButAlwaysLosesInteractiveCurrentness() {
    try (var owner = host()) {
      var current =
          new AtomicReference<>(
              operation(
                  UUID.randomUUID(), owner.id(), OperationSnapshot.State.QUEUED, Optional.empty()));
      var previous = new AtomicReference<Optional<OperationSnapshot<String>>>(Optional.empty());
      var builds = new AtomicInteger();
      var closes = new AtomicInteger();
      var effects = new AtomicInteger();
      var values = new java.util.ArrayList<UiRead<String>>();
      var resultKey = key();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var read =
                    UiOperations.observe(
                        scope,
                        DocumentId.parse("example:async"),
                        resultKey,
                        current::get,
                        previous::get,
                        () -> {});
                return Views.loading(
                    "loading",
                    read,
                    resultKey,
                    LoadingParts.standard(
                        (child, value) -> {
                          builds.incrementAndGet();
                          child.onRetire(closes::incrementAndGet);
                          values.add(value);
                          return Views.action(
                              "use",
                              UiText.from(value, text -> Component.literal("Use " + text)),
                              UiText.of(Component.empty()),
                              new UiCommand<>() {
                                public UiAvailability availability() {
                                  return UiAvailability.READY;
                                }

                                public UiActionResult invoke(Void ignored) {
                                  effects.incrementAndGet();
                                  return new UiActionResult.Applied();
                                }
                              });
                        }),
                    UiAsyncState.PreviousPolicy.SHOW_STALE);
              },
              "fixed")) {
        assertEquals(0, builds.get());
        assertEquals("Waiting to start", tree.snapshot().getFirst().label().getString());
        var first =
            operation(
                current.get().id(),
                owner.id(),
                OperationSnapshot.State.COMPLETED,
                Optional.of("Saved; application failed"));
        current.set(first);
        tree.refresh(false);
        var ready =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        assertTrue(ready.availability().available());
        assertEquals(1, builds.get());
        previous.set(Optional.of(first));
        var secondId = UUID.randomUUID();
        for (var phase :
            List.of(
                OperationSnapshot.State.RUNNING,
                OperationSnapshot.State.CANCELLATION_REQUESTED,
                OperationSnapshot.State.FAILED,
                OperationSnapshot.State.CANCELLED)) {
          current.set(operation(secondId, owner.id(), phase, Optional.empty()));
          tree.refresh(false);
          var stale = tree.snapshot().getLast();
          assertSame(ready.node(), stale.node());
          assertFalse(stale.availability().available());
          assertEquals(
              "ui.loading_stale", stale.availability().report().issues().getFirst().code());
          assertTrue(
              tree.snapshot().stream()
                  .anyMatch(
                      row -> row.label().getString().contains("Previous result (not current)")));
          assertEquals(1, builds.get());
          assertEquals(0, closes.get());
        }
        current.set(
            operation(
                secondId,
                owner.id(),
                OperationSnapshot.State.COMPLETED,
                Optional.of("Saved; application failed")));
        tree.refresh(false);
        assertEquals(
            2,
            builds.get(),
            "A different result identity requires fresh action closures, even with equal values");
        assertEquals(1, closes.get());
        assertThrows(PolicyRefusal.class, values.getFirst()::snapshot);
        assertTrue(
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow()
                .availability()
                .available());
        assertEquals(
            0, effects.get(), "Projection and status changes cannot execute result actions");
      }
      assertEquals(2, closes.get());
    }
  }

  @Test
  void hidePolicyDropsPreviousBranchAndReadLossNeverOffersStalePrivateData() {
    for (var policy : UiAsyncState.PreviousPolicy.values()) {
      try (var owner = host()) {
        var allowed = new AtomicBoolean(true);
        var first =
            operation(
                UUID.randomUUID(),
                owner.id(),
                OperationSnapshot.State.COMPLETED,
                Optional.of("Private result"));
        var current = new AtomicReference<>(first);
        var previous = new AtomicReference<Optional<OperationSnapshot<String>>>(Optional.empty());
        var builds = new AtomicInteger();
        var closes = new AtomicInteger();
        var resultKey = key();
        try (var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  var read =
                      UiOperations.observe(
                          scope,
                          DocumentId.parse("example:private_async"),
                          resultKey,
                          current::get,
                          previous::get,
                          () -> {
                            if (!allowed.get())
                              throw new PolicyRefusal("example.denied", "Read access ended.");
                          });
                  return Views.loading(
                      "loading",
                      read,
                      resultKey,
                      LoadingParts.standard(
                          (child, value) -> {
                            builds.incrementAndGet();
                            child.onRetire(closes::incrementAndGet);
                            return Views.text(
                                "value",
                                UiText.of(Component.empty()),
                                UiText.from(value, Component::literal));
                          }),
                      policy);
                },
                "fixed")) {
          previous.set(Optional.of(first));
          current.set(
              operation(
                  UUID.randomUUID(),
                  owner.id(),
                  OperationSnapshot.State.RUNNING,
                  Optional.empty()));
          tree.refresh(false);
          assertEquals(policy == UiAsyncState.PreviousPolicy.HIDE ? 1 : 0, closes.get());
          assertEquals(
              policy == UiAsyncState.PreviousPolicy.SHOW_STALE,
              tree.snapshot().stream()
                  .anyMatch(row -> row.body().getString().contains("Private result")));
          allowed.set(false);
          tree.refresh(false);
          assertTrue(
              tree.snapshot().isEmpty(),
              "READ loss clears both current and explicitly retained content");
          allowed.set(true);
          tree.refresh(false);
          assertFalse(tree.snapshot().isEmpty());
          assertEquals(1, builds.get());
        }
      }
    }
  }

  @Test
  void loadingRequiresTheExactResultContractAndDoesNotHideFailedChildCleanup() {
    try (var owner = host()) {
      var current =
          new AtomicReference<>(
              operation(
                  UUID.randomUUID(),
                  owner.id(),
                  OperationSnapshot.State.COMPLETED,
                  Optional.of("Result")));
      var firstKey = key();
      assertThrows(
          PolicyRefusal.class,
          () ->
              MountedUiTree.open(
                  ClientViewContext.borrow(owner),
                  UiLimits.STANDARD,
                  (scope, props) ->
                      Views.loading(
                          "loading",
                          UiOperations.observe(
                              scope,
                              DocumentId.parse("example:mismatch"),
                              firstKey,
                              current::get,
                              Optional::empty,
                              () -> {}),
                          key(),
                          LoadingParts.standard(
                              (child, value) ->
                                  Views.text("result", Component.empty(), Component.empty())),
                          UiAsyncState.PreviousPolicy.HIDE),
                  "fixed"));
      var cleanup = new IllegalStateException("Result retirement failed");
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.loading(
                      "loading",
                      UiOperations.observe(
                          scope,
                          DocumentId.parse("example:cleanup"),
                          firstKey,
                          current::get,
                          Optional::empty,
                          () -> {}),
                      firstKey,
                      LoadingParts.standard(
                          (child, value) -> {
                            child.onRetire(
                                () -> {
                                  throw cleanup;
                                });
                            return Views.text("result", Component.empty(), Component.empty());
                          }),
                      UiAsyncState.PreviousPolicy.HIDE),
              "fixed")) {
        current.set(
            operation(
                UUID.randomUUID(), owner.id(), OperationSnapshot.State.RUNNING, Optional.empty()));
        tree.refresh(false);
        assertSame(cleanup, tree.failure().orElseThrow());
        current.set(
            operation(
                UUID.randomUUID(),
                owner.id(),
                OperationSnapshot.State.COMPLETED,
                Optional.of("New result")));
        tree.refresh(false);
        assertSame(cleanup, tree.failure().orElseThrow());
      }
    }
  }
}
