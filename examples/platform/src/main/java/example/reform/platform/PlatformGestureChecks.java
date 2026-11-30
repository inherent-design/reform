package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationHandle;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Real focused native root events; original owner revisions and file bytes distinguish proposals.
 */
final class PlatformGestureChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "GESTURES", driver -> new PlatformGestureChecks(driver, false));
  }

  static CompletionStage<JsonObject> runField(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "GESTURES_FIELD", driver -> new PlatformGestureChecks(driver, true));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean fieldAlternative;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformData.Values> editor;
  private CompletableFuture<NavigationAttempt.Result> opening;
  private OperationHandle<?> undo;
  private AbstractSliderButton slider;
  private byte[] before;
  private int stage;
  private long frame, basis, wheelStart;
  private double x, y;

  private PlatformGestureChecks(PlatformFormProbe.Driver driver, boolean fieldAlternative) {
    this.driver = driver;
    this.fieldAlternative = fieldAlternative;
  }

  private void check(String name, boolean value) {
    if (!value) throw new AssertionError(name);
    checks.add(name);
  }

  private Screen screen() {
    return workflow.screen();
  }

  private int value() {
    return editor
        .view()
        .snapshot()
        .orElseThrow()
        .inspect()
        .candidate()
        .orElseThrow()
        .value()
        .distance();
  }

  private long revision() {
    return editor.view().snapshot().orElseThrow().version();
  }

  private byte[] source() throws Exception {
    return Files.readAllBytes(
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/gesture_editor.json"));
  }

  private AbstractSliderButton slider() {
    return widgets(screen()).stream()
        .filter(AbstractSliderButton.class::isInstance)
        .map(AbstractSliderButton.class::cast)
        .filter(
            widget ->
                widget.active
                    && widget.visible
                    && NativeNarrationProbe.read(widget).contains("Distance"))
        .findFirst()
        .orElseThrow(() -> new AssertionError("Current native Distance slider missing"));
  }

  private void focusSlider(int next) {
    slider = slider();
    check("actual native slider is in focus tree", focus(screen(), slider));
    frame = PlatformFrameObservations.sequence();
    stage = next;
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void beginDrag() {
    x = slider.getX() + slider.getWidth() / 2d;
    y = slider.getY() + slider.getHeight() / 2d;
    check("native primary press admitted", NativeClientProbe.pointerDown(screen(), x, y));
    for (int i = 0; i < 10; i++) {
      check(
          "native captured relative motion admitted",
          NativeClientProbe.drag(screen(), x + 2, y, 2, 0));
      x += 2;
    }
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Captured numeric gesture checks"),
                List.of(
                    fieldAlternative
                        ? PlatformGestureExample.form()
                        : PlatformGestureExample.generatedForm()));
        NativeScreens.open(client, screen());
        opening =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformGestureExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        stage = 1;
      }
      case 1 -> {
        if (!opening.isDone()) return false;
        var navigation = opening.join();
        facts.addProperty("navigationOutcome", navigation.outcome().name());
        facts.addProperty("navigationReport", navigation.report().toString());
        navigation
            .cause()
            .ifPresent(
                cause -> {
                  var stack = new java.io.StringWriter();
                  cause.printStackTrace(new java.io.PrintWriter(stack));
                  facts.addProperty("navigationCause", stack.toString());
                });
        check(
            "actual requested form revealed",
            navigation.outcome() == NavigationAttempt.Outcome.REVEALED);
        editor = workflow.editor(PlatformGestureExample.DEFINITION);
        if (editor.busy() || editor.form().fieldControl(FieldPath.ROOT.field("distance")).isEmpty())
          return false;
        before = source();
        check("original owner begins at default7", value() == 7 && !editor.dirty());
        focusSlider(2);
      }
      case 2 -> {
        if (!painted() || !client.isWindowActive()) return false;
        check(
            "actual focused current window and slider before capture",
            slider() == slider && slider.isFocused());
        facts.addProperty("windowActiveAtInput", client.isWindowActive());
        basis = revision();
        beginDrag();
        check(
            "all pointer samples remain local proposals",
            value() == 7 && revision() == basis && !editor.dirty());
        facts.addProperty("pendingMessage", slider.getMessage().getString());
        facts.addProperty("canSubmitDuringProposal", editor.canSubmit());
        check("local pointer proposal blocks submission readiness", !editor.canSubmit());
        frame = PlatformFrameObservations.sequence();
        stage = 3;
      }
      case 3 -> {
        if (!painted()) return false;
        check(
            "proposal remains outside owner across real frames",
            value() == 7 && revision() == basis);
        check("capture remains active through presentation", !editor.canSubmit());
        facts.addProperty("pendingPresentedMessage", slider.getMessage().getString());
        var save = button(screen(), "Save and apply");
        check("Save is disabled while numeric input is captured", !save.active);
        // Deliberately invoke the retained callback, independently of native disabled dispatch.
        // The actual Save path must guard this too; it must not commit the local proposal.
        NativeClientProbe.press(save);
        facts.addProperty("disabledSaveCallbackInvoked", true);
        check(
            "current capture refusal has actionable root feedback",
            screen()
                .getNarrationMessage()
                .getString()
                .contains("Finish this numeric edit or press Escape to cancel before saving."));
        check(
            "guarded Save callback neither writes nor starts a commit",
            !editor.busy() && Arrays.equals(before, source()) && !editor.canSubmit());
        driver.capture("form-gestures-pending.png", () -> stage = 4);
        stage = 90;
      }
      case 4 -> {
        check(
            "guarded Save remains inert through completed capture frames",
            !editor.busy()
                && value() == 7
                && revision() == basis
                && Arrays.equals(before, source())
                && !editor.canSubmit());
        NativeClientProbe.pointerUp(screen(), x, y);
        stage = 5;
      }
      case 5 -> {
        if (editor.busy() || value() == 7) return false;
        check(
            "release submits exactly one owner revision",
            revision() == basis + 1 && editor.dirty());
        check("drag never saves source", Arrays.equals(before, source()));
        facts.addProperty("committedValue", value());
        undo = editor.actions().undo(EntryPoint.GUI);
        stage = 6;
      }
      case 6 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        check("one original owner Undo restores all drag samples", value() == 7 && !editor.dirty());
        focusSlider(7);
      }
      case 7 -> {
        if (!painted()) return false;
        basis = revision();
        beginDrag();
        var priorScreen = screen();
        check(
            "native root accepts Escape",
            NativeClientProbe.key(priorScreen, "key.keyboard.escape", true));
        NativeClientProbe.key(priorScreen, "key.keyboard.escape", false);
        facts.addProperty("sameScreenAfterEscape", NativeScreens.current(client) == priorScreen);
        facts.addProperty("ownerOpenAfterEscape", editor.isOpen());
        check(
            "Escape cancels proposal without closing owner",
            NativeScreens.current(client) == priorScreen && editor.isOpen());
        NativeClientProbe.pointerUp(screen(), x, y);
        frame = PlatformFrameObservations.sequence();
        stage = 8;
      }
      case 8 -> {
        if (!painted()) return false;
        check(
            "cancelled proposal restores native displayed value",
            slider.getMessage().getString().equals("7 blocks"));
        check(
            "late pointer release after cancellation cannot edit",
            revision() == basis && value() == 7 && !editor.dirty());
        check("cancelled input restores submission readiness", editor.canSubmit());
        var reading = screen().getNarrationMessage().getString();
        facts.addProperty("readingAfterCancellation", reading);
        check(
            "resolved capture instruction leaves current feedback",
            !reading.contains("Finish this numeric edit or press Escape to cancel before saving."));
        focusSlider(9);
      }
      case 9 -> {
        if (!painted()) return false;
        basis = revision();
        for (int i = 0; i < 3; i++)
          check(
              "native repeated arrow admitted",
              NativeClientProbe.key(screen(), "key.keyboard.right", true));
        check("key repeats remain local", value() == 7 && revision() == basis);
        check("local key proposal blocks submission readiness", !editor.canSubmit());
        check(
            "key release commits batch",
            NativeClientProbe.key(screen(), "key.keyboard.right", false));
        stage = 10;
      }
      case 10 -> {
        if (editor.busy() || value() == 7) return false;
        check(
            "three arrow steps produce one revision and exact10",
            value() == 10 && revision() == basis + 1);
        undo = editor.actions().undo(EntryPoint.GUI);
        stage = 11;
      }
      case 11 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        check("one Undo restores key batch", value() == 7 && !editor.dirty());
        focusSlider(12);
      }
      case 12 -> {
        if (!painted()) return false;
        x = slider.getX() + slider.getWidth() / 2d;
        y = slider.getY() + slider.getHeight() / 2d;
        basis = revision();
        wheelStart = System.nanoTime();
        check("focused native wheel admitted", screen().mouseScrolled(x, y, 0, 1));
        check("wheel begins without owner mutation", value() == 7 && revision() == basis);
        check("quiet wheel proposal blocks submission readiness", !editor.canSubmit());
        stage = 13;
      }
      case 13 -> {
        if (value() == 7) return false;
        long elapsed = System.nanoTime() - wheelStart;
        facts.addProperty("wheelCommitObservedMillis", elapsed / 1e6);
        check(
            "actual quiet interval precedes one wheel commit",
            elapsed >= 250_000_000L && value() == 8 && revision() == basis + 1);
        undo = editor.actions().undo(EntryPoint.GUI);
        stage = 14;
      }
      case 14 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        check(
            "wheel Undo restores original draft and source",
            value() == 7 && !editor.dirty() && Arrays.equals(before, source()));
        check("settled input restores submission readiness", editor.canSubmit());
        driver.capture("form-gestures-restored.png", () -> stage = 15);
        stage = 90;
      }
      case 15 -> {
        workflow.close();
        check(
            "actual owner closes without source effects",
            !editor.isOpen() && Arrays.equals(before, source()));
        NativeScreens.open(client, parent);
        stage = 16;
      }
      case 16 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown gesture stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", stage == 16 ? "PASS" : "INCOMPLETE");
    report.addProperty("stage", stage);
    report.addProperty("fieldAlternative", fieldAlternative);
    report.add("checks", checks.deepCopy());
    report.add("facts", facts.deepCopy());
    report.addProperty(
        "scope",
        "Fixture-dispatched actual native root callbacks and real frames/owner/source; physical modifiers/OS events/caller-local/semantic surface remain separate.");
    return report;
  }

  public String diagnostic() {
    return "gesture stage=" + stage + ", windowActive=" + client.isWindowActive();
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
