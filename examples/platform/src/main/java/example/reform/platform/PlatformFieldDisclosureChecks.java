package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** The actual reference field, original input, and shared manual-ID disclosure. */
final class PlatformFieldDisclosureChecks implements PlatformFormProbe.Scene {
  private static final FieldPath FIELD = FieldPath.ROOT.field("block");

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "FIELD_DISCLOSURE", PlatformFieldDisclosureChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject observations = new JsonObject();
  private final JsonArray reopenFrames = new JsonArray();
  private ClientEditor<?> editor;
  private ClientFieldParts<?> parts;
  private UiLocal<Boolean> expanded;
  private EditBox input;
  private DraftTree originalDraft;
  private Path source;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private String original, error;
  private int stage, factories, retires;
  private long frame;
  private boolean sourceUnchanged, restored, complete;

  private PlatformFieldDisclosureChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private void check(String label, boolean value) {
    if (!value) throw new AssertionError(label);
    checks.add(label);
  }

  private String raw() {
    return ((DraftNode.Scalar) editor.view().snapshot().orElseThrow().draft().at(FIELD)).raw();
  }

  private void press(String title) {
    var target = button(editor.screen(), title);
    check(
        "original disclosure accepts native focus: " + title,
        target.active && focus(editor.screen(), target));
    check(
        "original disclosure accepts native Enter: " + title,
        NativeClientProbe.key(editor.screen(), "key.keyboard.enter", true));
    NativeClientProbe.key(editor.screen(), "key.keyboard.enter", false);
  }

  private ClientFormOptions<PlatformReferenceExample.Profile> options() {
    var presentation =
        FormPresentation.EMPTY.withFieldText(
            List.of(
                new FormPresentation.FieldText(
                    FIELD,
                    "fixture.disclosure.model",
                    "Model profile",
                    "fixture.disclosure.model.help",
                    "Choose a profile or edit its original ID."),
                new FormPresentation.FieldText(
                    FieldPath.ROOT.field("resource"),
                    "fixture.disclosure.art",
                    "Artwork profile",
                    "fixture.disclosure.art.help",
                    "This following field keeps its own value.")));
    return new ClientFormOptions<PlatformReferenceExample.Profile>(presentation, Map.of())
        .withComponent(
            FIELD,
            (scope, field) -> {
              factories++;
              scope.onRetire(() -> retires++);
              parts = field;
              expanded =
                  scope.local(
                      new ViewStateKey<>(
                          DocumentId.parse("fixture:field_disclosure_open"), ValueTypes.bool()),
                      false);
              return Views.column(
                  "profile",
                  List.of(
                      field.label("label"),
                      field.description("description"),
                      field.controlSurface(
                          "surface",
                          Views.text(
                              "choices",
                              UiText.of(text("Profile choices")),
                              UiText.of(text("Edit the same field through its original input."))),
                          UiBindings.local(expanded),
                          UiText.of(text("Model profile ID"))),
                      field.feedback("feedback")));
            });
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (PlatformReferenceExample.settings().runtime().isEmpty()) return false;
        source =
            client.gameDirectory.toPath().resolve("config/reform_platform_example/references.json");
        if (!Files.isRegularFile(source)) return false;
        bytes = Files.readAllBytes(source);
        attributes = Files.readAttributes(source, BasicFileAttributes.class);
        editor =
            PlatformReferenceExample.settings()
                .form(text("Profile ID feedback"), options())
                .open(parent);
        NativeScreens.open(client, editor.screen());
        stage = 1;
      }
      case 1 -> {
        if (editor.busy() || editor.view().snapshot().isEmpty() || parts == null) return false;
        originalDraft = editor.view().snapshot().orElseThrow().draft();
        original = raw();
        check(
            "collapsed field owns exactly one component",
            factories == 1 && !expanded.snapshot().value());
        press("Show Model profile ID");
        stage = 2;
      }
      case 2 -> {
        var widget = editor.form().fieldControl(FIELD);
        if (widget.isEmpty() || !(widget.orElseThrow() instanceof EditBox)) return false;
        input = (EditBox) widget.orElseThrow();
        check("disclosure reveals its original native field input", focus(editor.screen(), input));
        input.setValue("bad id");
        stage = 3;
      }
      case 3 -> {
        if (editor.busy() || !raw().equals("bad id")) return false;
        var report = parts.binding().state().snapshot().value().validation();
        check("original native reference codec retains an invalid draft", !report.valid());
        error = report.issues().getFirst().fallback();
        observations.addProperty("error", error);
        observations.addProperty(
            "expandedReading", String.join("\n", measuredText(editor.screen())));
        check(
            "expanded field keeps its actual error visible in text",
            measuredText(editor.screen()).contains(error));
        driver.capture(
            "field-disclosure-expanded.png",
            () -> {
              press("Hide Model profile ID");
              frame = PlatformFrameObservations.sequence();
              stage = 4;
            });
        stage = 9;
      }
      case 4 -> {
        if (expanded.snapshot().value() || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        var trigger = button(editor.screen(), "Show Model profile ID");
        observations.addProperty(
            "collapsedReading", String.join("\n", measuredText(editor.screen())));
        observations.addProperty("collapsedNarration", NativeNarrationProbe.read(trigger));
        observations.addProperty("focused", trigger.isFocused());
        observations.addProperty("inputHidden", !widgets(editor.screen()).contains(input));
        observations.addProperty("raw", raw());
        check(
            "collapsed field keeps its invalid draft and hides the original input",
            raw().equals("bad id") && !widgets(editor.screen()).contains(input));
        driver.capture(
            "field-disclosure-collapsed.png",
            () -> {
              check(
                  "collapsed ID trigger retains its original field error in focused narration",
                  trigger.isFocused() && NativeNarrationProbe.read(trigger).contains(error));
              press("Show Model profile ID");
              frame = PlatformFrameObservations.sequence();
              stage = 5;
            });
        stage = 9;
      }
      case 5 -> {
        var widget = editor.form().fieldControl(FIELD);
        if (widget.isEmpty() || !(widget.orElseThrow() instanceof EditBox next)) return false;
        boolean attached = widgets(editor.screen()).contains(next);
        boolean admitted =
            parts
                .input()
                .map(port -> port.state().snapshot() instanceof UiObservation.Available<?>)
                .orElse(false);
        var observation = new JsonObject();
        observation.addProperty("frame", PlatformFrameObservations.sequence());
        observation.addProperty("attached", attached);
        observation.addProperty("inputAdmitted", admitted);
        observation.addProperty("active", next.active);
        observation.addProperty("visible", next.visible);
        observation.addProperty("expanded", expanded.snapshot().value());
        if (reopenFrames.size() < 32) reopenFrames.add(observation);
        observations.add("reopenReadiness", reopenFrames);
        if (!attached || !admitted) {
          check(
              "reopened original input reaches its native mount within thirty frames",
              PlatformFrameObservations.sequence() - frame <= 30);
          return false;
        }
        check(
            "reopening retains the same original input and invalid raw text",
            next == input && next.getValue().equals("bad id"));
        check("reopened input is in the actual focus tree", focus(editor.screen(), next));
        next.setValue(original);
        stage = 6;
      }
      case 6 -> {
        if (editor.busy() || !raw().equals(original)) return false;
        restored =
            editor.view().snapshot().orElseThrow().draft().root().equals(originalDraft.root());
        check("repair restores the complete original draft without saving", restored);
        press("Hide Model profile ID");
        frame = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (expanded.snapshot().value() || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        var narration = NativeNarrationProbe.read(button(editor.screen(), "Show Model profile ID"));
        observations.addProperty("repairedNarration", narration);
        observations.addProperty("repairedErrorCleared", !narration.contains(error));
        check(
            "repair removes the old error from collapsed trigger and measured field feedback",
            !narration.contains(error)
                && measuredText(editor.screen()).stream().noneMatch(error::equals));
        driver.capture("field-disclosure-repaired.png", () -> stage = 8);
        stage = 9;
      }
      case 8 -> {
        editor.close();
        NativeScreens.open(client, parent);
        var after = Files.readAttributes(source, BasicFileAttributes.class);
        sourceUnchanged =
            Arrays.equals(bytes, Files.readAllBytes(source))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey());
        check(
            "explicit close preserves the original source identity and retires one component",
            !editor.isOpen() && sourceUnchanged && retires == 1);
        complete = true;
        return true;
      }
      case 9 -> {}
      default -> throw new AssertionError("Unknown field disclosure stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    value.addProperty("passed", complete);
    value.addProperty("stage", stage);
    value.addProperty("restored", restored);
    value.addProperty("sourceUnchanged", sourceUnchanged);
    value.addProperty("factories", factories);
    value.addProperty("retires", retires);
    value.add("observations", observations.deepCopy());
    value.add("checks", checks.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "field-disclosure stage=" + stage + " factories=" + factories + " retires=" + retires;
  }

  public void close() {
    if (editor != null && editor.isOpen()) editor.close();
    if (NativeScreens.current(client) != parent) NativeScreens.open(client, parent);
  }
}
