package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** One admitted native wrapper and composed control part over the original file editor. */
final class PlatformClipControlChecks implements PlatformFormProbe.Scene {
  private static final FieldPath DISTANCE = FieldPath.ROOT.field("distance");
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray();
  private final JsonObject geometry = new JsonObject();
  private final int[] width = new int[1], height = new int[1];
  private final int oldScale;
  private ClientEditor<?> editor;
  private ClientControlAdapter.Binding binding;
  private NativeClipControlFrame frame;
  private Object actions;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private String original;
  private DraftTree originalDraft;
  private DraftRevision hiddenRevision;
  private int stage, factories, components, disposals, tabs;
  private long afterFrame;
  private boolean complete, actorReady;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "CLIP_CONTROLS", PlatformClipControlChecks::new);
  }

  private PlatformClipControlChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    NativeClientProbe.size(client, width, height);
    oldScale = client.options.guiScale().get();
    client.options.guiScale().set(2);
  }

  private void check(String description, boolean value) {
    if (!value) throw new AssertionError(description + ": " + diagnostic());
    checks.add(description);
  }

  private Screen screen() {
    return editor.screen();
  }

  private EditBox input() {
    return (EditBox) binding.nativeControl();
  }

  private DraftTree draft() {
    return editor.view().snapshot().orElseThrow().draft();
  }

  private DraftRevision revision() {
    return DraftRevision.of(editor.view().snapshot().orElseThrow());
  }

  private String raw() {
    return ((DraftNode.Scalar) draft().at(DISTANCE)).raw();
  }

  private void key(String value) {
    NativeClientProbe.key(screen(), value, true);
    NativeClientProbe.key(screen(), value, false);
  }

  private ClientControlAdapter.Control wrap(ClientControlAdapter.Binding value) {
    factories++;
    binding = value;
    frame = new NativeClipControlFrame(value.nativeControl());
    return new ClientControlAdapter.Control(
        frame,
        new FormGeometry.Size(1024, 52),
        state -> frame.active = state.editable(),
        value::nativeSelection,
        () -> disposals++);
  }

  private void open() throws Exception {
    file =
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/workflow_preferences.json");
    bytes = Files.readAllBytes(file);
    attributes = Files.readAttributes(file, BasicFileAttributes.class);
    NativeClientProbe.resize(client, 1280, 900);
    var component =
        ClientFieldComponent.withNativeControl(
            this::wrap,
            (scope, parts) -> {
              components++;
              return Views.column(
                  "field",
                  List.of(
                      parts.label("label"),
                      Views.frame(
                          "fixed",
                          new UiLayout.Frame(
                              UiLayout.Offer.fixed(340), 0, UiLayout.Alignment.START),
                          Views.clip(
                              "crop", new UiLayout.Insets(0, 0, 0, 214), parts.control("control"))),
                      parts.feedback("feedback")));
            });
    var options =
        new ClientFormOptions<PlatformWorkflowExample.Preferences>(FormPresentation.EMPTY, Map.of())
            .withComponent(DISTANCE, component);
    check(
        "declaring one adapted field does not enter either factory",
        factories == 0 && components == 0);
    editor =
        PlatformWorkflowExample.settings()
            .form(Component.literal("Clipped native field"), options)
            .open(parent);
    actions = editor.actions();
    NativeScreens.open(client, screen());
    afterFrame = PlatformFrameObservations.sequence();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - afterFrame >= 4;
  }

  private void snapshot(String phase) {
    var bounds = new JsonObject();
    bounds.addProperty("rootX", frame.getX());
    bounds.addProperty("rootY", frame.getY());
    bounds.addProperty("rootWidth", frame.getWidth());
    bounds.addProperty("rootHeight", frame.getHeight());
    bounds.addProperty("inputX", input().getX());
    bounds.addProperty("inputY", input().getY());
    bounds.addProperty("inputWidth", input().getWidth());
    bounds.addProperty("inputFocused", input().isFocused());
    bounds.addProperty("rootDragging", frame.isDragging());
    bounds.addProperty("raw", input().getValue());
    bounds.addProperty("cursor", input().getCursorPosition());
    bounds.addProperty("selected", input().getHighlighted());
    geometry.add(phase, bounds);
  }

  @Override
  public boolean tick() throws Exception {
    if (stage > 0 && stage < 10) checkSameOwner();
    switch (stage) {
      case 0 -> {
        if (PlatformWorkflowExample.settings().runtime().isEmpty()) return false;
        open();
        stage = 1;
      }
      case 1 -> {
        if (!actorReady) {
          if (editor.view().availability()
                  != design.inherent.reform.owner.EditorActor.Availability.READY
              || editor.busy()) return false;
          originalDraft = draft();
          original = raw();
          actorReady = true;
          afterFrame = PlatformFrameObservations.sequence();
          return false;
        }
        if (binding == null || !binding.state().editable() || !painted()) return false;
        check(
            "one native adapter and one composed field factory mounted",
            factories == 1 && components == 1);
        check(
            "original input lies inside the visible right crop",
            input().getX() >= frame.getX() + 214 && input().getRight() <= frame.getRight());
        check(
            "native pointer reaches the original input",
            NativeClientProbe.pointerDown(screen(), input().getX() + 8, input().getY() + 8));
        NativeClientProbe.pointerUp(screen(), input().getX() + 8, input().getY() + 8);
        check(
            "pointer focus belongs to the actual nested input",
            frame.getFocused() == input() && input().isFocused());
        replace(screen(), input(), "65");
        stage = 2;
      }
      case 2 -> {
        if (!raw().equals("65")) return false;
        check(
            "native editing changes the original actor input", binding.state().raw().equals("65"));
        check(
            "native selection drag starts on the visible original input",
            NativeClientProbe.pointerDown(screen(), input().getX() + 8, input().getY() + 8));
        check("native container captures the selection drag", frame.isDragging());
        input().setCursorPosition(1);
        input().setHighlightPos(2);
        key("key.keyboard.left.shift");
        hiddenRevision = revision();
        snapshot("visible");
        driver.capture(
            "clip-control-visible.png",
            () -> {
              key("key.keyboard.f6");
              afterFrame = PlatformFrameObservations.sequence();
              stage = 3;
            });
        stage = 20;
      }
      case 3 -> {
        if (!painted()) return false;
        check(
            "same native root moved only its original descendant into the crop",
            frame.moves == 1 && input().getRight() < frame.getX() + 214);
        // Reading current focus follows the same native container path as actual dispatch.
        screen().getFocused();
        check(
            "clipped descendant loses native focus and drag capture",
            !input().isFocused() && frame.getFocused() != input() && !frame.isDragging());
        NativeClientProbe.character(screen(), '9');
        NativeClientProbe.drag(screen(), input().getX() + 12, input().getY() + 8, 4, 0);
        NativeClientProbe.pointerUp(screen(), input().getX() + 12, input().getY() + 8);
        check(
            "clipped input refuses text and drag without changing selection or actor",
            input().getValue().equals("65")
                && input().getCursorPosition() == 1
                && input().getHighlighted().equals("5")
                && revision().equals(hiddenRevision));
        snapshot("clipped");
        driver.capture("clip-control-clipped.png", () -> stage = 4);
        stage = 20;
      }
      case 4 -> {
        for (int i = 0; i < 16; i++) {
          key("key.keyboard.tab");
          tabs++;
          check("native Tab excludes clipped input " + i, !input().isFocused());
        }
        // Focus the still-visible sibling through its native pointer; its F6 route reveals input.
        var move = button(screen(), "Move input");
        check(
            "visible sibling receives native focus",
            NativeClientProbe.pointerDown(screen(), move.getX() + 5, move.getY() + 5));
        NativeClientProbe.pointerUp(screen(), move.getX() + 5, move.getY() + 5);
        // The native button gesture reveals the same descendant.
        check(
            "visible native sibling reveals the same input",
            frame.moves == 2 && frame.alignedRight);
        afterFrame = PlatformFrameObservations.sequence();
        stage = 5;
      }
      case 5 -> {
        if (!painted()) return false;
        boolean reached = false;
        for (int i = 0; i < 16 && !reached; i++) {
          key("key.keyboard.tab");
          reached = input().isFocused();
        }
        check(
            "native Tab reenters the original revealed input",
            reached && frame.getFocused() == input());
        check(
            "geometric clipping retained exact raw caret and selection",
            input().getValue().equals("65")
                && input().getCursorPosition() == 1
                && input().getHighlighted().equals("5"));
        snapshot("returned");
        driver.capture(
            "clip-control-returned.png",
            () -> {
              replace(screen(), input(), original);
              stage = 6;
            });
        stage = 20;
      }
      case 6 -> {
        if (!raw().equals(original)) return false;
        check("whole original draft restored without saving", draft().sameValue(originalDraft));
        var now = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "saved bytes timestamp and file identity remain unchanged",
            Arrays.equals(bytes, Files.readAllBytes(file))
                && now.lastModifiedTime().equals(attributes.lastModifiedTime())
                && Objects.equals(now.fileKey(), attributes.fileKey()));
        editor.close();
        check(
            "explicit editor close disposes native contribution once",
            !editor.isOpen() && disposals == 1);
        boolean refused = false;
        try {
          binding.editRaw("66");
        } catch (design.inherent.reform.owner.PolicyRefusal | IllegalStateException expected) {
          refused = true;
        }
        check("retired native binding cannot edit", refused);
        complete = true;
        stage = 10;
      }
      default -> {}
    }
    return complete;
  }

  private void checkSameOwner() {
    if (editor.actions() != actions || NativeScreens.current(client) != editor.screen())
      throw new AssertionError("The original editor or source action identity changed");
  }

  @Override
  public void close() {
    if (editor != null && editor.isOpen()) editor.close();
    NativeScreens.open(client, parent);
    client.options.guiScale().set(oldScale);
    NativeClientProbe.resize(client, width[0], height[0]);
  }

  @Override
  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("passed", complete);
    result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    result.addProperty("factories", factories);
    result.addProperty("components", components);
    result.addProperty("disposals", disposals);
    result.addProperty("tabs", tabs);
    result.add("checks", checks.deepCopy());
    result.add("geometry", geometry.deepCopy());
    result.addProperty(
        "scope",
        "Original field native wrapper under a static crop; actual child pointer, key, selection, drag, Tab, restore and close. No graphics, popup, READ withdrawal, OS/IME or consumer claim.");
    return result;
  }

  @Override
  public String diagnostic() {
    return "native clip stage="
        + stage
        + " factories="
        + factories
        + " components="
        + components
        + (frame == null
            ? ""
            : " moves="
                + frame.moves
                + " root="
                + frame.getX()
                + ","
                + frame.getY()
                + ","
                + frame.getWidth()
                + " input="
                + input().getX()
                + ","
                + input().getY()
                + " focused="
                + input().isFocused()
                + " raw="
                + input().getValue());
  }
}
