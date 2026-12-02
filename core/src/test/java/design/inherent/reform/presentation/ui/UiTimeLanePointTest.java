package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.operation.OperationDescriptor;
import design.inherent.reform.operation.OperationScope;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.lang.invoke.MethodHandles;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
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
    boolean readable = true, editable = true, mismatch, missing, failAfterEntry, wrongTextDomain;
    int calls, proposals;
    UiActionResult requested;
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
                  if (requested != null) return requested;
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
                  return wrongTextDomain && p.tick() == 42
                      ? new TimeLane.Position(
                          new TimeCurve.Sample(new TimeCurve.Domain("test:other"), p.tick()),
                          p.value())
                      : position(p.tick(), p.value());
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

  private static UiTimeLanePoint.TextAdapter<Point> integerText() {
    return new UiTimeLanePoint.TextAdapter<>() {
      public UiTimeLanePoint.EntryText format(Point point) {
        return new UiTimeLanePoint.EntryText(
            Integer.toString(point.tick()), Integer.toString(point.value()));
      }

      public DecodedValue<Point> parse(Point basis, UiTimeLanePoint.EntryText input) {
        try {
          int time = new java.math.BigDecimal(input.time()).intValueExact();
          int value = new java.math.BigDecimal(input.value()).intValueExact();
          return DecodedValue.success(new Point(time, value, basis.curve()));
        } catch (NumberFormatException | ArithmeticException invalid) {
          return DecodedValue.failure(
              Issue.error(
                  "owner.exact_integer_text",
                  FieldPath.ROOT,
                  "Enter whole authored ticks and values without rounding."));
        }
      }
    };
  }

  @Test
  void exactIntegerTextUsesTheSameCompletePointCommandWithoutCoordinatePropose() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var text = new UiTimeLanePoint.EntryText("00042.000", "11");
      var preview = edit.previewText(capture, integerText(), text);
      assertInstanceOf(UiActionResult.Applied.class, preview.result());
      assertEquals(new Point(24, 7, 2), owner.point);
      assertEquals(0, owner.calls);
      assertEquals(
          0, owner.proposals, "Exact parsing must not enter the double coordinate adapter");
      var result = edit.commitText(capture, integerText(), text);
      assertInstanceOf(UiActionResult.Applied.class, result.result());
      assertEquals(new Point(42, 11, 2), owner.point);
      assertEquals(1, owner.calls);
      assertEquals(1, owner.history.size());
      assertEquals(new Point(900, 91, 4), owner.unrelated);
      assertEquals("00042.000", text.time(), "The raw text is not reformatted by a preview/commit");
      owner.point = owner.history.removeLast();
      assertEquals(new Point(24, 7, 2), owner.point);
    }
  }

  @Test
  void invalidCurrentTextNeverCommitsThePriorValidPointProposal() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      edit.previewText(capture, integerText(), new UiTimeLanePoint.EntryText("42", "11"));
      for (String invalid : List.of("", "42.1", "9007199254740993", "NaN", " 42 ")) {
        var text = new UiTimeLanePoint.EntryText(invalid, "11");
        var refused = edit.commitText(capture, integerText(), text);
        assertInstanceOf(UiActionResult.Refused.class, refused.result(), invalid);
        assertEquals(invalid, text.time());
        assertEquals(
            new Point(42, 11, 2), edit.state().snapshot().value().proposal().orElseThrow());
        assertEquals(new Point(24, 7, 2), owner.point);
        assertEquals(0, owner.calls);
        assertTrue(owner.history.isEmpty());
      }
    }
  }

  @Test
  void exactParserCannotBypassTheCompleteOwnerType() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var refused =
          edit.commitText(capture, integerText(), new UiTimeLanePoint.EntryText("42", "101"));
      assertInstanceOf(UiActionResult.Refused.class, refused.result());
      assertEquals(new Point(24, 7, 2), edit.state().snapshot().value().proposal().orElseThrow());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void exactTextNoOpCancelsWithoutAnotherOriginalHistoryEntry() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var result =
          edit.commitText(capture, integerText(), new UiTimeLanePoint.EntryText("24.000", "07"));
      assertInstanceOf(UiActionResult.Applied.class, result.result());
      assertEquals(UiValueGesture.Phase.CANCELLED, edit.state().snapshot().value().phase());
      assertEquals(0, owner.calls);
      assertTrue(owner.history.isEmpty());
    }
  }

  @Test
  void parserWarningsAndActualOwnerRefusalBothSurvive() {
    var warning =
        new Issue(
            "owner.exact_spelling",
            Issue.Severity.WARNING,
            FieldPath.ROOT,
            List.of(),
            Map.of(),
            "This spelling is accepted by the original integer parser.");
    var adapter =
        new UiTimeLanePoint.TextAdapter<Point>() {
          public UiTimeLanePoint.EntryText format(Point point) {
            return integerText().format(point);
          }

          public DecodedValue<Point> parse(Point basis, UiTimeLanePoint.EntryText input) {
            var parsed = integerText().parse(basis, input);
            return new DecodedValue<>(
                parsed.value(), parsed.report().and(new ValidationReport(List.of(warning), true)));
          }
        };
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var preview = edit.previewText(capture, adapter, new UiTimeLanePoint.EntryText("900", "11"));
      assertInstanceOf(UiActionResult.Applied.class, preview.result());
      assertEquals(List.of(warning), preview.report().issues());
      var refused = edit.commitText(capture, adapter, new UiTimeLanePoint.EntryText("900", "11"));
      assertInstanceOf(UiActionResult.Refused.class, refused.result());
      assertEquals(warning, refused.report().issues().getFirst());
      assertTrue(
          refused.report().issues().stream().anyMatch(i -> i.code().equals("owner.occupied_tick")));
      assertEquals(refused.report(), ((UiActionResult.Refused) refused.result()).report());
      assertEquals(1, owner.calls);
      assertTrue(owner.history.isEmpty());
    }
  }

  @Test
  void unexpectedParserFailureRetainsItsCauseAndEntersNoOwner() {
    var failure = new IllegalStateException("original text parser failure");
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var adapter =
          new UiTimeLanePoint.TextAdapter<Point>() {
            public UiTimeLanePoint.EntryText format(Point point) {
              return integerText().format(point);
            }

            public DecodedValue<Point> parse(Point basis, UiTimeLanePoint.EntryText input) {
              throw failure;
            }
          };
      assertSame(
          failure,
          assertThrows(
              IllegalStateException.class,
              () -> edit.commitText(capture, adapter, new UiTimeLanePoint.EntryText("42", "11"))));
      assertEquals(UiValueGesture.Phase.ACTIVE, edit.state().snapshot().value().phase());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void changedSourceAndAuthorityRejectExactEntryBeforeCallingTheParser() {
    for (boolean authority : List.of(false, true)) {
      try (var owner = new Owner();
          var edit = owner.edit()) {
        var capture = edit.begin().capture().orElseThrow();
        if (authority) owner.editable = false;
        else owner.revision++;
        owner.refresh();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var adapter =
            new UiTimeLanePoint.TextAdapter<Point>() {
              public UiTimeLanePoint.EntryText format(Point point) {
                return integerText().format(point);
              }

              public DecodedValue<Point> parse(Point basis, UiTimeLanePoint.EntryText input) {
                calls.incrementAndGet();
                return integerText().parse(basis, input);
              }
            };
        assertInstanceOf(
            UiActionResult.Refused.class,
            edit.commitText(capture, adapter, new UiTimeLanePoint.EntryText("42", "11")).result());
        assertEquals(0, calls.get());
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void foreignCaptureAndForeignProposedDomainCannotEnterTheOwner() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      var other = new UiValueGesture.Capture(UUID.randomUUID());
      assertInstanceOf(
          UiActionResult.Refused.class,
          edit.commitText(other, integerText(), new UiTimeLanePoint.EntryText("42", "11"))
              .result());
      owner.wrongTextDomain = true;
      var refused =
          edit.commitText(capture, integerText(), new UiTimeLanePoint.EntryText("42", "11"));
      assertInstanceOf(UiActionResult.Refused.class, refused.result());
      assertEquals("lane.point_domain", refused.report().issues().getFirst().code());
      assertEquals(new Point(24, 7, 2), edit.state().snapshot().value().proposal().orElseThrow());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void acceptedTextIsReadOnlyAndItsCapturedReadCannotRevive() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      owner.editable = false;
      owner.refresh();
      var first =
          assertInstanceOf(UiProjectionAttempt.Value.class, edit.captureText(integerText()));
      assertEquals(new UiTimeLanePoint.EntryText("24", "7"), first.value());
      owner.readable = false;
      owner.refresh();
      assertFalse(first.disclosure().allowed());
      assertInstanceOf(UiProjectionAttempt.Failed.class, edit.captureText(integerText()));
      owner.readable = true;
      owner.grant =
          UiDisclosure.capture(
              () -> {
                if (!owner.readable) throw new PolicyRefusal("owner.read_denied", "Private point");
              });
      owner.refresh();
      assertInstanceOf(UiProjectionAttempt.Value.class, edit.captureText(integerText()));
      assertFalse(first.disclosure().allowed());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void exactTextEnteredFailureCannotBeReplayedAsAnotherCommit() {
    try (var owner = new Owner();
        var edit = owner.edit()) {
      var capture = edit.begin().capture().orElseThrow();
      owner.failAfterEntry = true;
      var text = new UiTimeLanePoint.EntryText("42", "11");
      assertThrows(
          IllegalStateException.class, () -> edit.commitText(capture, integerText(), text));
      assertEquals(new Point(42, 11, 2), owner.point);
      assertEquals(UiValueGesture.Phase.SUBMITTING, edit.state().snapshot().value().phase());
      assertInstanceOf(
          UiActionResult.Refused.class, edit.commitText(capture, integerText(), text).result());
      assertEquals(1, owner.calls);
      assertEquals(1, owner.history.size());
    }
  }

  @Test
  void exactTextHasAnExplicitCombinedAllowanceAndHonestReportShape() {
    assertDoesNotThrow(() -> new UiTimeLanePoint.EntryText("x".repeat(4095), "y"));
    assertThrows(
        IllegalArgumentException.class, () -> new UiTimeLanePoint.EntryText("x".repeat(4096), "y"));
    assertThrows(NullPointerException.class, () -> new UiTimeLanePoint.EntryText(null, "1"));
    var refusal = new PolicyRefusal("owner.text", "Repair the text.");
    assertThrows(
        IllegalArgumentException.class,
        () -> new UiTimeLanePoint.TextAttempt(new UiActionResult.Applied(), refusal.report()));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UiTimeLanePoint.TextAttempt(
                new UiActionResult.Refused(refusal.report(), Optional.empty()),
                ValidationReport.VALID));
  }

  private static UiTimeLanePoint.Presentation pointFrame(UiTimeLanePoint<?, ?> edit) {
    var attempt = edit.capture();
    if (attempt instanceof UiProjectionAttempt.Value<UiTimeLanePoint.Presentation> value)
      return value.value();
    throw new AssertionError("Expected an admitted point presentation: " + attempt);
  }

  @Test
  void pendingEditReadinessUsesActualCachedOperationWithoutInventingAnEditReceipt() {
    try (var owner = new Owner();
        var edit = owner.edit();
        var operations =
            new OperationScope(
                owner.context,
                owner.context.access(() -> true, () -> true),
                OperationScope.Limits.STANDARD)) {
      var descriptor =
          new OperationDescriptor<Integer, String>(
              DocumentId.parse("test:point_edit"),
              ValueTypes.integer(0, 10),
              OwnerContext.Right.READ,
              Set.of(OperationDescriptor.Effect.INSPECT),
              Set.of(OperationDescriptor.EntryPoint.GUI));
      var firstWork = new CompletableFuture<String>();
      var secondWork = new CompletableFuture<String>();
      operations.register(descriptor, (running, input) -> input == 0 ? firstWork : secondWork);
      operations.freeze();
      var actual = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
      owner.requested = new UiActionResult.Pending(actual);
      var capture = edit.begin().capture().orElseThrow();
      assertSame(
          owner.requested,
          edit.commitText(capture, integerText(), new UiTimeLanePoint.EntryText("42", "11"))
              .result());
      assertFalse(pointFrame(edit).editing().available());
      owner.refresh();
      assertFalse(pointFrame(edit).editing().available());
      assertInstanceOf(UiActionResult.Refused.class, edit.begin().result());
      firstWork.complete("Owner produced a result; not an edit/save receipt");
      // Reading the presentation does not poll services or observe completion until host update.
      assertFalse(pointFrame(edit).editing().available());
      owner.refresh();
      assertTrue(pointFrame(edit).editing().available());
      assertEquals(UiValueGesture.Phase.SUBMITTED, edit.state().snapshot().value().phase());
      assertEquals(new Point(24, 7, 2), owner.point);
      assertTrue(owner.history.isEmpty());
      assertEquals(1, owner.calls);
      var next = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 1);
      owner.requested = new UiActionResult.Pending(next);
      var second = edit.begin().capture().orElseThrow();
      assertInstanceOf(
          UiActionResult.Applied.class,
          edit.previewText(second, integerText(), new UiTimeLanePoint.EntryText("43", "12"))
              .result());
      assertSame(owner.requested, edit.commit(second));
      // A cached terminal result for the FIRST request cannot authorize the second request.
      assertFalse(pointFrame(edit).editing().available());
      owner.refresh();
      assertFalse(pointFrame(edit).editing().available());
      owner.root.close();
      assertFalse(next.snapshot().cancellationRequested());
      secondWork.complete("Still owned by the original service");
      assertTrue(next.snapshot().terminal());
      assertTrue(owner.context.isOpen());
      assertEquals(2, owner.calls);
    }
  }
}
