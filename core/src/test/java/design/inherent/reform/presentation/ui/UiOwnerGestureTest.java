package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UiOwnerGestureTest {
  record Stamp(UUID scene, long revision, int key) {}

  record Point(int tick, int value) {}

  /** An independent in-memory history owner, with no settings document or local accepted cell. */
  private static final class Owner implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope scope = UiScope.borrow(context, UiLimits.STANDARD);
    final ArrayDeque<Integer> undo = new ArrayDeque<>();
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Integer>> key;
    final UiRead<UiValueGesture.OwnedValue<Stamp, Integer>> read;
    final UiReadKey<Boolean> editKey;
    final UiRead<Boolean> editing;
    UUID scene = UUID.randomUUID();
    long revision = 1;
    int value = 7, unrelated = 91, calls;
    boolean readable = true, editable = true, failAfterEntry, readAcceptedValueForReadiness;
    UiObservation<UiValueGesture.OwnedValue<Stamp, Integer>> publication;
    UiObservation<Boolean> editPublication;
    long editRevision, publicationRevision;
    UiDisclosure disclosure = admission();
    UiValueGesture.OwnerEdit<Stamp, Integer> received;

    Owner() {
      this(128);
    }

    Owner(long retainedBytes) {
      key =
          new UiReadKey<>(
              DocumentId.parse("test:original_scene_key"),
              SnapshotPolicy.immutable(),
              SnapshotContext.Limits.CONFIGURATION,
              32768,
              ignored -> retainedBytes);
      editKey =
          new UiReadKey<>(
              DocumentId.parse("test:original_scene_editing"),
              SnapshotPolicy.immutable(),
              SnapshotContext.Limits.CONFIGURATION,
              32,
              ignored -> 1);
      publish();
      editing = scope.observe(editKey, () -> editPublication);
      read =
          scope.observe(
              key,
              new UiRead<>() {
                public UiObservation<UiValueGesture.OwnedValue<Stamp, Integer>> snapshot() {
                  return publication;
                }

                public UiDisclosure disclosure() {
                  return disclosure;
                }
              });
    }

    UiDisclosure admission() {
      return UiDisclosure.capture(
          () -> {
            if (!readable) throw new PolicyRefusal("owner.read_denied", "This key is private.");
          });
    }

    Stamp stamp() {
      return new Stamp(scene, revision, 24);
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              key.capture(new UiValueGesture.OwnedValue<>(stamp(), value)), ++publicationRevision);
      editPublication = new UiObservation.Available<>(editKey.capture(editable), ++editRevision);
    }

    void refresh() {
      publish();
      scope.refreshObservations();
    }

    UiValueGesture<Integer> gesture() {
      return UiGestures.owner(
          scope,
          read,
          ValueTypes.integer(0, 100),
          new UiCommand<>() {
            public java.util.List<UiRead<?>> dependencies() {
              return readAcceptedValueForReadiness
                  ? java.util.List.of(read, editing)
                  : java.util.List.of(editing);
            }

            public UiAvailability availability() {
              if (readAcceptedValueForReadiness) read.snapshot().value();
              return editing.snapshot().value()
                  ? UiAvailability.READY
                  : UiAvailability.blocked("owner.edit_denied", "This key is read-only.");
            }

            public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Integer> edit) {
              calls++;
              received = edit;
              // Actual owner entry checks its original scene/key/revision, not a UI revision.
              if (!readable || !editable || !stamp().equals(edit.stamp()))
                return new UiActionResult.Refused(
                    new PolicyRefusal("owner.stale", "Select the current original key.").report(),
                    Optional.empty());
              if (edit.value() < 0 || edit.value() > 100)
                throw new IllegalArgumentException("The owner rejects this value");
              undo.addLast(value);
              value = edit.value();
              revision++;
              if (failAfterEntry) throw new IllegalStateException("Owner receipt unavailable");
              return new UiActionResult.Applied();
            }
          });
    }

    void undo() {
      value = undo.removeLast();
      revision++;
      refresh();
    }

    public void close() {
      scope.close();
      context.close();
    }
  }

  private static String code(UiActionResult result) {
    return assertInstanceOf(UiActionResult.Refused.class, result)
        .report()
        .issues()
        .getFirst()
        .code();
  }

  private static UiValueGesture.Capture begin(UiValueGesture<Integer> gesture) {
    var started = gesture.begin(7);
    assertInstanceOf(UiActionResult.Applied.class, started.result());
    return started.capture().orElseThrow();
  }

  @Test
  void manyLocalSamplesSubmitTheOriginalStampOnceAndTheOwnerAloneOwnsUndo() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var original = owner.stamp();
      var capture = begin(gesture);
      for (int i = 8; i <= 40; i++)
        assertInstanceOf(UiActionResult.Applied.class, gesture.update(capture, i));
      assertEquals(7, owner.value);
      assertEquals(0, owner.calls);
      assertTrue(owner.undo.isEmpty());
      assertInstanceOf(UiActionResult.Applied.class, gesture.commit(capture));
      assertEquals(new UiValueGesture.OwnerEdit<>(original, 40), owner.received);
      assertEquals(1, owner.calls);
      assertEquals(1, owner.undo.size());
      assertEquals(40, owner.value);
      assertEquals(91, owner.unrelated);
      assertEquals("gesture.commit_applied", code(gesture.cancel(capture)));
      owner.undo();
      assertEquals(7, owner.value);
      assertEquals(91, owner.unrelated);
    }
  }

  @Test
  void unchangedValueWithAChangedOwnerRevisionWithdrawsTheProposal() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var capture = begin(gesture);
      owner.revision++;
      owner.refresh();
      assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      assertEquals("gesture.stale", code(gesture.commit(capture)));
      assertEquals(0, owner.calls);
      assertEquals(7, owner.value);
    }
  }

  @Test
  void unchangedOwnerPublicationPreservesTheOriginalCaptureAndStamp() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var original = owner.stamp();
      var capture = begin(gesture);
      gesture.update(capture, 18);
      // A refreshed cached publication is not a new owner edit, target or authority grant.
      owner.publish();
      owner.scope.refreshObservations();
      assertEquals(UiValueGesture.Phase.ACTIVE, gesture.state().snapshot().value().phase());
      assertInstanceOf(UiActionResult.Applied.class, gesture.update(capture, 24));
      assertInstanceOf(UiActionResult.Applied.class, gesture.commit(capture));
      assertEquals(new UiValueGesture.OwnerEdit<>(original, 24), owner.received);
      assertEquals(1, owner.undo.size());
      assertEquals(1, owner.calls);
      assertEquals(
          7, owner.read.snapshot().value().value(), "No implicit accepted-value publication");
      owner.refresh();
      assertEquals(24, owner.read.snapshot().value().value());
    }
  }

  @Test
  void originalSourceCanAlsoBeDeclaredForCachedCommandReadiness() {
    try (var owner = new Owner()) {
      owner.readAcceptedValueForReadiness = true;
      try (var gesture = owner.gesture()) {
        var capture = begin(gesture);
        assertInstanceOf(UiActionResult.Applied.class, gesture.update(capture, 24));
        assertInstanceOf(UiActionResult.Applied.class, gesture.commit(capture));
        assertEquals(1, owner.calls);
        assertEquals(1, owner.undo.size());
        assertEquals(24, owner.received.value());
      }
    }
  }

  @Test
  void finalOwnerCheckRejectsReplacementEvenBeforeTheCachedReadIsRefreshed() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var capture = begin(gesture);
      var original = owner.stamp();
      owner.scene = UUID.randomUUID();
      assertEquals("owner.stale", code(gesture.commit(capture)));
      assertEquals(original, owner.received.stamp());
      assertEquals(1, owner.calls);
      assertTrue(owner.undo.isEmpty());
      assertEquals(7, owner.value);
    }
  }

  @Test
  void readAndEditWithdrawalCannotReviveAnOldCapture() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var capture = begin(gesture);
      var retained = gesture.state();
      var disclosure = retained.disclosure();
      owner.readable = false;
      assertFalse(disclosure.allowed());
      assertInstanceOf(UiObservation.Unavailable.class, retained.snapshot());
      owner.readable = true;
      owner.disclosure = owner.admission();
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit(capture));
      assertEquals(0, owner.calls);
      gesture.cancel(capture);
      capture = begin(gesture);
      owner.editable = false;
      owner.refresh();
      assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      owner.editable = true;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit(capture));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void cancellationAndAttachmentRetirementEnterNoOwnerCommand() {
    try (var owner = new Owner()) {
      var gesture = owner.gesture();
      var capture = begin(gesture);
      gesture.update(capture, 18);
      assertInstanceOf(UiActionResult.Applied.class, gesture.cancel(capture));
      assertEquals(0, owner.calls);
      capture = begin(gesture);
      gesture.close();
      assertInstanceOf(UiActionResult.Refused.class, gesture.update(capture, 19));
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit(capture));
      assertEquals(0, owner.calls);
      assertEquals(7, owner.value);
    }
  }

  @Test
  void uncertainEnteredEditIsNotRetriedCancelledOrUndone() {
    try (var owner = new Owner();
        var gesture = owner.gesture()) {
      var capture = begin(gesture);
      gesture.update(capture, 18);
      owner.failAfterEntry = true;
      assertThrows(IllegalStateException.class, () -> gesture.commit(capture));
      assertEquals(18, owner.value);
      assertEquals(1, owner.undo.size());
      assertEquals(1, owner.calls);
      var state = gesture.state().snapshot().value();
      assertEquals(UiValueGesture.Phase.SUBMITTING, state.phase());
      assertFalse(state.report().complete());
      assertEquals("gesture.not_active", code(gesture.commit(capture)));
      assertEquals("gesture.commit_requested", code(gesture.cancel(capture)));
      assertEquals("gesture.commit_pending", code(gesture.begin(19).result()));
      assertEquals(1, owner.calls);
      assertEquals(18, owner.value);
    }
  }

  @Test
  void capturedOwnerPayloadCountsAgainstTheProposalBudget() {
    try (var owner = new Owner(16384);
        var gesture = owner.gesture()) {
      assertEquals("gesture.proposal_budget", code(gesture.begin(7).result()));
      assertEquals(0, owner.calls);
      assertTrue(owner.undo.isEmpty());
    }
  }

  @Test
  void readinessCannotReadUndeclaredStateOrWriteEvenDeclaredState() {
    for (boolean writing : new boolean[] {false, true}) {
      try (var owner = new Owner()) {
        var local =
            owner.scope.local(
                new design.inherent.reform.presentation.ViewStateKey<>(
                    DocumentId.parse("test:unrelated_readiness"), ValueTypes.integer(0, 100)),
                7);
        try (var gesture =
            UiGestures.owner(
                owner.scope,
                owner.read,
                ValueTypes.integer(0, 100),
                new UiCommand<>() {
                  public java.util.List<UiRead<?>> dependencies() {
                    return writing ? java.util.List.of(local) : java.util.List.of();
                  }

                  public UiAvailability availability() {
                    if (writing) local.replace(18);
                    else local.snapshot();
                    return UiAvailability.READY;
                  }

                  public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Integer> edit) {
                    fail("No owner command may enter through invalid readiness");
                    return new UiActionResult.Applied();
                  }
                })) {
          assertEquals(
              writing ? "ui.write_in_pure_phase" : "ui.undeclared_dependency",
              code(gesture.begin(7).result()));
          assertEquals(7, local.snapshot().value());
          assertEquals(7, owner.value);
        }
      }
    }
  }

  @Test
  void timeAndValueCanCommitAsOneTypedOwnerEditWithoutAnIntermediateHistory() {
    var type =
        design.inherent.reform.definition.RecordTypes.record(
                java.lang.invoke.MethodHandles.lookup(), Point.class)
            .field(
                "tick",
                design.inherent.reform.definition.FieldKey.of("tick", ValueTypes.integer(0, 1000)))
            .field(
                "value",
                design.inherent.reform.definition.FieldKey.of("value", ValueTypes.integer(0, 100)))
            .build();
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var stamp = new Stamp(UUID.randomUUID(), 1, 24);
      var original = new Point(24, 7);
      var current = new Point[] {original};
      var history = new ArrayDeque<Point>();
      var key =
          new UiReadKey<UiValueGesture.OwnedValue<Stamp, Point>>(
              DocumentId.parse("test:original_scene_point"),
              SnapshotPolicy.immutable(),
              SnapshotContext.Limits.CONFIGURATION,
              512,
              ignored -> 128);
      var publication =
          new UiObservation.Available<>(
              key.capture(new UiValueGesture.OwnedValue<>(stamp, original)), 1);
      var read = scope.observe(key, () -> publication);
      try (var gesture =
          UiGestures.owner(
              scope,
              read,
              type,
              new UiCommand<>() {
                public UiAvailability availability() {
                  return UiAvailability.READY;
                }

                public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Point> edit) {
                  assertEquals(stamp, edit.stamp());
                  history.addLast(current[0]);
                  current[0] = edit.value();
                  return new UiActionResult.Applied();
                }
              })) {
        var capture = gesture.begin(original).capture().orElseThrow();
        for (int tick = 25; tick <= 48; tick++)
          assertInstanceOf(
              UiActionResult.Applied.class, gesture.update(capture, new Point(tick, tick - 8)));
        assertEquals(original, current[0]);
        assertTrue(history.isEmpty());
        assertInstanceOf(UiActionResult.Applied.class, gesture.commit(capture));
        assertEquals(new Point(48, 40), current[0]);
        assertEquals(1, history.size());
        current[0] = history.removeLast();
        assertEquals(original, current[0]);
      }
    }
  }
}
