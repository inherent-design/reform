package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.OperationDescriptor;
import design.inherent.reform.operation.OperationScope;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** Original non-settings selection ownership; these tests make no native input claim. */
class UiTimeLaneTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:replay_ticks");
  private static final TimeLane.Plane PLANE =
      new TimeLane.Plane(new TimeLane.Viewport(TICKS, 0, 10, 100), 0, 10, 100);

  private static Parameter<Double> parameter() {
    return new Parameter<>(
        "test:exposure", ValueTypes.decimal(0, 10), 1d, Set.of(TimeCurve.Interpolation.STEP));
  }

  private static TimeLane lane() {
    return TimeLane.prepare(
        TICKS,
        List.of(
            new TimeLane.Entry("key:one", new TimeCurve.Key(2, 5, TimeCurve.Interpolation.STEP)),
            new TimeLane.Entry("key:two", new TimeCurve.Key(8, 5, TimeCurve.Interpolation.STEP))),
        Set.of(TimeCurve.Interpolation.STEP));
  }

  private record Stamp(UUID scene, long revision) {}

  private static final class Owner implements AutoCloseable {
    final Thread thread = Thread.currentThread();
    final OwnerContext context =
        new OwnerContext(
            Runnable::run,
            Runnable::run,
            () -> {
              if (thread != Thread.currentThread()) throw new IllegalStateException("Owner thread");
            },
            OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final UiReadKey<UiTimeLane.Source<Stamp>> key =
        new UiReadKey<>(
            DocumentId.parse("test:original_lane"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32768,
            value -> 256L + 128L * value.lane().entries().size());
    final UiReadKey<Boolean> readyKey =
        new UiReadKey<>(
            DocumentId.parse("test:selection_ready"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32,
            ignored -> 1);
    final UiLocal<Boolean> unrelated =
        root.local(
            new ViewStateKey<>(DocumentId.parse("test:unrelated"), ValueTypes.bool()), false);
    Parameter<Double> parameter = parameter();
    TimeLane lane = lane();
    UUID scene = UUID.randomUUID();
    long revision = 1, publicationRevision;
    String selected = "key:one";
    boolean readable = true, ready = true, undeclared, mutateReadiness, failAfterEntry;
    int sourceCalls, calls, dependencyCalls;
    UiDisclosure grant = admission();
    UiObservation<UiTimeLane.Source<Stamp>> publication;
    UiObservation<Boolean> readyPublication;
    final UiRead<UiTimeLane.Source<Stamp>> read;
    final UiRead<Boolean> editing;
    UiTimeLane.Selection<Stamp> received;
    UiActionResult result = new UiActionResult.Applied();
    final UiCommand<UiTimeLane.Selection<Stamp>> command =
        new UiCommand<>() {
          public List<UiRead<?>> dependencies() {
            dependencyCalls++;
            return List.of(editing);
          }

          public UiAvailability availability() {
            if (undeclared) unrelated.snapshot();
            if (mutateReadiness) unrelated.replace(true);
            return editing.snapshot().value()
                ? UiAvailability.READY
                : UiAvailability.blocked("owner.selection_denied", "Selection is unavailable.");
          }

          public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
            calls++;
            received = request;
            if (!readable || !ready || !stamp().equals(request.stamp()))
              return new UiActionResult.Refused(
                  new PolicyRefusal("owner.stale", "Select the current original key.").report(),
                  Optional.empty());
            if (result instanceof UiActionResult.Applied) selected = request.keyId();
            if (failAfterEntry)
              throw new IllegalStateException("Entered owner receipt unavailable");
            return result;
          }
        };

    Owner() {
      publish();
      read =
          root.observe(
              key,
              new UiRead<>() {
                public UiObservation<UiTimeLane.Source<Stamp>> snapshot() {
                  sourceCalls++;
                  return publication;
                }

                public UiDisclosure disclosure() {
                  return grant;
                }
              });
      editing = root.observe(readyKey, () -> readyPublication);
    }

    Stamp stamp() {
      return new Stamp(scene, revision);
    }

    UiDisclosure admission() {
      return UiDisclosure.capture(
          () -> {
            if (!readable) throw new PolicyRefusal("owner.read_denied", "This lane is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              key.capture(new UiTimeLane.Source<>(parameter, stamp(), lane, Optional.of(selected))),
              ++publicationRevision);
      readyPublication =
          new UiObservation.Available<>(readyKey.capture(ready), publicationRevision);
    }

    void refresh() {
      publish();
      root.refreshObservations();
    }

    UiTimeLane<Stamp> control() {
      return new UiTimeLane<>(root, parameter, read, command);
    }

    public void close() {
      root.close();
      context.close();
    }
  }

  private static <S> UiTimeLane<S>.Frame frame(UiTimeLane<S> control) {
    var attempt = control.capture(PLANE, 64);
    if (attempt instanceof UiProjectionAttempt.Value<UiTimeLane<S>.Frame> value)
      return value.value();
    return fail("Expected lane frame: " + attempt);
  }

  @Test
  void hitPagesBorrowOneCachedOwnerAndDoNotEnterSelectionWhileBrowsing() {
    try (var owner = new Owner();
        var control = owner.control()) {
      owner.lane =
          TimeLane.prepare(
              TICKS,
              java.util.stream.IntStream.range(0, 130)
                  .mapToObj(
                      i ->
                          new TimeLane.Entry(
                              "dense:" + i,
                              new TimeCurve.Key(2 + i * 1e-6, 5, TimeCurve.Interpolation.STEP)))
                  .toList(),
              Set.of(TimeCurve.Interpolation.STEP));
      owner.selected = "dense:0";
      owner.revision++;
      owner.refresh();
      var shown = frame(control);
      int reads = owner.sourceCalls;
      var last = shown.hit(20, 50, 5, 128, 8);
      assertEquals(130, last.total());
      assertEquals(
          List.of("dense:128", "dense:129"),
          last.candidates().stream().map(point -> point.entry().id()).toList());
      assertEquals(reads, owner.sourceCalls);
      assertEquals(0, owner.calls);
      owner.revision++;
      owner.refresh();
      assertEquals("lane.stale", code(shown.select("dense:129")));
      assertEquals(0, owner.calls);
      owner.readable = false;
      assertThrows(PolicyRefusal.class, () -> shown.hit(20, 50, 5, 128, 8));
    }
  }

  private static String code(UiActionResult result) {
    return assertInstanceOf(UiActionResult.Refused.class, result)
        .report()
        .issues()
        .getFirst()
        .code();
  }

  @Test
  void capturedGeometryAndHitsNeverPollOrChangeTheOriginalSelection() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var frame = frame(control);
      int sourceCalls = owner.sourceCalls;
      for (int i = 0; i < 100; i++) {
        assertEquals(2, frame.points().total());
        assertEquals("key:two", frame.hit(80, 50, 0, 1).candidates().getFirst().entry().id());
        assertEquals("key:one", frame.selected().orElseThrow().id());
      }
      assertEquals(sourceCalls, owner.sourceCalls);
      assertEquals(0, owner.calls);
      assertEquals(1, owner.dependencyCalls);
      var stamp = owner.stamp();
      assertSame(owner.result, frame.select("key:two"));
      assertEquals(new UiTimeLane.Selection<>(stamp, "key:two"), owner.received);
      assertEquals("key:two", owner.selected);
      assertEquals(
          "key:one", frame.selected().orElseThrow().id()); // No optimistic local selection.
      owner.refresh();
      assertEquals("key:two", frame(control).selected().orElseThrow().id());
    }
  }

  @Test
  void equivalentPublicationAndUnrelatedUiChangesDoNotWithdrawAKey() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var frame = frame(control);
      owner.unrelated.replace(true);
      owner.refresh();
      assertInstanceOf(UiActionResult.Applied.class, frame.select("key:two"));
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void equalKeysWithAnotherSceneOrRevisionRefuseBeforeOwnerEntry() {
    for (boolean scene : List.of(false, true)) {
      try (var owner = new Owner();
          var control = owner.control()) {
        var frame = frame(control);
        if (scene) owner.scene = UUID.randomUUID();
        else owner.revision++;
        owner.refresh();
        assertEquals("lane.stale", code(frame.select("key:two")));
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void actualOwnerStillRejectsAChangedStampBeforeObservationRefresh() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var frame = frame(control);
      owner.revision++;
      assertEquals("owner.stale", code(frame.select("key:two")));
      assertEquals(1, owner.calls);
      assertEquals("key:one", owner.selected);
    }
  }

  @Test
  void matchingParameterNamesCannotReplaceTheOriginalDeclaration() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var frame = frame(control);
      owner.parameter = parameter();
      owner.refresh();
      assertEquals("lane.parameter_changed", code(frame.select("key:two")));
      var failure = assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(PLANE, 64));
      assertInstanceOf(PolicyRefusal.class, failure.cause());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void missingRequestedSelectionAndExplicitUnknownKeysNeverChooseAnotherKey() {
    try (var owner = new Owner();
        var control = owner.control()) {
      owner.selected = "key:removed";
      owner.refresh();
      var frame = frame(control);
      assertEquals(Optional.of("key:removed"), frame.source().selected());
      assertTrue(frame.selected().isEmpty());
      assertEquals("lane.key_missing", code(frame.select("key:removed")));
      assertEquals(0, owner.calls);
      owner.lane = TimeLane.prepare(TICKS, List.of(), Set.of(TimeCurve.Interpolation.STEP));
      owner.refresh();
      assertEquals("lane.stale", code(frame.select("key:one")));
    }
  }

  @Test
  void readWithdrawalLatchesOnCachedGeometryAndCannotBeRevived() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var frame = frame(control);
      owner.readable = false;
      assertThrows(PolicyRefusal.class, frame::points);
      assertEquals("owner.read_denied", code(frame.select("key:two")));
      assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(PLANE, 64));
      owner.readable = true;
      owner.grant = owner.admission();
      owner.refresh();
      assertThrows(PolicyRefusal.class, frame::points);
      assertTrue(frame(control).disclosure().allowed());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void bothCapturedAndCurrentReadinessAreRequired() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var admitted = frame(control);
      owner.ready = false;
      owner.refresh();
      var blocked = frame(control);
      assertFalse(blocked.selectionAvailability().available());
      assertEquals("owner.selection_denied", code(admitted.select("key:two")));
      owner.ready = true;
      owner.refresh();
      assertEquals("owner.selection_denied", code(blocked.select("key:two")));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void closingTheControlRetiresFramesAndLeavesTheBorrowedOwnerUsable() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var frame = frame(control);
      control.close();
      assertThrows(PolicyRefusal.class, frame::points);
      assertEquals("ui.scope_closed", code(frame.select("key:two")));
      owner.refresh();
      try (var replacement = owner.control()) {
        assertInstanceOf(UiActionResult.Applied.class, frame(replacement).select("key:two"));
      }
    }
  }

  @Test
  void undeclaredReadAndMutationInReadinessRefuseWithoutEnteringSelection() {
    for (boolean mutate : List.of(false, true)) {
      try (var owner = new Owner();
          var control = owner.control()) {
        var frame = frame(control);
        owner.mutateReadiness = mutate;
        owner.undeclared = !mutate;
        assertInstanceOf(UiActionResult.Refused.class, frame.select("key:two"));
        assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(PLANE, 64));
        assertFalse(owner.unrelated.snapshot().value());
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void originalRefusalPendingAndEnteredExceptionAreNotRewrittenOrRetried() {
    try (var owner = new Owner();
        var control = owner.control();
        var operations =
            new OperationScope(
                owner.context,
                owner.context.access(() -> true, () -> true),
                OperationScope.Limits.STANDARD)) {
      var descriptor =
          new OperationDescriptor<Integer, String>(
              DocumentId.parse("test:original_selection"),
              ValueTypes.integer(0, 10),
              OwnerContext.Right.READ,
              Set.of(OperationDescriptor.Effect.INSPECT),
              Set.of(OperationDescriptor.EntryPoint.GUI));
      var work = new CompletableFuture<String>();
      operations.register(descriptor, (running, input) -> work);
      operations.freeze();
      var actual = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
      owner.result = new UiActionResult.Pending(actual);
      assertSame(owner.result, frame(control).select("key:two"));
      assertEquals("key:one", owner.selected);
      work.complete("selected");
      owner.result =
          new UiActionResult.Refused(
              new PolicyRefusal("owner.refused", "Selection was refused.").report(),
              Optional.empty());
      assertSame(owner.result, frame(control).select("key:two"));
      owner.result = new UiActionResult.Applied();
      owner.failAfterEntry = true;
      assertThrows(IllegalStateException.class, () -> frame(control).select("key:two"));
      assertEquals("key:two", owner.selected); // Entry happened; no inferred rollback.
      assertEquals(3, owner.calls);
    }
  }

  @Test
  void foreignSourcesAndInvalidQueriesAreRefusedBeforeOwnerEntry() {
    try (var owner = new Owner();
        var foreign = new Owner()) {
      assertThrows(
          PolicyRefusal.class,
          () -> new UiTimeLane<>(owner.root, owner.parameter, foreign.read, owner.command));
      try (var control = owner.control()) {
        var invalid = assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(PLANE, 0));
        assertInstanceOf(IllegalArgumentException.class, invalid.cause());
        var otherPlane =
            new TimeLane.Plane(
                new TimeLane.Viewport(new TimeCurve.Domain("test:other_axis"), 0, 10, 100),
                0,
                10,
                100);
        assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(otherPlane, 64));
        assertThrows(IllegalArgumentException.class, () -> frame(control).hit(50, 50, -1, 64));
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void unavailableObservationKeepsItsOriginalFailureAndNeverInventsAnEmptyLane() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var failure = new PolicyRefusal("owner.not_loaded", "The original lane has not loaded.");
      owner.publication =
          new UiObservation.Unavailable<>(
              failure.report(), Optional.of(failure), ++owner.publicationRevision);
      owner.root.refreshObservations();
      var attempt = assertInstanceOf(UiProjectionAttempt.Failed.class, control.capture(PLANE, 64));
      assertEquals(
          failure.report(), assertInstanceOf(PolicyRefusal.class, attempt.cause()).report());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void nestedProjectionCanPrepareDeclaredDataButCannotEnterAnOwnerCommand() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var attempt = owner.root.attemptProjection(control.dependencies(), () -> frame(control));
      assertInstanceOf(UiProjectionAttempt.Value.class, attempt);
      var captured = frame(control);
      var effect =
          owner.root.attemptProjection(control.dependencies(), () -> captured.select("key:two"));
      assertInstanceOf(
          UiActionResult.Refused.class,
          assertInstanceOf(UiProjectionAttempt.Value.class, effect).value());
      assertEquals(0, owner.calls);
      var undeclared = owner.root.attemptProjection(List.of(), () -> frame(control));
      var failed = assertInstanceOf(UiProjectionAttempt.Failed.class, undeclared);
      assertEquals(
          "ui.undeclared_dependency",
          assertInstanceOf(PolicyRefusal.class, failed.cause())
              .report()
              .issues()
              .getFirst()
              .code());
    }
  }

  @Test
  void foreignCommandDependenciesRefuseBeforeAllocatingAnAttachment() {
    try (var owner = new Owner();
        var foreign = new Owner()) {
      var wrong =
          new UiCommand<UiTimeLane.Selection<Stamp>>() {
            public List<UiRead<?>> dependencies() {
              return List.of(foreign.editing);
            }

            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
              return fail("Foreign dependency must not enter a command");
            }
          };
      assertThrows(
          PolicyRefusal.class,
          () -> new UiTimeLane<>(owner.root, owner.parameter, owner.read, wrong));
      // The refused attachment neither closes nor otherwise poisons the actual owner.
      try (var control = owner.control()) {
        assertInstanceOf(UiActionResult.Applied.class, frame(control).select("key:two"));
      }
    }
  }

  @Test
  void reflowUsesTheSameOwnerFrameAndLeaseWithoutPollingOrSelecting() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var original = frame(control);
      int calls = owner.sourceCalls;
      var resized =
          original.reproject(
              new TimeLane.Plane(new TimeLane.Viewport(TICKS, 0, 10, 300), 0, 10, 200), 64);
      assertEquals(240, resized.points().candidates().getLast().x());
      assertEquals(100, resized.points().candidates().getLast().y());
      assertEquals(80, original.points().candidates().getLast().x());
      assertEquals(1, resized.hit(240, 100, 0, 1).total());
      assertEquals(calls, owner.sourceCalls);
      assertEquals(0, owner.calls);
      assertSame(original.disclosure(), resized.disclosure());
      owner.revision++;
      owner.refresh();
      assertEquals("lane.stale", code(resized.select("key:two")));
      assertEquals(0, owner.calls);
      owner.readable = false;
      assertThrows(PolicyRefusal.class, () -> resized.reproject(PLANE, 64));
    }
  }

  @Test
  void reprojectionRefusesAnInvalidBudgetOrForeignAxisWithoutChangingTheOriginal() {
    try (var owner = new Owner();
        var control = owner.control()) {
      var original = frame(control);
      assertThrows(IllegalArgumentException.class, () -> original.reproject(PLANE, 0));
      var foreign =
          new TimeLane.Plane(
              new TimeLane.Viewport(new TimeCurve.Domain("test:another_axis"), 0, 10, 100),
              0,
              10,
              100);
      assertThrows(IllegalArgumentException.class, () -> original.reproject(foreign, 64));
      assertEquals(2, original.points().total());
      assertEquals(0, owner.calls);
    }
  }
}
