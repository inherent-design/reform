package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Original cached view publication and command; no native gesture or authored edit claim. */
class TimeLaneNavigationTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:window_ticks");

  private static <T> UiReadKey<T> key(String name) {
    return new UiReadKey<>(
        DocumentId.parse(name),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        32768,
        ignored -> 1024);
  }

  private static final class Original implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope scope = UiScope.borrow(context, UiLimits.STANDARD);
    final Parameter<Double> parameter =
        new Parameter<>(
            "test:brightness", ValueTypes.decimal(0, 10), 1d, Set.of(TimeCurve.Interpolation.STEP));
    final TimeLane lane =
        TimeLane.prepare(
            TICKS,
            List.of(
                new TimeLane.Entry(
                    "key:offscreen", new TimeCurve.Key(50, 5, TimeCurve.Interpolation.STEP))),
            Set.of(TimeCurve.Interpolation.STEP));
    final UiReadKey<UiTimeLane.Source<Long>> sourceKey = key("test:window_lane");
    final UiReadKey<TimeLaneParts.Window> windowKey = key("test:window_source");
    final UiReadKey<Boolean> readyKey = key("test:window_ready");
    TimeLaneParts.Window window = new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 120);
    long stamp = 1, publication;
    int reads, calls;
    boolean readable = true, available = true, publishNoop = true, failAfterEntry, failAvailability;
    Optional<String> selected = Optional.of("key:offscreen");
    UiDisclosure grant =
        UiDisclosure.capture(
            () -> {
              if (!readable) throw new PolicyRefusal("owner.private", "This view is private.");
            });
    UiObservation<UiTimeLane.Source<Long>> sourcePublication;
    UiObservation<TimeLaneParts.Window> windowPublication;
    UiObservation<Boolean> readiness;
    final UiRead<UiTimeLane.Source<Long>> source;
    final UiRead<TimeLaneParts.Window> bounds;
    final UiRead<Boolean> ready;
    final TimeLaneParts<Long> parts;
    UiActionResult response = new UiActionResult.Applied();

    Original() {
      publish();
      source =
          scope.observe(
              sourceKey,
              new UiRead<>() {
                public UiObservation<UiTimeLane.Source<Long>> snapshot() {
                  reads++;
                  return sourcePublication;
                }

                public UiDisclosure disclosure() {
                  return grant;
                }
              });
      bounds = scope.observe(windowKey, () -> windowPublication);
      ready = scope.observe(readyKey, () -> readiness);
      parts =
          new TimeLaneParts<>(
              UiText.of(Component.literal("Keys")),
              UiText.of(Component.literal("Original view")),
              parameter,
              source,
              new UiCommand<>() {
                public UiAvailability availability() {
                  return UiAvailability.READY;
                }

                public UiActionResult invoke(UiTimeLane.Selection<Long> ignored) {
                  return fail("View navigation must not select a key");
                }
              },
              bounds);
    }

    void publish() {
      long next = ++publication;
      sourcePublication =
          new UiObservation.Available<>(
              sourceKey.capture(new UiTimeLane.Source<>(parameter, stamp, lane, selected)), next);
      windowPublication = new UiObservation.Available<>(windowKey.capture(window), next);
      readiness = new UiObservation.Available<>(readyKey.capture(available), next);
    }

    void refresh() {
      publish();
      scope.refreshObservations();
    }

    UiCommand<TimeLaneParts.WindowChange<Long>> command() {
      return new UiCommand<>() {
        public List<UiRead<?>> dependencies() {
          return List.of(ready);
        }

        public UiAvailability availability() {
          if (failAvailability) throw new IllegalArgumentException("Original availability failure");
          return ready.snapshot().value()
              ? UiAvailability.READY
              : UiAvailability.blocked("owner.no_window", "Window navigation is unavailable.");
        }

        public UiActionResult invoke(TimeLaneParts.WindowChange<Long> change) {
          calls++;
          assertEquals(stamp, change.stamp());
          assertEquals(window, change.expected());
          if (response instanceof UiActionResult.Applied) {
            boolean changed = !window.equals(change.proposed());
            window = change.proposed();
            if (changed || publishNoop) publish();
          }
          if (failAfterEntry) throw new IllegalStateException("Entered view result unavailable");
          return response;
        }
      };
    }

    TimeLaneNavigation<Long> navigation() {
      return parts.navigation(scope, command());
    }

    public void close() {
      scope.close();
      context.close();
    }
  }

  private static TimeLaneNavigation<Long>.Frame frame(TimeLaneNavigation<Long> navigation) {
    return ((UiProjectionAttempt.Value<TimeLaneNavigation<Long>.Frame>) navigation.capture(200))
        .value();
  }

  @Test
  void newPanUsesCurrentOriginalWindowAfterEscapeBeforeNativeRemount() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var initial = owner.window;
      assertSame(owner.response, frame(navigation).pan(40));
      owner.scope.refreshObservations();
      var stillPresented = owner.window;
      assertNotEquals(initial, stillPresented);
      assertSame(owner.response, frame(navigation).restoreWindow(initial));
      owner.scope.refreshObservations();
      var current = frame(navigation);
      var origin = TimeLaneWidget.capturePanWindow(owner.stamp, stillPresented, current);
      assertEquals(
          initial,
          origin,
          "The new gesture starts from the current observed original, not the prior native paint");
      assertTrue(TimeLaneWidget.retainsPanWindow(stillPresented, stillPresented, origin));
      assertTrue(TimeLaneWidget.retainsPanWindow(initial, stillPresented, origin));
      assertSame(owner.response, current.pan(20));
      owner.scope.refreshObservations();
      assertSame(owner.response, frame(navigation).restoreWindow(origin));
      assertEquals(initial, owner.window, "Escape of the next pan restores its own actual origin");
      assertEquals(4, owner.calls);
      assertEquals(Optional.of("key:offscreen"), owner.selected);
    }
  }

  @Test
  void newPanCannotRetargetAChangedOriginalOrBorrowForeignDomainOrDeniedRead() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      long oldStamp = owner.stamp;
      var rendered = owner.window;
      owner.stamp++;
      owner.refresh();
      var current = frame(navigation);
      assertThrows(
          PolicyRefusal.class, () -> TimeLaneWidget.capturePanWindow(oldStamp, rendered, current));
      var foreign =
          new TimeLaneParts.Window(new TimeCurve.Domain("test:foreign"), 0, 10, 0, 10, 120);
      assertThrows(
          PolicyRefusal.class,
          () -> TimeLaneWidget.capturePanWindow(owner.stamp, foreign, current));
      owner.readable = false;
      assertThrows(
          PolicyRefusal.class,
          () -> TimeLaneWidget.capturePanWindow(owner.stamp, rendered, current));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void unchangedViewDoesNotEnterTheOwnerOrLatchTheNextRealMovement() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      owner.publishNoop = false;
      var current = frame(navigation);
      assertInstanceOf(UiActionResult.Applied.class, current.pan(0));
      assertInstanceOf(
          UiActionResult.Applied.class,
          current.zoom(100, .5),
          "An unchanged view must not latch a request that the original owner did not publish");
      assertEquals(1, owner.calls, "Only the actual zoom may enter the original window owner");
      assertEquals(2.5, owner.window.first());
      assertEquals(7.5, owner.window.last());
    }
  }

  @Test
  void everyUnchangedViewRequestRetainsTheCurrentFrameAndEntersNoOwner() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      owner.publishNoop = false;
      owner.window = new TimeLaneParts.Window(TICKS, 0, 60, 0, 10, 120);
      owner.refresh();
      var current = frame(navigation);
      assertInstanceOf(UiActionResult.Applied.class, current.pan(0));
      assertInstanceOf(UiActionResult.Applied.class, current.zoom(100, 1));
      assertInstanceOf(UiActionResult.Applied.class, current.panAndZoom(0, 100, 1));
      assertInstanceOf(UiActionResult.Applied.class, current.restoreWindow(owner.window));
      assertInstanceOf(UiActionResult.Applied.class, current.revealSelected());
      assertSame(current, frame(navigation));
      assertEquals(0, owner.calls);
      assertSame(owner.response, current.zoom(100, .5));
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void unchangedRequestsStillRecheckCurrentReadAvailabilityAndEnteredOutcomes() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var stale = frame(navigation);
      owner.stamp++;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, stale.pan(0));
      var unavailable = frame(navigation);
      owner.available = false;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, unavailable.pan(0));
      owner.available = true;
      owner.refresh();
      var unreadable = frame(navigation);
      owner.readable = false;
      assertInstanceOf(UiActionResult.Refused.class, unreadable.pan(0));
      assertEquals(0, owner.calls);
    }
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      owner.failAfterEntry = true;
      var current = frame(navigation);
      assertThrows(IllegalStateException.class, () -> current.pan(20));
      assertInstanceOf(UiActionResult.Refused.class, current.pan(0));
      assertEquals(1, owner.calls, "No-op cannot acknowledge or retry an unknown entered request");
    }
  }

  @Test
  void fractionalWheelAxesUseOneOriginalRequestAndHelpDoesNotRetireMeasuredFrames() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var initial = owner.window;
      var current = frame(navigation);
      assertEquals(1L, current.stamp());
      assertSame(UiAvailability.READY, navigation.availability());
      assertTrue(navigation.dependencies().contains(owner.ready));
      double delta = 12.5, anchor = 83.75, scale = Math.pow(.8, .375);
      var expected = initial.plane(200, 1).viewport().pan(delta).zoom(anchor, scale);
      assertSame(owner.response, current.panAndZoom(delta, anchor, scale));
      assertEquals(1, owner.calls);
      assertEquals(expected.first(), owner.window.first());
      assertEquals(expected.last(), owner.window.last());
      assertEquals(initial.minimumValue(), owner.window.minimumValue());
      owner.scope.refreshObservations();
      assertSame(owner.response, frame(navigation).restoreWindow(initial));
      assertEquals(initial, owner.window);
      assertEquals(2, owner.calls);
      assertEquals(Optional.of("key:offscreen"), owner.selected);
    }
  }

  @Test
  void restoreRejectsForeignDomainAndStaleFramesAndPreservesCurrentHeight() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var original = owner.window;
      var current = frame(navigation);
      var foreign =
          new TimeLaneParts.Window(new TimeCurve.Domain("other:ticks"), 0, 10, 0, 10, 120);
      var denied = assertInstanceOf(UiActionResult.Refused.class, current.restoreWindow(foreign));
      assertEquals("lane.window_domain", denied.report().issues().getFirst().code());
      assertEquals(0, owner.calls);
      assertSame(owner.response, current.pan(20));
      owner.window = new TimeLaneParts.Window(TICKS, -1, 9, 0, 10, 180);
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, current.restoreWindow(original));
      assertSame(owner.response, frame(navigation).restoreWindow(original));
      assertEquals(180, owner.window.height());
      assertEquals(0, owner.window.first());
      assertEquals(10, owner.window.last());
      assertEquals(2, owner.calls);
      owner.readable = false;
      assertThrows(PolicyRefusal.class, current::stamp);
    }
  }

  @Test
  void invalidCombinedWheelNeverPartiallyPansTheOriginalWindow() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var current = frame(navigation);
      var initial = owner.window;
      for (double scale : new double[] {0, Double.NaN, Double.POSITIVE_INFINITY})
        assertInstanceOf(UiActionResult.Refused.class, current.panAndZoom(25, 100, scale));
      assertEquals(initial, owner.window);
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void onlyTheOriginalViewCommandChangesTheWindowAndUnchangedFramesCannotRepeatIt() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var frame = frame(navigation);
      int reads = owner.reads;
      assertEquals(0, frame.window().first());
      assertEquals(reads, owner.reads);
      assertSame(owner.response, frame.pan(20));
      assertEquals(-1, owner.window.first());
      assertEquals(9, owner.window.last());
      assertEquals(1, owner.calls);
      assertInstanceOf(UiActionResult.Refused.class, frame.pan(20));
      assertSame(frame, frame(navigation));
      assertInstanceOf(UiActionResult.Refused.class, frame(navigation).zoom(100, .5));
      assertEquals(1, owner.calls);
      owner.scope.refreshObservations();
      var fresh = frame(navigation);
      assertNotSame(frame, fresh);
      assertSame(owner.response, fresh.zoom(100, .5));
      assertEquals(1.5, owner.window.first());
      assertEquals(6.5, owner.window.last());
      assertEquals(Optional.of("key:offscreen"), owner.selected);
      assertEquals(50, owner.lane.entries().getFirst().key().time());
    }
  }

  @Test
  void returningToEqualWindowNumbersNeverRevivesAnOldFrame() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var old = frame(navigation);
      var initial = owner.window;
      owner.window = new TimeLaneParts.Window(TICKS, 1, 11, 0, 10, 120);
      owner.refresh();
      owner.window = initial;
      owner.refresh();
      assertEquals(old.window(), owner.window);
      var refused = assertInstanceOf(UiActionResult.Refused.class, old.pan(20));
      assertEquals("lane.window_changed", refused.report().issues().getFirst().code());
      assertEquals(0, owner.calls);
      assertSame(owner.response, frame(navigation).pan(20));
    }
  }

  @Test
  void staleSceneSelectionAndCurrentReadinessAreCheckedBeforeEntry() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var old = frame(navigation);
      owner.stamp++;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, old.zoom(100, .5));
      var beforeSelection = frame(navigation);
      owner.selected = Optional.empty();
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, beforeSelection.pan(20));
      var beforeUnavailable = frame(navigation);
      owner.available = false;
      owner.refresh();
      var refused = assertInstanceOf(UiActionResult.Refused.class, beforeUnavailable.pan(20));
      assertEquals("owner.no_window", refused.report().issues().getFirst().code());
      owner.available = true;
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, beforeUnavailable.pan(20));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void capturedReadWithdrawalStaysDeniedAndRetirementEntersNoRequest() {
    try (var owner = new Original()) {
      var navigation = owner.navigation();
      try {
        var old = frame(navigation);
        owner.readable = false;
        assertThrows(PolicyRefusal.class, old::window);
        assertInstanceOf(UiActionResult.Refused.class, old.pan(20));
        owner.readable = true;
        assertInstanceOf(UiActionResult.Refused.class, old.pan(20));
        owner.grant =
            UiDisclosure.capture(
                () -> {
                  if (!owner.readable)
                    throw new PolicyRefusal("owner.private", "This view is private.");
                });
        owner.refresh();
        var fresh = frame(navigation);
        navigation.close();
        assertInstanceOf(UiActionResult.Refused.class, fresh.pan(20));
        assertEquals(0, owner.calls);
      } finally {
        navigation.close();
      }
    }
  }

  @Test
  void explicitRevealPreservesTheKeyAndInvalidRequestsEnterNoOwner() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var current = frame(navigation);
      assertInstanceOf(UiActionResult.Refused.class, current.pan(Double.NaN));
      assertInstanceOf(UiActionResult.Refused.class, current.zoom(201, .5));
      assertInstanceOf(UiActionResult.Refused.class, current.zoom(100, 0));
      assertEquals(0, owner.calls);
      assertSame(owner.response, current.revealSelected());
      assertEquals(40, owner.window.first());
      assertEquals(50, owner.window.last());
      assertEquals(Optional.of("key:offscreen"), owner.selected);
      owner.selected = Optional.empty();
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, frame(navigation).revealSelected());
      owner.selected = Optional.of("removed:key");
      owner.refresh();
      assertInstanceOf(UiActionResult.Refused.class, frame(navigation).revealSelected());
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void revealMakesTheWholeSelectedPointVisibleOnBothAxes() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      owner.window = new TimeLaneParts.Window(TICKS, 0, 10, 0, 1, 120);
      owner.refresh();
      assertSame(owner.response, frame(navigation).revealSelected());
      assertEquals(40, owner.window.first());
      assertEquals(50, owner.window.last());
      assertEquals(4, owner.window.minimumValue());
      assertEquals(5, owner.window.maximumValue());
      assertTrue(owner.lane.project("key:offscreen", owner.window.plane(200, 100)).isPresent());
      assertEquals(Optional.of("key:offscreen"), owner.selected);
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void originalRefusalAndEnteredExceptionsKeepTheirActualMeaning() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var current = frame(navigation);
      owner.response =
          new UiActionResult.Refused(
              new PolicyRefusal("owner.refused", "Original refusal").report(), Optional.empty());
      assertSame(owner.response, current.pan(20));
      owner.response = new UiActionResult.Applied();
      owner.failAfterEntry = true;
      assertThrows(IllegalStateException.class, () -> current.pan(20));
      assertEquals(-1, owner.window.first());
      assertInstanceOf(UiActionResult.Refused.class, current.pan(20));
      assertEquals(2, owner.calls);
    }
  }

  @Test
  void availabilityExceptionsAreNotRenamedAsViewArithmeticRefusals() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var current = frame(navigation);
      owner.failAvailability = true;
      var cause = assertThrows(IllegalArgumentException.class, () -> current.pan(20));
      assertEquals("Original availability failure", cause.getMessage());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void measuredGeometryReplacementAndFailedRecaptureRetireOldCallbacks() {
    try (var owner = new Original();
        var navigation = owner.navigation()) {
      var old = frame(navigation);
      var resized =
          ((UiProjectionAttempt.Value<TimeLaneNavigation<Long>.Frame>) navigation.capture(400))
              .value();
      assertNotSame(old, resized);
      assertInstanceOf(UiActionResult.Refused.class, old.pan(20));
      assertEquals(0, owner.calls);
      assertInstanceOf(UiProjectionAttempt.Failed.class, navigation.capture(0));
      assertInstanceOf(UiActionResult.Refused.class, resized.pan(40));
      assertEquals(0, owner.calls);
      var current =
          ((UiProjectionAttempt.Value<TimeLaneNavigation<Long>.Frame>) navigation.capture(400))
              .value();
      assertSame(owner.response, current.pan(40));
      assertEquals(-1, owner.window.first());
    }
  }

  @Test
  void foreignWindowInputsRefuseBeforeAllocatingPresentationLifetime() {
    try (var owner = new Original();
        var other = new Original()) {
      var foreign =
          new TimeLaneParts<>(
              owner.parts.label(),
              owner.parts.help(),
              owner.parameter,
              owner.source,
              owner.parts.selection(),
              other.bounds);
      var before = owner.scope.usage();
      assertThrows(PolicyRefusal.class, () -> foreign.navigation(owner.scope, owner.command()));
      assertEquals(before, owner.scope.usage());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void anUndeclaredReadCannotBeHiddenInsideAvailability() {
    try (var owner = new Original();
        var other = new Original()) {
      UiCommand<TimeLaneParts.WindowChange<Long>> command =
          new UiCommand<>() {
            public UiAvailability availability() {
              other.ready.snapshot();
              return UiAvailability.READY;
            }

            public UiActionResult invoke(TimeLaneParts.WindowChange<Long> change) {
              return fail("No undeclared-read request may enter");
            }
          };
      try (var navigation = owner.parts.navigation(owner.scope, command)) {
        var refused = assertInstanceOf(UiProjectionAttempt.Failed.class, navigation.capture(200));
        assertInstanceOf(PolicyRefusal.class, refused.cause());
        assertEquals(0, owner.calls);
      }
    }
  }

  @Test
  void closingViewPresentationDoesNotCancelAnOriginalPendingOperation() {
    try (var owner = new Original();
        var operations =
            new OperationScope(
                owner.context,
                owner.context.access(() -> true, () -> true),
                OperationScope.Limits.STANDARD)) {
      var navigation = owner.navigation();
      try {
        var descriptor =
            new OperationDescriptor<Integer, String>(
                DocumentId.parse("test:window_operation"),
                ValueTypes.integer(0, 10),
                OwnerContext.Right.READ,
                Set.of(OperationDescriptor.Effect.INSPECT),
                Set.of(OperationDescriptor.EntryPoint.GUI));
        var work = new CompletableFuture<String>();
        operations.register(descriptor, (running, input) -> work);
        operations.freeze();
        owner.response =
            new UiActionResult.Pending(
                operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0));
        var current = frame(navigation);
        assertSame(owner.response, current.pan(20));
        assertInstanceOf(UiActionResult.Refused.class, current.pan(20));
        var remeasured =
            ((UiProjectionAttempt.Value<TimeLaneNavigation<Long>.Frame>) navigation.capture(400))
                .value();
        assertInstanceOf(UiActionResult.Refused.class, remeasured.pan(40));
        assertInstanceOf(UiProjectionAttempt.Failed.class, navigation.capture(0));
        var recovered =
            ((UiProjectionAttempt.Value<TimeLaneNavigation<Long>.Frame>) navigation.capture(400))
                .value();
        assertInstanceOf(UiActionResult.Refused.class, recovered.zoom(200, .5));
        assertEquals(1, owner.calls);
        navigation.close();
        assertFalse(work.isDone());
        work.complete("window resolved");
        assertTrue(work.isDone());
      } finally {
        navigation.close();
      }
    }
  }
}
