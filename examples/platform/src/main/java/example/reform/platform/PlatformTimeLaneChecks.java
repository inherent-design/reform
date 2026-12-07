package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** Independent original selection owner and real native root events. Not a Replay adapter. */
final class PlatformTimeLaneChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "TIME_LANE", PlatformTimeLaneChecks::new);
  }

  static CompletionStage<JsonObject> runPicker(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "TIME_LANE_OVERLAP", driver -> new PlatformTimeLaneChecks(driver, true));
  }

  static CompletionStage<JsonObject> runWindow(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "TIME_LANE_WINDOW", driver -> new PlatformTimeLaneChecks(driver, true, true));
  }

  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("example:scene_ticks");

  private record Stamp(UUID scene, long revision) {}

  private final Minecraft client = Minecraft.getInstance();
  private final net.minecraft.client.gui.screens.Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private OwnedScreen screen;
  private AbstractWidget widget;
  private int stage;
  private long frame;
  private boolean focusRequested;
  private final boolean picker;
  private final boolean windowNavigation;
  private final JsonArray windowObservations = new JsonArray();
  private final JsonArray windowDiagnostics = new JsonArray();
  private TimeLaneParts.Window beforeWindow;
  private double panPointerX, panPointerY;
  private int beforeWindowCalls;
  private AbstractWidget beforeReflow;
  private final JsonArray pickerObservations = new JsonArray();

  private PlatformTimeLaneChecks(PlatformFormProbe.Driver driver) {
    this(driver, false);
  }

  private PlatformTimeLaneChecks(PlatformFormProbe.Driver driver, boolean picker) {
    this(driver, picker, false);
  }

  private PlatformTimeLaneChecks(
      PlatformFormProbe.Driver driver, boolean picker, boolean windowNavigation) {
    this.driver = driver;
    this.picker = picker;
    this.windowNavigation = windowNavigation;
  }

  private void check(String name, boolean value) {
    if (!value) {
      if (screen != null) {
        facts.addProperty("failureSelected", screen.selected);
        facts.addProperty("failureCalls", screen.calls);
        facts.addProperty("failureRevision", screen.revision);
      }
      throw new AssertionError(name);
    }
    checks.add(name);
  }

  private void fact(String name, boolean value) {
    check(name, value);
    facts.addProperty(name, true);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean ready() {
    if (PlatformFrameObservations.sequence() - frame < 4) return false;
    if (!client.isWindowActive()) {
      if (!focusRequested) {
        facts.addProperty("focusRequest", NativeClientProbe.requestWindowFocus(client));
        focusRequested = true;
      }
      return false;
    }
    if (focusRequested) {
      focusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    return true;
  }

  private void focusLane() {
    widget =
        widgets(screen).stream()
            .filter(value -> value.getClass().getSimpleName().equals("TimeLaneWidget"))
            .findFirst()
            .orElseThrow();
    check("actual native lane leaf focused through root", focus(screen, widget));
  }

  private void key(String name) {
    check("native root key handled: " + name, NativeClientProbe.key(screen, name, true));
    NativeClientProbe.key(screen, name, false);
  }

  private void clickPoint(double time, double value) {
    double x = widget.getX() + 6 + (widget.getWidth() - 12) * time / 10;
    double y =
        widget.getY() + 6 + (widget.getHeight() - client.font.lineHeight - 18) * (1 - value / 10);
    check("actual root pointer down admitted", NativeClientProbe.pointerDown(screen, x, y));
    NativeClientProbe.pointerUp(screen, x, y);
  }

  public boolean tick() {
    if (picker) return tickPicker();
    if (stage != 0 && stage != 90 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        focusLane();
        fact("originalOwnerOnly", screen.calls == 0 && screen.selected.equals("key:first"));
        fact(
            "acceptedSelectionText",
            NativeClientProbe.narration(widget::updateNarration).contains("Selected key:first."));
        driver.capture("time-lane-initial.png", () -> next(2));
        stage = 90;
      }
      case 2 -> {
        clickPoint(8, 8);
        fact("pointerOriginalSelection", screen.calls == 1 && screen.selected.equals("key:last"));
        next(3);
      }
      case 3 -> {
        focusLane();
        key("key.keyboard.home");
        check("inspection enters no command", screen.calls == 1);
        key("key.keyboard.enter");
        fact("keyboardOriginalSelection", screen.calls == 2 && screen.selected.equals("key:first"));
        next(4);
      }
      case 4 -> {
        focusLane();
        key("key.keyboard.right");
        check("next inspection preserves accepted key", screen.selected.equals("key:first"));
        key("key.keyboard.enter");
        check(
            "explicit keyboard selects middle key",
            screen.calls == 3 && screen.selected.equals("key:middle"));
        next(5);
      }
      case 5 -> {
        focusLane();
        clickPoint(5, 5);
        fact(
            "overlapNoImplicitSelection",
            screen.calls == 3 && screen.selected.equals("key:middle"));
        var narration = NativeClientProbe.narration(widget::updateNarration);
        fact(
            "overlapTextAndNarration",
            narration.contains("Overlapping points 1–2 of 2")
                && narration.contains("Inspecting key:middle"));
        fact("acceptedSelectionTextAfterChange", narration.contains("Selected key:middle."));
        driver.capture(
            "time-lane-overlap.png",
            () -> {
              screen.editable = false;
              screen.publish();
              next(6);
            });
        stage = 90;
      }
      case 6 -> {
        focusLane();
        key("key.keyboard.end");
        key("key.keyboard.enter");
        fact(
            "readOnlyNoCommand",
            screen.calls == 3
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused);
        screen.editable = true;
        screen.readable = false;
        next(7);
      }
      case 7 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact(
            "readWithdrawalNoCommand",
            screen.calls == 3
                && !NativeClientProbe.narration(widget::updateNarration).contains("Inspecting"));
        screen.readable = true;
        screen.publish();
        next(8);
      }
      case 8 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact("oldLeaseDoesNotRevive", screen.calls == 3);
        screen.grant = screen.grant();
        screen.publish();
        next(9);
      }
      case 9 -> {
        focusLane();
        key("key.keyboard.end");
        key("key.keyboard.enter");
        fact(
            "freshAdmissionOriginalSelection",
            screen.calls == 4 && screen.selected.equals("key:last"));
        fact("exactOriginalStamps", screen.allStampsMatched);
        screen.closeHost();
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact(
            "retiredNoCommand",
            screen.calls == 4 && !screen.owner.isOpen() && !screen.mount.isOpen());
        next(10);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void observePicker(String phase) {
    var row = new JsonObject();
    row.addProperty("phase", phase);
    row.addProperty("widgetIdentity", System.identityHashCode(widget));
    row.addProperty("x", widget.getX());
    row.addProperty("y", widget.getY());
    row.addProperty("width", widget.getWidth());
    row.addProperty("height", widget.getHeight());
    row.addProperty("focused", widget.isFocused());
    row.addProperty("active", widget.active);
    row.addProperty("selected", screen.selected);
    row.addProperty("calls", screen.calls);
    row.addProperty("narration", NativeClientProbe.narration(widget::updateNarration));
    row.addProperty("frame", PlatformFrameObservations.sequence());
    pickerObservations.add(row);
  }

  private void capturePicker(String name, int nextStage) {
    driver.capture("time-lane-picker-" + name + ".png", () -> next(nextStage));
    stage = 90;
  }

  private boolean tickPicker() {
    if (windowNavigation && (stage == 0 || stage >= 20 && stage != 90)) return tickWindow();
    if (stage != 0 && stage != 90 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        focusLane();
        observePicker("initial");
        fact(
            "originalSelectionOwner",
            screen.calls == 0
                && screen.selected.equals("dense:0")
                && screen.lane.entries().size() == 130);
        clickPoint(2, 5);
        fact("openingDoesNotSelect", screen.calls == 0 && screen.selected.equals("dense:0"));
        var narration = NativeClientProbe.narration(widget::updateNarration);
        fact(
            "fullHitCountAndOriginalSelection",
            narration.contains("of 130") && narration.contains("Selected dense:0."));
        observePicker("opened");
        capturePicker("opened", 2);
      }
      case 2 -> {
        key("key.keyboard.end");
        fact(
            "lastHitBeyondFormerPrefix",
            NativeClientProbe.narration(widget::updateNarration).contains("Inspecting dense:129:")
                && screen.calls == 0);
        observePicker("last-page");
        capturePicker("last", 3);
      }
      case 3 -> {
        key("key.keyboard.page.up");
        key("key.keyboard.page.down");
        key("key.keyboard.home");
        key("key.keyboard.down");
        fact("browsingDoesNotSelect", screen.calls == 0 && screen.selected.equals("dense:0"));
        key("key.keyboard.enter");
        fact(
            "keyboardRequestsExactOriginalKey",
            screen.calls == 1 && screen.selected.equals("dense:1"));
        next(4);
      }
      case 4 -> {
        focusLane();
        clickPoint(2, 5);
        key("key.keyboard.end");
        beforeReflow = widget;
        screen.widthInset = 240;
        screen.laneHeight = 96;
        screen.publish();
        screen.reflowLane();
        next(5);
      }
      case 5 -> {
        focusLane();
        fact(
            "reflowKeepsPickerAndInspectedKey",
            widget == beforeReflow
                && screen.calls == 1
                && NativeClientProbe.narration(widget::updateNarration)
                    .contains("Inspecting dense:129:"));
        observePicker("reflow");
        capturePicker("reflow", 6);
      }
      case 6 -> {
        int rowHeight =
            Math.max(
                client.font.lineHeight + 8,
                screen
                    .theme()
                    .values()
                    .value(design.inherent.reform.presentation.ThemeValues.Role.CONTROL_HEIGHT));
        int capacity =
            Math.min(
                8, Math.max(1, (widget.getHeight() - client.font.lineHeight - 18) / rowHeight));
        int row = 129 % capacity;
        double px = widget.getX() + 12, py = widget.getY() + 6 + row * rowHeight + rowHeight / 2d;
        check("actual last-page row press admitted", NativeClientProbe.pointerDown(screen, px, py));
        NativeClientProbe.pointerUp(screen, px, py);
        fact(
            "pointerRequestsExactOriginalKey",
            screen.calls == 2 && screen.selected.equals("dense:129"));
        observePicker("after-selection");
        next(7);
      }
      case 7 -> {
        focusLane();
        clickPoint(2, 5);
        key("key.keyboard.end");
        screen.reject = true;
        key("key.keyboard.enter");
        fact(
            "originalRefusalPreserved",
            screen.calls == 3
                && screen.selected.equals("dense:129")
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused refused
                && refused.report().issues().stream()
                    .anyMatch(issue -> issue.code().equals("owner.selection_refused")));
        screen.reject = false;
        screen.editable = false;
        screen.publish();
        next(8);
      }
      case 8 -> {
        key("key.keyboard.enter");
        fact(
            "currentReadinessRechecked",
            screen.calls == 3
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused);
        screen.editable = true;
        screen.readable = false;
        next(9);
      }
      case 9 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact(
            "withdrawnReadDoesNotSelectOrNarratePrivateHits",
            screen.calls == 3
                && !NativeClientProbe.narration(widget::updateNarration).contains("dense:"));
        screen.readable = true;
        screen.publish();
        next(10);
      }
      case 10 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact("oldReadLeaseDoesNotRevive", screen.calls == 3);
        screen.grant = screen.grant();
        screen.publish();
        next(11);
      }
      case 11 -> {
        focusLane();
        clickPoint(2, 5);
        key("key.keyboard.end");
        screen.revision++;
        screen.publish();
        next(12);
      }
      case 12 -> {
        key("key.keyboard.enter");
        fact(
            "replacementClosesOldPickerWithoutSelecting",
            screen.calls == 3
                && !NativeClientProbe.narration(widget::updateNarration)
                    .contains("Overlapping points"));
        clickPoint(2, 5);
        key("key.keyboard.escape");
        fact(
            "escapeDismissesOnlyPicker",
            screen.calls == 3 && NativeScreens.current(client) == screen);
        next(13);
      }
      case 13 -> {
        clickPoint(2, 5);
        double px = widget.getX() + 12, py = widget.getY() + widget.getHeight() - 2;
        check("actual outside-row press admitted", NativeClientProbe.pointerDown(screen, px, py));
        NativeClientProbe.pointerUp(screen, px, py);
        fact(
            "outsideRowDismissesWithoutSelecting",
            screen.calls == 3
                && !NativeClientProbe.narration(widget::updateNarration)
                    .contains("Overlapping points"));
        clickPoint(2, 5);
        click(screen, PlatformWidgets.button(screen, "Outside lane"));
        next(14);
      }
      case 14 -> {
        fact(
            "focusDepartureClosesPicker",
            screen.calls == 3
                && screen.outsidePresses == 1
                && !NativeClientProbe.narration(widget::updateNarration)
                    .contains("Overlapping points"));
        focusLane();
        key("key.keyboard.enter");
        fact("allEnteredStampsMatch", screen.allStampsMatched && screen.calls == 3);
        var retired = screen.mount.scope();
        screen.mount.close();
        var usage = retired.usage();
        facts.addProperty("finalScopes", usage.scopes());
        facts.addProperty("finalStates", usage.states());
        facts.addProperty("finalStateBytes", usage.stateBytes());
        fact(
            "allPickerPresentationStateRetired",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && retired.releaseFailure().isEmpty());
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        fact("retiredPickerCannotSelect", screen.calls == 3);
        observePicker("retired");
        screen.owner.close();
        next(16);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void observeWindow(String phase) {
    var row = new JsonObject();
    row.addProperty("phase", phase);
    row.addProperty("calls", screen.windowCalls);
    row.addProperty("selected", screen.selected);
    row.addProperty("revision", screen.revision);
    row.addProperty("first", screen.displayWindow.first());
    row.addProperty("last", screen.displayWindow.last());
    row.addProperty("minimumValue", screen.displayWindow.minimumValue());
    row.addProperty("maximumValue", screen.displayWindow.maximumValue());
    row.addProperty("plotWidth", widget.getWidth() - 12);
    row.addProperty("widgetIdentity", System.identityHashCode(widget));
    row.addProperty("captured", screen.mount.hasCapturedInteraction());
    windowObservations.add(row);
  }

  private void observeWindowDiagnostic(String phase, double pointerX, double pointerY) {
    var row = new JsonObject();
    row.addProperty("phase", phase);
    row.addProperty("probeFrame", frame);
    row.addProperty("widgetIdentity", System.identityHashCode(widget));
    row.addProperty("x", widget.getX());
    row.addProperty("y", widget.getY());
    row.addProperty("width", widget.getWidth());
    row.addProperty("height", widget.getHeight());
    row.addProperty("focused", widget.isFocused());
    row.addProperty("active", widget.active);
    row.addProperty("visible", widget.visible);
    row.addProperty("pointerX", pointerX);
    row.addProperty("pointerY", pointerY);
    row.addProperty("first", screen.displayWindow.first());
    row.addProperty("last", screen.displayWindow.last());
    row.addProperty("windowCalls", screen.windowCalls);
    row.addProperty("captured", screen.mount.hasCapturedInteraction());
    row.addProperty("allOwnerStampsMatched", screen.allStampsMatched);
    screen
        .mount
        .lastAction()
        .ifPresent(
            result -> {
              row.addProperty("lastAction", result.getClass().getSimpleName());
              if (result instanceof UiActionResult.Refused refused)
                row.addProperty("refusal", refused.report().issues().toString());
            });
    windowDiagnostics.add(row);
  }

  private int middleButton() {
    return com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE;
  }

  private void pressPan() {
    panPointerX = widget.getX() + widget.getWidth() * .4;
    panPointerY = widget.getY() + 18;
    check(
        "native middle press handled",
        NativeClientProbe.pointerDown(screen, panPointerX, panPointerY, middleButton()));
    check("actual mounted middle capture", screen.mount.hasCapturedInteraction());
  }

  private boolean tickWindow() {
    if (stage != 0 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(20);
      }
      case 20 -> {
        focusLane();
        var narration = NativeClientProbe.narration(widget::updateNarration);
        fact(
            "windowHelpAndOriginalOwner",
            narration.contains("Middle-drag")
                && narration.contains("R reveals")
                && screen.windowCalls == 0
                && screen.calls == 0);
        beforeWindow = screen.displayWindow;
        key("key.keyboard.r");
        fact(
            "windowNoopsDoNotLatch",
            screen.windowCalls == 0 && screen.displayWindow.equals(beforeWindow));
        key("key.keyboard.equal");
        fact(
            "centeredKeyboardZoom",
            screen.windowCalls == 1
                && screen.displayWindow.first() == 2.5
                && screen.displayWindow.last() == 7.5
                && screen.revision == 1);
        observeWindow("key-zoom");
        next(21);
      }
      case 21 -> {
        key("key.keyboard.minus");
        check("zoom out restores full span", screen.displayWindow.equals(beforeWindow));
        key("key.keyboard.page.up");
        check(
            "keyboard pans earlier",
            screen.displayWindow.first() == -2.5 && screen.displayWindow.last() == 7.5);
        key("key.keyboard.page.down");
        fact(
            "keyboardWindowOnly",
            screen.windowCalls == 4
                && screen.displayWindow.equals(beforeWindow)
                && screen.calls == 0
                && screen.revision == 1);
        observeWindow("key-pan-pair");
        next(22);
      }
      case 22 -> {
        double width = widget.getWidth() - 12;
        double x = widget.getX() + 6 + width * .375, y = widget.getY() + 18;
        var expected =
            beforeWindow.plane(width, 1).viewport().pan(12).zoom(width * .375, Math.pow(.8, .375));
        check("native fractional wheel handled", screen.mouseScrolled(x, y, .25, .375));
        fact(
            "fractionalWheelOneRequest",
            screen.windowCalls == 5
                && screen.displayWindow.first() == expected.first()
                && screen.displayWindow.last() == expected.last());
        observeWindow("fractional-wheel");
        screen.displayWindow = new TimeLaneParts.Window(TICKS, 50, 60, -2, -1, screen.laneHeight);
        screen.publish();
        next(23);
      }
      case 23 -> {
        key("key.keyboard.r");
        fact(
            "revealWholeSelectedPoint",
            screen.windowCalls == 6
                && screen
                    .lane
                    .project(
                        screen.selected, screen.displayWindow.plane(widget.getWidth() - 12, 80))
                    .isPresent()
                && screen.revision == 1
                && screen.calls == 0);
        observeWindow("reveal");
        screen.displayWindow = beforeWindow;
        screen.publish();
        next(24);
      }
      case 24 -> {
        focusLane();
        observeWindowDiagnostic(
            "before-press", widget.getX() + widget.getWidth() * .4, widget.getY() + 18);
        pressPan();
        observeWindowDiagnostic("after-press", panPointerX, panPointerY);
        next(25);
      }
      case 25 -> {
        double x = widget.getRight() + 40;
        double delta = x - panPointerX;
        var expected = beforeWindow.plane(widget.getWidth() - 12, 1).viewport().pan(delta);
        facts.addProperty("outsidePanExpectedFirst", expected.first());
        facts.addProperty("outsidePanExpectedLast", expected.last());
        facts.addProperty("outsidePanDelta", delta);
        observeWindowDiagnostic("before-drag", x, panPointerY);
        check(
            "captured native drag outside lane handled",
            NativeClientProbe.drag(screen, x, panPointerY, middleButton(), delta, 0));
        observeWindowDiagnostic("after-drag", x, panPointerY);
        fact(
            "middlePanOutsideBounds",
            screen.windowCalls == 7
                && screen.displayWindow.first() == expected.first()
                && screen.displayWindow.last() == expected.last()
                && screen.mount.hasCapturedInteraction());
        observeWindow("outside-pan");
        next(26);
      }
      case 26 -> {
        key("key.keyboard.escape");
        fact(
            "escapeRequestsOriginalWindow",
            screen.windowCalls == 8
                && screen.displayWindow.equals(beforeWindow)
                && !screen.mount.hasCapturedInteraction()
                && screen.calls == 0
                && screen.revision == 1);
        observeWindow("escape-restore");
        observeWindowDiagnostic("after-escape-before-second-press", panPointerX, panPointerY);
        pressPan();
        observeWindowDiagnostic("after-second-press", panPointerX, panPointerY);
        next(27);
      }
      case 27 -> {
        observeWindowDiagnostic("before-second-drag", panPointerX + 20, panPointerY);
        boolean handled =
            NativeClientProbe.drag(screen, panPointerX + 20, panPointerY, middleButton(), 20, 0);
        observeWindowDiagnostic("after-second-drag", panPointerX + 20, panPointerY);
        check("second captured pan handled", handled);
        check("second pan entered once", screen.windowCalls == 9);
        screen.revision++;
        screen.publish();
        next(28);
      }
      case 28 -> {
        var replacedWindow = screen.displayWindow;
        NativeClientProbe.drag(screen, panPointerX + 40, panPointerY, middleButton(), 20, 0);
        // The replaced source has already ended the local capture. Test the actual root
        // cancellation offer without forwarding an unconsumed Escape to Screen.onClose:
        // later cases must keep this same original owner and mounted screen.
        check(
            "replaced pan leaves Escape to its native parent", !screen.cancelCapturedInteraction());
        fact(
            "replacementEndsPanWithoutStaleRestore",
            screen.windowCalls == 9
                && screen.displayWindow.equals(replacedWindow)
                && !screen.mount.hasCapturedInteraction()
                && NativeScreens.current(client) == screen);
        observeWindow("replacement");
        screen.displayWindow = beforeWindow;
        screen.rejectWindow = true;
        screen.publish();
        next(29);
      }
      case 29 -> {
        focusLane();
        key("key.keyboard.page.up");
        fact(
            "windowOriginalRefusalPreserved",
            screen.windowCalls == 10
                && screen.displayWindow.equals(beforeWindow)
                && screen.mount.lastAction().orElseThrow() instanceof UiActionResult.Refused refused
                && refused.report().issues().getFirst().code().equals("owner.window_refused"));
        screen.rejectWindow = false;
        screen.windowEditable = false;
        screen.publish();
        next(30);
      }
      case 30 -> {
        NativeClientProbe.key(screen, "key.keyboard.equal", true);
        fact(
            "windowReadinessNoEntry",
            screen.windowCalls == 10 && screen.displayWindow.equals(beforeWindow));
        screen.windowEditable = true;
        screen.publish();
        next(31);
      }
      case 31 -> {
        focusLane();
        pressPan();
        next(32);
      }
      case 32 -> {
        check(
            "focus case pan handled",
            NativeClientProbe.drag(screen, panPointerX + 10, panPointerY, middleButton(), 10, 0));
        beforeWindowCalls = screen.windowCalls;
        beforeWindow = screen.displayWindow;
        click(screen, PlatformWidgets.button(screen, "Outside lane"));
        next(33);
      }
      case 33 -> {
        fact(
            "focusLossKeepsObservedWindow",
            screen.windowCalls == beforeWindowCalls
                && screen.displayWindow.equals(beforeWindow)
                && !screen.mount.hasCapturedInteraction());
        observeWindow("focus-loss");
        focusLane();
        pressPan();
        screen.readable = false;
        next(34);
      }
      case 34 -> {
        NativeClientProbe.drag(screen, panPointerX + 10, panPointerY, middleButton(), 10, 0);
        fact(
            "windowReadWithdrawalEndsCapture",
            screen.windowCalls == beforeWindowCalls && !screen.mount.hasCapturedInteraction());
        screen.readable = true;
        screen.publish();
        next(35);
      }
      case 35 -> {
        NativeClientProbe.key(screen, "key.keyboard.equal", true);
        fact("windowOldReadLeaseDoesNotRevive", screen.windowCalls == beforeWindowCalls);
        screen.grant = screen.grant();
        screen.displayWindow = new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, screen.laneHeight);
        screen.outsidePresses = 0;
        screen.publish();
        // Continue the unchanged dense-picker journey over the same original source and widget.
        next(1);
      }
      default -> {}
    }
    return false;
  }

  private final class OwnedScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread()) throw new IllegalStateException("Native owner thread");
            },
            OwnerContext.Limits.STANDARD);
    final UUID scene = UUID.randomUUID();
    final Parameter<Double> parameter =
        new Parameter<>(
            "example:brightness",
            ValueTypes.decimal(0, 10),
            1d,
            Set.of(TimeCurve.Interpolation.STEP));
    final TimeLane lane =
        TimeLane.prepare(
            TICKS,
            picker
                ? java.util.stream.IntStream.range(0, 130)
                    .mapToObj(i -> entry("dense:" + i, 2 + i * 1e-6, 5))
                    .toList()
                : List.of(
                    entry("key:first", 2, 2),
                    entry("key:middle", 5, 5),
                    entry("key:overlap", 5.00001, 5),
                    entry("key:last", 8, 8)),
            Set.of(TimeCurve.Interpolation.STEP));
    final UiReadKey<UiTimeLane.Source<Stamp>> sourceKey =
        new UiReadKey<>(
            DocumentId.parse("example:lane_original"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32768,
            value -> 256L + 128L * value.lane().entries().size());
    final UiReadKey<Boolean> readyKey = key("example:lane_selection_ready");
    final UiReadKey<TimeLaneParts.Window> windowKey = key("example:lane_display_window");
    final UiReadKey<Boolean> windowReadyKey = key("example:lane_window_ready");
    UiObservation<Boolean> windowReadiness;
    TimeLaneParts.Window displayWindow = new TimeLaneParts.Window(TICKS, 0, 10, 0, 10, 160);
    int windowCalls;
    boolean windowEditable = true, rejectWindow;
    UiObservation<UiTimeLane.Source<Stamp>> publication;
    UiObservation<Boolean> editing;
    UiDisclosure grant = grant();
    String selected = picker ? "dense:0" : "key:first";
    long revision = 1, publicationRevision;
    int calls;
    boolean readable = true, editable = true, allStampsMatched = true;
    ClientUiMount mount;
    UiObservation<TimeLaneParts.Window> windowPublication;
    int widthInset, laneHeight = 160, outsidePresses;
    boolean reject;

    OwnedScreen() {
      super(Component.literal("Original owner time lane"));
      publish();
    }

    private <T> UiReadKey<T> key(String id) {
      return new UiReadKey<>(
          DocumentId.parse(id),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          32768,
          ignored -> 2048);
    }

    UiDisclosure grant() {
      return UiDisclosure.capture(
          () -> {
            if (!readable)
              throw new PolicyRefusal("owner.read_denied", "The original lane is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              sourceKey.capture(
                  new UiTimeLane.Source<>(
                      parameter, new Stamp(scene, revision), lane, Optional.of(selected))),
              ++publicationRevision);
      editing = new UiObservation.Available<>(readyKey.capture(editable), publicationRevision);
      windowPublication =
          new UiObservation.Available<>(
              windowKey.capture(
                  new TimeLaneParts.Window(
                      TICKS,
                      displayWindow.first(),
                      displayWindow.last(),
                      displayWindow.minimumValue(),
                      displayWindow.maximumValue(),
                      laneHeight)),
              publicationRevision);
      displayWindow = windowPublication.value();
      windowReadiness =
          new UiObservation.Available<>(
              windowReadyKey.capture(windowEditable), publicationRevision);
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(
              8, 8, Math.max(1, width - 16 - widthInset), Math.max(1, height - (picker ? 42 : 16)));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, props) -> {
                      var source =
                          scope.observe(
                              sourceKey,
                              new UiRead<>() {
                                public UiObservation<UiTimeLane.Source<Stamp>> snapshot() {
                                  return publication;
                                }

                                public UiDisclosure disclosure() {
                                  return grant;
                                }
                              });
                      var ready = scope.observe(readyKey, () -> editing);
                      var window = scope.observe(windowKey, () -> windowPublication);
                      var parts =
                          new TimeLaneParts<>(
                              UiText.of(Component.literal("Brightness keys")),
                              UiText.of(
                                  Component.literal(
                                      "Original scene selection; no document, history edit, or seek.")),
                              parameter,
                              source,
                              new UiCommand<>() {
                                public List<UiRead<?>> dependencies() {
                                  return List.of(ready);
                                }

                                public UiAvailability availability() {
                                  return ready.snapshot().value()
                                      ? UiAvailability.READY
                                      : UiAvailability.blocked(
                                          "owner.read_only", "The original scene is read-only.");
                                }

                                public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
                                  calls++;
                                  boolean matches =
                                      new Stamp(scene, revision).equals(request.stamp());
                                  allStampsMatched &= matches;
                                  if (!readable
                                      || !editable
                                      || !matches
                                      || lane.find(request.keyId()).isEmpty())
                                    return new UiActionResult.Refused(
                                        new PolicyRefusal(
                                                "owner.stale", "Select the current original key.")
                                            .report(),
                                        Optional.empty());
                                  if (reject)
                                    return new UiActionResult.Refused(
                                        new PolicyRefusal(
                                                "owner.selection_refused",
                                                "The original selection was refused.")
                                            .report(),
                                        Optional.empty());
                                  selected = request.keyId();
                                  revision++;
                                  publish();
                                  return new UiActionResult.Applied();
                                }
                              },
                              window);
                      if (!windowNavigation) return Views.timeLane("original_keys", parts);
                      var windowReady = scope.observe(windowReadyKey, () -> windowReadiness);
                      return Views.timeLane(
                          "original_keys",
                          parts,
                          new UiCommand<TimeLaneParts.WindowChange<Stamp>>() {
                            public List<UiRead<?>> dependencies() {
                              return List.of(windowReady);
                            }

                            public UiAvailability availability() {
                              return windowReady.snapshot().value()
                                  ? UiAvailability.READY
                                  : UiAvailability.blocked(
                                      "owner.window_unavailable",
                                      "The original window is unavailable.");
                            }

                            public UiActionResult invoke(TimeLaneParts.WindowChange<Stamp> change) {
                              windowCalls++;
                              boolean current =
                                  new Stamp(scene, revision).equals(change.stamp())
                                      && displayWindow.equals(change.expected());
                              allStampsMatched &= current;
                              if (!current || !readable || !windowEditable || rejectWindow)
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "owner.window_refused",
                                            "The original window request was refused.")
                                        .report(),
                                    Optional.empty());
                              displayWindow = change.proposed();
                              publish();
                              return new UiActionResult.Applied();
                            }
                          });
                    },
                    "original_owner")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
      if (picker)
        addRenderableWidget(
            net.minecraft.client.gui.components.Button.builder(
                    Component.literal("Outside lane"), button -> outsidePresses++)
                .bounds(8, height - 26, 140, 20)
                .build());
    }

    void reflowLane() {
      mount.reflow(
          new FormGeometry.Placement(
              8, 8, Math.max(1, width - 16 - widthInset), Math.max(1, height - 42)),
          theme());
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null && mount.isOpen()) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  private static TimeLane.Entry entry(String id, double time, double value) {
    return new TimeLane.Entry(id, new TimeCurve.Key(time, value, TimeCurve.Interpolation.STEP));
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", stage == (picker ? 16 : 10) ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("checks", checks.deepCopy());
    out.add("facts", facts.deepCopy());
    out.addProperty("commandCalls", screen == null ? 0 : screen.calls);
    out.addProperty("documentOwners", 0);
    out.addProperty("historyEdits", 0);
    if (picker) {
      out.addProperty("entries", screen == null ? 0 : screen.lane.entries().size());
      out.add("observations", pickerObservations.deepCopy());
    }
    if (windowNavigation) {
      out.add("windowObservations", windowObservations.deepCopy());
      out.add("windowDiagnostics", windowDiagnostics.deepCopy());
      out.addProperty("windowCalls", screen == null ? 0 : screen.windowCalls);
    }
    out.addProperty(
        "scope",
        "Independent original selection owner/native root events; no point editing, real Replay, physical input, persistence, seek, or export.");
    return out;
  }

  public String diagnostic() {
    return "time-lane stage=" + stage + ", active=" + client.isWindowActive();
  }

  public void close() {
    if (screen != null) screen.closeHost();
    NativeScreens.open(client, parent);
  }
}
