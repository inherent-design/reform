package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.OperationDescriptor;
import design.inherent.reform.operation.OperationScope;
import design.inherent.reform.operation.OperationSnapshot;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class UiOperationsTest {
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
        DocumentId.parse("test:operation_result"),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        4096,
        value -> 2L * value.length());
  }

  @Test
  void existingOperationResultIsDataEvenAfterCancellationAndDomainFailure() {
    try (var owner = host();
        var ui = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var access = owner.access(() -> true, () -> true);
      try (var operations = new OperationScope(owner, access, OperationScope.Limits.STANDARD)) {
        var calls = new AtomicInteger();
        var previousReads = new AtomicInteger();
        var work = new CompletableFuture<String>();
        var descriptor =
            new OperationDescriptor<Integer, String>(
                DocumentId.parse("test:inspect"),
                ValueTypes.integer(0, 10),
                OwnerContext.Right.READ,
                Set.of(OperationDescriptor.Effect.INSPECT),
                Set.of(OperationDescriptor.EntryPoint.GUI));
        operations.register(
            descriptor,
            (execution, request) -> {
              calls.incrementAndGet();
              return work;
            });
        operations.freeze();
        var handle = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
        var read =
            UiOperations.observe(
                ui,
                DocumentId.parse("test:status"),
                key(),
                handle::snapshot,
                () -> {
                  previousReads.incrementAndGet();
                  return Optional.empty();
                },
                () -> access.require(OwnerContext.Right.READ));
        assertEquals(UiAsyncState.Phase.PENDING, read.snapshot().value().phase());
        assertTrue(
            read.snapshot().value().displayed(UiAsyncState.PreviousPolicy.SHOW_STALE).isEmpty());
        assertEquals(1, calls.get());
        handle.requestCancellation().toCompletableFuture().join();
        ui.refreshObservations();
        assertEquals(UiAsyncState.Phase.PENDING, read.snapshot().value().phase());
        assertEquals(
            OperationSnapshot.State.CANCELLATION_REQUESTED,
            read.snapshot().value().current().state());
        work.complete("Saved revision 42; application failed");
        ui.refreshObservations();
        var result = read.snapshot().value();
        assertEquals(UiAsyncState.Phase.READY, result.phase());
        assertTrue(result.current().cancellationRequested());
        assertEquals(
            "Saved revision 42; application failed",
            result.current().result().orElseThrow().value());
        assertTrue(result.previous().isEmpty());
        int priorPolls = previousReads.get();
        ui.refreshObservations();
        assertEquals(priorPolls, previousReads.get(), "READY cannot demand an unused prior source");
        assertEquals(1, calls.get(), "UI polling must not submit or retry work");
      }
    }
  }

  @Test
  void closingOnlyTheViewDoesNotCancelOrClosePendingServiceWork() {
    try (var owner = host()) {
      var access = owner.access(() -> true, () -> true);
      try (var operations = new OperationScope(owner, access, OperationScope.Limits.STANDARD)) {
        var work = new CompletableFuture<String>();
        var descriptor =
            new OperationDescriptor<Integer, String>(
                DocumentId.parse("test:pending"),
                ValueTypes.integer(0, 1),
                OwnerContext.Right.READ,
                Set.of(OperationDescriptor.Effect.INSPECT),
                Set.of(OperationDescriptor.EntryPoint.GUI));
        operations.register(descriptor, (execution, request) -> work);
        operations.freeze();
        var handle = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
        var ui = UiScope.borrow(owner, UiLimits.STANDARD);
        var read =
            UiOperations.observe(
                ui,
                DocumentId.parse("test:pending_status"),
                key(),
                handle::snapshot,
                Optional::empty,
                () -> access.require(OwnerContext.Right.READ));
        ui.close();
        assertFalse(handle.snapshot().cancellationRequested());
        assertFalse(handle.completion().toCompletableFuture().isDone());
        assertTrue(operations.hasActiveOperations());
        assertEquals(0, ui.usage().stateBytes());
        assertThrows(PolicyRefusal.class, read::snapshot);
        work.complete("Actual service completion");
        assertEquals(
            "Actual service completion",
            handle.completion().toCompletableFuture().join().result().orElseThrow());
        assertTrue(owner.isOpen());
      }
    }
  }

  @Test
  void operationIdentityAndReadAdmissionAreCheckedEvenAtEqualRevisions() {
    try (var owner = host();
        var ui = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var first =
          snapshot(
              UUID.randomUUID(), owner.id(), OperationSnapshot.State.RUNNING, Optional.empty());
      var selected = new AtomicReference<>(first);
      var source =
          UiOperations.observe(
              ui,
              DocumentId.parse("test:changing_operation"),
              key(),
              selected::get,
              Optional::empty,
              () -> {
                if (!allowed.get()) throw new PolicyRefusal("source.denied", "Read access ended.");
              });
      long revision = source.snapshot().revision();
      var second =
          snapshot(
              UUID.randomUUID(), owner.id(), OperationSnapshot.State.RUNNING, Optional.empty());
      selected.set(second);
      ui.refreshObservations();
      assertTrue(source.snapshot().revision() > revision);
      assertEquals(second.id(), source.snapshot().value().current().id());
      allowed.set(false);
      var deniedPublication = source.disclosure();
      assertFalse(deniedPublication.allowed(), "Published operation text must stop before polling");
      assertInstanceOf(UiObservation.Unavailable.class, source.snapshot());
      ui.refreshObservations();
      assertInstanceOf(UiObservation.Unavailable.class, source.snapshot());
      assertTrue(source.evaluationFailure().isEmpty());
      assertEquals(0, ui.usage().stateBytes());
      allowed.set(true);
      ui.refreshObservations();
      assertEquals(second.id(), source.snapshot().value().current().id());
      assertFalse(
          deniedPublication.allowed(), "Fresh admission must not revive old committed text");
    }
  }

  @Test
  void previousResultMustMatchRoleContextTargetAndIsNeverASuccessClaim() {
    var key = key();
    var context = UUID.randomUUID();
    var prior =
        snapshot(
            UUID.randomUUID(),
            context,
            OperationSnapshot.State.COMPLETED,
            Optional.of("Prior refused domain outcome"));
    for (var phase :
        new OperationSnapshot.State[] {
          OperationSnapshot.State.RUNNING,
          OperationSnapshot.State.REFUSED,
          OperationSnapshot.State.FAILED,
          OperationSnapshot.State.CANCELLED
        }) {
      var state =
          UiAsyncState.capture(
              key,
              snapshot(UUID.randomUUID(), context, phase, Optional.empty()),
              Optional.of(prior));
      assertTrue(state.displayed(UiAsyncState.PreviousPolicy.HIDE).isEmpty());
      assertEquals(
          "Prior refused domain outcome",
          state
              .displayed(UiAsyncState.PreviousPolicy.SHOW_STALE)
              .orElseThrow()
              .result()
              .orElseThrow()
              .value());
      assertNotEquals(UiAsyncState.Phase.READY, state.phase());
    }
    assertThrows(
        PolicyRefusal.class,
        () ->
            UiAsyncState.capture(
                key,
                snapshot(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    OperationSnapshot.State.RUNNING,
                    Optional.empty()),
                Optional.of(prior)));
    assertThrows(
        PolicyRefusal.class,
        () ->
            UiAsyncState.capture(
                key,
                snapshot(prior.id(), context, OperationSnapshot.State.RUNNING, Optional.empty()),
                Optional.of(prior)));
    var wrongRole =
        new OperationSnapshot<>(
            UUID.randomUUID(),
            DocumentId.parse("test:different"),
            context,
            Optional.<DocumentId>empty(),
            1,
            OperationSnapshot.State.RUNNING,
            true,
            false,
            OperationSnapshot.Progress.QUEUED,
            Optional.<String>empty(),
            ValidationReport.VALID);
    assertThrows(
        PolicyRefusal.class, () -> UiAsyncState.capture(key, wrongRole, Optional.of(prior)));
    var wrongTarget =
        new OperationSnapshot<>(
            UUID.randomUUID(),
            prior.operation(),
            context,
            Optional.of(DocumentId.parse("test:other_document")),
            1,
            OperationSnapshot.State.RUNNING,
            true,
            false,
            OperationSnapshot.Progress.QUEUED,
            Optional.<String>empty(),
            ValidationReport.VALID);
    assertThrows(
        PolicyRefusal.class, () -> UiAsyncState.capture(key, wrongTarget, Optional.of(prior)));
    var current =
        snapshot(
            UUID.randomUUID(), context, OperationSnapshot.State.COMPLETED, Optional.of("Current"));
    assertTrue(UiAsyncState.capture(key, current, Optional.of(current)).previous().isEmpty());
  }

  @Test
  void mutablePayloadIsFrozenAndCombinedRetainedBudgetCannotBeBypassed() {
    var key =
        new UiReadKey<java.util.List<String>>(
            DocumentId.parse("test:mutable_result"),
            (value, context) -> new java.util.ArrayList<>(value),
            SnapshotContext.Limits.CONFIGURATION,
            4096,
            value -> 64L * value.size());
    var actual = new java.util.ArrayList<>(java.util.List.of("Original"));
    var operation =
        new OperationSnapshot<>(
            UUID.randomUUID(),
            DocumentId.parse("test:request"),
            UUID.randomUUID(),
            Optional.<DocumentId>empty(),
            1,
            OperationSnapshot.State.COMPLETED,
            true,
            false,
            OperationSnapshot.Progress.QUEUED,
            Optional.<java.util.List<String>>of(actual),
            ValidationReport.VALID);
    var state = UiAsyncState.capture(key, operation, Optional.empty());
    actual.set(0, "Changed outside view");
    var returned = state.current().result().orElseThrow().value();
    assertEquals(java.util.List.of("Original"), returned);
    returned.set(0, "Changed by reader");
    assertEquals(java.util.List.of("Original"), state.current().result().orElseThrow().value());
    var tiny = UiAsyncState.<java.util.List<String>>key(DocumentId.parse("test:tiny_state"), 64);
    assertThrows(IllegalArgumentException.class, () -> tiny.capture(state));
    var textKey = key();
    var context = UUID.randomUUID();
    var prior =
        snapshot(
            UUID.randomUUID(),
            context,
            OperationSnapshot.State.COMPLETED,
            Optional.of("Small result"));
    var allowance = UiAsyncState.<String>key(DocumentId.parse("test:one_result"), 300);
    assertNotNull(allowance.capture(UiAsyncState.capture(textKey, prior, Optional.empty())));
    var pending =
        snapshot(UUID.randomUUID(), context, OperationSnapshot.State.RUNNING, Optional.empty());
    assertThrows(
        IllegalArgumentException.class,
        () -> allowance.capture(UiAsyncState.capture(textKey, pending, Optional.of(prior))));
  }

  private static OperationSnapshot<String> snapshot(
      UUID id, UUID context, OperationSnapshot.State state, Optional<String> result) {
    return new OperationSnapshot<>(
        id,
        DocumentId.parse("test:request"),
        context,
        Optional.empty(),
        1,
        state,
        true,
        false,
        OperationSnapshot.Progress.QUEUED,
        result,
        ValidationReport.VALID);
  }
}
