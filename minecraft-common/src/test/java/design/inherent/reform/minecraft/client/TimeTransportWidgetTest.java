package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.TimeTransportParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Native callback/classpath checks with an injected window signal; no game or HID claims. */
class TimeTransportWidgetTest {
  private static final ExactTime.Domain TICKS =
      new ExactTime.Domain(ExactTime.Unit.REPLAY_TICKS, new TimeCurve.Domain("test:ruler"));

  private static ExactTime tick(long value) {
    return ExactTime.of(TICKS, value, 1);
  }

  private static final class Fixture implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final UiReadKey<UiTimeTransport.Source<UUID>> sourceKey =
        new UiReadKey<>(
            DocumentId.parse("test:ruler_source"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            2048,
            ignored -> 512);
    final UiReadKey<TimeTransportParts.Window> windowKey =
        new UiReadKey<>(
            DocumentId.parse("test:ruler_window"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            256,
            ignored -> 64);
    final TimeTransportParts.Window window = new TimeTransportParts.Window(TICKS, 0, 20, 80);
    UUID stamp = UUID.randomUUID();
    long revision, generation;
    ExactTime processed = tick(0);
    Optional<UiTimeTransport.Observation> latest = Optional.empty(), tracked = Optional.empty();
    UiObservation<UiTimeTransport.Source<UUID>> publication;
    final UiRead<UiTimeTransport.Source<UUID>> source;
    final List<UiTimeTransport.Seek<UUID>> calls = new ArrayList<>();
    boolean windowActive = true, attached = true, nestedPoll, loseFocusDuringDispatch, defer;
    final List<Runnable> deferred = new ArrayList<>();
    RuntimeException enteredFailure, mappingFailure;
    boolean invalidMapping;
    int mappingCalls;
    UiActionResult lastResult;
    final UiTimeTransport<UUID> control;
    final TimeTransportParts<UUID> parts;
    final TimeTransportWidget widget =
        new TimeTransportWidget(Component.literal("Replay position"), () -> windowActive);

    Fixture() {
      publish();
      source = root.observe(sourceKey, () -> publication);
      var requests =
          new UiCommand<UiTimeTransport.Seek<UUID>>() {
            public UiAvailability availability() {
              return UiAvailability.READY;
            }

            public UiActionResult invoke(UiTimeTransport.Seek<UUID> value) {
              calls.add(value);
              if (enteredFailure != null) throw enteredFailure;
              latest =
                  tracked =
                      Optional.of(
                          new UiTimeTransport.Observation(
                              Optional.of(value.caller()),
                              ++generation,
                              value.target(),
                              UiTimeTransport.Phase.PENDING,
                              ValidationReport.VALID));
              return new UiActionResult.Applied();
            }
          };
      var windows =
          root.observe(
              windowKey, () -> new UiObservation.Available<>(windowKey.capture(window), 0));
      parts =
          new TimeTransportParts<>(
              UiText.of(Component.literal("Replay position")),
              UiText.of(Component.literal("Requests the original replay service.")),
              TICKS,
              source,
              requests,
              windows,
              value -> {
                mappingCalls++;
                if (mappingFailure != null) throw mappingFailure;
                if (invalidMapping)
                  return DecodedValue.failure(
                      new PolicyRefusal("owner.range", "Choose an available replay position.")
                          .report());
                // The test owner explicitly declares nearest whole-tick mapping.
                return DecodedValue.success(tick(Math.round(value)));
              },
              tick(2),
              tick(1));
      control = parts.attach(root);
      bind();
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              sourceKey.capture(
                  new UiTimeTransport.Source<>(
                      stamp, TICKS, Optional.of(processed), latest, tracked)),
              ++revision);
    }

    void bind() {
      var frame =
          ((UiProjectionAttempt.Value<UiTimeTransport<UUID>.Frame>) control.capture()).value();
      widget.bind(
          Component.literal("Replay position"),
          frame,
          parts,
          window,
          value -> root.project(List.of(), () -> parts.mapping().target(value)),
          ClientTheme.standard(),
          () -> attached,
          work -> {
            if (defer) {
              deferred.add(work);
              return;
            }
            if (nestedPoll) widget.poll();
            publish();
            root.refreshObservations();
            bind();
            if (loseFocusDuringDispatch) {
              widget.setFocused(false);
              widget.poll();
            }
            work.run();
          },
          result -> lastResult = result);
    }

    void update() {
      publish();
      root.refreshObservations();
      bind();
      widget.poll();
    }

    double x(double fraction) {
      return widget.getX() + 6 + (widget.getWidth() - 12) * fraction;
    }

    void press(double fraction) {
      assertTrue(
          widget.listClick(x(fraction), widget.getY() + 10, InputConstants.MOUSE_BUTTON_LEFT));
    }

    void drag(double fraction) {
      assertTrue(
          widget.dragCapturedPointer(x(fraction), -500, InputConstants.MOUSE_BUTTON_LEFT, 1, 1));
    }

    @Override
    public void close() {
      widget.suspend();
      control.close();
      root.close();
      context.close();
    }
  }

  @Test
  void coalescesOnlyUnsentSamplesAndDoesNotFabricateAProcessedPlayhead() {
    try (var f = new Fixture()) {
      f.press(.1);
      f.drag(.25);
      f.drag(.4);
      assertTrue(f.calls.isEmpty());
      f.update();
      assertEquals(List.of(tick(8)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
      f.drag(.7);
      f.update();
      assertEquals(
          List.of(tick(8), tick(14)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
      assertNotEquals(f.calls.get(0).caller(), f.calls.get(1).caller());
      var source =
          ((UiProjectionAttempt.Value<UiTimeTransport<UUID>.Frame>) f.control.capture())
              .value()
              .source();
      assertEquals(Optional.of(tick(0)), source.processed());
    }
  }

  @Test
  void finalReleaseDispatchesTheLastUnsentTargetOnce() {
    try (var f = new Fixture()) {
      f.press(.2);
      assertTrue(f.widget.releaseCapturedPointer(InputConstants.MOUSE_BUTTON_LEFT));
      assertEquals(1, f.calls.size());
      assertEquals(tick(4), f.calls.getFirst().target());
      assertFalse(f.widget.hasPointerCapture());
      f.update();
      assertFalse(f.widget.releaseCapturedPointer(InputConstants.MOUSE_BUTTON_LEFT));
      assertEquals(1, f.calls.size());
    }
  }

  @Test
  void aDeferredFinalSampleSurvivesReleaseButNotALaterGesture() {
    try (var f = new Fixture()) {
      f.defer = true;
      f.press(.2);
      f.widget.releaseCapturedPointer(InputConstants.MOUSE_BUTTON_LEFT);
      f.deferred.removeFirst().run();
      assertEquals(List.of(tick(4)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
      f.press(.3);
      f.widget.releaseCapturedPointer(InputConstants.MOUSE_BUTTON_LEFT);
      f.press(.4);
      f.widget.releaseCapturedPointer(InputConstants.MOUSE_BUTTON_LEFT);
      for (var work : f.deferred) work.run();
      assertEquals(
          List.of(tick(4), tick(8)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
    }
  }

  @Test
  void escapeDropsUnsentInputAndNeverRestoresOrCancelsAnEnteredSeek() {
    try (var f = new Fixture()) {
      f.press(.2);
      assertTrue(f.widget.listKey(InputConstants.KEY_ESCAPE));
      f.update();
      assertTrue(f.calls.isEmpty());
      f.press(.2);
      f.update();
      f.drag(.4);
      assertTrue(f.widget.listKey(InputConstants.KEY_ESCAPE));
      f.update();
      assertEquals(List.of(tick(4)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
      assertEquals(UiTimeTransport.Phase.PENDING, f.tracked.orElseThrow().phase());
    }
  }

  @Test
  void captureSurvivesOutsideBoundsWithoutClampingAndResumesOnReturn() {
    try (var f = new Fixture()) {
      f.press(.2);
      f.update();
      f.drag(-1);
      f.update();
      assertTrue(f.widget.hasPointerCapture());
      assertEquals(1, f.calls.size());
      f.drag(.3);
      f.update();
      assertEquals(tick(6), f.calls.getLast().target());
    }
  }

  @Test
  void horizontalReflowRebasesWithoutEnteringAnUnintendedFirstDelta() {
    try (var f = new Fixture()) {
      f.press(.2);
      f.update();
      f.widget.setWidth(360);
      f.update();
      f.drag(.5);
      f.update();
      assertTrue(f.widget.hasPointerCapture());
      assertEquals(1, f.calls.size());
      f.drag(.5);
      f.update();
      assertEquals(2, f.calls.size());
      assertEquals(tick(10), f.calls.getLast().target());
    }
  }

  @Test
  void focusWindowAndSourceWithdrawalDropPendingInputBeforeEntry() {
    try (var f = new Fixture()) {
      f.press(.2);
      f.widget.setFocused(false);
      f.update();
      assertTrue(f.calls.isEmpty());
      f.press(.2);
      f.windowActive = false;
      f.update();
      assertTrue(f.calls.isEmpty());
      f.windowActive = true;
      f.press(.2);
      f.stamp = UUID.randomUUID();
      f.update();
      assertTrue(f.calls.isEmpty());
      assertFalse(f.widget.hasPointerCapture());
    }
  }

  @Test
  void keyboardStepsUseExactUnitsAndContinueWhileProcessingLags() {
    try (var f = new Fixture()) {
      f.widget.setFocused(true);
      assertTrue(f.widget.listKey(InputConstants.KEY_RIGHT, false, false));
      assertTrue(f.widget.listKey(InputConstants.KEY_RIGHT, true, false));
      assertEquals(
          List.of(tick(2), tick(3)), f.calls.stream().map(UiTimeTransport.Seek::target).toList());
      assertFalse(f.widget.listKey(InputConstants.KEY_LEFT, false, true));
    }
  }

  @Test
  void oversizedExactStepRefusesBeforeServiceEntry() {
    try (var f = new Fixture()) {
      f.processed =
          ExactTime.of(
              TICKS,
              java.math.BigInteger.ONE.shiftLeft(128).subtract(java.math.BigInteger.ONE),
              java.math.BigInteger.ONE);
      f.update();
      f.widget.setFocused(true);
      assertTrue(f.widget.listKey(InputConstants.KEY_RIGHT));
      assertInstanceOf(UiActionResult.Refused.class, f.lastResult);
      assertTrue(f.calls.isEmpty());
    }
  }

  @Test
  void pollingDuringDispatchCannotReenterTheSameQueuedSample() {
    try (var f = new Fixture()) {
      f.nestedPoll = true;
      f.press(.2);
      f.update();
      assertEquals(1, f.calls.size());
      f.update();
      assertEquals(1, f.calls.size());
    }
  }

  @Test
  void focusWithdrawalDuringMountRefreshInvalidatesTheUnenteredSample() {
    try (var f = new Fixture()) {
      f.loseFocusDuringDispatch = true;
      f.press(.2);
      f.update();
      assertTrue(f.calls.isEmpty());
      assertFalse(f.widget.hasPointerCapture());
    }
  }

  @Test
  void escapeInvalidatesAnAlreadyDispatchedButUnenteredCallback() {
    try (var f = new Fixture()) {
      f.defer = true;
      f.press(.2);
      f.update();
      assertEquals(1, f.deferred.size());
      assertTrue(f.widget.listKey(InputConstants.KEY_ESCAPE));
      f.deferred.getFirst().run();
      assertTrue(f.calls.isEmpty());
    }
  }

  @Test
  void deferredKeyboardSamplesCoalesceBeforeEntryAndRetainTheAccumulatedStep() {
    try (var f = new Fixture()) {
      f.defer = true;
      f.widget.setFocused(true);
      f.widget.listKey(InputConstants.KEY_RIGHT);
      f.widget.listKey(InputConstants.KEY_RIGHT);
      assertEquals(2, f.deferred.size());
      for (var work : f.deferred) work.run();
      assertEquals(1, f.calls.size());
      assertEquals(tick(4), f.calls.getFirst().target());
    }
  }

  @Test
  void enteredNumericExceptionsAreNotReclassifiedAsLocalMappingFailures() {
    try (var f = new Fixture()) {
      f.widget.setFocused(true);
      var failure = new IllegalArgumentException("Original entered service outcome unknown");
      f.enteredFailure = failure;
      assertSame(
          failure,
          assertThrows(
              IllegalArgumentException.class, () -> f.widget.listKey(InputConstants.KEY_RIGHT)));
      assertEquals(1, f.calls.size());
      f.update();
      assertEquals(1, f.calls.size());
    }
  }

  @Test
  void mappingRefusalAndUnexpectedFailureEnterNoOriginalRequest() {
    try (var f = new Fixture()) {
      f.invalidMapping = true;
      f.press(.2);
      f.update();
      assertInstanceOf(UiActionResult.Refused.class, f.lastResult);
      assertTrue(f.calls.isEmpty());
      f.invalidMapping = false;
      f.mappingFailure = new IllegalStateException("Original mapping cause");
      assertSame(f.mappingFailure, assertThrows(IllegalStateException.class, () -> f.press(.2)));
      assertTrue(f.calls.isEmpty());
    }
  }

  @Test
  void statusKeepsForeignRequestedOwnOutcomeAndCurrentProcessedPositionDistinct() {
    var caller = UUID.randomUUID();
    var own =
        new UiTimeTransport.Observation(
            Optional.of(caller),
            1,
            tick(1),
            UiTimeTransport.Phase.SETTLED,
            Optional.of(tick(1)),
            ValidationReport.VALID);
    var foreign =
        new UiTimeTransport.Observation(
            Optional.empty(), 2, tick(2), UiTimeTransport.Phase.PENDING, ValidationReport.VALID);
    var source =
        new UiTimeTransport.Source<>(
            UUID.randomUUID(), TICKS, Optional.of(tick(5)), Optional.of(foreign), Optional.of(own));
    var status = TimeTransportWidget.status(source).getString();
    assertTrue(status.contains("Processed: 5 replay ticks"));
    assertTrue(status.contains("Requested: 2 replay ticks"));
    assertTrue(status.contains("Your request: 1 replay ticks"));
  }
}
