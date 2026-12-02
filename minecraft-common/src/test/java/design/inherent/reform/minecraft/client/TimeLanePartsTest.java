package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.TimeLaneParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Real mounted descriptions under each native classpath; not a paint or physical-input proof. */
class TimeLanePartsTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:scene_ticks");

  private static OwnerContext owner() {
    return new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
  }

  private static <T> UiReadKey<T> key(String id) {
    return new UiReadKey<>(
        DocumentId.parse(id),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        32768,
        ignored -> 1024);
  }

  private static TimeLaneParts<Long> parts(UiScope scope, AtomicInteger calls, boolean available) {
    var parameter =
        new Parameter<>(
            "test:brightness", ValueTypes.decimal(0, 10), 1d, Set.of(TimeCurve.Interpolation.STEP));
    var lane =
        TimeLane.prepare(
            TICKS,
            List.of(
                new TimeLane.Entry(
                    "original:key", new TimeCurve.Key(5, 5, TimeCurve.Interpolation.STEP))),
            Set.of(TimeCurve.Interpolation.STEP));
    var readKey = TimeLanePartsTest.<UiTimeLane.Source<Long>>key("test:lane_source");
    var original = readKey.capture(new UiTimeLane.Source<>(parameter, 17L, lane, Optional.empty()));
    var read = scope.observe(readKey, () -> new UiObservation.Available<>(original, 1));
    var windowKey = TimeLanePartsTest.<TimeLaneParts.Window>key("test:lane_window");
    var window = windowKey.capture(new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 120));
    var bounds = scope.observe(windowKey, () -> new UiObservation.Available<>(window, 1));
    return new TimeLaneParts<>(
        UiText.of(Component.literal("Brightness keys")),
        UiText.of(Component.literal("Select an original scene key.")),
        parameter,
        read,
        new UiCommand<>() {
          public UiAvailability availability() {
            return available
                ? UiAvailability.READY
                : UiAvailability.blocked("owner.read_only", "The scene is read-only.");
          }

          public UiActionResult invoke(UiTimeLane.Selection<Long> request) {
            calls.incrementAndGet();
            assertEquals(17L, request.stamp());
            assertEquals("original:key", request.keyId());
            return new UiActionResult.Applied();
          }
        },
        bounds);
  }

  @Test
  void originalNonSettingsLaneMountsInTheRealTreeWithVisibleNativeHelp() {
    var calls = new AtomicInteger();
    try (var owner = owner()) {
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.focusRegion(
                      "editor", "lane", List.of(Views.timeLane("lane", parts(scope, calls, true)))),
              "fixed")) {
        assertTrue(tree.failure().isEmpty());
        var row =
            tree.snapshot().stream()
                .filter(value -> value.kind() == MountedUiTree.Kind.TIME_LANE)
                .findFirst()
                .orElseThrow();
        assertEquals("Brightness keys", row.label().getString());
        assertTrue(row.body().getString().contains("Left and Right"));
        assertTrue(row.body().getString().contains("Overlaps require explicit keyboard selection"));
        assertTrue(row.availability().available());
        assertEquals(0, calls.get());
      }
      assertTrue(owner.isOpen());
    }
  }

  @Test
  void readOnlySelectionRetainsInspectabilityAndItsOriginalReason() {
    var calls = new AtomicInteger();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> Views.timeLane("lane", parts(scope, calls, false)),
                "fixed")) {
      assertTrue(tree.failure().isEmpty());
      var row =
          tree.snapshot().stream()
              .filter(value -> value.kind() == MountedUiTree.Kind.TIME_LANE)
              .findFirst()
              .orElseThrow();
      assertTrue(row.availability().available(), "Read-only keys can still be inspected");
      assertTrue(row.body().getString().contains("The scene is read-only."));
      assertEquals(0, calls.get());
    }
  }

  @Test
  void callerOwnedPartsShareTheSameOriginalSelectionCommandAndRetirement() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var calls = new AtomicInteger();
      var parts = parts(root, calls, true);
      var control = parts.attach(root);
      var captured = control.capture(parts.window().snapshot().value().plane(200, 100), 64);
      if (!(captured instanceof UiProjectionAttempt.Value<UiTimeLane<Long>.Frame> ready))
        fail("Expected original-owner frame");
      else {
        var frame = ready.value();
        assertEquals(100, frame.points().candidates().getFirst().x());
        assertEquals(50, frame.points().candidates().getFirst().y());
        assertInstanceOf(UiActionResult.Applied.class, frame.select("original:key"));
        assertEquals(1, calls.get());
        control.close();
        assertInstanceOf(UiActionResult.Refused.class, frame.select("original:key"));
        assertEquals(1, calls.get());
        assertTrue(root.isOpen());
      }
    }
  }

  @Test
  void invalidDisplayWindowsRefuseWithoutClampingOrChangingOwnerData() {
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.Window(TICKS, 10, 0, 0, 10, 120));
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.Window(TICKS, 0, 10, 10, 10, 120));
    assertThrows(
        IllegalArgumentException.class,
        () -> new TimeLaneParts.Window(TICKS, 0, Double.POSITIVE_INFINITY, 0, 10, 120));
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 63));
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 513));
  }
}
