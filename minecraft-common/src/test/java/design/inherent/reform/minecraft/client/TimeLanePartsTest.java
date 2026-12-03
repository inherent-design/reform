package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.minecraft.client.ui.TimeLaneParts;
import design.inherent.reform.minecraft.client.ui.TimeLaneViews;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.lang.invoke.MethodHandles;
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
  void windowNavigationMountsReadOnlyHelpWithoutInvokingSelectionOrWindowCommands() {
    var calls = new AtomicInteger();
    var availability = new java.util.concurrent.atomic.AtomicReference<UiLocal<Boolean>>();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  var ready =
                      scope.local(
                          new design.inherent.reform.presentation.ViewStateKey<>(
                              DocumentId.parse("test:window_ready"), ValueTypes.bool()),
                          true);
                  availability.set(ready);
                  return Views.timeLane(
                      "lane",
                      parts(scope, calls, true),
                      new UiCommand<TimeLaneParts.WindowChange<Long>>() {
                        public List<UiRead<?>> dependencies() {
                          return List.of(ready);
                        }

                        public UiAvailability availability() {
                          return ready.snapshot().value()
                              ? UiAvailability.READY
                              : UiAvailability.blocked(
                                  "window.unavailable", "The original window is unavailable.");
                        }

                        public UiActionResult invoke(TimeLaneParts.WindowChange<Long> change) {
                          return fail("Mounting and inspecting must not navigate");
                        }
                      });
                },
                "fixed")) {
      assertTrue(tree.failure().isEmpty());
      var help =
          tree.snapshot().stream()
              .filter(row -> row.kind() == MountedUiTree.Kind.TIME_LANE)
              .findFirst()
              .orElseThrow()
              .body()
              .getString();
      for (var word :
          List.of(
              "Middle-drag",
              "Wheel zooms",
              "Page Up/Page Down",
              "R reveals",
              "do not edit keys",
              "0.25",
              "0.8")) assertTrue(help.contains(word), word);
      availability.get().replace(false);
      tree.refresh(false);
      assertTrue(tree.failure().isEmpty());
      var readOnly =
          tree.snapshot().stream()
              .filter(row -> row.kind() == MountedUiTree.Kind.TIME_LANE)
              .findFirst()
              .orElseThrow();
      assertTrue(readOnly.availability().available());
      assertTrue(readOnly.body().getString().contains("The original window is unavailable."));
      assertEquals(0, calls.get());
    }
  }

  @Test
  void navigationGainsAreFiniteExplicitAndResettableToDeclaredDefaults() {
    var defaults = TimeLaneParts.NavigationTuning.DEFAULT;
    assertEquals(.25, defaults.keyPanFraction());
    assertEquals(.8, defaults.wheelZoomScale());
    for (double scale :
        new double[] {0, 1, -1, Double.NaN, Double.MIN_VALUE, Double.POSITIVE_INFINITY})
      assertThrows(
          IllegalArgumentException.class,
          () -> new TimeLaneParts.NavigationTuning(.25, scale, 48, .8));
    assertThrows(
        IllegalArgumentException.class,
        () -> new TimeLaneParts.NavigationTuning(.25, .5, Double.POSITIVE_INFINITY, .8));
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.NavigationTuning(2, .5, 48, .8));
    assertEquals(defaults, new TimeLaneParts.NavigationTuning(.25, .5, 48, .8));
  }

  @Test
  void everyOriginalLaneLeafCanBeTheDirectFocusFallbackWithoutEnteringCommands() {
    for (int variant = 0; variant < 5; variant++) {
      int selectedVariant = variant;
      var calls = new AtomicInteger();
      try (var owner = owner();
          var tree =
              MountedUiTree.open(
                  ClientViewContext.borrow(owner),
                  UiLimits.STANDARD,
                  (scope, props) -> {
                    var original = editable(scope, calls, true, true);
                    if (!(original instanceof ViewSpec.EditableTimeLane<?, ?> lane))
                      throw new AssertionError("Expected original point binding");
                    var control = focusVariant(scope, lane, selectedVariant);
                    return Views.focusRegion("region", control.key(), List.of(control));
                  },
                  "original")) {
        assertTrue(tree.failure().isEmpty(), "Original lane variant " + variant);
        assertTrue(
            tree.snapshot().stream().anyMatch(row -> row.kind() == MountedUiTree.Kind.TIME_LANE));
        assertEquals(0, calls.get());
      }
    }
  }

  private static <S, P> ViewSpec focusVariant(
      UiScope scope, ViewSpec.EditableTimeLane<S, P> original, int variant) {
    var parts = original.parts();
    var navigation =
        new UiCommand<TimeLaneParts.WindowChange<S>>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(TimeLaneParts.WindowChange<S> ignored) {
            throw new AssertionError("Mounting cannot change the original window");
          }
        };
    return switch (variant) {
      case 0 -> Views.timeLane("selection", parts);
      case 1 -> original;
      case 2 -> Views.timeLane("window", parts, navigation);
      case 3 ->
          Views.editableTimeLane("point", parts.editor(scope, original.point(), original.steps()));
      case 4 ->
          Views.editableTimeLane(
              "point-window", parts.editor(scope, original.point(), original.steps()), navigation);
      default -> throw new AssertionError("Unexpected lane variant");
    };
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
        for (var help :
            List.of(
                "Overlaps open a point picker",
                "Up/Down inspect",
                "Page Up/Page Down browse pages",
                "Enter selects",
                "Escape closes it")) assertTrue(row.body().getString().contains(help), help);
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

  private record Point(double time, double value) {}

  private static ViewSpec editable(
      UiScope scope, AtomicInteger calls, boolean selected, boolean available) {
    return editable(scope, calls, selected, available, false);
  }

  private static ViewSpec editable(
      UiScope scope, AtomicInteger calls, boolean selected, boolean available, boolean withText) {
    var base = parts(scope, calls, true);
    var source =
        scope.derive(
            TimeLanePartsTest.<UiTimeLane.Source<Long>>key("test:editable_source"),
            List.of(base.source()),
            ignored -> {
              var old = base.source().snapshot().value();
              return new UiTimeLane.Source<>(
                  old.parameter(),
                  old.stamp(),
                  old.lane(),
                  selected ? Optional.of("original:key") : Optional.empty());
            });
    var lane =
        new TimeLaneParts<>(
            base.label(), base.help(), base.parameter(), source, base.selection(), base.window());
    var pointKey =
        TimeLanePartsTest.<UiValueGesture.OwnedValue<Long, Point>>key("test:editable_point");
    var point = pointKey.capture(new UiValueGesture.OwnedValue<>(17L, new Point(5, 5)));
    var pointRead = scope.observe(pointKey, () -> new UiObservation.Available<>(point, 1));
    var type =
        RecordTypes.record(MethodHandles.lookup(), Point.class)
            .field("time", FieldKey.of("time", ValueTypes.decimal(0, 10)))
            .field("value", FieldKey.of("value", ValueTypes.decimal(0, 10)))
            .build();
    var command =
        new UiCommand<UiValueGesture.OwnerEdit<Long, Point>>() {
          public UiAvailability availability() {
            return available
                ? UiAvailability.READY
                : UiAvailability.blocked(
                    "test.point_read_only", "The original point is read-only.");
          }

          public UiActionResult invoke(UiValueGesture.OwnerEdit<Long, Point> value) {
            calls.incrementAndGet();
            return new UiActionResult.Applied();
          }
        };
    var binding =
        new UiTimeLanePoint.Binding<>(
            pointRead,
            type,
            command,
            stamp -> "original:key",
            new UiTimeLanePoint.Projection<Point>() {
              public TimeLane.Position coordinates(Point value) {
                return new TimeLane.Position(
                    new TimeCurve.Sample(TICKS, value.time()), value.value());
              }

              public Point propose(Point old, TimeLane.Position value) {
                return new Point(value.sample().time(), value.value());
              }
            });
    if (withText)
      return TimeLaneViews.pointEditor(
          "point-editor",
          lane,
          binding,
          new TimeLaneParts.PointSteps(1, .5, .1),
          new UiTimeLanePoint.TextAdapter<>() {
            public UiTimeLanePoint.EntryText format(Point p) {
              return new UiTimeLanePoint.EntryText(
                  Double.toString(p.time()), Double.toString(p.value()));
            }

            public design.inherent.reform.validation.DecodedValue<Point> parse(
                Point p, UiTimeLanePoint.EntryText input) {
              throw new AssertionError("Mounting cannot parse, edit, or enter history");
            }
          },
          new TimeLaneParts.EntryLabels(
              UiText.of(Component.literal("Time (scene ticks)")),
              UiText.of(Component.literal("Exact original time.")),
              UiText.of(Component.literal("Brightness")),
              UiText.of(Component.literal("Exact original brightness."))));
    return Views.editableTimeLane("lane", lane, binding, new TimeLaneParts.PointSteps(1, .5, .1));
  }

  @Test
  void editableOriginalLaneKeepsNativeHelpAndInspectionWhenPointSelectionOrEditingIsUnavailable() {
    for (boolean selected : List.of(true, false))
      for (boolean available : List.of(true, false)) {
        var calls = new AtomicInteger();
        try (var owner = owner()) {
          try (var tree =
              MountedUiTree.open(
                  ClientViewContext.borrow(owner),
                  UiLimits.STANDARD,
                  (scope, props) -> editable(scope, calls, selected, available),
                  "fixed")) {
            assertTrue(tree.failure().isEmpty(), () -> tree.failure().toString());
            var row =
                tree.snapshot().stream()
                    .filter(value -> value.kind() == MountedUiTree.Kind.TIME_LANE)
                    .findFirst()
                    .orElseThrow();
            assertTrue(
                row.availability().available(),
                "Point edit admission must not block original lane inspection");
            assertTrue(row.body().getString().contains("Space starts keyboard editing"));
            if (!selected)
              assertTrue(row.body().getString().contains("Select the current original point"));
            else if (!available)
              assertTrue(row.body().getString().contains("original point is read-only"));
            assertEquals(0, calls.get());
          }
          assertTrue(owner.isOpen());
        }
      }
  }

  @Test
  void pointStepsRejectUndeclaredOrNonfiniteUnits() {
    assertThrows(IllegalArgumentException.class, () -> new TimeLaneParts.PointSteps(0, 1, .1));
    assertThrows(
        IllegalArgumentException.class, () -> new TimeLaneParts.PointSteps(1, Double.NaN, .1));
    assertThrows(IllegalArgumentException.class, () -> new TimeLaneParts.PointSteps(1, 1, 0));
    assertThrows(IllegalArgumentException.class, () -> new TimeLaneParts.PointSteps(1, 1, 1.1));
  }

  @Test
  void composedPointEditorHasOneOriginalLaneTwoRawInputsAndEffectNamedActions() {
    for (boolean editable : List.of(false, true)) {
      var calls = new AtomicInteger();
      try (var owner = owner()) {
        try (var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> editable(scope, calls, true, editable, true),
                "original-owner")) {
          assertTrue(tree.failure().isEmpty(), () -> tree.failure().toString());
          assertEquals(
              1,
              tree.snapshot().stream()
                  .filter(row -> row.kind() == MountedUiTree.Kind.TIME_LANE)
                  .count());
          assertEquals(
              2,
              tree.snapshot().stream()
                  .filter(row -> row.kind() == MountedUiTree.Kind.TEXT_INPUT)
                  .count());
          var labels = tree.snapshot().stream().map(row -> row.label().getString()).toList();
          assertTrue(
              labels.containsAll(
                  List.of("Time (scene ticks)", "Brightness", "Edit point", "Discard text")));
          assertTrue(
              tree.snapshot().stream()
                  .anyMatch(row -> row.body().getString().contains("does not save")));
          assertEquals(0, calls.get());
        }
        assertTrue(owner.isOpen());
      }
    }
  }
}
