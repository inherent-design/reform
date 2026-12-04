package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.ApplicationEffects;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.FileOwner;
import design.inherent.reform.presentation.DestinationId;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Real malformed owned JSON, explicit Retry, external repair, and one retained workflow editor. */
final class PlatformWorkflowRecoveryChecks implements PlatformFormProbe.Scene {
  private static final DocumentId ROUTE =
      DocumentId.parse("reform_platform_example:workflow_recovery");
  private static final DocumentId ABSENT = DocumentId.parse("reform_platform_example:no_recovery");
  private static final FieldPath LABEL = FieldPath.ROOT.field("label");
  private static final String BROKEN = "{\n";
  private static final String REPAIRED = "{\"distance\":7,\"label\":\"Repaired\"}\n";
  private static ClientFileSettings<PlatformData.Values> settings;
  private static Path path;

  static void register(ClientRegistration registration) {
    path =
        registration
            .configurationDirectory()
            .resolve("reform_platform_example/workflow_recovery.json");
    try {
      Files.createDirectories(path.getParent());
      Files.writeString(path, BROKEN);
    } catch (java.io.IOException failure) {
      throw new IllegalStateException("Could not prepare owned malformed-source control", failure);
    }
    settings =
        ClientFileSettings.stagedFile(
            registration,
            new JsonStore<>(
                PlatformData.definition("workflow_recovery"),
                new OwnedFile(
                    StorageBinding.relative(
                        registration.configurationDirectory(),
                        "reform_platform_example",
                        "workflow_recovery.json"),
                    262144),
                JsonStore.Format.EXISTING_BARE,
                new JsonLimits(262144, 64, 16384, 32768, 128, 4096),
                DraftLimits.CONFIGURATION),
            FileOwner.Initialization.CREATE_DEFAULTS,
            ApplicationEffects.root(
                ApplicationEffects.Timing.GAME_RESTART,
                "Actual saved input; no application is performed by recovery."));
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "WORKFLOW_RECOVERY", PlatformWorkflowRecoveryChecks::new);
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private ClientEditingWorkflow workflow;
  private ClientEditor<?> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private CompletableFuture<?> retry;
  private int stage;
  private boolean complete;

  private PlatformWorkflowRecoveryChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean actual) {
    if (!actual) throw new AssertionError(name);
    checks.add(name);
  }

  private Button retryButton() {
    return widgets(workflow.screen()).stream()
        .filter(Button.class::isInstance)
        .map(Button.class::cast)
        .filter(w -> w.getMessage().getString().equals("Retry") && w.active && w.visible)
        .findFirst()
        .orElseThrow(() -> new AssertionError("Unavailable document has no admitted Retry"));
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (!settings.initialization().toCompletableFuture().isDone()) return false;
        check(
            "actual malformed source is unavailable without defaults or application",
            settings.status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE
                && settings.status().report().issues().stream()
                    .anyMatch(i -> i.code().equals("json.syntax"))
                && settings.runtime().isEmpty()
                && Files.readString(path).equals(BROKEN));
        var absent =
            ClientForm.of(
                ABSENT,
                Component.literal("Unavailable source"),
                () ->
                    new ClientForm.Availability(
                        false, false, Component.literal("Source not installed")),
                ignored -> {
                  throw new AssertionError("Unavailable source opener entered");
                },
                Optional.empty());
        var original = settings.form(Component.literal("Broken preferences"));
        var constantCaption =
            ClientForm.of(
                original.document(),
                original.title(),
                () -> {
                  var availability = original.availability();
                  return new ClientForm.Availability(
                      availability.ready(),
                      availability.canRetry(),
                      Component.literal("Settings unavailable"));
                },
                parent -> settings.screen(parent, original.title()),
                Optional.of(original::retry));
        workflow =
            ClientEditingWorkflow.open(
                parent, Component.literal("Workflow recovery"), List.of(constantCaption, absent));
        NativeScreens.open(client, workflow.screen());
        var field = workflow.navigation().open(new ClientDestination.Field(ROUTE, LABEL));
        check(
            "unavailable field reveal refuses without inventing a field or editor",
            field.result().orElseThrow().outcome() == NavigationAttempt.Outcome.UNAVAILABLE
                && workflow.navigation().current().orElseThrow() instanceof ClientDestination.Home
                && workflow.documents().stream()
                    .noneMatch(ClientEditingWorkflow.DocumentState::opened));
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(ROUTE))
                .completion()
                .toCompletableFuture();
        stage = 1;
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        check(
            "document reveal keeps unavailable outcome and original diagnostics",
            navigation.join().outcome() == NavigationAttempt.Outcome.UNAVAILABLE
                && !navigation.join().report().valid());
        check(
            "unavailable whole document mounts recovery in the same workflow without an editor",
            workflow
                    .navigation()
                    .current()
                    .orElseThrow()
                    .equals(new ClientDestination.Placement(new DestinationId(ROUTE)))
                && workflow.documents().stream()
                    .noneMatch(ClientEditingWorkflow.DocumentState::opened));
        click(workflow.screen(), retryButton());
        retry = settings.initialization().toCompletableFuture();
        stage = 2;
      }
      case 2 -> {
        if (!retry.isDone()) return false;
        check(
            "explicit Retry on unchanged malformed data retains source and unavailable state",
            settings.status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE
                && Files.readString(path).equals(BROKEN)
                && settings.runtime().isEmpty()
                && workflow.documents().stream()
                    .noneMatch(ClientEditingWorkflow.DocumentState::opened));
        retryButton();
        driver.capture("workflow-recovery-failed.png", () -> stage = 3);
        stage = 99;
      }
      case 3 -> {
        Files.writeString(path, REPAIRED); // Explicit external repair of this test-owned source.
        click(workflow.screen(), retryButton());
        retry = settings.initialization().toCompletableFuture();
        stage = 4;
      }
      case 4 -> {
        if (!retry.isDone()
            || settings.status().lifecycle() != ClientFileSettings.Lifecycle.READY
            || workflow.documents().stream().noneMatch(ClientEditingWorkflow.DocumentState::opened))
          return false;
        editor = workflow.editor(ROUTE);
        if (editor.busy() || editor.view().snapshot().isEmpty()) return false;
        check(
            "repair opens one actual retained editor in the original workflow",
            NativeScreens.current(client) == workflow.screen()
                && workflow.editor(ROUTE) == editor
                && workflow.documents().stream()
                        .filter(ClientEditingWorkflow.DocumentState::opened)
                        .count()
                    == 1
                && settings.runtime().isEmpty()
                && Files.readString(path).equals(REPAIRED));
        check(
            "confirmed recovery removes the obsolete malformed-source navigation notice",
            !workflow.screen().getNarrationMessage().getString().contains("Malformed JSON"));
        var input = (EditBox) editor.form().fieldControl(LABEL).orElseThrow();
        replace(workflow.screen(), input, "Saved recovery");
        check(
            "recovered native input edits the original draft without writing the source",
            editor.dirty() && Files.readString(path).equals(REPAIRED));
        stage = 40;
      }
      case 40 -> {
        if (!editor.canSubmit()) return false;
        check(
            "save waits for complete accepted native input",
            ((design.inherent.reform.edit.DraftNode.Scalar)
                    editor.view().snapshot().orElseThrow().draft().at(LABEL))
                .raw()
                .equals("Saved recovery"));
        var action = ownerAction(workflow.screen(), "Save settings");
        click(actionHost(workflow.screen()), action);
        stage = 5;
      }
      case 5 -> {
        if (editor.busy() || editor.dirty() || editor.view().lastReceipt().isEmpty()) return false;
        var receipt = editor.view().lastReceipt().orElseThrow();
        check(
            "only explicit Save persists recovery and preserves separate staged application",
            receipt.persistence() == CommitReceipt.Persistence.SAVED
                && receipt.application() == CommitReceipt.Application.STAGED
                && Files.readString(path).contains("Saved recovery")
                && settings.runtime().isEmpty());
        driver.capture("workflow-recovery-ready.png", () -> stage = 6);
        stage = 99;
      }
      case 6 -> {
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(ABSENT))
                .completion()
                .toCompletableFuture();
        stage = 7;
      }
      case 7 -> {
        if (!navigation.isDone()) return false;
        check(
            "unavailable non-retryable document remains diagnostic and never opens a source",
            navigation.join().outcome() == NavigationAttempt.Outcome.UNAVAILABLE
                && workflow.documents().stream()
                        .filter(ClientEditingWorkflow.DocumentState::opened)
                        .count()
                    == 1
                && widgets(workflow.screen()).stream()
                    .noneMatch(
                        w ->
                            w instanceof Button
                                && w.getMessage().getString().equals("Retry")
                                && w.active));
        workflow.close();
        NativeScreens.open(client, parent);
        check(
            "retirement closes the recovered editor and prevents workflow reuse",
            !workflow.isOpen() && !editor.isOpen());
        check(
            "closed workflow navigation stays closed",
            workflow
                    .navigation()
                    .open(new ClientDestination.Document(ROUTE))
                    .result()
                    .orElseThrow()
                    .outcome()
                == NavigationAttempt.Outcome.CLOSED);
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", complete ? "PASS" : "RUNNING");
    report.addProperty("stage", stage);
    report.add("checks", checks);
    report.addProperty(
        "scope",
        "Actual owned malformed JSON, explicit failed Retry, test-owned external repair, same workflow/editor, native edit/Save/STAGED and closed guard; no consumer domain effects or OS input claim.");
    return report;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
