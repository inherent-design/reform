package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationHandle;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual auxiliary screen, native input, retained raw selection, and original owner history. */
final class PlatformColorChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "COLORS", PlatformColorChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private design.inherent.reform.edit.DraftRevision initialRevision;
  private design.inherent.reform.edit.DraftTree initialDraft;
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformColorExample.Palette> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OperationHandle<?> undo, prefill;
  private OperationHandle<?> concurrentEdit;
  private Button boundaryStage;
  private long boundaryVersion;
  private final JsonObject boundaries = new JsonObject();
  private final JsonArray extremes = new JsonArray();
  private final JsonObject captureReflow = new JsonObject();
  private String capturedProposal;
  private Screen auxiliary;
  private EditBox retained;
  private AbstractSliderButton slider;
  private double dragX, dragY;
  private byte[] source;
  private BasicFileAttributes attributes;
  private int stage;
  private long frame;
  private final int[] width = new int[1], height = new int[1];

  private PlatformColorChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private java.nio.file.Path path() {
    return client.gameDirectory.toPath().resolve("config/reform_platform_example/colors.json");
  }

  private Screen current() {
    return NativeScreens.current(client);
  }

  private void check(String name, boolean pass) {
    if (!pass) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
  }

  private PlatformColorExample.Palette value() {
    return editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
  }

  private void unchanged() throws Exception {
    check(
        "auxiliary proposals leave original saved bytes unchanged",
        Arrays.equals(source, Files.readAllBytes(path())));
    var actual = Files.readAttributes(path(), BasicFileAttributes.class);
    check(
        "auxiliary proposals retain saved mtime and file identity",
        attributes.lastModifiedTime().equals(actual.lastModifiedTime())
            && attributes.fileKey().equals(actual.fileKey()));
  }

  private EditBox input(String label) {
    return widgets(current()).stream()
        .filter(EditBox.class::isInstance)
        .map(EditBox.class::cast)
        .filter(w -> w.getMessage().getString().equals(label))
        .findFirst()
        .orElseThrow();
  }

  private void reveal(String name) {
    check("actual form admits color reveal", editor.form().focusField(FieldPath.ROOT.field(name)));
  }

  private void open(String name) {
    var button = editor.form().fieldControl(FieldPath.ROOT.field(name)).orElseThrow();
    check(
        "actual auxiliary entry is current Edit action",
        button.getMessage().getString().equals("Edit…"));
    click(workflow.screen(), button);
  }

  private void focusAction(String label) {
    check("current action is on actual focus path", focus(current(), button(current(), label)));
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Native color editing"),
                List.of(PlatformColorExample.form()));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformColorExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(PlatformColorExample.DEFINITION);
        if (editor.busy()) return false;
        source = Files.readAllBytes(path());
        attributes = Files.readAttributes(path(), BasicFileAttributes.class);
        var green = FieldPath.ROOT.field("color").field("g");
        prefill =
            editor
                .actions()
                .edit(
                    EntryPoint.GUI,
                    new design.inherent.reform.edit.DraftEdit(
                        editor.view().snapshot().orElseThrow().target(green),
                        new design.inherent.reform.edit.DraftEdit.SetRaw("0.2000000000000000")));
        next(101);
      }
      case 101 -> {
        if (!prefill.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "original owner acknowledges noncanonical selected-channel input",
            prefill.snapshot().state()
                == design.inherent.reform.operation.OperationSnapshot.State.COMPLETED);
        initialRevision =
            design.inherent.reform.edit.DraftRevision.of(editor.view().snapshot().orElseThrow());
        initialDraft = editor.view().snapshot().orElseThrow().draft();
        facts.addProperty("initialVersion", initialRevision.version());
        facts.addProperty(
            "initialGreenRaw",
            ((design.inherent.reform.edit.DraftNode.Scalar)
                    initialDraft.at(FieldPath.ROOT.field("color").field("g")))
                .raw());
        facts.addProperty(
            "setup", "Original public DocumentActions SetRaw; no widget or source replacement");
        unchanged();
        reveal("packed");
        next(200);
      }
      case 200 -> {
        if (!painted()) return false;
        PlatformColorExample.refuseNextAuxiliaryInitialization();
        open("packed");
        next(201);
      }
      case 201 -> {
        if (!painted()) return false;
        check(
            "failed auxiliary init returns to the actual original workspace",
            current() == workflow.screen());
        check(
            "failed screen retirement cannot abandon the original editor",
            editor.isOpen()
                && workflow.editor(PlatformColorExample.DEFINITION) == editor
                && PlatformColorExample.refusedInitializationEntered
                && PlatformColorExample.refusedInitializationRemoved);
        var snapshot = editor.view().snapshot().orElseThrow();
        check(
            "failed auxiliary init keeps original complete raw draft and revision",
            snapshot.version() == initialRevision.version()
                && snapshot.context().equals(initialRevision.context())
                && snapshot.draft().root().equals(initialDraft.root()));
        var reading = current().getNarrationMessage().getString();
        facts.addProperty("openingFailureReading", reading);
        check(
            "original typed initialization refusal remains available",
            reading.contains("Color editor initialization was refused"));
        unchanged();
        reveal("color");
        next(2);
      }
      case 2 -> {
        if (!painted()) return false;
        open("color");
        next(3);
      }
      case 3 -> {
        if (!painted() || current() == workflow.screen()) return false;
        auxiliary = current();
        retained = input("Red");
        check(
            "original field opens actual auxiliary color screen",
            current().getTitle().getString().equals("Edit color"));
        check("record native red input is focusable", focus(current(), retained));
        slider =
            widgets(current()).stream()
                .filter(AbstractSliderButton.class::isInstance)
                .map(AbstractSliderButton.class::cast)
                .filter(w -> NativeNarrationProbe.read(w).contains("Red"))
                .findFirst()
                .orElseThrow();
        check("declared exact channel slider is mounted", focus(current(), slider));
        next(110);
      }
      case 110 -> {
        if (!painted() || !client.isWindowActive()) return false;
        dragX = slider.getX() + slider.getWidth() / 2d;
        dragY = slider.getY() + slider.getHeight() / 2d;
        check(
            "color slider native press admitted",
            NativeClientProbe.pointerDown(current(), dragX, dragY));
        for (int i = 0; i < 8; i++) {
          check(
              "color slider captured sample admitted",
              NativeClientProbe.drag(current(), dragX + 4, dragY, 4, 0));
          dragX += 4;
        }
        check("slider capture blocks Stage", !button(current(), "Stage color").active);
        check(
            "slider samples retain original owner revision",
            editor.view().snapshot().orElseThrow().version() == initialRevision.version()
                && value().color().red() == .1);
        facts.add("captureReflow", captureReflow);
        next(1101);
      }
      case 1101 -> {
        if (!painted()) return false;
        double outside = slider.getRight() + 20d;
        check(
            "color capture routes outside its actual control bounds",
            NativeClientProbe.drag(current(), outside, dragY, outside - dragX, 0));
        dragX = outside;
        captureReflow.addProperty("outsideBounds", true);
        next(1102);
      }
      case 1102 -> {
        if (!painted()) return false;
        captureState("before");
        capturedProposal = slider.getMessage().getString();
        check("outside color capture remains local and admitted", retainedCapture());
        NativeClientProbe.resize(client, 920, 720);
        next(1103);
      }
      case 1103 -> {
        if (!painted()) return false;
        captureState("narrow");
        check("native color resize keeps the actual window active", client.isWindowActive());
        check(
            "native color bounds actually change under captured reflow",
            !captureReflow
                .getAsJsonObject("before")
                .get("bounds")
                .equals(captureReflow.getAsJsonObject("narrow").get("bounds")));
        check(
            "same color control retains focus capture and exact proposal through reflow",
            retainedCapture() && slider.getMessage().getString().equals(capturedProposal));
        dragX = slider.getX() + slider.getWidth() / 2d + 1;
        dragY = slider.getY() + slider.getHeight() / 2d;
        check(
            "captured color drag continues through resized native root",
            NativeClientProbe.drag(current(), dragX, dragY, 1, 0));
        next(1104);
      }
      case 1104 -> {
        if (!painted()) return false;
        check(
            "resized capture rebases without jumping from the endpoint",
            slider.getMessage().getString().equals(capturedProposal) && retainedCapture());
        NativeClientProbe.resize(client, width[0], height[0]);
        next(1105);
      }
      case 1105 -> {
        if (!painted()) return false;
        captureState("returned");
        check(
            "returned color capture keeps original bounds and exact proposal",
            captureReflow
                    .getAsJsonObject("before")
                    .get("bounds")
                    .equals(captureReflow.getAsJsonObject("returned").get("bounds"))
                && retainedCapture()
                && slider.getMessage().getString().equals(capturedProposal));
        dragX = slider.getX() + slider.getWidth() / 2d + 1;
        dragY = slider.getY() + slider.getHeight() / 2d;
        check(
            "returned color root still routes the captured drag",
            NativeClientProbe.drag(current(), dragX, dragY, 1, 0));
        unchanged();
        next(111);
      }
      case 111 -> {
        if (!painted()) return false;
        check(
            "returned captured color drag retains endpoint through a completed frame",
            retainedCapture() && slider.getMessage().getString().equals(capturedProposal));
        captureReflow.addProperty("complete", true);
        check(
            "native Escape cancels color adjustment",
            NativeClientProbe.key(current(), "key.keyboard.escape", true));
        NativeClientProbe.key(current(), "key.keyboard.escape", false);
        NativeClientProbe.pointerUp(current(), dragX, dragY);
        next(112);
      }
      case 112 -> {
        if (!painted()) return false;
        check(
            "Escape retains color screen and exact pre-adjustment input",
            current() == auxiliary && input("Red").getValue().equals("0.1"));
        check(
            "cancelled drag and late release do not edit original owner",
            editor.view().snapshot().orElseThrow().version() == initialRevision.version());
        check("slider remains current after cancellation", focus(current(), slider));
        next(113);
      }
      case 113 -> {
        if (!painted()) return false;
        for (int i = 0; i < 3; i++)
          check(
              "color native repeated arrow admitted",
              NativeClientProbe.key(current(), "key.keyboard.right", true));
        check(
            "held color key keeps exact accepted owner",
            value().color().red() == .1 && !button(current(), "Stage color").active);
        check(
            "color key release admitted",
            NativeClientProbe.key(current(), "key.keyboard.right", false));
        next(114);
      }
      case 114 -> {
        if (!painted()) return false;
        check(
            "released channel keys update only exact local proposal",
            input("Red").getValue().equals("0.13")
                && value().color().red() == .1
                && editor.view().snapshot().orElseThrow().version() == initialRevision.version());
        check(
            "Stage becomes available after local channel release",
            button(current(), "Stage color").active);
        facts.addProperty("sliderProposalAfterThreeKeys", input("Red").getValue());
        unchanged();
        check("exact input remains focusable after slider", focus(current(), retained));
        next(4);
      }
      case 4 -> {
        if (!painted()) return false;
        replace(current(), retained, "0.9");
        check(
            "many native channel text samples do not edit accepted draft",
            value().color().red() == .1
                && editor.view().snapshot().orElseThrow().version() == initialRevision.version());
        next(5);
      }
      case 5 -> {
        if (!painted()) return false;
        unchanged();
        check(
            "numeric proposal remains exact after actual paints",
            retained.getValue().equals("0.9"));
        focusAction("Stage color");
        next(6);
      }
      case 6 -> {
        if (!painted()) return false;
        stage = 90;
        driver.capture(
            "colors-record-proposal.png",
            () -> {
              click(current(), button(current(), "Stage color"));
              next(7);
            });
      }
      case 7 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        var current = editor.view().snapshot().orElseThrow();
        var revision = design.inherent.reform.edit.DraftRevision.of(current);
        var redPath = FieldPath.ROOT.field("color").field("r");
        var red =
            ((design.inherent.reform.edit.DraftNode.Scalar) current.draft().at(redPath)).raw();
        facts.addProperty("stagedVersion", revision.version());
        facts.addProperty("stagedRed", red);
        facts.addProperty(
            "stagedGreenRaw",
            ((design.inherent.reform.edit.DraftNode.Scalar)
                    current.draft().at(FieldPath.ROOT.field("color").field("g")))
                .raw());
        facts.addProperty("sameEditor", workflow.editor(PlatformColorExample.DEFINITION) == editor);
        check(
            "Stage edits same original owner once",
            revision.version() == initialRevision.version() + 1
                && revision.context().equals(initialRevision.context())
                && workflow.editor(PlatformColorExample.DEFINITION) == editor
                && red.equals("0.9"));
        for (String sibling : List.of("g", "b", "a", "note")) {
          var path = FieldPath.ROOT.field("color").field(sibling);
          var before = (design.inherent.reform.edit.DraftNode.Scalar) initialDraft.at(path);
          var after = (design.inherent.reform.edit.DraftNode.Scalar) current.draft().at(path);
          check(
              "Stage retains exact unselected " + sibling,
              before.raw().equals(after.raw()) && before.unitInput().equals(after.unitInput()));
        }
        check(
            "complete document validator blocks saving staged coupled failure",
            !editor.canSubmit());
        unchanged();
        undo = editor.actions().undo(EntryPoint.GUI);
        next(8);
      }
      case 8 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "one Undo restores entire original record and metadata",
            value().color().equals(PlatformColorExample.DEFINITION.defaults().color()));
        reveal("color");
        next(9);
      }
      case 9 -> {
        if (!painted()) return false;
        open("color");
        next(10);
      }
      case 10 -> {
        if (!painted() || current() == workflow.screen()) return false;
        retained = input("Red");
        focus(current(), retained);
        next(11);
      }
      case 11 -> {
        if (!painted()) return false;
        replace(current(), retained, "-");
        retained.setCursorPosition(1);
        retained.setHighlightPos(0);
        next(12);
      }
      case 12 -> {
        if (!painted()) return false;
        check(
            "incomplete numeric raw is retained and Stage is disabled",
            retained.getValue().equals("-") && !button(current(), "Stage color").active);
        NativeClientProbe.resize(client, 480, 360);
        next(13);
      }
      case 13 -> {
        if (!painted()) return false;
        check(
            "narrow reflow retains same invalid input and native selection",
            retained == input("Red")
                && retained.getValue().equals("-")
                && retained.getHighlighted().equals("-"));
        unchanged();
        stage = 90;
        driver.capture(
            "colors-invalid-reflow.png",
            () -> {
              click(current(), button(current(), "Cancel"));
              next(14);
            });
      }
      case 14 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        NativeClientProbe.resize(client, width[0], height[0]);
        reveal("packed");
        next(15);
      }
      case 15 -> {
        if (!painted()) return false;
        open("packed");
        next(16);
      }
      case 16 -> {
        if (!painted() || current() == workflow.screen()) return false;
        retained = input("Hex RGB");
        focus(current(), retained);
        next(17);
      }
      case 17 -> {
        if (!painted()) return false;
        replace(current(), retained, "#ABCDEF");
        next(18);
      }
      case 18 -> {
        if (!painted()) return false;
        check("packed proposal is local until Stage", value().packed() == 0x123456);
        focusAction("Stage color");
        next(19);
      }
      case 19 -> {
        if (!painted()) return false;
        click(current(), button(current(), "Stage color"));
        next(20);
      }
      case 20 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        check("RGB hex stages exact packed integer without alpha", value().packed() == 0xabcdef);
        unchanged();
        undo = editor.actions().undo(EntryPoint.GUI);
        next(21);
      }
      case 21 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check("one Undo restores packed native encoding", value().packed() == 0x123456);
        reveal("hex");
        next(22);
      }
      case 22 -> {
        if (!painted()) return false;
        open("hex");
        next(23);
      }
      case 23 -> {
        if (!painted() || current() == workflow.screen()) return false;
        retained = input("Hex RGB + alpha");
        focus(current(), retained);
        next(24);
      }
      case 24 -> {
        if (!painted()) return false;
        replace(current(), retained, "#11223344");
        next(25);
      }
      case 25 -> {
        if (!painted()) return false;
        check("stored hex spelling retained before Stage", value().hex().equals("0x8012ab34"));
        focusAction("Stage color");
        next(26);
      }
      case 26 -> {
        if (!painted()) return false;
        click(current(), button(current(), "Stage color"));
        next(27);
      }
      case 27 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        check(
            "explicit RGBA editor order preserves declared ARGB stored prefix",
            value().hex().equals("0x44112233"));
        unchanged();
        undo = editor.actions().undo(EntryPoint.GUI);
        next(28);
      }
      case 28 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "one Undo restores exact string spelling and full original palette",
            value().equals(PlatformColorExample.DEFINITION.defaults()));
        unchanged();
        reveal("color");
        next(300);
      }
      case 300 -> {
        if (!painted()) return false;
        boundaryVersion = editor.view().snapshot().orElseThrow().version();
        open("color");
        next(301);
      }
      case 301 -> {
        if (!painted() || current() == workflow.screen()) return false;
        // Keep every intermediate complete candidate valid under the original coupled rule.
        replace(current(), input("Green"), "-2");
        replace(current(), input("Blue"), "-2");
        replace(current(), input("Red"), "4");
        replace(current(), input("Alpha"), "1");
        next(302);
      }
      case 302 -> {
        if (!painted()) return false;
        check(
            "extreme local proposal leaves original owner unchanged",
            editor.view().snapshot().orElseThrow().version() == boundaryVersion);
        check(
            "native swatch identifies display clipping without changing accepted domain",
            widgets(current()).stream()
                .anyMatch(
                    widget ->
                        widget
                            .getMessage()
                            .getString()
                            .equals(
                                "Display swatch: clipped to the display range; stored values unchanged")));
        check(
            "valid coupled maximum/minimum proposal can Stage",
            button(current(), "Stage color").active);
        click(current(), button(current(), "Stage color"));
        next(303);
      }
      case 303 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        var color = value().color();
        check(
            "one Stage accepts exact declared extremes and unchanged metadata",
            color.red() == 4
                && color.green() == -2
                && color.blue() == -2
                && color.alpha() == 1
                && color.note().equals("retain this metadata")
                && editor.view().snapshot().orElseThrow().version() == boundaryVersion + 1);
        recordExtreme(color);
        unchanged();
        undo = editor.actions().undo(EntryPoint.GUI);
        next(304);
      }
      case 304 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "one Undo restores full palette after maximum-domain color",
            value().equals(PlatformColorExample.DEFINITION.defaults()));
        boundaryVersion = editor.view().snapshot().orElseThrow().version();
        reveal("color");
        next(305);
      }
      case 305 -> {
        if (!painted()) return false;
        open("color");
        next(306);
      }
      case 306 -> {
        if (!painted() || current() == workflow.screen()) return false;
        replace(current(), input("Red"), "-2");
        replace(current(), input("Blue"), "-2");
        replace(current(), input("Green"), "4");
        replace(current(), input("Alpha"), "0");
        next(307);
      }
      case 307 -> {
        if (!painted()) return false;
        check(
            "transparent extreme proposal leaves original owner unchanged",
            editor.view().snapshot().orElseThrow().version() == boundaryVersion);
        click(current(), button(current(), "Stage color"));
        next(308);
      }
      case 308 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        var color = value().color();
        check(
            "one Stage accepts transparent exact extremes without alpha invention",
            color.red() == -2
                && color.green() == 4
                && color.blue() == -2
                && color.alpha() == 0
                && color.note().equals("retain this metadata")
                && editor.view().snapshot().orElseThrow().version() == boundaryVersion + 1);
        recordExtreme(color);
        unchanged();
        undo = editor.actions().undo(EntryPoint.GUI);
        next(309);
      }
      case 309 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "one Undo restores full palette after transparent-domain color",
            value().equals(PlatformColorExample.DEFINITION.defaults()));
        boundaries.add("acceptedExtremes", extremes.deepCopy());
        reveal("color");
        next(310);
      }
      case 310 -> {
        if (!painted()) return false;
        open("color");
        next(311);
      }
      case 311 -> {
        if (!painted() || current() == workflow.screen()) return false;
        auxiliary = current();
        replace(current(), input("Red"), "0.15");
        boundaryStage = button(current(), "Stage color");
        var note = FieldPath.ROOT.field("color").field("note");
        concurrentEdit =
            editor
                .actions()
                .edit(
                    EntryPoint.COMMAND,
                    new design.inherent.reform.edit.DraftEdit(
                        editor.view().snapshot().orElseThrow().target(note),
                        new design.inherent.reform.edit.DraftEdit.SetRaw("concurrent owner edit")));
        next(312);
      }
      case 312 -> {
        if (!concurrentEdit.completion().toCompletableFuture().isDone() || editor.busy())
          return false;
        check(
            "original owner admits independent current draft change",
            concurrentEdit.snapshot().state()
                == design.inherent.reform.operation.OperationSnapshot.State.COMPLETED);
        boundaryVersion = editor.view().snapshot().orElseThrow().version();
        next(313);
      }
      case 313 -> {
        if (!painted()) return false;
        check(
            "changed original draft cancels stale proposal and offers explicit recovery",
            current() == auxiliary
                && !button(current(), "Stage color").active
                && current()
                    .getNarrationMessage()
                    .getString()
                    .contains("Cancel and reopen this editor"));
        NativeClientProbe.pressRetired(boundaryStage);
        NativeClientProbe.press(button(current(), "Stage color"));
        check(
            "retained Stage callback cannot commit over newer owner draft",
            editor.view().snapshot().orElseThrow().version() == boundaryVersion
                && value().color().red() == .1
                && value().color().note().equals("concurrent owner edit"));
        boundaries.addProperty("draftRevisionRevokedProposal", true);
        click(current(), button(current(), "Return to form"));
        next(314);
      }
      case 314 -> {
        if (current() != workflow.screen() || editor.busy()) return false;
        undo = editor.actions().undo(EntryPoint.GUI);
        next(315);
      }
      case 315 -> {
        if (!undo.completion().toCompletableFuture().isDone() || editor.busy()) return false;
        check(
            "independent owner edit Undo restores full original palette",
            value().equals(PlatformColorExample.DEFINITION.defaults()));
        unchanged();
        reveal("color");
        next(316);
      }
      case 316 -> {
        if (!painted()) return false;
        open("color");
        next(317);
      }
      case 317 -> {
        if (!painted() || current() == workflow.screen()) return false;
        boundaries.addProperty(
            "freshProposalAfterExplicitReopen", button(current(), "Stage color").active);
        check("explicit reopen admits fresh proposal", button(current(), "Stage color").active);
        auxiliary = current();
        boundaryStage = button(current(), "Stage color");
        editor.close();
        next(318);
      }
      case 318 -> {
        if (!painted()) return false;
        check(
            "original owner closure withdraws private color narration",
            !editor.isOpen()
                && workflow.isOpen()
                && current() == auxiliary
                && current()
                    .getNarrationMessage()
                    .getString()
                    .equals("Color input is unavailable."));
        NativeClientProbe.pressRetired(boundaryStage);
        NativeClientProbe.press(button(current(), "Stage color"));
        check(
            "closed-owner Stage callback neither opens an owner nor navigates",
            !editor.isOpen() && current() == auxiliary);
        boundaries.addProperty("originalOwnerClosureRevoked", true);
        boundaries.addProperty("closedOwnerCallbackInert", true);
        unchanged();
        NativeClientProbe.key(current(), "key.keyboard.escape", true);
        NativeClientProbe.key(current(), "key.keyboard.escape", false);
        next(319);
      }
      case 319 -> {
        if (!painted()) return false;
        check(
            "closed color owner returns safely to its original workspace",
            current() == workflow.screen() && !editor.isOpen());
        boundaries.addProperty("closedOwnerReturnPreservedWorkflow", true);
        boundaries.add("callbackCosts", inputCosts());
        facts.add("boundaries", boundaries.deepCopy());
        unchanged();
        workflow.close();
        NativeScreens.open(client, parent);
        next(29);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void recordExtreme(PlatformColorExample.Color color) {
    var entry = new JsonObject();
    entry.addProperty("red", color.red());
    entry.addProperty("green", color.green());
    entry.addProperty("blue", color.blue());
    entry.addProperty("alpha", color.alpha());
    extremes.add(entry);
  }

  private boolean retainedCapture() {
    return current() == auxiliary
        && widgets(current()).contains(slider)
        && slider.isFocused()
        && !button(current(), "Stage color").active
        && editor.view().snapshot().orElseThrow().version() == initialRevision.version()
        && value().color().red() == .1;
  }

  private void captureState(String phase) {
    var state = new JsonObject();
    captureReflow.add(phase, state);
    var bounds = new JsonArray();
    for (int value :
        new int[] {slider.getX(), slider.getY(), slider.getWidth(), slider.getHeight()})
      bounds.add(value);
    state.add("bounds", bounds);
    state.addProperty("proposalMessage", slider.getMessage().getString());
    state.addProperty("windowActive", client.isWindowActive());
    state.addProperty("sameAuxiliary", current() == auxiliary);
    state.addProperty("sameOriginalWidget", widgets(current()).contains(slider));
    state.addProperty("focused", slider.isFocused());
    var stageButton =
        widgets(current()).stream()
            .filter(Button.class::isInstance)
            .map(Button.class::cast)
            .filter(button -> button.getMessage().getString().equals("Stage color"))
            .findFirst();
    if (stageButton.isPresent()) state.addProperty("stageActive", stageButton.orElseThrow().active);
    state.addProperty("draftVersion", editor.view().snapshot().orElseThrow().version());
    state.addProperty("ownerRed", value().color().red());
  }

  public JsonObject report() {
    var r = new JsonObject();
    r.addProperty("status", stage == 29 ? "PASS" : "INCOMPLETE");
    r.addProperty("stage", stage);
    r.add("checks", checks.deepCopy());
    r.add("facts", facts.deepCopy());
    return r;
  }

  public String diagnostic() {
    return "colors stage=" + stage + "; capturedReflow=" + captureReflow;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
  }
}
