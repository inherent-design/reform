package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.OperationDescriptor;
import design.inherent.reform.operation.OperationScope;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class UiTimeTransportTest {
  private static final ExactTime.Domain TICKS =
      new ExactTime.Domain(ExactTime.Unit.REPLAY_TICKS, new TimeCurve.Domain("test:replay"));

  private static ExactTime tick(long value) {
    return ExactTime.of(TICKS, value, 1);
  }

  private record Stamp(UUID server, long authority) {}

  private static final class Owner implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final UiReadKey<UiTimeTransport.Source<Stamp>> key =
        new UiReadKey<>(
            DocumentId.parse("test:transport"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            2048,
            ignored -> 512);
    final UiReadKey<Boolean> readyKey =
        new UiReadKey<>(
            DocumentId.parse("test:transport_ready"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32,
            ignored -> 1);
    final UiLocal<Boolean> unrelated =
        root.local(new ViewStateKey<>(DocumentId.parse("test:other"), ValueTypes.bool()), false);
    Stamp stamp = new Stamp(UUID.randomUUID(), 1);
    ExactTime.Domain domain = TICKS;
    Optional<ExactTime> processed = Optional.of(tick(0));
    Optional<UiTimeTransport.Observation> latest = Optional.empty();
    Optional<UiTimeTransport.Observation> tracked = Optional.empty();
    boolean readable = true, ready = true, undeclared;
    long revision, generation;
    int sourceCalls;
    UiDisclosure grant = admission();
    UiObservation<UiTimeTransport.Source<Stamp>> publication;
    UiObservation<Boolean> readyPublication;
    final List<UiTimeTransport.Seek<Stamp>> entered = new ArrayList<>();
    RuntimeException enteredFailure;
    UiActionResult result = new UiActionResult.Applied();
    final UiRead<UiTimeTransport.Source<Stamp>> read;
    final UiRead<Boolean> editing;
    final UiCommand<UiTimeTransport.Seek<Stamp>> command =
        new UiCommand<>() {
          public List<UiRead<?>> dependencies() {
            return List.of(editing);
          }

          public UiAvailability availability() {
            if (undeclared) unrelated.snapshot();
            return editing.snapshot().value()
                ? UiAvailability.READY
                : UiAvailability.blocked("owner.seek_denied", "Seeking is unavailable.");
          }

          public UiActionResult invoke(UiTimeTransport.Seek<Stamp> request) {
            entered.add(request);
            if (!stamp.equals(request.stamp()) || !readable || !ready)
              return new UiActionResult.Refused(
                  new PolicyRefusal("owner.seek_stale", "Use the current replay.").report(),
                  Optional.empty());
            if (enteredFailure != null) throw enteredFailure;
            if (result instanceof UiActionResult.Applied)
              latest =
                  Optional.of(
                      new UiTimeTransport.Observation(
                          Optional.of(request.caller()),
                          ++generation,
                          request.target(),
                          UiTimeTransport.Phase.PENDING,
                          ValidationReport.VALID));
            return result;
          }
        };

    Owner() {
      publish();
      read =
          root.observe(
              key,
              new UiRead<>() {
                public UiObservation<UiTimeTransport.Source<Stamp>> snapshot() {
                  sourceCalls++;
                  return publication;
                }

                public UiDisclosure disclosure() {
                  return grant;
                }
              });
      editing = root.observe(readyKey, () -> readyPublication);
    }

    UiDisclosure admission() {
      return UiDisclosure.capture(
          () -> {
            if (!readable) throw new PolicyRefusal("owner.private", "The replay is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              key.capture(new UiTimeTransport.Source<>(stamp, domain, processed, latest, tracked)),
              ++revision);
      readyPublication = new UiObservation.Available<>(readyKey.capture(ready), revision);
    }

    void refresh() {
      publish();
      root.refreshObservations();
    }

    UiTimeTransport<Stamp> control() {
      return new UiTimeTransport<>(root, TICKS, read, command);
    }

    @Override
    public void close() {
      root.close();
      context.close();
    }
  }

  private static <S> UiTimeTransport<S>.Frame frame(UiTimeTransport<S> control) {
    return ((UiProjectionAttempt.Value<UiTimeTransport<S>.Frame>) control.capture()).value();
  }

  @Test
  void continuousRequestsRetainExactIdentityWhileProcessedPositionHasNotCaughtUp() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var view = frame(control);
      UUID first = UUID.randomUUID(), second = UUID.randomUUID();
      assertInstanceOf(UiActionResult.Applied.class, view.seek(first, tick(1)));
      owner.refresh();
      assertInstanceOf(UiActionResult.Applied.class, view.seek(second, tick(2)));
      owner.refresh();
      var observed = frame(control).source();
      assertEquals(
          List.of(first, second),
          owner.entered.stream().map(UiTimeTransport.Seek::caller).toList());
      assertEquals(tick(0), observed.processed().orElseThrow());
      assertEquals(tick(2), observed.request(owner.stamp, second).orElseThrow().target());
      assertEquals(UiTimeTransport.Phase.PENDING, observed.latest().orElseThrow().phase());
      assertTrue(observed.request(owner.stamp, first).isEmpty());
    }
  }

  @Test
  void equalPositionDoesNotInferCompletionOrAttributeAnotherControlsRequest() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var foreign = UUID.randomUUID();
      owner.processed = Optional.of(tick(2));
      owner.latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.of(foreign),
                  8,
                  tick(2),
                  UiTimeTransport.Phase.HELD,
                  ValidationReport.VALID));
      owner.refresh();
      var value = frame(control).source();
      assertEquals(UiTimeTransport.Phase.HELD, value.latest().orElseThrow().phase());
      assertTrue(value.request(owner.stamp, UUID.randomUUID()).isEmpty());
      assertTrue(value.request(new Stamp(UUID.randomUUID(), 1), foreign).isEmpty());
      owner.latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.empty(),
                  9,
                  tick(2),
                  UiTimeTransport.Phase.SETTLED,
                  Optional.of(tick(2)),
                  ValidationReport.VALID));
      owner.refresh();
      assertTrue(frame(control).source().request(owner.stamp, foreign).isEmpty());
    }
  }

  @Test
  void sourceOrAuthorityReplacementRefusesTheCapturedRequestBeforeEntry() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var old = frame(control);
      owner.stamp = new Stamp(UUID.randomUUID(), 1);
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, old.seek(UUID.randomUUID(), tick(1)));
      var current = frame(control);
      owner.stamp = new Stamp(owner.stamp.server(), 2);
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, current.seek(UUID.randomUUID(), tick(1)));
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void readinessIsRecheckedAndTheActualOwnerStillChecksUnobservedChanges() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var old = frame(control);
      owner.ready = false;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, old.seek(UUID.randomUUID(), tick(1)));
      assertTrue(owner.entered.isEmpty());
      owner.ready = true;
      owner.refresh();
      var current = frame(control);
      owner.ready = false; // Not published: the real owner remains the final admission authority.
      assertInstanceOf(UiActionResult.Refused.class, current.seek(UUID.randomUUID(), tick(1)));
      assertEquals(1, owner.entered.size());
    }
  }

  @Test
  void exactFractionalTargetIsPassedWithoutTickRoundingOrUnitConversion() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var target = ExactTime.of(TICKS, 1, 3);
      frame(control).seek(UUID.randomUUID(), target);
      assertSame(target, owner.entered.getFirst().target());
      assertThrows(ArithmeticException.class, owner.entered.getFirst().target()::wholeUnitsExact);
      var seconds = new ExactTime.Domain(ExactTime.Unit.SECONDS, TICKS.identity());
      assertInstanceOf(
          UiActionResult.Refused.class,
          frame(control).seek(UUID.randomUUID(), ExactTime.of(seconds, 1, 1)));
      assertEquals(1, owner.entered.size());
    }
  }

  @Test
  void readWithdrawalDoesNotReviveAnOldFrameAfterReadmission() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var old = frame(control);
      owner.readable = false;
      assertThrows(PolicyRefusal.class, old::source);
      assertInstanceOf(UiActionResult.Refused.class, old.seek(UUID.randomUUID(), tick(1)));
      assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture());
      owner.readable = true;
      owner.grant = owner.admission();
      owner.refresh();
      assertThrows(PolicyRefusal.class, old::source);
      assertInstanceOf(
          UiActionResult.Applied.class, frame(control).seek(UUID.randomUUID(), tick(1)));
      assertEquals(1, owner.entered.size());
    }
  }

  @Test
  void enteredFailuresPropagateUnchangedAndCaptureNeverRetriesOrCancelsThem() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var failure = new PolicyRefusal("owner.unknown", "Request outcome is not yet known.");
      owner.enteredFailure = failure;
      assertSame(
          failure,
          assertThrows(PolicyRefusal.class, () -> frame(control).seek(UUID.randomUUID(), tick(1))));
      assertEquals(1, owner.entered.size());
      frame(control);
      owner.refresh();
      frame(control);
      assertEquals(1, owner.entered.size());
    }
  }

  @Test
  void ownerRefusalIsTheOriginalResultAndCloseEntersNoCancellation() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var old = frame(control);
      owner.result =
          new UiActionResult.Refused(
              new PolicyRefusal("owner.seek", "Seek refused.").report(), Optional.empty());
      assertSame(owner.result, old.seek(UUID.randomUUID(), tick(1)));
      control.close();
      assertInstanceOf(UiActionResult.Refused.class, old.seek(UUID.randomUUID(), tick(2)));
      assertEquals(1, owner.entered.size());
      owner.refresh(); // The borrowed original source remains usable after control retirement.
    }
  }

  @Test
  void cachedDrawingReadsHaveNoSourceRefreshOrRequestSideEffects() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var view = frame(control);
      int calls = owner.sourceCalls;
      for (int i = 0; i < 100; i++) {
        assertEquals(Optional.of(tick(0)), view.source().processed());
        assertTrue(view.availability().available());
      }
      assertEquals(calls, owner.sourceCalls);
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void undeclaredReadinessAndForeignRootReadsAreRefused() {
    try (var owner = new Owner();
        var foreign = new Owner();
        var control = owner.control()) {
      owner.undeclared = true;
      assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture());
      assertTrue(owner.entered.isEmpty());
      assertThrows(
          PolicyRefusal.class,
          () -> new UiTimeTransport<>(owner.root, TICKS, foreign.read, owner.command));
    }
  }

  @Test
  void settlementRequiresItsOwnWitnessAndDoesNotFreezeTheCurrentPlayhead() {
    var stamp = new Stamp(UUID.randomUUID(), 1);
    var settled =
        new UiTimeTransport.Observation(
            Optional.of(UUID.randomUUID()),
            1,
            tick(2),
            UiTimeTransport.Phase.SETTLED,
            Optional.of(tick(2)),
            ValidationReport.VALID);
    var advanced =
        new UiTimeTransport.Source<>(
            stamp, TICKS, Optional.of(tick(8)), Optional.of(settled), Optional.of(settled));
    assertEquals(Optional.of(tick(8)), advanced.processed());
    assertEquals(Optional.of(tick(2)), advanced.tracked().orElseThrow().processedAtSettlement());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UiTimeTransport.Observation(
                Optional.empty(),
                1,
                tick(2),
                UiTimeTransport.Phase.SETTLED,
                ValidationReport.VALID));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UiTimeTransport.Observation(
                Optional.empty(),
                1,
                tick(2),
                UiTimeTransport.Phase.SETTLED,
                Optional.of(tick(1)),
                ValidationReport.VALID));
    var seconds = new ExactTime.Domain(ExactTime.Unit.SECONDS, TICKS.identity());
    assertThrows(
        IllegalArgumentException.class,
        () -> new UiTimeTransport.Source<>(stamp, seconds, Optional.of(tick(1)), Optional.empty()));
    assertThrows(
        IllegalArgumentException.class,
        () -> new UiTimeTransport.Source<>(stamp, seconds, Optional.empty(), Optional.of(settled)));
  }

  @Test
  void foreignSupersessionBeforePublicationDoesNotEraseOurTrackedOutcome() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var caller = UUID.randomUUID();
      frame(control).seek(caller, tick(1));
      // The owner sees a foreign request before this binding publishes either update.
      owner.tracked =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.of(caller),
                  1,
                  tick(1),
                  UiTimeTransport.Phase.SUPERSEDED,
                  ValidationReport.VALID));
      owner.latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.empty(),
                  2,
                  tick(2),
                  UiTimeTransport.Phase.PENDING,
                  ValidationReport.VALID));
      owner.refresh();
      var source = frame(control).source();
      assertEquals(tick(2), source.latest().orElseThrow().target());
      assertEquals(
          UiTimeTransport.Phase.SUPERSEDED,
          source.request(owner.stamp, caller).orElseThrow().phase());
      assertEquals(Optional.of(tick(0)), source.processed());
      assertEquals(1, owner.entered.size());
    }
  }

  @Test
  void observedCompletionSurvivesAForeignRequestAndPlaybackAdvancement() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var caller = UUID.randomUUID();
      owner.tracked =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.of(caller),
                  1,
                  tick(1),
                  UiTimeTransport.Phase.SETTLED,
                  Optional.of(tick(1)),
                  ValidationReport.VALID));
      owner.latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.empty(),
                  2,
                  tick(2),
                  UiTimeTransport.Phase.SETTLED,
                  Optional.of(tick(2)),
                  ValidationReport.VALID));
      owner.processed = Optional.of(tick(5));
      owner.refresh();
      var source = frame(control).source();
      assertEquals(Optional.of(tick(5)), source.processed());
      assertEquals(
          Optional.of(tick(1)),
          source.request(owner.stamp, caller).orElseThrow().processedAtSettlement());
      assertEquals(tick(2), source.latest().orElseThrow().target());
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void uncertainEnteredOutcomeRemainsExplicitAndKeepsTheLastObservedPosition() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var caller = UUID.randomUUID();
      var report =
          new PolicyRefusal(
                  "owner.seek_unknown",
                  "Seek outcome is unknown. Check the replay before trying again.")
              .report();
      owner.latest =
          Optional.of(
              new UiTimeTransport.Observation(
                  Optional.of(caller), 4, tick(2), UiTimeTransport.Phase.UNKNOWN, report));
      owner.refresh();
      var source = frame(control).source();
      assertEquals(Optional.of(tick(0)), source.processed());
      assertEquals(
          UiTimeTransport.Phase.UNKNOWN, source.request(owner.stamp, caller).orElseThrow().phase());
      assertSame(report, source.latest().orElseThrow().report());
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void purePresentationMayCaptureButCannotEnterASeekCommand() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var view = frame(control);
      assertInstanceOf(
          UiProjectionAttempt.Value.class,
          owner.root.attemptProjection(control.dependencies(), () -> frame(control)));
      var entered =
          owner.root.attemptProjection(
              control.dependencies(), () -> view.seek(UUID.randomUUID(), tick(1)));
      assertInstanceOf(
          UiActionResult.Refused.class,
          assertInstanceOf(UiProjectionAttempt.Value.class, entered).value());
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void actualPendingServiceHandleIsPreservedAndControlCloseDoesNotCancelIt() {
    try (var owner = new Owner();
        var operations =
            new OperationScope(
                owner.context,
                owner.context.access(() -> true, () -> true),
                OperationScope.Limits.STANDARD)) {
      var control = owner.control();
      var descriptor =
          new OperationDescriptor<Integer, String>(
              DocumentId.parse("test:original_transport"),
              ValueTypes.integer(0, 10),
              OwnerContext.Right.READ,
              Set.of(OperationDescriptor.Effect.INSPECT),
              Set.of(OperationDescriptor.EntryPoint.GUI));
      var work = new CompletableFuture<String>();
      operations.register(descriptor, (running, input) -> work);
      operations.freeze();
      var actual = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
      owner.result = new UiActionResult.Pending(actual);
      assertSame(owner.result, frame(control).seek(UUID.randomUUID(), tick(1)));
      control.close();
      assertFalse(actual.snapshot().cancellationRequested());
      assertFalse(work.isDone());
      work.complete("original observation");
    }
  }

  @Test
  void missingOrUnavailableObservationsNeverBecomeAnInventedZeroPosition() {
    try (var owner = new Owner();
        var control = owner.control()) {
      owner.processed = Optional.empty();
      owner.refresh();
      assertTrue(frame(control).source().processed().isEmpty());
      var failure = new PolicyRefusal("owner.hook_absent", "Seek observations are unavailable.");
      owner.publication =
          new UiObservation.Unavailable<>(failure.report(), Optional.of(failure), ++owner.revision);
      owner.root.refreshObservations();
      var attempt = assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture());
      assertEquals(
          failure.report(), assertInstanceOf(PolicyRefusal.class, attempt.cause()).report());
      assertTrue(owner.entered.isEmpty());
    }
  }

  @Test
  void repeatedAttachmentAndRetirementReleaseEveryScopedAllocation() {
    try (var owner = new Owner()) {
      var before = owner.root.usage();
      for (int i = 0; i < 64; i++) {
        try (var control = owner.control()) {
          frame(control).source();
        }
      }
      assertEquals(before, owner.root.usage());
      assertTrue(owner.entered.isEmpty());
    }
  }
}
