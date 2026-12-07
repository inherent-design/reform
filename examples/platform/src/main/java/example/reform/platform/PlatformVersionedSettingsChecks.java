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

  private static final String CURRENT_ORIGINAL =
      " { \"schemaVersion\" : 2, \"values\" : { \"distance\" : 12, \"label\" : \"current\" } }\n";
  private static boolean automaticReopen;

  private record Source(
      ClientPreferences<PlatformData.Values> settings,
      FormSpec<PlatformData.Values> form,
      Path path) {}

  private static final List<Source> sources = new ArrayList<>();
  private static int transforms;

  static void register(ClientRegistration registration) {
    var reform = ClientReform.using(registration);
    try {
      automaticReopen =
          JsonParser.parseString(Files.readString(Path.of("platform-input.json")))
              .getAsJsonObject()
              .get("reopen")
              .getAsBoolean();
    } catch (java.io.IOException failed) {
      throw new IllegalStateException("Missing fixture input", failed);
    }
    for (String name : List.of("migration_generated", "migration_workflow", "migration_current")) {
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
        if (!Files.exists(path))
          Files.writeString(
              path,
              name.equals("migration_current") ? CURRENT_ORIGINAL : ORIGINAL,
              StandardOpenOption.CREATE_NEW);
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
                  automaticReopen || name.equals("migration_current")
                      ? MigrationOptions.automatic()
                      : MigrationOptions.reviewed()),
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
  private final JsonArray checks = new JsonArray(),
      observations = new JsonArray(),
      recoveries = new JsonArray();
  private final int originalWidth, originalHeight, originalScale;
  private final double originalEffectiveScale;
  private Screen readyHost, recoveryScreen;
  private Button retiredReview;
  private RecoveryPointRef selectedRestore;
  private JsonObject recoveryObservation;
  private boolean initialHold;
  private ClientEditingWorkflow workflow;
  private Screen screen;
  private int stage, index, inspectedTransforms, readyTicks;
  private long frame;
  private boolean complete;
  private String confirmedText;
  private Object actionsIdentity;

  private PlatformVersionedSettingsChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    originalWidth = client.getWindow().getScreenWidth();
    originalHeight = client.getWindow().getScreenHeight();
    originalScale = client.options.guiScale().get();
    originalEffectiveScale = client.getWindow().getGuiScale();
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

  private void key(String name) {
    var host = NativeScreens.current(client);
    NativeClientProbe.key(host, "key.keyboard." + name, true);
    NativeClientProbe.key(host, "key.keyboard." + name, false);
  }

  private Button selectedRestoreButton() {
    var points = source().settings().migrations().orElseThrow().status().recoveryPoints();
    if (selectedRestore == null) {
      var latest =
          source().settings().migrations().orElseThrow().status().lastReceipt().orElseThrow();
      check(
          "restore selection belongs to this actual settled upgrade " + index,
          latest.kind() == MigrationKind.UPGRADE && latest.phase() == MigrationPhase.SETTLED);
      selectedRestore = latest.recoveryPoint().orElseThrow();
    }
    int ordinal =
        java.util.stream.IntStream.range(0, points.size())
            .filter(i -> points.get(i).point().equals(selectedRestore))
            .findFirst()
            .orElseThrow();
    var buttons =
        widgets(NativeScreens.current(client)).stream()
            .filter(Button.class::isInstance)
            .map(Button.class::cast)
            .filter(b -> b.getMessage().getString().equals("Review restore"))
            .toList();
    check(
        "each actual recovery row retains its selector " + index, buttons.size() == points.size());
    // Geometry locates the current row; the actual stored receipt below must confirm its stable
    // UUID.
    return buttons.get(ordinal);
  }

  private void checkRestoreLink(MigrationReceipt<?> receipt) throws Exception {
    var config = source().path().getParent().getParent();
    try (var found =
        Files.find(
            config,
            8,
            (p, attributes) ->
                attributes.isRegularFile()
                    && !Files.isSymbolicLink(p)
                    && p.getFileName().toString().equals("intent.json")
                    && p.getParent()
                        .getFileName()
                        .toString()
                        .equals(receipt.operationId().toString()))) {
      var exact = found.limit(2).toList();
      check(
          "restore has one actual bounded journal intent " + index,
          exact.size() == 1 && Files.size(exact.getFirst()) <= 65536);
      var intent = JsonParser.parseString(Files.readString(exact.getFirst())).getAsJsonObject();
      check(
          "native selector restores the exact reviewed point UUID " + index,
          intent
                  .get("restorePointOperation")
                  .getAsString()
                  .equals(selectedRestore.operationId().toString())
              && intent.get("targetHash").getAsString().equals(selectedRestore.originalHash()));
    }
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
        if (!source().settings().initialization().toCompletableFuture().isDone()
            || !sources.get(2).settings().initialization().toCompletableFuture().isDone())
          return false;
        check(
            "already-current source initializes without rewriting its exact text " + index,
            sources.get(2).settings().status().lifecycle() == ClientFileSettings.Lifecycle.READY
                && Files.readString(sources.get(2).path()).equals(CURRENT_ORIGINAL)
                && sources.get(2).settings().active().value().orElseThrow().distance() == 12);
        initialHold =
            automaticReopen
                && source().settings().status().report().issues().stream()
                    .anyMatch(i -> i.code().equals("migration.restore_hold"));
        check(
            "fresh automatic initialization respects the actual historical restore hold " + index,
            !automaticReopen || initialHold);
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
        readyHost = host;
        var recovery = ownerAction(host, "Settings recovery…");
        check("ready editor exposes original recovery controls " + index, recovery.active);
        PlatformWidgets.click(actionHost(host), recovery);
        next(10);
      }
      case 10 -> {
        if (!NativeScreens.current(client).getTitle().getString().startsWith("Settings recovery")
            || available("Review restore").isEmpty()) return false;
        recoveryScreen = NativeScreens.current(client);
        check(
            "ready recovery describes the actual available source " + index,
            recoveryScreen.getNarrationMessage().getString().contains("Settings source is ready.")
                && !recoveryScreen
                    .getNarrationMessage()
                    .getString()
                    .contains("source is unavailable"));
        retiredReview = selectedRestoreButton();
        check(
            "ready recovery does not discard the original editor " + index,
            Files.readString(source().path()).equals(confirmedText));
        client.options.guiScale().set(3);
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(11);
      }
      case 11 -> {
        if (client.getWindow().getScreenWidth() != 480
            || client.getWindow().getScreenHeight() != 360) return false;
        check(
            "recovery retains its screen through real narrow and scaled reflow " + index,
            NativeScreens.current(client) == recoveryScreen
                && recoveryScreen.width <= 440
                && client.getWindow().getGuiScale() > originalEffectiveScale);
        NativeClientProbe.pressRetired(retiredReview);
        next(12);
      }
      case 12 -> {
        if (available("Review restore").isEmpty()) return false;
        check(
            "retired recovery-row callback cannot prepare a restore " + index,
            available("Restore saved settings").isEmpty()
                && Files.readString(source().path()).equals(confirmedText));
        check(
            "ready recovery narration stays on its actual task " + index,
            recoveryScreen.getNarrationMessage().getString().contains("Settings recovery")
                && !recoveryScreen.getNarrationMessage().getString().contains("Opening editor"));
        var review = selectedRestoreButton();
        check(
            "recovery selector remains keyboard reachable after reflow " + index,
            focus(recoveryScreen, review));
        key("space");
        driver.capture("versioned-" + index + "-recovery-narrow.png", () -> next(13));
        stage = 99;
      }
      case 13 -> {
        if (available("Restore saved settings").isEmpty()) return false;
        check(
            "restore review keeps current bytes unchanged before confirmation " + index,
            Files.readString(source().path()).equals(confirmedText)
                && transforms == inspectedTransforms + 1);
        var restore = available("Restore saved settings").orElseThrow();
        check(
            "actual restore confirmation is keyboard reachable " + index,
            focus(recoveryScreen, restore));
        key("space");
        next(14);
      }
      case 14 -> {
        var status = source().settings().migrations().orElseThrow().status();
        if (status.lastReceipt().isEmpty()
            || status.lastReceipt().orElseThrow().kind() != MigrationKind.RESTORE
            || status.lastReceipt().orElseThrow().phase() != MigrationPhase.SETTLED
            || available("Preview upgrade").isEmpty()) return false;
        var receipt = status.lastReceipt().orElseThrow();
        check(
            "native restore preserves exact historical bytes and backs up the current source "
                + index,
            Files.readString(source().path()).equals(ORIGINAL)
                && receipt.persistence()
                    == design.inherent.reform.storage.OwnedFile.Persistence.SAVED
                && receipt.recoveryPoint().orElseThrow().originalHash().equals(sha(confirmedText)));
        checkRestoreLink(receipt);
        check(
            "historical restore withdraws current editing on the original owner " + index,
            source().settings().status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE
                && ((design.inherent.reform.operation.DocumentActions<?>) actionsIdentity)
                        .view()
                        .availability()
                    == design.inherent.reform.owner.EditorActor.Availability.CLOSED);
        check(
            "historical restore never fabricates a qualified current active value " + index,
            source().settings().active().value().map(v -> v.distance() == 8).orElse(true));
        recoveryObservation = new JsonObject();
        recoveryObservation.addProperty("path", index == 0 ? "generated" : "workflow");
        recoveryObservation.addProperty("selectedPoint", selectedRestore.operationId().toString());
        recoveryObservation.addProperty("restoreOperation", receipt.operationId().toString());
        recoveryObservation.addProperty("beforeText", confirmedText);
        recoveryObservation.addProperty("restoredText", Files.readString(source().path()));
        recoveryObservation.addProperty(
            "backupHash", receipt.recoveryPoint().orElseThrow().originalHash());
        recoveryObservation.addProperty("initialAutomaticHold", initialHold);
        recoveryObservation.addProperty("keyboard", true);
        recoveryObservation.addProperty("narrowWidth", recoveryScreen.width);
        recoveryObservation.addProperty("effectiveScale", client.getWindow().getGuiScale());
        recoveryObservation.addProperty(
            "narration", recoveryScreen.getNarrationMessage().getString());
        client.options.guiScale().set(originalScale);
        NativeClientProbe.resize(client, originalWidth, originalHeight);
        NativeClientProbe.reflow(client);
        next(15);
      }
      case 15 -> {
        if (client.getWindow().getScreenWidth() != originalWidth
            || client.getWindow().getScreenHeight() != originalHeight) return false;
        check(
            "recovery stays open on the restored historical source after resize " + index,
            NativeScreens.current(client) == recoveryScreen
                && Files.readString(source().path()).equals(ORIGINAL));
        driver.capture(
            "versioned-" + index + "-restored.png",
            () -> {
              key("escape");
              next(16);
            });
        stage = 99;
      }
      case 16 -> {
        if (NativeScreens.current(client) != readyHost) return false;
        check(
            "recovery Back retains the original host without reviving historical editing " + index,
            Files.readString(source().path()).equals(ORIGINAL)
                && !((design.inherent.reform.operation.DocumentActions<?>) actionsIdentity)
                    .mayInspect());
        if (workflow != null) {
          boolean refused = false;
          try {
            workflow.editor(source().settings().schema().id());
          } catch (design.inherent.reform.owner.PolicyRefusal ended) {
            refused = true;
          }
          check("workflow cannot reopen a retired current-schema editor " + index, refused);
        }
        recoveryObservation.addProperty("sameHostBack", true);
        recoveries.add(recoveryObservation);
        if (workflow != null) {
          workflow.close();
          workflow = null;
        } else NativeScreens.current(client).onClose();
        NativeScreens.open(client, parent);
        if (index == 0) {
          index = 1;
          readyTicks = 0;
          selectedRestore = null;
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
    result.add("recoveries", recoveries.deepCopy());
    result.addProperty("extendedRecovery", true);
    result.addProperty("automaticReopen", automaticReopen);
    result.addProperty("alreadyCurrentText", CURRENT_ORIGINAL);
    result.addProperty(
        "scope",
        "Generated/workflow explicit upgrade, keyboard restore, exact history/hold, real narrow/scaled recovery and same editor; no physical input/spoken audio/GPU claim");
    return result;
  }

  private static String sha(String text) throws Exception {
    return java.util.HexFormat.of()
        .formatHex(
            java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }

  public int tickBudget() {
    return 600;
  }

  public String diagnostic() {
    return "versioned stage="
        + stage
        + "; source="
        + index
        + "; init="
        + source().settings().initialization().toCompletableFuture().isDone()
        + "; lifecycle="
        + source().settings().status().lifecycle()
        + "; currentInit="
        + sources.get(2).settings().initialization().toCompletableFuture().isDone()
        + "; report="
        + source().settings().status().report();
  }

  public void close() {
    client.options.guiScale().set(originalScale);
    NativeClientProbe.resize(client, originalWidth, originalHeight);
    NativeClientProbe.reflow(client);
    if (workflow != null) workflow.close();
    NativeScreens.open(client, parent);
  }
}
