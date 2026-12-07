package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.authoring.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** One independent complete point/history owner; actual native callbacks, not a Replay adapter. */
final class PlatformTimeLanePointChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "TIME_LANE_POINTS",
        driver -> new PlatformTimeLanePointChecks(driver, false, false));
  }

  static CompletionStage<JsonObject> runReflow(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "TIME_LANE_POINT_REFLOW",
        driver -> new PlatformTimeLanePointChecks(driver, true, false));
  }

  static CompletionStage<JsonObject> runPaint(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "TIME_LANE_POINT_PAINT",
        driver -> new PlatformTimeLanePointChecks(driver, false, true));
  }

  static CompletionStage<JsonObject> runEntry(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "TIME_LANE_POINT_ENTRY",
        driver -> new PlatformTimeLanePointChecks(driver, false, false, true));
  }

  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("example:point_ticks");

  private record Stamp(UUID scene, long revision, String keyId) {}

  private record Point(double time, double value, int curve) {}

  private static final Point ORIGINAL = new Point(2, 2, 3);
  private static final Point UNRELATED = new Point(8, 8, 4);
  private final Minecraft client = Minecraft.getInstance();
  private final net.minecraft.client.gui.screens.Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private OwnedScreen screen;
  private AbstractWidget widget;
  private Point committed, proposalBeforeReflow;
  private AbstractWidget capturedWidget;
  private int projectionCallsBeforeReflow;
  private final boolean reflow, paint, entry;
  private boolean entryMousePrepared, entryMouseFocused;
  private int entryMouseRevealSteps;
  private net.minecraft.client.gui.components.EditBox retainedText;
  private final JsonArray textObservations = new JsonArray();
  private final JsonArray paintObservations = new JsonArray();
  private final JsonArray reflowObservations = new JsonArray();
  private int stage;
  private long frame;
  private boolean requestedFocus;
  private double x, y;

  private PlatformTimeLanePointChecks(
      PlatformFormProbe.Driver driver, boolean reflow, boolean paint) {
    this(driver, reflow, paint, false);
  }

  private PlatformTimeLanePointChecks(
      PlatformFormProbe.Driver driver, boolean reflow, boolean paint, boolean entry) {
    this.driver = driver;
    this.reflow = reflow;
    this.paint = paint;
    this.entry = entry;
  }

  private void check(String name, boolean value) {
    if (!value) {
      facts.add("failureState", ownerState());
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
      if (!requestedFocus) {
        NativeClientProbe.requestWindowFocus(client);
        requestedFocus = true;
      }
      return false;
    }
    if (requestedFocus) {
      requestedFocus = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    return true;
  }

  private void focusLane() {
    widget =
        widgets(screen).stream()
            .filter(w -> w.getClass().getSimpleName().equals("TimeLaneWidget"))
            .findFirst()
            .orElseThrow();
    check("original native lane focused through root", focus(screen, widget));
  }

  private void key(String key) {
    check("native root key handled: " + key, NativeClientProbe.key(screen, key, true));
    NativeClientProbe.key(screen, key, false);
  }

  private void press() {
    focusLane();
    x = widget.getX() + 6 + (widget.getWidth() - 12) * screen.point.time() / 10;
    y =
        widget.getY()
            + 6
            + (widget.getHeight() - client.font.lineHeight - 18) * (1 - screen.point.value() / 10);
    check("root selected-point down admitted", NativeClientProbe.pointerDown(screen, x, y));
    check("actual mount owns local point capture", screen.mount.hasCapturedInteraction());
  }

  private void drag(double dx, double dy) {
    x += dx;
    y += dy;
    check("root point drag handled", NativeClientProbe.drag(screen, x, y, dx, dy));
  }

  private JsonObject ownerState() {
    var value = new JsonObject();
    if (screen == null) return value;
    value.addProperty("time", screen.point.time());
    value.addProperty("value", screen.point.value());
    value.addProperty("curve", screen.point.curve());
    value.addProperty("pointCalls", screen.calls);
    value.addProperty("undo", screen.undo.size());
    value.addProperty("redo", screen.redo.size());
    value.addProperty(
        "captured",
        screen.mount != null && screen.mount.isOpen() && screen.mount.hasCapturedInteraction());
    value.addProperty("undoButtonActive", screen.undoButton != null && screen.undoButton.active);
    value.addProperty("redoButtonActive", screen.redoButton != null && screen.redoButton.active);
    return value;
  }

  private void button(Button button) {
    check("actual original history button is enabled", button.active);
    NativeClientProbe.pointerDown(
        screen, button.getX() + button.getWidth() / 2d, button.getY() + button.getHeight() / 2d);
    NativeClientProbe.pointerUp(
        screen, button.getX() + button.getWidth() / 2d, button.getY() + button.getHeight() / 2d);
  }

  public boolean tick() {
    if (entry) return tickEntry();
    if (stage != 0 && stage != 90 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        focusLane();
        fact(
            "originalPointAndOwner",
            screen.point.equals(ORIGINAL) && screen.calls == 0 && screen.undo.isEmpty());
        check(
            "visible editing help",
            NativeClientProbe.narration(widget::updateNarration)
                .contains("Space starts keyboard editing"));
        capturePoint("initial", 2);
        stage = 90;
      }
      case 2 -> {
        press();
        drag(12, -6);
        drag(12, -6);
        drag(12, -6);
        fact(
            "proposalsDoNotEdit",
            screen.point.equals(ORIGINAL) && screen.calls == 0 && screen.undo.isEmpty());
        check(
            "point preview is narrated",
            NativeClientProbe.narration(widget::updateNarration).contains("Preview time"));
        capturePoint("preview", 3);
        stage = 90;
      }
      case 3 -> {
        NativeClientProbe.pointerUp(screen, x, y);
        next(4);
      }
      case 4 -> {
        committed = screen.point;
        fact(
            "oneCoupledHistoryEdit",
            screen.calls == 1
                && screen.undo.size() == 1
                && committed.time() != 2
                && committed.value() != 2
                && committed.curve() == 3);
        fact("releaseRetiresCapture", !screen.mount.hasCapturedInteraction());
        button(screen.undoButton);
        next(5);
      }
      case 5 -> {
        fact(
            "undoRestoresCompletePoint",
            screen.point.equals(ORIGINAL) && screen.undo.isEmpty() && screen.redo.size() == 1);
        button(screen.redoButton);
        next(6);
      }
      case 6 -> {
        fact(
            "redoRestoresCompletePoint", screen.point.equals(committed) && screen.undo.size() == 1);
        button(screen.undoButton);
        next(7);
      }
      case 7 -> {
        focusLane();
        key("key.keyboard.space");
        key("key.keyboard.right");
        key("key.keyboard.up");
        fact(
            "keyboardProposalOnly",
            screen.point.equals(ORIGINAL)
                && screen.calls == 1
                && screen.mount.hasCapturedInteraction());
        next(8);
      }
      case 8 -> {
        key("key.keyboard.enter");
        fact(
            "keyboardSameOwner",
            screen.point.equals(new Point(3, 2.5, 3))
                && screen.calls == 2
                && screen.undo.size() == 1);
        facts.add("immediatelyAfterKeyboardCommit", ownerState());
        next(15);
      }
      case 15 -> {
        // The owner publication is synchronous, but native button readiness updates on the next
        // tick.
        // Preserve the original Escape assertion after a real admitted native Undo, not a disabled
        // click.
        button(screen.undoButton);
        check("keyboard edit undone before a cancellation proposal", screen.point.equals(ORIGINAL));
        next(9);
      }
      case 9 -> {
        focusLane();
        key("key.keyboard.space");
        key("key.keyboard.right");
        key("key.keyboard.escape");
        fact(
            "escapeCancelsKeyboard",
            screen.point.equals(ORIGINAL)
                && screen.calls == 2
                && screen.undo.isEmpty()
                && !screen.mount.hasCapturedInteraction());
        press();
        double outside = widget.getRight() + 20 - x;
        drag(outside, 0);
        fact(
            "outsideCaptureNoImplicitEdit",
            screen.mount.hasCapturedInteraction()
                && screen.point.equals(ORIGINAL)
                && screen.calls == 2);
        key("key.keyboard.escape");
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "escapeCancelsOutside",
            screen.point.equals(ORIGINAL)
                && screen.calls == 2
                && !screen.mount.hasCapturedInteraction());
        next(10);
      }
      case 10 -> {
        press();
        drag(12, -6);
        screen.editable = false;
        screen.publish();
        next(11);
      }
      case 11 -> {
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "authorityLossNoEdit",
            screen.point.equals(ORIGINAL)
                && screen.calls == 2
                && screen.undo.isEmpty()
                && !screen.mount.hasCapturedInteraction());
        screen.editable = true;
        screen.publish();
        next(12);
      }
      case 12 -> {
        focusLane();
        key("key.keyboard.space");
        key("key.keyboard.right");
        screen.revision++;
        screen.publish();
        next(13);
      }
      case 13 -> {
        NativeClientProbe.key(screen, "key.keyboard.enter", true);
        NativeClientProbe.key(screen, "key.keyboard.enter", false);
        fact(
            "changedStampNoPointEdit",
            screen.point.equals(ORIGINAL)
                && screen.calls == 2
                && !screen.mount.hasCapturedInteraction());
        fact(
            "completeNonAxisAndUnrelatedData",
            screen.point.curve() == 3 && screen.unrelated.equals(UNRELATED));
        if (reflow) next(20);
        else next(30);
      }
      case 20 -> {
        press();
        drag(12, -6);
        capturedWidget = widget;
        proposalBeforeReflow = screen.lastProposal;
        projectionCallsBeforeReflow = screen.projectionCalls;
        recordGeometry("before-width");
        screen.widthInset = 80;
        screen.reflowLane();
        next(21);
      }
      case 21 -> {
        reflowContinuation("width");
        press();
        drag(12, -6);
        capturedWidget = widget;
        proposalBeforeReflow = screen.lastProposal;
        projectionCallsBeforeReflow = screen.projectionCalls;
        recordGeometry("before-height");
        screen.preferredHeight = 120;
        screen.publish();
        next(22);
      }
      case 22 -> {
        reflowContinuation("height");
        press();
        drag(12, -6);
        screen.lastTime = 12;
        screen.publish();
        next(23);
      }
      case 23 -> {
        NativeClientProbe.pointerUp(screen, x, y);
        fact(
            "changedAxesCancelCapture",
            !screen.mount.hasCapturedInteraction()
                && screen.point.equals(ORIGINAL)
                && screen.calls == 2
                && screen.undo.isEmpty());
        next(30);
      }
      case 30 -> {
        var retiredScope = screen.mount.scope();
        screen.mount.close();
        var usage = retiredScope.usage();
        facts.addProperty("finalScopes", usage.scopes());
        facts.addProperty("finalStates", usage.states());
        facts.addProperty("finalStateBytes", usage.stateBytes());
        check(
            "all point presentation state retired",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && retiredScope.releaseFailure().isEmpty());
        NativeClientProbe.key(screen, "key.keyboard.space", true);
        fact(
            "retiredNoPointEdit",
            screen.calls == 2 && !screen.mount.isOpen() && screen.owner.isOpen());
        next(14);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private net.minecraft.client.gui.components.EditBox timeInput() {
    return input(screen, "Time (authored ticks)");
  }

  private void observeText(String phase) {
    var time = timeInput();
    var value = input(screen, "Brightness value");
    var observed = new JsonObject();
    observed.addProperty("phase", phase);
    observed.addProperty("time", time.getValue());
    observed.addProperty("timeCaret", time.getCursorPosition());
    observed.addProperty("timeSelected", time.getHighlighted());
    observed.addProperty("value", value.getValue());
    observed.addProperty("valueCaret", value.getCursorPosition());
    observed.addProperty("valueSelected", value.getHighlighted());
    observed.addProperty("timeWidgetIdentity", System.identityHashCode(time));
    observed.addProperty("active", time.active);
    observed.addProperty("focused", time.isFocused());
    observed.addProperty("timeX", time.getX());
    observed.addProperty("timeY", time.getY());
    observed.addProperty("timeWidth", time.getWidth());
    observed.addProperty("timeHeight", time.getHeight());
    observed.add("owner", ownerState());
    textObservations.add(observed);
  }

  private void captureEntry(String phase, int nextStage) {
    driver.capture("time-lane-point-entry-" + phase + ".png", () -> next(nextStage));
    stage = 90;
  }

  private boolean tickEntry() {
    if (stage != 0 && stage != 90 && !ready()) return false;
    switch (stage) {
      case 0 -> {
        screen = new OwnedScreen();
        NativeScreens.open(client, screen);
        next(1);
      }
      case 1 -> {
        check(
            "two actual native text inputs",
            widgets(screen).stream()
                    .filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                    .count()
                == 2);
        fact(
            "entryUsesOriginalOwner",
            screen.point.equals(ORIGINAL) && screen.calls == 0 && screen.undo.isEmpty());
        observeText("initial");
        var discard = PlatformWidgets.button(screen, "Discard text");
        facts.addProperty("initialDiscardActive", discard.active);
        facts.addProperty(
            "initialDiscardNarration", NativeClientProbe.narration(discard::updateNarration));
        check("no initial discard traps Escape", !discard.active);
        captureEntry("initial", 2);
      }
      case 2 -> {
        replace(screen, timeInput(), "0003.25");
        replace(screen, input(screen, "Brightness value"), "4.5");
        fact(
            "rawPairPreviewOnly",
            screen.point.equals(ORIGINAL)
                && screen.calls == 0
                && screen.projectionCalls == 0
                && screen.undo.isEmpty());
        check("raw exact spelling retained", timeInput().getValue().equals("0003.25"));
        var lane =
            widgets(screen).stream()
                .filter(w -> w.getClass().getSimpleName().equals("TimeLaneWidget"))
                .findFirst()
                .orElseThrow();
        facts.addProperty(
            "proposalNarrationBeforeUpdate", NativeClientProbe.narration(lane::updateNarration));
        observeText("valid-preview");
        captureEntry("preview", 3);
      }
      case 3 -> {
        var lane =
            widgets(screen).stream()
                .filter(w -> w.getClass().getSimpleName().equals("TimeLaneWidget"))
                .findFirst()
                .orElseThrow();
        var narration = NativeClientProbe.narration(lane::updateNarration);
        facts.addProperty("proposalNarrationAfterUpdate", narration);
        check(
            "shared lane presents the text proposal",
            narration.contains("Last valid text proposal"));
        replace(screen, timeInput(), "3e");
        key("key.keyboard.enter");
        fact(
            "invalidSubmitKeepsRawAndEntersNoOwner",
            timeInput().getValue().equals("3e")
                && input(screen, "Brightness value").getValue().equals("4.5")
                && screen.calls == 0
                && screen.undo.isEmpty());
        next(4);
      }
      case 4 -> {
        check(
            "persistent raw parser feedback",
            screen
                .mount
                .readingContent()
                .narrationMessage()
                .getString()
                .contains("Enter a finite time and value"));
        var narration = NativeClientProbe.narration(screen.mount::updateNarration);
        check(
            "parser feedback reaches native narration once",
            narration.contains("Enter a finite time and value")
                && narration.indexOf("Enter a finite time and value")
                    == narration.lastIndexOf("Enter a finite time and value"));
        facts.addProperty("parserNarration", narration);
        observeText("invalid");
        captureEntry("invalid", 5);
      }
      case 5 -> {
        if (!entryMousePrepared) {
          replace(screen, timeInput(), "3.25");
          entryMousePrepared = true;
        }
        var edit = PlatformWidgets.button(screen, "Edit point");
        if (edit.getY() < 12 || edit.getBottom() > screen.height - 46) {
          check("bounded native parent scroll reveals Edit point", ++entryMouseRevealSteps <= 32);
          check(
              "native parent gutter scroll handled",
              screen.mouseScrolled(
                  screen.width - 10, screen.height / 2d, 0, edit.getY() < 12 ? 2 : -2));
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        facts.addProperty("entryMouseButtonIdentity", System.identityHashCode(edit));
        facts.addProperty("entryMouseButtonX", edit.getX());
        facts.addProperty("entryMouseButtonY", edit.getY());
        facts.addProperty("entryMouseButtonWidth", edit.getWidth());
        facts.addProperty("entryMouseButtonHeight", edit.getHeight());
        facts.addProperty("entryMouseButtonActive", edit.active);
        facts.addProperty("entryMouseButtonVisible", edit.visible);
        facts.addProperty("entryMouseCallsBefore", screen.calls);
        click(screen, edit);
        entryMouseFocused = edit.isFocused();
        facts.addProperty("entryMouseButtonFocusedAfter", entryMouseFocused);
        facts.addProperty("entryMouseCallsImmediatelyAfter", screen.calls);
        next(6);
      }
      case 6 -> {
        committed = new Point(3.25, 4.5, 3);
        fact("nativeEditButtonActivation", screen.calls == 1 && screen.point.equals(committed));
        fact(
            "oneExactCoupledOriginalEdit",
            screen.point.equals(committed)
                && screen.calls == 1
                && screen.undo.size() == 1
                && screen.projectionCalls == 0);
        fact(
            "entryPreservesUnrelatedPointAndCurve",
            screen.unrelated.equals(UNRELATED) && screen.point.curve() == ORIGINAL.curve());
        button(screen.undoButton);
        next(7);
      }
      case 7 -> {
        fact(
            "textEditOriginalUndo",
            screen.point.equals(ORIGINAL) && screen.undo.isEmpty() && screen.redo.size() == 1);
        button(screen.redoButton);
        next(8);
      }
      case 8 -> {
        fact("textEditOriginalRedo", screen.point.equals(committed) && screen.undo.size() == 1);
        replace(screen, timeInput(), "5e");
        key("key.keyboard.home");
        key("key.keyboard.end");
        // 1.21.1 reads physical modifier state, unlike 26.3's KeyEvent. Exercise the real
        // native selection setter here; do not claim synthetic modifiers are physical input.
        timeInput().moveCursorToStart(true);
        check(
            "selection before reflow",
            timeInput().getCursorPosition() == 0 && timeInput().getHighlighted().equals("5e"));
        retainedText = timeInput();
        observeText("before-reflow");
        screen.widthInset = 240;
        screen.preferredHeight = 120;
        screen.publish();
        screen.reflowLane();
        next(9);
      }
      case 9 -> {
        fact(
            "nativeRawCaretSelectionSurviveReflow",
            timeInput() == retainedText
                && timeInput().getValue().equals("5e")
                && timeInput().getCursorPosition() == 0
                && timeInput().getHighlighted().equals("5e")
                && screen.calls == 1);
        check(
            "focused insertion target",
            focus(screen, timeInput())
                && timeInput().active
                && timeInput().visible
                && timeInput().isFocused());
        // Real native multi-character insertion; neither OS clipboard nor physical paste is
        // claimed.
        timeInput().insertText("42\n");
        fact(
            "filteredInsertionRefusedWhole",
            timeInput().getValue().equals("5e") && timeInput().getHighlighted().equals("5e"));
        observeText("reflow");
        captureEntry("reflow", 10);
      }
      case 10 -> {
        var narration = NativeClientProbe.narration(timeInput()::updateNarration);
        check(
            "whole-insertion refusal is natively narrated",
            narration.contains("Nothing was inserted"));
        facts.addProperty("filteredInsertionNarration", narration);
        timeInput().insertText("x".repeat(4097));
        fact(
            "oversizedInsertionRefusedWhole",
            timeInput().getValue().equals("5e")
                && timeInput().getCursorPosition() == 0
                && timeInput().getHighlighted().equals("5e"));
        next(11);
      }
      case 11 -> {
        var narration = NativeClientProbe.narration(timeInput()::updateNarration);
        check(
            "input limit refusal is natively narrated",
            narration.contains("complete text exceeds"));
        facts.addProperty("inputLimitNarration", narration);
        key("key.keyboard.escape");
        next(12);
      }
      case 12 -> {
        fact(
            "escapeDiscardsOnlyLocalEntry",
            NativeScreens.current(client) == screen
                && screen.calls == 1
                && screen.point.equals(committed)
                && screen.undo.size() == 1
                && timeInput().getValue().equals("3.25"));
        screen.editable = false;
        screen.publish();
        next(13);
      }
      case 13 -> {
        check(
            "read-only control remains selectable",
            timeInput().active && focus(screen, timeInput()));
        key("key.keyboard.home");
        key("key.keyboard.end");
        timeInput().moveCursorToStart(true);
        fact(
            "readOnlySelectionDoesNotEdit",
            timeInput().getCursorPosition() == 0
                && timeInput().getHighlighted().equals("3.25")
                && screen.calls == 1);
        check("read-only typing refused", !NativeClientProbe.character(screen, '9'));
        check("read-only raw unchanged", timeInput().getValue().equals("3.25"));
        observeText("read-only");
        screen.editable = true;
        screen.publish();
        next(15);
      }
      case 15 -> {
        key("key.keyboard.escape");
        next(16);
      }
      case 16 -> {
        check("empty entry does not consume parent Escape", !screen.cancelCapturedInteraction());
        key("key.keyboard.escape");
        fact(
            "emptyEntryEscapeReturnsToHost",
            NativeScreens.current(client) != screen && screen.owner.isOpen());
        var retired = screen.mount.scope();
        screen.mount.close();
        var usage = retired.usage();
        fact(
            "entryScopesRetired",
            usage.scopes() == 0
                && usage.states() == 0
                && usage.stateBytes() == 0
                && retired.releaseFailure().isEmpty());
        retainedText.insertText("9");
        fact("retiredTextCannotEnterOwner", screen.calls == 1 && screen.point.equals(committed));
        facts.addProperty("finalScopes", usage.scopes());
        facts.addProperty("finalStates", usage.states());
        facts.addProperty("finalStateBytes", usage.stateBytes());
        observeOwnerFinal();
        next(14);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void observeOwnerFinal() {
    facts.add("finalOwner", ownerState());
    facts.addProperty("nativeInsertOnlyNotOsClipboard", true);
    facts.addProperty("nativeSelectionSetterNotPhysicalModifier", true);
    facts.addProperty("noDisplayCoordinateProposalForText", screen.projectionCalls == 0);
  }

  private void capturePoint(String phase, int nextStage) {
    String name = "time-lane-point-" + phase + ".png";
    if (!paint) {
      driver.capture(name, () -> next(nextStage));
      return;
    }
    long baseline = screen.rootPaints;
    driver.captureAfterPaint(
        name,
        () -> screen.rootPaints > baseline,
        () -> {
          observePointPixels(phase, name, baseline);
          next(nextStage);
        });
  }

  private void observePointPixels(String phase, String name, long baseline) {
    try {
      var file = client.gameDirectory.toPath().resolve("platform-" + name);
      if (java.nio.file.Files.isSymbolicLink(file)
          || java.nio.file.Files.size(file) > 8 * 1024 * 1024)
        throw new IllegalStateException("Point capture exceeds its file allowance");
      var image = javax.imageio.ImageIO.read(file.toFile());
      if (image == null || (long) image.getWidth() * image.getHeight() > 16_777_216)
        throw new IllegalStateException("Point capture exceeds its pixel allowance");
      var row = new JsonObject();
      row.addProperty("phase", phase);
      row.addProperty("rootPaintBefore", baseline);
      row.addProperty("rootPaintAfter", screen.rootPaints);
      row.addProperty("guiWidth", screen.width);
      row.addProperty("guiHeight", screen.height);
      row.addProperty("imageWidth", image.getWidth());
      row.addProperty("imageHeight", image.getHeight());
      var palette = themePalette();
      row.add("palette", palette);
      var plane =
          new TimeLaneParts.Window(TICKS, 0, screen.lastTime, 0, 10, screen.preferredHeight)
              .plane(widget.getWidth() - 12, widget.getHeight() - client.font.lineHeight - 18);
      var points = new JsonArray();
      for (var point :
          screen.preparedLane.visiblePoints(plane, TimeCurve.MAXIMUM_KEYS).candidates()) {
        int color =
            screen.point.equals(ORIGINAL) && point.entry().id().equals("key:selected")
                ? screen
                    .theme()
                    .values()
                    .value(design.inherent.reform.presentation.ThemeValues.Role.LINE_SELECTED)
                : screen
                    .theme()
                    .values()
                    .value(design.inherent.reform.presentation.ThemeValues.Role.TEXT);
        points.add(pointPixels(point.entry().id(), point.x(), point.y(), 2, color, image));
      }
      row.add("points", points);
      if (phase.equals("preview")) {
        var position =
            new TimeLane.Position(
                new TimeCurve.Sample(TICKS, screen.lastProposal.time()),
                screen.lastProposal.value());
        var pixel = plane.coordinates(position);
        row.add(
            "proposal",
            pointPixels(
                "proposal",
                pixel.x(),
                pixel.y(),
                5,
                screen
                    .theme()
                    .values()
                    .value(design.inherent.reform.presentation.ThemeValues.Role.FOCUS),
                image));
      }
      paintObservations.add(row);
    } catch (java.io.IOException failure) {
      throw new java.io.UncheckedIOException(failure);
    }
  }

  private JsonObject themePalette() {
    var value = new JsonObject();
    for (var role :
        List.of(
            design.inherent.reform.presentation.ThemeValues.Role.TEXT,
            design.inherent.reform.presentation.ThemeValues.Role.FOCUS,
            design.inherent.reform.presentation.ThemeValues.Role.LINE_SELECTED))
      value.addProperty(role.name(), screen.theme().values().value(role));
    return value;
  }

  private JsonObject pointPixels(
      String id, double px, double py, int radius, int color, java.awt.image.BufferedImage image) {
    int cx = widget.getX() + 6 + (int) Math.round(px);
    int cy = widget.getY() + 6 + (int) Math.round(py);
    double sx = image.getWidth() / (double) screen.width,
        sy = image.getHeight() / (double) screen.height;
    int left = (int) Math.floor((cx - radius) * sx),
        right = (int) Math.ceil((cx + radius + 1) * sx);
    int top = (int) Math.floor((cy - radius) * sy),
        bottom = (int) Math.ceil((cy + radius + 1) * sy);
    if (left < 0 || top < 0 || right > image.getWidth() || bottom > image.getHeight())
      throw new IllegalStateException("Point capture does not contain its declared marker");
    int matched = 0;
    for (int y = top; y < bottom; y++)
      for (int x = left; x < right; x++) if (image.getRGB(x, y) == color) matched++;
    var out = new JsonObject();
    out.addProperty("key", id);
    out.addProperty("guiX", cx);
    out.addProperty("guiY", cy);
    out.addProperty("left", left);
    out.addProperty("top", top);
    out.addProperty("right", right);
    out.addProperty("bottom", bottom);
    out.addProperty("argb", color);
    out.addProperty("matchedPixels", matched);
    return out;
  }

  private void recordGeometry(String phase) {
    var value = new JsonObject();
    value.addProperty("phase", phase);
    value.addProperty("x", widget.getX());
    value.addProperty("y", widget.getY());
    value.addProperty("width", widget.getWidth());
    value.addProperty("height", widget.getHeight());
    value.addProperty("draw", PlatformFrameObservations.sequence());
    value.addProperty("focused", widget.isFocused());
    value.addProperty("sameWidget", capturedWidget == widget);
    value.addProperty("captured", screen.mount.hasCapturedInteraction());
    value.addProperty("projectionCalls", screen.projectionCalls);
    value.addProperty("ownerCalls", screen.calls);
    reflowObservations.add(value);
  }

  private void reflowContinuation(String name) {
    var current =
        widgets(screen).stream()
            .filter(w -> w.getClass().getSimpleName().equals("TimeLaneWidget"))
            .findFirst()
            .orElseThrow();
    recordGeometry("after-" + name);
    check(
        name + " retains original focused widget", current == capturedWidget && widget.isFocused());
    fact(name + "RetainsCapture", screen.mount.hasCapturedInteraction());
    drag(12, -6);
    fact(
        name + "FirstSampleRebases",
        screen.projectionCalls == projectionCallsBeforeReflow
            && screen.lastProposal.equals(proposalBeforeReflow));
    drag(12, -6);
    double expectedTime = proposalBeforeReflow.time() + 120d / (widget.getWidth() - 12);
    double expectedValue =
        proposalBeforeReflow.value() + 60d / (widget.getHeight() - client.font.lineHeight - 18);
    fact(
        name + "SameCaptureContinues",
        screen.mount.hasCapturedInteraction()
            && screen.projectionCalls == projectionCallsBeforeReflow + 1
            && Math.abs(screen.lastProposal.time() - expectedTime) < 1e-10
            && Math.abs(screen.lastProposal.value() - expectedValue) < 1e-10
            && screen.lastProposal.curve() == ORIGINAL.curve());
    recordGeometry("continued-" + name);
    key("key.keyboard.escape");
    NativeClientProbe.pointerUp(screen, x, y);
    fact(
        name + "EscapePreservesOwner",
        !screen.mount.hasCapturedInteraction()
            && screen.point.equals(ORIGINAL)
            && screen.calls == 2
            && screen.undo.isEmpty());
  }

  private final class OwnedScreen extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Original point owner thread");
            },
            OwnerContext.Limits.STANDARD);
    final UUID scene = UUID.randomUUID();
    final Parameter<Double> parameter =
        new Parameter<>(
            "example:brightness",
            ValueTypes.decimal(0, 10),
            1d,
            Set.of(TimeCurve.Interpolation.STEP));
    final ValueType<Point> type =
        RecordTypes.record(MethodHandles.lookup(), Point.class)
            .field("time", FieldKey.of("time", ValueTypes.decimal(0, 10)))
            .field("value", FieldKey.of("value", ValueTypes.decimal(0, 10)))
            .field("curve", FieldKey.of("curve", ValueTypes.integer(0, 5)))
            .build();
    final ArrayDeque<Point> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    final UiReadKey<UiTimeLane.Source<Stamp>> laneKey = key("example:point_lane");
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Point>> pointKey =
        key("example:original_point");
    final UiReadKey<Boolean> readyKey = key("example:point_ready");
    final UiReadKey<TimeLaneParts.Window> windowKey = key("example:point_window");
    UiObservation<UiTimeLane.Source<Stamp>> lanePublication;
    UiObservation<UiValueGesture.OwnedValue<Stamp, Point>> pointPublication;
    UiObservation<Boolean> readyPublication;
    UiObservation<TimeLaneParts.Window> windowPublication;
    Point point = ORIGINAL;
    TimeLane preparedLane;
    long rootPaints;
    final Point unrelated = UNRELATED;
    long revision = 1, publication;
    int calls, projectionCalls, widthInset, preferredHeight = 160;
    double lastTime = 10;
    Point lastProposal;
    boolean editable = true;
    ClientUiMount mount;
    Button undoButton, redoButton;

    OwnedScreen() {
      super(Component.literal("Original point and history owner"));
      publish();
    }

    Stamp stamp() {
      return new Stamp(scene, revision, "key:selected");
    }

    <T> UiReadKey<T> key(String id) {
      return new UiReadKey<>(
          DocumentId.parse(id),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          32768,
          ignored -> 2048);
    }

    void publish() {
      var lane =
          TimeLane.prepare(
              TICKS,
              List.of(entry("key:selected", point), entry("key:unrelated", unrelated)),
              Set.of(TimeCurve.Interpolation.STEP));
      preparedLane = lane;
      lanePublication =
          new UiObservation.Available<>(
              laneKey.capture(
                  new UiTimeLane.Source<>(parameter, stamp(), lane, Optional.of("key:selected"))),
              ++publication);
      pointPublication =
          new UiObservation.Available<>(
              pointKey.capture(new UiValueGesture.OwnedValue<>(stamp(), point)), publication);
      readyPublication = new UiObservation.Available<>(readyKey.capture(editable), publication);
      windowPublication =
          new UiObservation.Available<>(
              windowKey.capture(
                  new TimeLaneParts.Window(TICKS, 0, lastTime, 0, 10, preferredHeight)),
              publication);
    }

    void history(boolean forward) {
      var from = forward ? redo : undo;
      var to = forward ? undo : redo;
      if (!editable || from.isEmpty()) return;
      to.push(point);
      point = from.pop();
      revision++;
      publish();
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(
              8, 8, Math.max(1, width - 16 - widthInset), Math.max(1, height - 42));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .limits(UiLimits.STANDARD)
                .component(
                    (scope, props) -> {
                      var source = scope.observe(laneKey, () -> lanePublication);
                      var selectedPoint = scope.observe(pointKey, () -> pointPublication);
                      var ready = scope.observe(readyKey, () -> readyPublication);
                      var display = scope.observe(windowKey, () -> windowPublication);
                      var selection =
                          new UiCommand<UiTimeLane.Selection<Stamp>>() {
                            public UiAvailability availability() {
                              return UiAvailability.READY;
                            }

                            public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
                              if (!stamp().equals(request.stamp())
                                  || !"key:selected".equals(request.keyId()))
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "owner.selection_unavailable",
                                            "This fixture edits its original selected point only.")
                                        .report(),
                                    Optional.empty());
                              return new UiActionResult.Applied();
                            }
                          };
                      var edits =
                          new UiCommand<UiValueGesture.OwnerEdit<Stamp, Point>>() {
                            public List<UiRead<?>> dependencies() {
                              return List.of(ready);
                            }

                            public UiAvailability availability() {
                              return ready.snapshot().value()
                                  ? UiAvailability.READY
                                  : UiAvailability.blocked(
                                      "owner.read_only", "The original point is read-only.");
                            }

                            public UiActionResult invoke(
                                UiValueGesture.OwnerEdit<Stamp, Point> edit) {
                              calls++;
                              if (!editable
                                  || !stamp().equals(edit.stamp())
                                  || edit.value().time() >= unrelated.time()
                                  || edit.value().curve() != point.curve())
                                return new UiActionResult.Refused(
                                    new PolicyRefusal(
                                            "owner.point_changed",
                                            "The original point changed or collides with another key.")
                                        .report(),
                                    Optional.empty());
                              undo.push(point);
                              redo.clear();
                              point = edit.value();
                              revision++;
                              publish();
                              return new UiActionResult.Applied();
                            }
                          };
                      var laneParts =
                          new TimeLaneParts<>(
                              UiText.of(Component.literal("Brightness keys")),
                              UiText.of(
                                  Component.literal(
                                      "One original point, atomic coupled edit, and native Undo/Redo.")),
                              parameter,
                              source,
                              selection,
                              display);
                      var binding =
                          new UiTimeLanePoint.Binding<>(
                              selectedPoint,
                              type,
                              edits,
                              Stamp::keyId,
                              new UiTimeLanePoint.Projection<Point>() {
                                public TimeLane.Position coordinates(Point p) {
                                  return new TimeLane.Position(
                                      new TimeCurve.Sample(TICKS, p.time()), p.value());
                                }

                                public Point propose(Point p, TimeLane.Position position) {
                                  projectionCalls++;
                                  lastProposal =
                                      new Point(
                                          position.sample().time(), position.value(), p.curve());
                                  return lastProposal;
                                }
                              });
                      var steps = new TimeLaneParts.PointSteps(1, .5, .1);
                      return entry
                          ? TimeLaneViews.pointEditor(
                              "original_point_entry",
                              laneParts,
                              binding,
                              steps,
                              new UiTimeLanePoint.TextAdapter<Point>() {
                                public UiTimeLanePoint.EntryText format(Point p) {
                                  return new UiTimeLanePoint.EntryText(
                                      Double.toString(p.time()), Double.toString(p.value()));
                                }

                                public design.inherent.reform.validation.DecodedValue<Point> parse(
                                    Point basis, UiTimeLanePoint.EntryText text) {
                                  try {
                                    return design.inherent.reform.validation.DecodedValue.success(
                                        new Point(
                                            nativeDouble(text.time()),
                                            nativeDouble(text.value()),
                                            basis.curve()));
                                  } catch (NumberFormatException refused) {
                                    return design.inherent.reform.validation.DecodedValue.failure(
                                        new PolicyRefusal(
                                                "owner.point_text",
                                                "Enter a finite time and value in the original authored units.")
                                            .report());
                                  }
                                }
                              },
                              new TimeLaneParts.EntryLabels(
                                  UiText.of(Component.literal("Time (authored ticks)")),
                                  UiText.of(
                                      Component.literal(
                                          "Exact text for this owner's native double tick coordinate.")),
                                  UiText.of(Component.literal("Brightness value")),
                                  UiText.of(
                                      Component.literal(
                                          "Exact text for this owner's brightness value."))))
                          : Views.editableTimeLane("original_point", laneParts, binding, steps);
                    },
                    "original_point_owner")
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
      undoButton =
          addRenderableWidget(
              Button.builder(Component.literal("Undo"), b -> history(false))
                  .bounds(8, height - 26, 80, 20)
                  .build());
      redoButton =
          addRenderableWidget(
              Button.builder(Component.literal("Redo"), b -> history(true))
                  .bounds(94, height - 26, 80, 20)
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
      undoButton.active = editable && !undo.isEmpty();
      redoButton.active = editable && !redo.isEmpty();
    }

    @Override
    public void render(FormCanvas canvas, int x, int y, float delta) {
      super.render(canvas, x, y, delta);
      rootPaints++;
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null && mount.isOpen()) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  private static double nativeDouble(String text) {
    var decimal = new java.math.BigDecimal(text);
    double value = decimal.doubleValue();
    if (!Double.isFinite(value) || value == 0 && decimal.signum() != 0)
      throw new NumberFormatException("Unrepresentable native double coordinate");
    return value;
  }

  private static TimeLane.Entry entry(String id, Point point) {
    return new TimeLane.Entry(
        id, new TimeCurve.Key(point.time(), point.value(), TimeCurve.Interpolation.STEP));
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", stage == 14 ? "PASS" : "INCOMPLETE");
    out.addProperty("stage", stage);
    out.add("facts", facts.deepCopy());
    out.add("ownerState", ownerState());
    out.add("reflowObservations", reflowObservations.deepCopy());
    out.add("paintObservations", paintObservations.deepCopy());
    if (entry) out.add("textObservations", textObservations.deepCopy());
    out.add("checks", checks.deepCopy());
    out.addProperty("pointEditCalls", screen == null ? 0 : screen.calls);
    out.addProperty("documentOwners", 0);
    out.addProperty(
        "scope",
        "Independent complete point and original history owner/native root events. Not Replay, physical input, persistence, seek, or export.");
    return out;
  }

  public String diagnostic() {
    return (entry ? "time-lane-point-entry" : "time-lane-points")
        + " stage="
        + stage
        + ", active="
        + client.isWindowActive();
  }

  public void close() {
    if (screen != null) screen.closeHost();
    NativeScreens.open(client, parent);
  }
}
