package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual native multiline input, public stamped edits, and original file/draft/history. */
final class PlatformMultilineChecks implements PlatformFormProbe.Scene {
  private static final String RAW = "line1\r\nline2\nλ😀";
  private static final String INVALID = "blocked" + "x".repeat(44) + "\nline2";

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "MULTILINE", PlatformMultilineChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformData.Values> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OwnerContext observationOwner;
  private UiScope scope;
  private ClientTextInput input;
  private byte[] source;
  private design.inherent.reform.operation.OperationHandle<?> undo;
  private int stage, oldWidth;
  private long frame;
  private final int[] width = new int[1], height = new int[1];

  private PlatformMultilineChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private byte[] source() throws Exception {
    return Files.readAllBytes(
        client.gameDirectory.toPath().resolve("config/reform_platform_example/typed_editor.json"));
  }

  private MultiLineEditBox widget() {
    return (MultiLineEditBox)
        editor.form().fieldControl(PlatformTypedEditorExample.LABEL).orElseThrow();
  }

  private ClientTextInput.State state() {
    scope.refreshObservation(input.state());
    return input.state().snapshot().value();
  }

  private UiActionResult replace(String raw, int caret, int anchor) {
    var current = state();
    return input
        .replacements()
        .invoke(
            new ClientTextInput.Replacement(
                current.stamp(), 0, current.raw().length(), raw, caret, anchor));
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Native multiline field"),
                List.of(PlatformTypedEditorExample.form()));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformTypedEditorExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(PlatformTypedEditorExample.DEFINITION);
        if (editor.busy() || editor.form().fieldControl(PlatformTypedEditorExample.LABEL).isEmpty())
          return false;
        check("real native multiline widget is mounted", widget() != null);
        source = source();
        observationOwner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native thread required");
                },
                OwnerContext.Limits.STANDARD);
        scope = UiScope.borrow(observationOwner, UiLimits.STANDARD);
        input = ClientTextInput.bind(scope, editor, PlatformTypedEditorExample.LABEL);
        check("native multiline focus admitted", focus(workflow.screen(), widget()));
        next(2);
      }
      case 2 -> {
        if (!painted()) return false;
        check(
            "actual text capability reads focused original value",
            state().focused() && state().raw().equals("platform"));
        check(
            "public raw replacement admitted",
            !(replace(RAW, 3, 1) instanceof UiActionResult.Refused));
        next(3);
      }
      case 3 -> {
        if (editor.busy() || !painted()) return false;
        var current = state();
        check(
            "CRLF LF Unicode and directed selection retained",
            current.raw().equals(RAW)
                && current.caret() == 3
                && current.anchor() == 1
                && widget().getValue().equals(RAW));
        check(
            "same original owner receives complete typed value",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .label()
                .equals(RAW));
        check("raw edit does not save", Arrays.equals(source, source()));
        var mounted = widget();
        mounted.active = false;
        check(
            "disabled native text key is inert",
            !NativeClientProbe.key(mounted, "key.keyboard.enter", true)
                && mounted.getValue().equals(RAW));
        mounted.active = true;
        int split = RAW.indexOf("😀") + 1;
        var malformed =
            input
                .replacements()
                .invoke(new ClientTextInput.Replacement(current.stamp(), split, split, "x", 0, 0));
        check(
            "split surrogate replacement refuses without mutation",
            malformed instanceof UiActionResult.Refused && state().raw().equals(RAW));
        check(
            "over-limit text refuses rather than truncating",
            replace("x".repeat(65), 0, 0) instanceof UiActionResult.Refused
                && state().raw().equals(RAW));
        check(
            "invalid complete domain input still stages",
            !(replace(INVALID, 3, 1) instanceof UiActionResult.Refused));
        next(4);
      }
      case 4 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "original complete validation blocks Save and retains invalid raw",
            !editor.canSubmit()
                && !editor.view().validation().valid()
                && state().raw().equals(INVALID));
        var stale = state().stamp();
        check(
            "selection-only input command admitted",
            !(replace(INVALID, 2, 0) instanceof UiActionResult.Refused));
        var refused =
            input.replacements().invoke(new ClientTextInput.Replacement(stale, 0, 0, "x", 0, 0));
        check(
            "old directed-input stamp refuses",
            refused instanceof UiActionResult.Refused && state().raw().equals(INVALID));
        next(5);
      }
      case 5 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "selected invalid input acknowledged before resize",
            state().caret() == 2 && state().anchor() == 0 && state().focused());
        oldWidth = widget().getWidth();
        stage = 90;
        driver.capture("multiline-before-wrap.png", () -> stage = 51);
      }
      case 51 -> {
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(6);
      }
      case 6 -> {
        if (editor.busy() || !painted()) return false;
        var current = state();
        facts.addProperty("beforeWidth", oldWidth);
        facts.addProperty("afterWidth", widget().getWidth());
        facts.addProperty("rawAfterResize", current.raw());
        facts.addProperty("caret", current.caret());
        facts.addProperty("anchor", current.anchor());
        facts.addProperty("focused", current.focused());
        check("actual native input width changes", oldWidth != widget().getWidth());
        check(
            "native reflow retains invalid raw directed selection focus and editor",
            current.raw().equals(INVALID)
                && current.caret() == 2
                && current.anchor() == 0
                && current.focused()
                && workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor
                && !editor.canSubmit());
        check("reflow and validation do not save", Arrays.equals(source, source()));
        stage = 90;
        driver.capture("multiline-reflow.png", () -> stage = 7);
      }
      case 7 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        next(70);
      }
      case 70 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "restore original text through same owner",
            !(replace("platform", 8, 8) instanceof UiActionResult.Refused));
        next(8);
      }
      case 8 -> {
        if (editor.busy() || !painted() || editor.dirty()) return false;
        check("restored native multiline focus", focus(workflow.screen(), widget()));
        next(80);
      }
      case 80 -> {
        if (!painted()) return false;
        check(
            "native Enter inserts a line",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", false);
        next(9);
      }
      case 9 -> {
        if (editor.busy() || !painted()) return false;
        check(
            "native Enter uses original raw draft without Save",
            state().raw().equals("platform\n") && Arrays.equals(source, source()));
        undo =
            editor
                .actions()
                .undo(design.inherent.reform.operation.OperationDescriptor.EntryPoint.GUI);
        next(10);
      }
      case 10 -> {
        if (!undo.snapshot().terminal() || editor.busy() || !painted()) return false;
        check(
            "one owner Undo restores the preceding text",
            state().raw().equals("platform") && !editor.dirty());
        input.close();
        scope.close();
        observationOwner.close();
        var retired = widget();
        workflow.close();
        check(
            "retired native text key is inert",
            !NativeClientProbe.key(retired, "key.keyboard.enter", true)
                && retired.getValue().isEmpty());
        check(
            "retired native text is released and disabled",
            !retired.active && !retired.visible && retired.getValue().isEmpty());
        check("source never changed", Arrays.equals(source, source()));
        NativeScreens.open(client, parent);
        next(11);
      }
      case 11 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown multiline stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", stage == 11 ? "PASS" : "INCOMPLETE");
    value.addProperty("stage", stage);
    value.add("checks", checks.deepCopy());
    value.add("facts", facts.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "multiline stage=" + stage;
  }

  public void close() {
    if (input != null) input.close();
    if (scope != null) scope.close();
    if (observationOwner != null) observationOwner.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
