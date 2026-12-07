package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Real historical files, explicit native confirmation, and the original generated/workflow owners.
 */
final class PlatformVersionedSettingsChecks implements PlatformFormProbe.Scene {
  private static final String ORIGINAL =
      "{\"schemaVersion\":1,\"values\":{\"distance\":7,\"label\":\"historical\"}}\n";

  private record Source(
      ClientPreferences<PlatformData.Values> settings,
      FormSpec<PlatformData.Values> form,
      Path path) {}

  private static final List<Source> sources = new ArrayList<>();
  private static int transforms;

  static void register(ClientRegistration registration) {
    var reform = ClientReform.using(registration);
    for (String name : List.of("migration_generated", "migration_workflow")) {
      var old = PlatformData.definition(name);
      var current = Schema.of(old.id(), 2, old.type(), () -> new PlatformData.Values(9, "current"));
      var history =
          SchemaHistory.current(
                  current, DocumentId.parse("reform_platform_example:" + name + "_history"), 1)
              .stepValues(
                  old,
                  current,
                  DocumentId.parse("reform_platform_example:" + name + "_step"),
                  1,
                  value -> {
                    transforms++;
                    return new PlatformData.Values(value.distance() + 1, value.label());
                  })
              .build();
      var path =
          registration
              .configurationDirectory()
              .resolve("reform_platform_example/" + name + ".json");
      try {
        Files.createDirectories(path.getParent());
        Files.writeString(path, ORIGINAL);
      } catch (java.io.IOException failed) {
        throw new IllegalStateException("Cannot prepare historical fixture", failed);
      }
      var distance = current.field("distance", Integer.class);
      var label = current.field("label", String.class);
      var form =
          FormSpec.forSchema(current)
              .title(Component.literal("Versioned preferences"))
              .section(
                  "general",
                  Component.literal("General"),
                  FieldViews.number(distance).label(Component.literal("Distance")),
                  FieldViews.text(label)
                      .label(Component.literal("Label"))
                      .when(FieldConditions.equalTo(distance, 8)))
              .build();
      sources.add(
          new Source(
              reform.preferences(
                  reform
                      .sources()
                      .versionedJson(history, "reform_platform_example", name + ".json"),
                  MigrationOptions.reviewed()),
              form,
              path));
    }
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "VERSIONED_SETTINGS", PlatformVersionedSettingsChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), observations = new JsonArray();
  private ClientEditingWorkflow workflow;
  private Screen screen;
  private int stage, index, inspectedTransforms, readyTicks;
  private long frame;
  private boolean complete;
  private String confirmedText;
  private Object actionsIdentity;

  private PlatformVersionedSettingsChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private Source source() {
    return sources.get(index);
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int next) {
    stage = next;
    frame = PlatformFrameObservations.sequence();
  }

  private Optional<Button> available(String label) {
    return widgets(NativeScreens.current(client)).stream()
        .filter(Button.class::isInstance)
        .map(Button.class::cast)
        .filter(
            button ->
                button.active && button.visible && button.getMessage().getString().equals(label))
        .findFirst();
  }

  private void click(String label) {
    PlatformWidgets.click(NativeScreens.current(client), available(label).orElseThrow());
  }

  private void observe(String phase) throws Exception {
    var observation = new JsonObject();
    observation.addProperty("path", index == 0 ? "generated" : "workflow");
    observation.addProperty("phase", phase);
    observation.addProperty("file", Files.readString(source().path()));
    observation.addProperty("transforms", transforms);
    observation.addProperty("lifecycle", source().settings().status().lifecycle().name());
    observation.addProperty("screen", NativeScreens.current(client).getClass().getSimpleName());
    observations.add(observation);
  }

  public boolean tick() throws Exception {
    if (stage != 0 && stage != 99 && PlatformFrameObservations.sequence() - frame < 4) return false;
    switch (stage) {
      case 0 -> {
        if (!source().settings().initialization().toCompletableFuture().isDone()) return false;
        check(
            "historical source remains unavailable without invented defaults " + index,
            source().settings().status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE
                && Files.readString(source().path()).equals(ORIGINAL)
                && transforms == index);
        if (index == 0) screen = source().settings().screen(parent, source().form());
        else {
          workflow =
              ClientEditingWorkflow.open(
                  parent,
                  Component.literal("Versioned workflow"),
                  List.of(source().settings().form(source().form())));
          screen = workflow.screen();
        }
        NativeScreens.open(client, screen);
        if (workflow != null)
          workflow
              .navigation()
              .open(new ClientDestination.Document(source().settings().schema().id()));
        next(1);
      }
      case 1 -> {
        if (available("Inspect saved settings").isEmpty()) return false;
        check(
            "unavailable source retains original native recovery body " + index,
            available("Preview upgrade").isPresent());
        inspectedTransforms = transforms;
        click("Inspect saved settings");
        next(2);
      }
      case 2 -> {
        if (available("Preview upgrade").isEmpty()) return false;
        check(
            "inspection has no source or transform effects " + index,
            Files.readString(source().path()).equals(ORIGINAL)
                && transforms == inspectedTransforms);
        click("Retry");
        next(3);
      }
      case 3 -> {
        if (available("Preview upgrade").isEmpty()) return false;
        check(
            "Retry does not confirm historical migration " + index,
            Files.readString(source().path()).equals(ORIGINAL)
                && transforms == inspectedTransforms);
        click("Preview upgrade");
        next(4);
      }
      case 4 -> {
        if (available("Upgrade saved settings").isEmpty()) return false;
        check(
            "exact reviewed preview remains read-only " + index,
            Files.readString(source().path()).equals(ORIGINAL)
                && transforms == inspectedTransforms + 1);
        observe("preview");
        driver.capture("versioned-" + index + "-preview.png", () -> next(5));
        stage = 99;
      }
      case 5 -> {
        click("Upgrade saved settings");
        next(6);
      }
      case 6 -> {
        if (source().settings().status().lifecycle() != ClientFileSettings.Lifecycle.READY)
          return false;
        if (index == 0 && !(NativeScreens.current(client) instanceof SettingsScreen<?>))
          return false;
        if (workflow != null
            && workflow.documents().stream().noneMatch(ClientEditingWorkflow.DocumentState::opened))
          return false;
        var labelReady =
            widgets(NativeScreens.current(client)).stream()
                .anyMatch(
                    widget -> widget.active && widget.getMessage().getString().equals("Label"));
        if (!labelReady) {
          readyTicks = 0;
          return false;
        }
        if (++readyTicks < 5) return false;
        var file = JsonParser.parseString(Files.readString(source().path())).getAsJsonObject();
        check(
            "confirmed upgrade persists exact current representation " + index,
            file.get("schemaVersion").getAsInt() == 2
                && file.getAsJsonObject("values").get("distance").getAsInt() == 8
                && file.getAsJsonObject("values").get("label").getAsString().equals("historical"));
        check(
            "commit never replays the reviewed transform " + index,
            transforms == inspectedTransforms + 1);
        check(
            "one current editor opens through original parent flow " + index,
            workflow == null
                || workflow.documents().stream()
                        .filter(ClientEditingWorkflow.DocumentState::opened)
                        .count()
                    == 1);
        check(
            "current source retains an actual restore point " + index,
            !source().settings().migrations().orElseThrow().status().recoveryPoints().isEmpty());
        observe("ready");
        driver.capture("versioned-" + index + "-ready.png", () -> next(7));
        stage = 99;
      }
      case 7 -> {
        confirmedText = Files.readString(source().path());
        actionsIdentity =
            workflow == null
                ? ((SettingsForm<?>) NativeScreens.current(client)).editingActions()
                : workflow.editor(source().settings().schema().id()).actions();
        var host = NativeScreens.current(client);
        replace(host, input(host, "Distance"), "9");
        next(8);
      }
      case 8 -> {
        var host = NativeScreens.current(client);
        if (widgets(host).stream()
            .anyMatch(widget -> widget.getMessage().getString().equals("Label"))) return false;
        check(
            "canonical field condition hides only its original caption " + index,
            input(host, "Distance").getValue().equals("9")
                && Files.readString(source().path()).equals(confirmedText));
        var undo = ownerAction(host, "Undo");
        PlatformWidgets.click(actionHost(host), undo);
        next(9);
      }
      case 9 -> {
        var host = NativeScreens.current(client);
        if (widgets(host).stream()
            .noneMatch(widget -> widget.getMessage().getString().equals("Label"))) return false;
        check(
            "original Undo restores the conditional field without replacing its owner " + index,
            input(host, "Label").getValue().equals("historical")
                && input(host, "Distance").getValue().equals("8")
                && Files.readString(source().path()).equals(confirmedText)
                && actionsIdentity
                    == (workflow == null
                        ? ((SettingsForm<?>) host).editingActions()
                        : workflow.editor(source().settings().schema().id()).actions()));
        check(
            "ready current source still admits explicit restore review " + index,
            source().settings().migrations().orElseThrow().status().canRestore());
        var recovery = ownerAction(host, "Settings recovery…");
        check("ready editor exposes original recovery controls " + index, recovery.active);
        if (workflow != null) {
          workflow.close();
          workflow = null;
        } else NativeScreens.current(client).onClose();
        NativeScreens.open(client, parent);
        if (index == 0) {
          index = 1;
          readyTicks = 0;
          next(0);
        } else {
          complete = true;
          return true;
        }
      }
      default -> {}
    }
    return false;
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    result.addProperty("stage", stage);
    result.add("checks", checks.deepCopy());
    result.add("observations", observations.deepCopy());
    result.addProperty("transforms", transforms);
    result.addProperty(
        "scope",
        "Generated and workflow historical initialization, read-only preview, explicit upgrade and one editor; no restore/fault/GPU or physical-input claim");
    return result;
  }

  public void close() {
    if (workflow != null) workflow.close();
    NativeScreens.open(client, parent);
  }
}
