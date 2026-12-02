package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.lang.invoke.MethodHandles;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Original typed point admission and one history entry; no native input or Replay claim. */
class UiTimeLanePointTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:authored_ticks");

  private record Stamp(UUID scene, long revision, String keyId) {}

  private record Point(int tick, int value, int curve) {}

  private static ValueType<Point> type() {
    return RecordTypes.record(MethodHandles.lookup(), Point.class)
        .field("tick", FieldKey.of("tick", ValueTypes.integer(0, 1000)))
        .field("value", FieldKey.of("value", ValueTypes.integer(0, 100)))
        .field("curve", FieldKey.of("curve", ValueTypes.integer(0, 5)))
        .build();
  }

  private static <T> UiReadKey<T> key(String id, long bytes) {
    return new UiReadKey<>(
        DocumentId.parse(id),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        65536,
        ignored -> bytes);
  }

  private static final class Owner implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final UiReadKey<UiTimeLane.Source<Stamp>> laneKey = key("test:point_lane", 32768);
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Point>> pointKey;
    final UiReadKey<Boolean> editingKey = key("test:point_editing", 1);
    final UiRead<UiTimeLane.Source<Stamp>> laneRead;
    final UiRead<UiValueGesture.OwnedValue<Stamp, Point>> pointRead;
    final UiRead<Boolean> editingRead;
    final UiTimeLane<Stamp> lane;
    final ArrayDeque<Point> history = new ArrayDeque<>();
    final Point unrelated = new Point(900, 91, 4);
    final UUID scene = UUID.randomUUID();
    final Parameter<Double> parameter =
        new Parameter<>(
            "test:amount", ValueTypes.decimal(0, 100), 7d, Set.of(TimeCurve.Interpolation.STEP));
    Point point = new Point(24, 7, 2);
    long revision = 1, publication;
    boolean readable = true, editable = true, mismatch, missing, failAfterEntry;
    int calls, proposals;
    UiDisclosure grant =
        UiDisclosure.capture(
            () -> {
              if (!readable)
                throw new PolicyRefusal("owner.read_denied", "The original key is private.");
            });
    UiObservation<UiTimeLane.Source<Stamp>> lanePublication;
    UiObservation<UiValueGesture.OwnedValue<Stamp, Point>> pointPublication;
    UiObservation<Boolean> editingPublication;

    Owner() {
      this(128);
    }

    Owner(long pointBytes) {
      pointKey = key("test:original_point", pointBytes);
      publish();
      laneRead = root.observe(laneKey, () -> lanePublication);
      pointRead =
          root.observe(
              pointKey,
              new UiRead<>() {
                public UiObservation<UiValueGesture.OwnedValue<Stamp, Point>> snapshot() {
                  return pointPublication;
                }

                public UiDisclosure disclosure() {
                  return grant;
                }
              });
      editingRead = root.observe(editingKey, () -> editingPublication);
      lane =
          new UiTimeLane<>(
              root,
              parameter,
              laneRead,
              new UiCommand<>() {
                public UiAvailability availability() {
                  return UiAvailability.READY;
                }

                public UiActionResult invoke(UiTimeLane.Selection<Stamp> selected) {
                  throw new AssertionError("Point editing must not invoke the selection service");
                }
              });
    }

    Stamp stamp() {
      return new Stamp(scene, revision, "key:selected");
    }

    void publish() {
      var stamp = stamp();
      var prepared =
          TimeLane.prepare(
              TICKS,
              List.of(
                  new TimeLane.Entry(
                      "key:selected",
                      new TimeCurve.Key(point.tick(), point.value(), TimeCurve.Interpolation.STEP)),
                  new TimeLane.Entry(
                      "key:unrelated",
                      new TimeCurve.Key(
                          unrelated.tick(), unrelated.value(), TimeCurve.Interpolation.STEP))),
              Set.of(TimeCurve.Interpolation.STEP));
      lanePublication =
          new UiObservation.Available<>(
              laneKey.capture(
                  new UiTimeLane.Source<>(
                      parameter,
                      stamp,
                      prepared,
                      Optional.of(missing ? "key:missing" : stamp.keyId()))),
              ++publication);
      pointPublication =
          new UiObservation.Available<>(
              pointKey.capture(
                  new UiValueGesture.OwnedValue<>(
                      mismatch ? new Stamp(scene, revision + 1, stamp.keyId()) : stamp, point)),
              publication);
      editingPublication = new UiObservation.Available<>(editingKey.capture(editable), publication);
    }

    void refresh() {
      publish();
      root.refreshObservations();
    }

    UiTimeLanePoint<Stamp, Point> edit() {
      return lane.editPoints(
          new UiTimeLanePoint.Binding<>(
              pointRead,
              type(),
              new UiCommand<>() {
                public List<UiRead<?>> dependencies() {
                  return List.of(pointRead, editingRead);
                }

                public UiAvailability availability() {
                  return editingRead.snapshot().value()
                      ? UiAvailability.READY
                      : UiAvailability.blocked("owner.read_only", "The scene is read-only.");
                }

                public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Point> edit) {
                  calls++;
                  if (!readable || !editable || !stamp().equals(edit.stamp()))
                    return new UiActionResult.Refused(
                        new PolicyRefusal("owner.stale", "The key changed.").report(),
                        Optional.empty());
                  if (edit.value().tick() == unrelated.tick())
                    return new UiActionResult.Refused(
                        new PolicyRefusal("owner.occupied_tick", "Another key occupies this tick.")
                            .report(),
                        Optional.empty());
                  assertEquals(point.curve(), edit.value().curve());
                  history.addLast(point);
                  point = edit.value();
                  revision++;
                  if (failAfterEntry)
                    throw new IllegalStateException("Original history receipt unavailable");
                  return new UiActionResult.Applied();
                }
              },
              Stamp::keyId,
              new UiTimeLanePoint.Projection<>() {
                public TimeLane.Position coordinates(Point p) {
                  return position(p.tick(), p.value());
                }

                public Point propose(Point p, TimeLane.Position next) {
                  proposals++;
                  if (next.sample().time() != Math.rint(next.sample().time())
                      || next.value() != Math.rint(next.value()))
                    throw new PolicyRefusal(
                        "owner.exact_integer", "Enter an exact authored tick and value.");
                  return new Point(
                      Math.toIntExact((long) next.sample().time()),
                      Math.toIntExact((long) next.value()),
                      p.curve());
                }
              }));
    }

    public void close() {
      root.close();
      context.close();
    }
  }

  private static TimeLane.Position position(double tick, double value) {
    return new TimeLane.Position(new TimeCurve.Sample(TICKS, tick), value);
  }

  @Test
  void manyTypedProposalsBecomeOneCoupledOriginalHistoryEntryAndNoLaneCopy() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var original = owner.point;
      var capture = edit.begin().capture().orElseThrow();
      for (int tick = 25; tick <= 48; tick++)
        assertInstanceOf(
            UiActionResult.Applied.class, edit.move(capture, position(tick, tick - 8)));
      assertEquals(0, owner.calls);
      assertEquals(original, owner.point);
      assertEquals(position(48, 40), edit.presentation().snapshot().value().position());
      assertInstanceOf(UiActionResult.Applied.class, edit.commit(capture));
      assertEquals(new Point(48, 40, 2), owner.point);
      assertEquals(1, owner.calls);
      assertEquals(1, owner.history.size());
      assertEquals(new Point(900, 91, 4), owner.unrelated);
      // This is the original model history, not a native Undo shortcut or actual shader service.
      owner.point = owner.history.removeLast();
      owner.revision++;
      owner.refresh();
      assertEquals(original, owner.point);
      assertEquals(position(24, 7), edit.presentation().snapshot().value().position());
    }
  }

  @Test
  void returningToTheCompleteOriginalPointCreatesNoHistoryEntry() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      edit.move(capture, position(30, 9));
      edit.move(capture, position(24, 7));
      assertInstanceOf(UiActionResult.Applied.class, edit.commit(capture));
      assertEquals(0, owner.calls);
      assertTrue(owner.history.isEmpty());
      assertEquals(UiValueGesture.Phase.CANCELLED, edit.state().snapshot().value().phase());
    }
  }

  @Test
  void fractionalTimeIsRefusedRatherThanRoundedAndTheSameGestureCanContinue() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      assertInstanceOf(UiActionResult.Refused.class, edit.move(capture, position(24.5, 8)));
      assertEquals(position(24, 7), edit.presentation().snapshot().value().position());
      assertInstanceOf(UiActionResult.Applied.class, edit.move(capture, position(25, 8)));
      assertInstanceOf(UiActionResult.Applied.class, edit.commit(capture));
      assertEquals(new Point(25, 8, 2), owner.point);
    }
  }

  @Test
  void fullPointCodecRejectsOutOfDomainValuesWithoutAnOwnerEdit() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      assertInstanceOf(UiActionResult.Refused.class, edit.move(capture, position(25, 101)));
      assertEquals(0, owner.calls);
      assertTrue(owner.history.isEmpty());
      assertEquals(new Point(24, 7, 2), owner.point);
    }
  }

  @Test
  void mismatchedOwnerStampAndMissingRequestedSelectionNeverRetargetThePoint() {
    for (boolean mismatch : List.of(true, false)) {
      try (var owner = new Owner()) {
        owner.mismatch = mismatch;
        owner.missing = !mismatch;
        owner.refresh();
        try (var edit = owner.edit()) {
          assertThrows(PolicyRefusal.class, edit::begin);
          assertEquals(0, owner.calls);
        }
      }
    }
  }

  @Test
  void samePointAtAnotherRevisionCancelsRatherThanRevivingTheOldCapture() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      edit.move(capture, position(30, 9));
      owner.revision++;
      owner.refresh();
      assertEquals(UiValueGesture.Phase.REFUSED, edit.state().snapshot().value().phase());
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void readOnlyRetainsTheActualPointAndExplainsWhyItCannotBeEdited() {
    try (var owner = new Owner()) {
      owner.editable = false;
      owner.refresh();
      try (var edit = owner.edit()) {
        var view = edit.presentation().snapshot().value();
        assertEquals(position(24, 7), view.position());
        assertFalse(view.editing().available());
        assertThrows(PolicyRefusal.class, edit::begin);
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void readWithdrawalHidesPointCoordinatesAndRestorationDoesNotReviveACapture() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      owner.readable = false;
      assertThrows(PolicyRefusal.class, () -> edit.presentation().snapshot().value());
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      owner.readable = true;
      owner.grant = UiDisclosure.OPEN;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void occupiedDestinationIsOneOriginalRefusalAndDoesNotDeleteAnotherKey() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      assertInstanceOf(UiActionResult.Applied.class, edit.move(capture, position(900, 12)));
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      assertEquals(new Point(24, 7, 2), owner.point);
      assertTrue(owner.history.isEmpty());
      assertEquals(new Point(900, 91, 4), owner.unrelated);
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void enteredOwnerFailureDoesNotImplyRollbackOrPermitAnotherCommit() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      edit.move(capture, position(30, 9));
      owner.failAfterEntry = true;
      assertThrows(IllegalStateException.class, () -> edit.commit(capture));
      assertEquals(new Point(30, 9, 2), owner.point);
      assertEquals(1, owner.history.size());
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void foreignTimeDomainCannotReachTheOwnerProjectionOrCommand() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var other =
          new TimeLane.Position(new TimeCurve.Sample(new TimeCurve.Domain("test:other"), 30), 9);
      assertInstanceOf(UiActionResult.Refused.class, edit.move(capture, other));
      assertEquals(0, owner.proposals);
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void cancellationAndLaneRetirementNeverCommitOrCloseTheOriginalOwner() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      edit.move(capture, position(30, 9));
      assertInstanceOf(UiActionResult.Applied.class, edit.cancel(capture));
      assertInstanceOf(UiActionResult.Refused.class, edit.commit(capture));
      owner.lane.close();
      assertThrows(PolicyRefusal.class, edit::begin);
      assertTrue(owner.context.isOpen());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void largeLaneDoesNotBecomeTheGesturesRetainedPointBasisButAnOversizedPointRefuses() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      assertTrue(
          edit.begin().capture().isPresent(),
          "The 32 KiB lane is a borrowed dependency, not a copied 16 KiB gesture basis");
    }
    try (var owner = new Owner(17000);
        var edit = owner.edit()) {
      assertInstanceOf(UiActionResult.Refused.class, edit.begin().result());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void missingSelectionCaptureHasItsOriginalRefusalWithoutDestroyingLaneSelection() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      owner.missing = true;
      owner.refresh();
      var captured = edit.capture();
      assertInstanceOf(UiProjectionAttempt.Failed.class, captured);
      assertTrue(
          owner.lane.capture(
                  new TimeLane.Plane(new TimeLane.Viewport(TICKS, 0, 1000, 200), 0, 100, 100), 64)
              instanceof UiProjectionAttempt.Value<?>);
      assertEquals(0, owner.calls);
    }
  }
}
