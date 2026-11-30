package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Focused real-owner history qualification, independent of unrelated effects and graphics. */
final class PlatformHeaderChecks implements PlatformFormProbe.Scene {
  private static ClientFileSettings<PlatformData.Values> first, second;
  private static final FieldPath DISTANCE = FieldPath.ROOT.field("distance");
  private static final FieldPath LABEL = FieldPath.ROOT.field("label");

  static void register(ClientRegistration registration) {
    first = ClientFileSettings.clientJson(registration, PlatformData.definition("history_first"));
    second = ClientFileSettings.clientJson(registration, PlatformData.definition("history_second"));
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "HISTORY", driver -> new PlatformHeaderChecks(driver, false));
  }

  static CompletionStage<JsonObject> runFocus(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "HISTORY_FOCUS", driver -> new PlatformHeaderChecks(driver, true));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean focusReflow;
  private final JsonArray checks = new JsonArray(), geometry = new JsonArray();
  private ClientEditingWorkflow workflow;
  private ClientEditor<?> firstEditor;
  private EditBox invalid;
  private Button retired;
  private byte[] firstBefore, secondBefore;
  private int stage;
  private int oldWidth, oldHeight;
  private long frame;
  private boolean complete, backReflowed, footerReflowed;

  private PlatformHeaderChecks(PlatformFormProbe.Driver driver, boolean focusReflow) {
    this.driver = driver;
    this.focusReflow = focusReflow;
  }

  private void check(String label, boolean accepted) {
    if (!accepted) throw new AssertionError(label);
    checks.add(label);
  }

  private byte[] source(String name) throws Exception {
    return Files.readAllBytes(
        client.gameDirectory.toPath().resolve("config/reform_platform_example/" + name + ".json"));
  }

  private EditBox input(ClientFileSettings<PlatformData.Values> owner, FieldPath path) {
    return (EditBox)
        workflow.editor(owner.definition().id()).form().fieldControl(path).orElseThrow();
  }

  private boolean ready(ClientFileSettings<PlatformData.Values> owner, FieldPath path) {
    return workflow.editor(owner.definition().id()).view().snapshot().isPresent()
        && workflow.editor(owner.definition().id()).form().fieldControl(path).isPresent();
  }

  private void recordGeometry(String phase) {
    var out = new JsonObject();
    out.addProperty("phase", phase);
    out.addProperty("screenWidth", workflow.screen().width);
    out.addProperty("screenHeight", workflow.screen().height);
    out.addProperty(
        "focusedRootClass",
        workflow.screen().getFocused() == null
            ? "none"
            : workflow.screen().getFocused().getClass().getName());
    out.addProperty("reading", workflow.screen().getNarrationMessage().getString());
    for (var label : List.of("Back", "Forward")) {
      var control = button(workflow.screen(), label);
      var box = new JsonObject();
      box.addProperty("x", control.getX());
      box.addProperty("y", control.getY());
      box.addProperty("width", control.getWidth());
      box.addProperty("height", control.getHeight());
      box.addProperty("active", control.active);
      box.addProperty("narration", NativeClientProbe.narration(control::updateNarration));
      check(
          "history hit area is contained: " + phase + "/" + label,
          control.getX() >= 0
              && control.getY() >= 0
              && control.getRight() <= workflow.screen().width
              && control.getBottom() <= workflow.screen().height
              && control.getWidth() >= 20
              && control.getHeight() >= 20);
      out.add(label, box);
    }
    geometry.add(out);
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (first.runtime().isEmpty() || second.runtime().isEmpty()) return false;
        firstBefore = source("history_first");
        secondBefore = source("history_second");
        var width = new int[1];
        var height = new int[1];
        NativeClientProbe.size(client, width, height);
        oldWidth = width[0];
        oldHeight = height[0];
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("History header"),
                List.of(
                    first.form(Component.literal("First preferences")),
                    second.form(Component.literal("Second preferences"))));
        NativeScreens.open(client, workflow.screen());
        workflow.show(first.definition().id());
        stage++;
      }
      case 1 -> {
        if (!ready(first, DISTANCE)) return false;
        firstEditor = workflow.editor(first.definition().id());
        invalid = input(first, DISTANCE);
        replace(workflow.screen(), invalid, "broken");
        invalid.setCursorPosition(2);
        invalid.setHighlightPos(4);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.left.shift", true);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.left.shift", false);
        frame = PlatformFrameObservations.sequence();
        stage++;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() <= frame) return false;
        check(
            "original invalid input and selection are admitted",
            invalid.getValue().equals("broken")
                && invalid.getCursorPosition() == 2
                && invalid.getHighlighted().equals("ok")
                && invalid.isFocused()
                && !workflow.editor(first.definition().id()).view().validation().valid());
        workflow.show(second.definition().id());
        stage++;
      }
      case 3 -> {
        if (!ready(second, LABEL)) return false;
        replace(workflow.screen(), input(second, LABEL), "Other draft");
        stage = 31;
      }
      case 31 -> {
        var view = workflow.editor(second.definition().id()).view();
        if (view.pending().isPresent()
            || !view.validation().valid()
            || workflow.screen().getNarrationMessage().getString().contains("Validating edits"))
          return false;
        check(
            "sibling edit is acknowledged before focusing a history command",
            input(second, LABEL).getValue().equals("Other draft"));
        retired = button(workflow.screen(), "Back");
        check("native Back admits keyboard focus", focus(workflow.screen(), retired));
        recordGeometry("focused-back");
        stage = 90;
        driver.capture("history-focused.png", () -> stage = 4);
      }
      case 4 -> {
        var current = button(workflow.screen(), "Back");
        check("presented Back remains focused", current.isFocused());
        if (focusReflow && !backReflowed) {
          frame = PlatformFrameObservations.sequence();
          NativeClientProbe.resize(client, 720, 420);
          stage = 40;
          return false;
        }
        check(
            "native Enter activates Back",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.enter", false);
        stage++;
      }
      case 40 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        recordGeometry("back-after-reflow");
        check(
            "focused history command survives native resize and completed frames",
            button(workflow.screen(), "Back").isFocused());
        backReflowed = true;
        stage = 90;
        driver.capture("history-back-reflow.png", () -> stage = 4);
      }
      case 5 -> {
        if (!ready(first, DISTANCE)) return false;
        var returned = input(first, DISTANCE);
        var state = new JsonObject();
        state.addProperty("phase", "back-current-input");
        state.addProperty("sameControl", returned == invalid);
        state.addProperty("focused", returned.isFocused());
        state.addProperty("raw", returned.getValue());
        state.addProperty("cursor", returned.getCursorPosition());
        state.addProperty("selection", returned.getHighlighted());
        state.addProperty("reading", workflow.screen().getNarrationMessage().getString());
        geometry.add(state);
        check(
            "Back retains the actual editor, invalid raw input, focus, caret, and selection",
            workflow.editor(first.definition().id()) == firstEditor
                && returned.isFocused()
                && returned.getValue().equals("broken")
                && returned.getCursorPosition() == 2
                && returned.getHighlighted().equals("ok"));
        // SettingsView deliberately replaces a detached control so its retired callback stays
        // stale.
        check(
            "Back never revives the detached native widget",
            returned != invalid && !widgets(workflow.screen()).contains(invalid));
        check(
            "Forward is available for the retained other draft",
            button(workflow.screen(), "Forward").active);
        recordGeometry("back-returned");
        stage = 90;
        driver.capture("history-returned.png", () -> stage = 6);
      }
      case 6 -> {
        click(workflow.screen(), button(workflow.screen(), "Forward"));
        stage++;
      }
      case 7 -> {
        if (!ready(second, LABEL)) return false;
        var current = input(second, LABEL);
        var state = new JsonObject();
        state.addProperty("phase", "forward-current-input");
        state.addProperty("raw", current.getValue());
        state.addProperty("focused", current.isFocused());
        state.addProperty("cursor", current.getCursorPosition());
        state.addProperty("selection", current.getHighlighted());
        state.addProperty("distanceFocused", input(second, DISTANCE).isFocused());
        state.addProperty("reading", workflow.screen().getNarrationMessage().getString());
        geometry.add(state);
        check(
            "pointer Forward restores the retained dirty sibling and focus",
            input(second, LABEL).getValue().equals("Other draft")
                && input(second, LABEL).isFocused());
        if (focusReflow && !footerReflowed) {
          check(
              "current footer action admits native focus",
              focus(workflow.screen(), button(workflow.screen(), "Revert")));
          stage = 90;
          driver.capture("history-footer-focused.png", () -> stage = 70);
          return false;
        }
        stage = 72;
      }
      case 70 -> {
        check(
            "footer focus is presented before resize",
            button(workflow.screen(), "Revert").isFocused());
        frame = PlatformFrameObservations.sequence();
        NativeClientProbe.resize(client, 740, 440);
        stage = 71;
      }
      case 71 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        recordGeometry("footer-after-reflow");
        check(
            "focused footer action survives native resize and completed frames",
            button(workflow.screen(), "Revert").isFocused());
        footerReflowed = true;
        stage = 90;
        driver.capture("history-footer-reflow.png", () -> stage = 72);
      }
      case 72 -> {
        NativeClientProbe.pressRetired(retired);
        check("detached history callback cannot navigate", ready(second, LABEL));
        click(workflow.screen(), button(workflow.screen(), "Back"));
        workflow.showHome();
        check(
            "a new visit replaces the forward branch",
            !button(workflow.screen(), "Forward").active);
        workflow.show(first.definition().id());
        NativeClientProbe.resize(client, 480, 360);
        stage = 8;
      }
      case 8 -> {
        if (workflow.screen().width > 480 || !ready(first, DISTANCE)) return false;
        check(
            "compact history preserves invalid raw input",
            input(first, DISTANCE).getValue().equals("broken"));
        recordGeometry("compact");
        stage = 90;
        driver.capture(
            "history-compact.png",
            () -> {
              NativeClientProbe.resize(client, oldWidth, oldHeight);
              stage = 9;
            });
      }
      case 9 -> {
        check(
            "navigation never saves either actual source",
            Arrays.equals(firstBefore, source("history_first"))
                && Arrays.equals(secondBefore, source("history_second")));
        workflow.close();
        NativeScreens.open(client, parent);
        check("explicit close retires the workspace", !workflow.isOpen());
        complete = true;
        return true;
      }
      case 90 -> {}
      default -> throw new AssertionError("Unknown history stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("status", complete ? "PASS" : "RUNNING");
    out.add("checks", checks);
    out.add("geometry", geometry);
    out.addProperty("stage", stage);
    out.addProperty("focusReflowMode", focusReflow);
    return out;
  }

  public String diagnostic() {
    return "history stage=" + stage;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (oldWidth > 0 && oldHeight > 0) NativeClientProbe.resize(client, oldWidth, oldHeight);
  }
}
