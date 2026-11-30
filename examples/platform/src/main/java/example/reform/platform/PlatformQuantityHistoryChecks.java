package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationHandle;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Two separate native quantity clicks over the existing numeric example's real retained owner. */
final class PlatformQuantityHistoryChecks implements PlatformFormProbe.Scene {
  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "QUANTITIES", PlatformQuantityHistoryChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), history = new JsonArray();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformNumericExample.Profile> editor;
  private CompletableFuture<NavigationAttempt.Result> opening;
  private OperationHandle<?> undo;
  private Button plus;
  private byte[] saved;
  private BasicFileAttributes identity;
  private int stage;
  private long frame;
  private java.util.UUID context;
  private long initialVersion;

  private PlatformQuantityHistoryChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private java.nio.file.Path path() {
    return client.gameDirectory.toPath().resolve("config/reform_platform_example/numeric.json");
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 4;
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

  private void observe(int expected) throws Exception {
    check("original owner acknowledges distance " + expected, distance() == expected);
    check(
        "native steps leave saved bytes unchanged",
        Arrays.equals(saved, Files.readAllBytes(path())));
    var actual = Files.readAttributes(path(), BasicFileAttributes.class);
    check(
        "native steps retain saved mtime and identity",
        identity.lastModifiedTime().equals(actual.lastModifiedTime())
            && identity.fileKey().equals(actual.fileKey()));
    var view = editor.view().snapshot().orElseThrow();
    check(
        "numeric history keeps original editor and context",
        workflow.editor(PlatformNumericExample.DEFINITION) == editor
            && view.context().equals(context));
    check(
        "each settled numeric choice or Undo advances once",
        view.version() == initialVersion + history.size());
    var row = new JsonObject();
    row.addProperty("value", expected);
    row.addProperty("version", view.version());
    row.addProperty("context", view.context().toString());
    var raw = (DraftNode.Scalar) view.draft().at(FieldPath.ROOT.field("distance"));
    row.addProperty("raw", raw.raw());
    raw.unitInput()
        .ifPresent(
            unit -> {
              row.addProperty("unit", unit.unit());
              row.addProperty("input", unit.text());
            });
    history.add(row);
  }

  private void focusPlus() {
    plus =
        widgets(workflow.screen()).stream()
            .filter(Button.class::isInstance)
            .map(Button.class::cast)
            .filter(w -> NativeNarrationProbe.read(w).contains("Distance: Increase"))
            .findFirst()
            .orElseThrow();
    check("current quantity step is focusable", focus(workflow.screen(), plus));
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        var form =
            PlatformNumericExample.settings()
                .form(
                    Component.literal("Discrete numeric history"),
                    new ClientFormOptions<PlatformNumericExample.Profile>(
                        PlatformNumericExample.PRESENTATION, Map.of()));
        workflow =
            ClientEditingWorkflow.open(
                parent, Component.literal("Quantity history"), List.of(form));
        NativeScreens.open(client, workflow.screen());
        opening =
            workflow
                .navigation()
                .open(new ClientDestination.Document(PlatformNumericExample.DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!opening.isDone()) return false;
        editor = workflow.editor(PlatformNumericExample.DEFINITION);
        if (editor.busy()) return false;
        saved = Files.readAllBytes(path());
        identity = Files.readAttributes(path(), BasicFileAttributes.class);
        context = editor.view().snapshot().orElseThrow().context();
        initialVersion = editor.view().snapshot().orElseThrow().version();
        observe(64);
        check(
            "actual distance field revealed",
            editor.form().focusField(FieldPath.ROOT.field("distance")));
        next(2);
      }
      case 2 -> {
        if (!painted()) return false;
        focusPlus();
        next(3);
      }
      case 3 -> {
        if (!painted()) return false;
        click(workflow.screen(), plus);
        next(4);
      }
      case 4 -> {
        if (editor.busy() || distance() != 65) return false;
        observe(65);
        focusPlus();
        next(5);
      }
      case 5 -> {
        if (!painted()) return false;
        click(workflow.screen(), plus);
        next(6);
      }
      case 6 -> {
        if (editor.busy() || distance() != 66) return false;
        observe(66);
        next(90);
        driver.capture(
            "quantities-before-undo.png",
            () -> {
              undo = editor.actions().undo(EntryPoint.GUI);
              next(7);
            });
      }
      case 7 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        observe(65);
        var raw =
            (DraftNode.Scalar)
                editor.view().snapshot().orElseThrow().draft().at(FieldPath.ROOT.field("distance"));
        check(
            "one Undo retains intermediate mapped input",
            raw.unitInput().orElseThrow().unit().equals("blocks")
                && raw.unitInput().orElseThrow().text().equals("65"));
        next(8);
      }
      case 8 -> {
        if (!painted()) return false;
        next(90);
        driver.capture(
            "quantities-after-undo.png",
            () -> {
              undo = editor.actions().undo(EntryPoint.GUI);
              next(9);
            });
      }
      case 9 -> {
        if (!undo.snapshot().terminal() || editor.busy()) return false;
        observe(64);
        check("second Undo restores original clean owner", !editor.dirty());
        workflow.close();
        NativeScreens.open(client, parent);
        next(10);
        return true;
      }
      default -> {}
    }
    return false;
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", stage == 10 ? "PASS" : "INCOMPLETE");
    report.add("checks", checks.deepCopy());
    report.add("history", history.deepCopy());
    return report;
  }

  public String diagnostic() {
    return "quantity history stage=" + stage;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
  }
}
