package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.presentation.DestinationId;
import design.inherent.reform.presentation.ViewKey;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Original native input, actor, history, and file remain authoritative under the external factory.
 */
final class PlatformTypedEditorChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return run(registration, false);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration, boolean section) {
    return PlatformFormProbe.run(
        registration, "TYPED_EDITOR", driver -> new PlatformTypedEditorChecks(driver, section));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean sectionMode;
  private ClientUiInspectionSnapshot packet;
  private final DestinationId details =
      new DestinationId(
          design.inherent.reform.definition.DocumentId.parse("fixture:typed_owner_details"));
  private CompletableFuture<NavigationAttempt.Result> detailsNavigation;
  private final JsonObject inspectionFacts = new JsonObject();
  private final JsonArray checks = new JsonArray();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformData.Values> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private design.inherent.reform.operation.OperationHandle<?> undo;
  private Button pressed, retired;
  private byte[] before;
  private int stage;
  private long frame;
  private final int[] width = new int[1], height = new int[1];

  private PlatformTypedEditorChecks(PlatformFormProbe.Driver driver, boolean sectionMode) {
    this.driver = driver;
    this.sectionMode = sectionMode;
  }

  private design.inherent.reform.presentation.FormTarget inspectionTarget() {
    return sectionMode
        ? PlatformTypedEditorExample.SECTION
        : new design.inherent.reform.presentation.FormTarget.Field(
            PlatformTypedEditorExample.DISTANCE);
  }

  private void inspect() throws Exception {
    var limits = design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD;
    var target = inspectionTarget();
    long version = editor.view().snapshot().orElseThrow().version();
    var originalInput = input();
    packet = editor.form().componentInspection(target, limits).orElseThrow();
    var data = packet.metadata();
    check(
        "existing canonical contribution has locally attached read-only metadata",
        data.locallyAttached() && !data.parts().isEmpty() && !data.controls().isEmpty());
    check(
        "inspection never returns private caption or raw field content",
        !data.toString().contains("platform") && !data.toString().contains("Set to 16"));
    var again = editor.form().componentInspection(target, limits).orElseThrow().metadata();
    check("repeated inspection retains exact graph and native identities", data.equals(again));
    check(
        "unknown section inspection constructs no component",
        editor
            .form()
            .componentInspection(
                new design.inherent.reform.presentation.FormTarget.Section("group:unconstructed"),
                limits)
            .isEmpty());
    if (sectionMode) {
      var field =
          editor
              .form()
              .componentInspection(
                  new design.inherent.reform.presentation.FormTarget.Field(
                      PlatformTypedEditorExample.DISTANCE),
                  limits)
              .orElseThrow()
              .metadata();
      check("field selector observes its original active section tree", field.equals(data));
    }
    check(
        "inspection retains same input owner draft revision and file",
        input() == originalInput
            && workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor
            && editor.view().snapshot().orElseThrow().version() == version
            && Arrays.equals(before, source()));
    inspectionFacts.addProperty("sectionMode", sectionMode);
    inspectionFacts.addProperty("scopes", data.graph().scopes().size());
    inspectionFacts.addProperty("nodes", data.graph().nodes().size());
    inspectionFacts.addProperty("controls", data.controls().size());
    inspectionFacts.addProperty("parts", data.parts().size());
    inspectionFacts.addProperty("attachment", data.attachment());
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private byte[] source() throws Exception {
    return Files.readAllBytes(
        client.gameDirectory.toPath().resolve("config/reform_platform_example/typed_editor.json"));
  }

  private EditBox input() {
    return (EditBox) editor.form().fieldControl(PlatformTypedEditorExample.DISTANCE).orElseThrow();
  }

  private int distance() {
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

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        var form =
            sectionMode
                ? PlatformTypedEditorExample.sectionForm()
                : PlatformTypedEditorExample.form();
        var presentation =
            ClientWorkspacePresentation.standard(
                new WorkspaceIdentity(
                    design.inherent.reform.definition.DocumentId.parse("reform:workspace"),
                    Component.literal("External typed editor")));
        if (sectionMode)
          presentation =
              presentation.withView(
                  ClientCustomView.documentComponent(
                      new ViewKey<>(
                          details,
                          new design.inherent.reform.presentation.ViewStateKey<>(
                              design.inherent.reform.definition.DocumentId.parse(
                                  "fixture:typed_details_state"),
                              design.inherent.reform.value.ValueTypes.integer(0, 1))),
                      0,
                      design.inherent.reform.presentation.ui.UiLimits.STANDARD,
                      form.route(),
                      PlatformTypedEditorExample.DEFINITION,
                      (scope, owner, state) ->
                          design.inherent.reform.minecraft.client.ui.Views.text(
                              "details",
                              Component.literal("Shared owner details"),
                              Component.empty())));
        ClientWorkflowLayout layout = null;
        if (sectionMode)
          layout =
              new ClientWorkflowLayout(
                  List.of(
                      new ClientWorkflowLayout.Group(
                          form.title(),
                          List.of(
                              new ClientWorkflowLayout.Placement(
                                  form.route(),
                                  form.route(),
                                  form.title(),
                                  java.util.Optional.empty())),
                          List.of()),
                      new ClientWorkflowLayout.Group(
                          List.of(
                              new ClientWorkflowLayout.Category(
                                  details.value(),
                                  Component.literal("Owner details"),
                                  Component.empty())),
                          List.of(),
                          List.of())),
                  List.of());
        workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformTypedEditorExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        stage = 1;
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        check(
            "typed editor actual destination mounted",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        editor = workflow.editor(PlatformTypedEditorExample.DEFINITION);
        if (editor.busy()
            || editor.form().fieldControl(PlatformTypedEditorExample.DISTANCE).isEmpty())
          return false;
        var observed =
            editor
                .form()
                .componentInspection(
                    inspectionTarget(),
                    design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD);
        if (observed.isEmpty() || !observed.orElseThrow().metadata().locallyAttached())
          return false;
        before = source();
        inspect();
        check(
            "original file owner and exact native input begin at declared value",
            distance() == 7 && input().getValue().equals("7"));
        pressed = button(workflow.screen(), "Set to 16");
        check("typed preset is active", pressed.active);
        check("typed preset accepts actual native focus", focus(workflow.screen(), pressed));
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "preset remains current and focused before activation",
            button(workflow.screen(), "Set to 16") == pressed && pressed.isFocused());
        check(
            "native Space activates typed preset",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.space", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.space", false);
        stage = 3;
      }
      case 3 -> {
        if (editor.busy() || distance() != 16) return false;
        check(
            "typed edit uses same actor and original native raw pipeline",
            workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor
                && input().getValue().equals("16")
                && editor.dirty());
        check("typed edit does not save", Arrays.equals(before, source()));
        pressed = button(workflow.screen(), "Set to 32");
        check("second preset accepts actual native focus", focus(workflow.screen(), pressed));
        frame = PlatformFrameObservations.sequence();
        stage = 30;
      }
      case 30 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "second preset remains current and focused before activation",
            button(workflow.screen(), "Set to 32") == pressed && pressed.isFocused());
        check(
            "native Space activates second typed preset",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.space", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.space", false);
        stage = 31;
      }
      case 31 -> {
        if (editor.busy() || distance() != 32) return false;
        check(
            "second explicit choice uses original input and does not save",
            input().getValue().equals("32") && Arrays.equals(before, source()));
        undo = editor.actions().undo(EntryPoint.GUI);
        stage = 32;
      }
      case 32 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        check(
            "Undo one explicit choice retains the previous choice",
            distance() == 16 && input().getValue().equals("16") && editor.dirty());
        undo = editor.actions().undo(EntryPoint.GUI);
        stage = 4;
      }
      case 4 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        check(
            "ordinary owner Undo restores the original value", distance() == 7 && !editor.dirty());
        replace(workflow.screen(), input(), "broken");
        input().setCursorPosition(2);
        input().setHighlightPos(4);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.left.shift", true);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.left.shift", false);
        frame = PlatformFrameObservations.sequence();
        stage = 5;
      }
      case 5 -> {
        if (editor.busy() || PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "invalid original text and complete owner validation block saving",
            input().getValue().equals("broken")
                && !editor.view().validation().valid()
                && !editor.canSubmit());
        NativeClientProbe.resize(client, 720, 480);
        NativeClientProbe.reflow(client);
        frame = PlatformFrameObservations.sequence();
        stage = 6;
      }
      case 6 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "typed semantic reflow retains invalid raw caret selection focus and actor",
            input().getValue().equals("broken")
                && input().getCursorPosition() == 2
                && input().getHighlighted().equals("ok")
                && input().isFocused()
                && workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor);
        check("invalid input never writes the owner", Arrays.equals(before, source()));
        stage = 90;
        driver.capture("typed-editor-invalid.png", () -> stage = 7);
      }
      case 7 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        replace(workflow.screen(), input(), "7");
        stage = 8;
      }
      case 8 -> {
        if (editor.busy() || editor.dirty()) return false;
        retired = button(workflow.screen(), "Set to 32");
        if (sectionMode) {
          detailsNavigation =
              workflow
                  .navigation()
                  .open(new ClientDestination.View(details))
                  .completion()
                  .toCompletableFuture();
          frame = PlatformFrameObservations.sequence();
          stage = 80;
          return false;
        }
        finishClose();
      }
      case 80 -> {
        if (!detailsNavigation.isDone() || PlatformFrameObservations.sequence() - frame < 4)
          return false;
        check(
            "static associated view borrows the original ready document",
            detailsNavigation.join().outcome() == NavigationAttempt.Outcome.REVEALED
                && workflow.editor(PlatformTypedEditorExample.DEFINITION) == editor);
        var owned =
            workflow
                .componentInspection(
                    details,
                    design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD)
                .orElseThrow();
        check(
            "static document-associated view has admitted metadata",
            !owned.metadata().parts().isEmpty());
        editor.close();
        boolean denied = false;
        try {
          owned.metadata();
        } catch (design.inherent.reform.owner.PolicyRefusal expected) {
          denied = true;
        }
        check(
            "associated owner retirement revokes static custom-view metadata immediately", denied);
        finishClose();
      }
      case 9 -> {
        return true;
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown typed editor stage " + stage);
    }
    return false;
  }

  private void finishClose() throws Exception {
    workflow.close();
    boolean refused = false;
    try {
      packet.metadata();
    } catch (design.inherent.reform.owner.PolicyRefusal expected) {
      refused = true;
    }
    check("retired original form refuses old inspection metadata", refused);
    NativeClientProbe.press(retired);
    check(
        "retired semantic action cannot reopen or edit a closed owner",
        !editor.isOpen() && Arrays.equals(before, source()));
    NativeScreens.open(client, parent);
    stage = 9;
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", stage == 9 ? "PASS" : "INCOMPLETE");
    report.add("checks", checks.deepCopy());
    report.add("inspection", inspectionFacts.deepCopy());
    return report;
  }

  public String diagnostic() {
    return "typed editor stage=" + stage;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
