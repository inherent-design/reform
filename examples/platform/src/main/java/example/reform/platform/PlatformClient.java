package example.reform.platform;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.minecraft.client.ClientFileSettings;
import design.inherent.reform.minecraft.client.ClientRegistration;
import design.inherent.reform.minecraft.client.NativeScreens;
import design.inherent.reform.minecraft.client.SettingsScreen;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.CommitReceipt;
import design.inherent.reform.owner.EditorActor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Actual native form, focus, Unicode dispatch, shared commit and screenshot on each target. */
public final class PlatformClient {
  private static final JsonObject report = new JsonObject();
  private static final List<String> passed = new ArrayList<>();
  private static final FieldPath LABEL = FieldPath.ROOT.field("label");
  private static ClientFileSettings<PlatformData.Values> settings;
  private static SettingsScreen<?> form;
  private static CompletableFuture<?> pending;
  private static int ticks, stage, visibleTicks;
  private static boolean reopen,
      finished,
      worldScenario,
      recipeScenario,
      recipeLinksScenario,
      nativeRecipeScenario,
      commandScenario,
      authoringScenario,
      workspaceScenario,
      workflowScenario,
      chooserScenario,
      initializationFailure;
  private static ClientRegistration clientRegistration;
  private static java.util.function.Function<Screen, Screen> nativeMenu;
  private static String nativeMenuVersion;
  private static String isolatedScene;
  private static int reportedStage = -1;
  private static PlatformNativeItemShutdownChecks nativeItemShutdown;

  private static java.util.Map<String, String> recipeViewers = java.util.Map.of();

  public static void nativeRecipeViewers(java.util.Map<String, String> actual) {
    recipeViewers = java.util.Map.copyOf(actual);
  }

  static java.util.Map<String, String> recipeViewers() {
    return recipeViewers;
  }

  public static void nativeMenu(
      String version, java.util.function.Function<Screen, Screen> factory) {
    nativeMenuVersion = java.util.Objects.requireNonNull(version);
    nativeMenu = java.util.Objects.requireNonNull(factory);
  }

  private static java.util.function.Supplier<java.util.concurrent.CompletionStage<JsonObject>>
      extra = () -> CompletableFuture.completedStage(new JsonObject());

  public static void extraChecks(
      java.util.function.Supplier<java.util.concurrent.CompletionStage<JsonObject>> checks) {
    extra = java.util.Objects.requireNonNull(checks);
  }

  public static void register(ClientRegistration registration, String game, String loader) {
    try {
      clientRegistration = registration;
      var input =
          JsonParser.parseString(Files.readString(Path.of("platform-input.json")))
              .getAsJsonObject();
      reopen = input.get("reopen").getAsBoolean();
      worldScenario = input.has("worldClient") && input.get("worldClient").getAsBoolean();
      nativeRecipeScenario =
          input.has("nativeRecipeClient") && input.get("nativeRecipeClient").getAsBoolean();
      recipeLinksScenario =
          input.has("recipeLinksClient") && input.get("recipeLinksClient").getAsBoolean();
      recipeScenario = input.has("recipeClient") && input.get("recipeClient").getAsBoolean();
      commandScenario = input.has("commandClient") && input.get("commandClient").getAsBoolean();
      authoringScenario =
          input.has("authoringClient") && input.get("authoringClient").getAsBoolean();
      workspaceScenario =
          input.has("workspaceClient") && input.get("workspaceClient").getAsBoolean();
      workflowScenario = input.has("workflowClient") && input.get("workflowClient").getAsBoolean();
      chooserScenario = input.has("chooserClient") && input.get("chooserClient").getAsBoolean();
      initializationFailure =
          input.has("initializationFailure") && input.get("initializationFailure").getAsBoolean();
      isolatedScene =
          input.has("isolatedScene") && !input.get("isolatedScene").isJsonNull()
              ? input.get("isolatedScene").getAsString()
              : null;
      boolean expectedMenu = input.has("modMenu") && input.get("modMenu").getAsBoolean();
      check(
          "optional native Mod Menu has the selected presence",
          expectedMenu == (nativeMenu != null));
      var viewerFacts = new JsonObject();
      recipeViewers.forEach(viewerFacts::addProperty);
      report.add("recipeViewers", viewerFacts);
      report.addProperty("modMenuPresent", nativeMenu != null);
      if (nativeMenu != null) report.addProperty("modMenuVersion", nativeMenuVersion);
      report.addProperty("status", "RUNNING");
      report.addProperty("java", Runtime.version().toString());
      report.addProperty("javaVendor", System.getProperty("java.vendor"));
      report.addProperty("minecraft", game);
      report.addProperty("loader", loader);
      report.addProperty("librarySha256", input.get("librarySha256").getAsString());
      report.add("runtimeArtifacts", NativeRuntimeArtifacts.read());
      report.addProperty(
          "loadedLibrary",
          SettingsScreen.class.getProtectionDomain().getCodeSource().getLocation().toString());
      check(
          "native client loads a packaged library",
          report.get("loadedLibrary").getAsString().contains(".jar"));
      if (Minecraft.getInstance() == null) {
        boolean refused = false;
        try {
          registration.onTick(() -> {});
        } catch (IllegalStateException expected) {
          refused = true;
        }
        check("pre-client runtime callback gives a deliberate lifecycle refusal", refused);
      }
      settings = ClientFileSettings.clientJson(registration, PlatformData.definition("client"));
      if ("segmented".equals(isolatedScene)) PlatformSegmentedChecks.register(registration);
      if ("popup-hosts".equals(isolatedScene)) PlatformPopupChecks.register(registration);
      if ("composed-previews".equals(isolatedScene))
        PlatformComposedPreviewChecks.register(registration);
      if ("recursive-mapped".equals(isolatedScene))
        PlatformRecursiveMappedChecks.register(registration);
      if ("structured-fields".equals(isolatedScene))
        PlatformStructuredChecks.register(registration);
      if ("review-feedback".equals(isolatedScene))
        PlatformReviewFeedbackChecks.register(registration);
      if ("custom-json".equals(isolatedScene)
          || "custom-json-owner-close".equals(isolatedScene)
          || "custom-json-save".equals(isolatedScene))
        PlatformCustomJsonChecks.register(registration);
      if ("gestures".equals(isolatedScene) || "gestures-field".equals(isolatedScene))
        PlatformGestureExample.register(registration);
      if ("colors".equals(isolatedScene) || "colors-save".equals(isolatedScene))
        PlatformColorExample.register(registration);
      if ("quantities".equals(isolatedScene)) PlatformNumericExample.register(registration);
      if ("typed-editor".equals(isolatedScene)
          || "typed-section".equals(isolatedScene)
          || "workflow-inspection".equals(isolatedScene)
          || "multiline".equals(isolatedScene)) PlatformTypedEditorExample.register(registration);
      if ("history".equals(isolatedScene) || "history-focus".equals(isolatedScene))
        PlatformHeaderChecks.register(registration);
      if (initializationFailure) PlatformInitializationChecks.register(registration);
      if (authoringScenario) {
        PlatformStructuredChecks.register(registration);
        PlatformNumericExample.register(registration);
        PlatformReferenceExample.register(registration);
        PlatformCollectionExample.register(registration);
        PlatformDependencyExample.register(registration);
        PlatformImportExample.register(registration);
        PlatformConflictExample.register(registration);
        PlatformCatalogExample.register(registration);
        PlatformWorkflowExample.register(registration);
        PlatformReviewCommands.register(registration);
      }
      if (workspaceScenario
          || workflowScenario
          || recipeLinksScenario
          || nativeRecipeScenario
          || "operations".equals(isolatedScene)
          || "root-batch".equals(isolatedScene)
          || "batches".equals(isolatedScene)
          || "controls".equals(isolatedScene)
          || "clip-controls".equals(isolatedScene)
          || "captions".equals(isolatedScene)
          || "entries".equals(isolatedScene)
          || "setting-facts".equals(isolatedScene)
          || "components".equals(isolatedScene)
          || "unavailable".equals(isolatedScene)
          || "queued-status".equals(isolatedScene)
          || "flow-disclosure".equals(isolatedScene)
          || "withdrawals".equals(isolatedScene)
          || "errors".equals(isolatedScene)
          || "loading".equals(isolatedScene)
          || "caller-browser".equals(isolatedScene)
          || "caller-graphics".equals(isolatedScene)
          || "subject-proposals".equals(isolatedScene))
        PlatformWorkflowExample.register(registration);
      if ("pickers".equals(isolatedScene)
          || "queries".equals(isolatedScene)
          || "clip-overlays".equals(isolatedScene)
          || "clip-completion".equals(isolatedScene)) PlatformPickerChecks.register(registration);
      if ("auditions".equals(isolatedScene)
          || "previews".equals(isolatedScene)
          || "preview-cancel".equals(isolatedScene)
          || "preview-keyboard".equals(isolatedScene)
          || "caller-browser".equals(isolatedScene)
          || "caller-graphics".equals(isolatedScene)
          || "profile-browser".equals(isolatedScene)
          || "preview-return".equals(isolatedScene)
          || "preview-basis".equals(isolatedScene)
          || "preview-readonly".equals(isolatedScene)
          || "preview-selections".equals(isolatedScene)
          || "preview-layout".equals(isolatedScene)
          || "preview-grid".equals(isolatedScene)
          || "preview-section".equals(isolatedScene)
          || "preview-close".equals(isolatedScene)
          || "clip-previews".equals(isolatedScene)
          || "clip-previews-caller".equals(isolatedScene))
        PlatformAuditionChecks.register(registration);
      if ("captions".equals(isolatedScene)) PlatformChoiceCaptionChecks.register(registration);
      if ("field-text".equals(isolatedScene)) PlatformFieldTextChecks.register(registration);
      if ("field-disclosure".equals(isolatedScene)) PlatformReferenceExample.register(registration);
      if ("entries".equals(isolatedScene)) PlatformEntryPresentationChecks.register(registration);
      if ("setting-facts".equals(isolatedScene)) PlatformSettingFactsChecks.register(registration);
      if ("workflow-recovery".equals(isolatedScene))
        PlatformWorkflowRecoveryChecks.register(registration);
      if ("versioned-settings".equals(isolatedScene))
        PlatformVersionedSettingsChecks.register(registration);
      if ("references".equals(isolatedScene)) {
        PlatformTaskChecks.register(registration);
        PlatformReferenceExample.register(registration);
      }
      if ("root-batch".equals(isolatedScene)) PlatformWorkspaceChecks.register(registration);
      if (workspaceScenario) {
        PlatformWorkspaceChecks.register(registration);
        PlatformTaskChecks.register(registration);
        PlatformReferenceExample.register(registration);
      }
      if (chooserScenario) PlatformImportExample.register(registration);
      if (recipeScenario) PlatformWorldDefaultsExample.register(registration);
      if (commandScenario) {
        PlatformClientCommandChecks.register(registration);
        PlatformHeldClientChecks.register(registration);
      }
      PlatformWorldChecks.register(registration, settings);
      settings.registerMenu(Component.literal("Platform settings"));
      registration.onSetup(() -> registration.onTick(PlatformClient::tick));
    } catch (Exception | AssertionError failure) {
      fail(failure);
    }
  }

  private static void tick() {
    var client = Minecraft.getInstance();
    if (finished) return;
    try {
      if (stage != reportedStage) {
        reportedStage = stage;
        System.out.println("REFORM_PLATFORM_STAGE " + stage + " isolated=" + isolatedScene);
      }
      if (Files.exists(Path.of("platform-cancel"))) {
        throw new AssertionError("Desktop fixture cancelled");
      }
      if (++ticks > (worldScenario ? 6000 : chooserScenario ? 7200 : 1800))
        throw new AssertionError("Client fixture exceeded its tick budget");
      if (settings.status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE)
        throw new AssertionError(settings.status().report().toString());
      var current = NativeScreens.current(client);
      switch (stage) {
        case 0 -> {
          if (!(current instanceof TitleScreen)
              || !NativeClientProbe.ready(client)
              || settings.status().lifecycle() != ClientFileSettings.Lifecycle.READY) return;
          check(
              "native client factory initialization is complete",
              settings.status().initializationReceipt().isPresent());
          check(
              "actual saved/default client value is retained",
              settings
                  .runtime()
                  .orElseThrow()
                  .view()
                  .value()
                  .orElseThrow()
                  .label()
                  .equals(reopen ? "platformé" : "platform"));
          var opened =
              nativeMenu == null
                  ? settings.screen(null, Component.literal("Platform settings"))
                  : nativeMenu.apply(current);
          check(
              "native menu resolves the actual consumer form", opened instanceof SettingsScreen<?>);
          NativeScreens.open(client, opened);
          stage++;
        }
        case 1 -> {
          if (!(current instanceof SettingsScreen<?> screen)
              || screen.editorView().availability() != EditorActor.Availability.READY
              || screen.editorView().snapshot().isEmpty()) return;
          form = screen;
          if (++visibleTicks < 16) return;
          try {
            design.inherent.reform.minecraft.client.ClientEditor.retain(form);
            throw new AssertionError("An active form transferred its editor ownership");
          } catch (IllegalStateException expected) {
            check("active native form refuses editor ownership transfer", true);
          }
          var control = form.fieldControl(LABEL).orElseThrow();
          check("rendered label uses the actual native EditBox", control instanceof EditBox);
          check("native form can focus and reveal its label", form.focusField(LABEL));
          if (!reopen) {
            var box = (EditBox) control;
            box.moveCursorToEnd(false);
            check(
                "actual native Unicode event is consumed", NativeClientProbe.character(form, 'é'));
          }
          stage++;
        }
        case 2 -> {
          if (form.editorView().snapshot().isEmpty()) return;
          var value =
              (DraftNode.Scalar) form.editorView().snapshot().orElseThrow().draft().at(LABEL);
          if (!value.raw().equals("platformé")) return;
          check("native input reaches the typed shared draft", value.raw().equals("platformé"));
          check(
              "native edit does not implicitly publish/save",
              settings
                  .runtime()
                  .orElseThrow()
                  .view()
                  .value()
                  .orElseThrow()
                  .label()
                  .equals(reopen ? "platformé" : "platform"));
          pending =
              DocumentActions.result(form.editingActions().commit(EntryPoint.GUI))
                  .toCompletableFuture();
          stage++;
        }
        case 3 -> {
          if (!pending.isDone()) return;
          var result = (EditorActor.Commit<?>) pending.join();
          check("native form commit has a concrete receipt", result.receipt().isPresent());
          check(
              "native form commit has the exact persistence outcome",
              result.receipt().orElseThrow().persistence()
                  == (reopen
                      ? CommitReceipt.Persistence.UNCHANGED
                      : CommitReceipt.Persistence.SAVED));
          check(
              "native form persistence and runtime agree",
              settings
                  .runtime()
                  .orElseThrow()
                  .view()
                  .value()
                  .orElseThrow()
                  .label()
                  .equals("platformé"));
          visibleTicks = 0;
          stage++;
        }
        case 4 -> {
          if (++visibleTicks < 16) return;
          check("native form retains real pixel geometry", form.width > 0 && form.height > 0);
          report.addProperty("formWidth", form.width);
          report.addProperty("formHeight", form.height);
          var widget = form.fieldControl(LABEL).orElseThrow();
          var rectangle = new JsonObject();
          rectangle.addProperty("x", widget.getX());
          rectangle.addProperty("y", widget.getY());
          rectangle.addProperty("width", widget.getWidth());
          rectangle.addProperty("height", widget.getHeight());
          report.add("labelBounds", rectangle);
          pending = NativeClientProbe.capture(client, Path.of("platform-form.png"));
          stage++;
        }
        case 5 -> {
          if (!pending.isDone()) return;
          pending.join();
          check(
              "native framebuffer screenshot completed",
              Files.size(Path.of("platform-form.png")) > 0);
          int pixels = labelPixels(Path.of("platform-form.png"));
          report.addProperty("visibleLabelPixels", pixels);
          check("native label glyphs are visibly drawn inside the field", pixels >= 20);
          pending = extra.get().toCompletableFuture();
          stage++;
        }
        case 6 -> {
          if (!pending.isDone()) return;
          report.add("nativeOwner", (JsonObject) pending.join());
          if (initializationFailure)
            report.add("initializationFailure", PlatformInitializationChecks.report());
          form.onClose();
          check(
              "baseline form closes before another independent editor opens",
              NativeScreens.current(client) != form
                  && form.editorView().availability() == EditorActor.Availability.CLOSED);
          pending = PlatformKeyChecks.run(reopen).toCompletableFuture();
          stage++;
        }
        case 7 -> {
          if (!pending.isDone()) return;
          report.add("nativeKeys", (JsonObject) pending.join());
          if ("preview-section".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runSection(clientRegistration).toCompletableFuture();
            stage = 45;
            return;
          }
          if ("preview-grid".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runGrid(clientRegistration).toCompletableFuture();
            stage = 44;
            return;
          }
          if ("preview-layout".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runLayout(clientRegistration).toCompletableFuture();
            stage = 43;
            return;
          }
          if ("preview-selections".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runSelections(clientRegistration)
                    .toCompletableFuture();
            stage = 42;
            return;
          }
          if ("scoped-themes".equals(isolatedScene)) {
            pending = PlatformScopedThemeChecks.run(clientRegistration).toCompletableFuture();
            stage = 63;
            return;
          }
          if ("padding".equals(isolatedScene)) {
            pending = PlatformPaddingChecks.run(clientRegistration).toCompletableFuture();
            stage = 64;
            return;
          }
          if ("background".equals(isolatedScene)) {
            pending =
                PlatformPaddingChecks.runBackgrounds(clientRegistration).toCompletableFuture();
            stage = 65;
            return;
          }
          if ("child-geometry".equals(isolatedScene)) {
            pending = PlatformPaddingChecks.runGeometry(clientRegistration).toCompletableFuture();
            stage = 66;
            return;
          }
          if ("clip-previews-caller".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runClip(clientRegistration, true)
                    .toCompletableFuture();
            stage = 73;
            return;
          }
          if ("clip-previews".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runClip(clientRegistration).toCompletableFuture();
            stage = 72;
            return;
          }
          if ("preview-close".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runEditorClose(clientRegistration)
                    .toCompletableFuture();
            stage = 67;
            return;
          }
          if ("clip-completion".equals(isolatedScene)) {
            pending =
                PlatformClipOverlayChecks.runCompletion(clientRegistration).toCompletableFuture();
            stage = 71;
            return;
          }
          if ("clip-overlays".equals(isolatedScene)) {
            pending = PlatformClipOverlayChecks.run(clientRegistration).toCompletableFuture();
            stage = 70;
            return;
          }
          if ("clip-controls".equals(isolatedScene)) {
            pending = PlatformClipControlChecks.run(clientRegistration).toCompletableFuture();
            stage = 69;
            return;
          }
          if ("clipping".equals(isolatedScene)) {
            pending = PlatformClipChecks.run(clientRegistration).toCompletableFuture();
            stage = 68;
            return;
          }
          if ("caller-browser".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runCallerBrowser(clientRegistration)
                    .toCompletableFuture();
            stage = 62;
            return;
          }
          if ("viewport-navigation".equals(isolatedScene)) {
            pending = PlatformViewportChecks.run(clientRegistration).toCompletableFuture();
            stage = 90;
            return;
          }
          if ("composed-previews".equals(isolatedScene)) {
            pending = PlatformComposedPreviewChecks.run(clientRegistration).toCompletableFuture();
            stage = 92;
            return;
          }
          if ("popup-hosts".equals(isolatedScene)) {
            pending = PlatformPopupChecks.run(clientRegistration).toCompletableFuture();
            stage = 91;
            return;
          }
          if ("caller-graphics".equals(isolatedScene)) {
            pending = PlatformCallerGraphicsChecks.run(clientRegistration).toCompletableFuture();
            stage = 61;
            return;
          }
          if ("profile-browser".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runBrowser(clientRegistration).toCompletableFuture();
            stage = 60;
            return;
          }
          if ("preview-readonly".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runReadOnly(clientRegistration).toCompletableFuture();
            stage = 41;
            return;
          }
          if ("preview-return".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runReturn(clientRegistration).toCompletableFuture();
            stage = 41;
            return;
          }
          if ("preview-basis".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runBasis(clientRegistration).toCompletableFuture();
            stage = 41;
            return;
          }
          if ("previews".equals(isolatedScene)) {
            pending = PlatformSubjectPreviewChecks.run(clientRegistration).toCompletableFuture();
            stage = 40;
            return;
          }
          if ("preview-keyboard".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runKeyboard(clientRegistration).toCompletableFuture();
            stage = 40;
            return;
          }
          if ("preview-cancel".equals(isolatedScene)) {
            pending =
                PlatformSubjectPreviewChecks.runCancellation(clientRegistration)
                    .toCompletableFuture();
            stage = 40;
            return;
          }
          if ("auditions".equals(isolatedScene)) {
            pending = PlatformAuditionChecks.run(clientRegistration).toCompletableFuture();
            stage = 39;
            return;
          }
          if ("unavailable".equals(isolatedScene)) {
            pending = PlatformUnavailableChecks.run(clientRegistration).toCompletableFuture();
            stage = 59;
            return;
          }
          if ("queued-status".equals(isolatedScene)) {
            pending = PlatformQueuedStatusChecks.run(clientRegistration).toCompletableFuture();
            stage = 58;
            return;
          }
          if ("flow-disclosure".equals(isolatedScene)) {
            pending = PlatformFlowDisclosureChecks.run(clientRegistration).toCompletableFuture();
            stage = 57;
            return;
          }
          if ("field-text".equals(isolatedScene)) {
            pending = PlatformFieldTextChecks.run(clientRegistration).toCompletableFuture();
            stage = 56;
            return;
          }
          if ("field-disclosure".equals(isolatedScene)) {
            pending = PlatformFieldDisclosureChecks.run(clientRegistration).toCompletableFuture();
            stage = 74;
            return;
          }
          if ("withdrawals".equals(isolatedScene)) {
            pending = PlatformReadWithdrawalChecks.run(clientRegistration).toCompletableFuture();
            stage = 55;
            return;
          }
          if ("queries".equals(isolatedScene)) {
            pending = PlatformPickerChecks.runQuery(clientRegistration).toCompletableFuture();
            stage = 54;
            return;
          }
          if ("history".equals(isolatedScene) || "history-focus".equals(isolatedScene)) {
            pending =
                ("history-focus".equals(isolatedScene)
                        ? PlatformHeaderChecks.runFocus(clientRegistration)
                        : PlatformHeaderChecks.run(clientRegistration))
                    .toCompletableFuture();
            stage = 85;
            return;
          }
          if ("pickers".equals(isolatedScene)) {
            pending = PlatformPickerChecks.run(clientRegistration).toCompletableFuture();
            stage = 38;
            return;
          }
          if ("browser".equals(isolatedScene)) {
            pending = PlatformBrowserChecks.run(clientRegistration).toCompletableFuture();
            stage = 48;
            return;
          }
          if ("workflow-inspection".equals(isolatedScene)) {
            pending =
                PlatformTypedEditorChecks.runInspection(clientRegistration).toCompletableFuture();
            stage = 89;
            return;
          }
          if ("inspection".equals(isolatedScene)) {
            pending = PlatformInspectionChecks.run(clientRegistration).toCompletableFuture();
            stage = 88;
            return;
          }
          if ("review-feedback".equals(isolatedScene)) {
            pending = PlatformReviewFeedbackChecks.run(clientRegistration).toCompletableFuture();
            stage = 162;
            return;
          }
          if ("loading".equals(isolatedScene)) {
            pending = PlatformLoadingChecks.run(clientRegistration).toCompletableFuture();
            stage = 47;
            return;
          }
          if ("errors".equals(isolatedScene)) {
            pending = PlatformErrorBoundaryChecks.run(clientRegistration).toCompletableFuture();
            stage = 46;
            return;
          }
          if ("components".equals(isolatedScene)) {
            pending = PlatformComponentChecks.run(clientRegistration).toCompletableFuture();
            stage = 37;
            return;
          }
          if ("caller-gestures".equals(isolatedScene)) {
            pending = PlatformCallerGestureChecks.run(clientRegistration).toCompletableFuture();
            stage = 152;
            return;
          }
          if ("time-transport".equals(isolatedScene)) {
            pending = PlatformTimeTransportChecks.run(clientRegistration).toCompletableFuture();
            stage = 160;
            return;
          }
          if ("time-lane-window".equals(isolatedScene)) {
            pending = PlatformTimeLaneChecks.runWindow(clientRegistration).toCompletableFuture();
            stage = 160;
            return;
          }
          if ("time-lane-overlap".equals(isolatedScene)) {
            pending = PlatformTimeLaneChecks.runPicker(clientRegistration).toCompletableFuture();
            stage = 160;
            return;
          }
          if ("time-lane-point-entry".equals(isolatedScene)) {
            pending =
                PlatformTimeLanePointChecks.runEntry(clientRegistration).toCompletableFuture();
            stage = 161;
            return;
          }
          if ("time-lane-point-paint".equals(isolatedScene)) {
            pending =
                PlatformTimeLanePointChecks.runPaint(clientRegistration).toCompletableFuture();
            stage = 161;
            return;
          }
          if ("time-lane-point-reflow".equals(isolatedScene)) {
            pending =
                PlatformTimeLanePointChecks.runReflow(clientRegistration).toCompletableFuture();
            stage = 161;
            return;
          }
          if ("time-lane-points".equals(isolatedScene)) {
            pending = PlatformTimeLanePointChecks.run(clientRegistration).toCompletableFuture();
            stage = 161;
            return;
          }
          if ("time-lane".equals(isolatedScene)) {
            pending = PlatformTimeLaneChecks.run(clientRegistration).toCompletableFuture();
            stage = 160;
            return;
          }
          if ("owner-gestures".equals(isolatedScene)) {
            pending = PlatformOwnerGestureChecks.run(clientRegistration).toCompletableFuture();
            stage = 157;
            return;
          }
          if ("gestures-field".equals(isolatedScene)) {
            pending = PlatformGestureChecks.runField(clientRegistration).toCompletableFuture();
            stage = 151;
            return;
          }
          if ("gestures".equals(isolatedScene)) {
            pending = PlatformGestureChecks.run(clientRegistration).toCompletableFuture();
            stage = 150;
            return;
          }
          if ("quantities".equals(isolatedScene)) {
            pending = PlatformQuantityHistoryChecks.run(clientRegistration).toCompletableFuture();
            stage = 155;
            return;
          }
          if ("colors-save".equals(isolatedScene)) {
            pending =
                PlatformColorPersistenceChecks.run(clientRegistration, reopen)
                    .toCompletableFuture();
            stage = 156;
            return;
          }
          if ("colors".equals(isolatedScene)) {
            pending = PlatformColorChecks.run(clientRegistration).toCompletableFuture();
            stage = 154;
            return;
          }
          if ("multiline".equals(isolatedScene)) {
            pending = PlatformMultilineChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 153;
            return;
          }
          if ("custom-json".equals(isolatedScene)
              || "custom-json-owner-close".equals(isolatedScene)) {
            pending =
                PlatformCustomJsonChecks.run(
                        clientRegistration, "custom-json-owner-close".equals(isolatedScene))
                    .toCompletableFuture();
            stage = 158;
            return;
          }
          if ("custom-json-save".equals(isolatedScene)) {
            pending =
                PlatformCustomJsonChecks.runSaved(clientRegistration, reopen).toCompletableFuture();
            stage = 158;
            return;
          }
          if ("recursive-mapped".equals(isolatedScene)) {
            pending = PlatformRecursiveMappedChecks.run(clientRegistration).toCompletableFuture();
            stage = 158;
            return;
          }
          if ("structured-fields".equals(isolatedScene)) {
            if (!PlatformStructuredChecks.readyToOpen()) return;
            pending =
                PlatformStructuredChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 159;
            return;
          }
          if ("typed-editor".equals(isolatedScene) || "typed-section".equals(isolatedScene)) {
            pending =
                PlatformTypedEditorChecks.run(
                        clientRegistration, "typed-section".equals(isolatedScene))
                    .toCompletableFuture();
            stage = 87;
            return;
          }
          if ("root-batch".equals(isolatedScene)) {
            pending = PlatformRootBatchChecks.run(clientRegistration).toCompletableFuture();
            stage = 86;
            return;
          }
          if ("batches".equals(isolatedScene)) {
            pending = PlatformBatchFailureChecks.run(clientRegistration).toCompletableFuture();
            stage = 36;
            return;
          }
          if ("author-starter".equals(isolatedScene)) {
            pending = PlatformAuthorStarterChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("segmented".equals(isolatedScene)) {
            pending = PlatformSegmentedChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("subject-catalogue".equals(isolatedScene)) {
            pending = PlatformSubjectCatalogueChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("subject-proposals".equals(isolatedScene)) {
            pending = PlatformSubjectProposalChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("managed-hosts".equals(isolatedScene)) {
            pending = PlatformManagedHostChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("versioned-settings".equals(isolatedScene)) {
            pending = PlatformVersionedSettingsChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("workflow-recovery".equals(isolatedScene)) {
            pending = PlatformWorkflowRecoveryChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("setting-facts".equals(isolatedScene)) {
            pending =
                PlatformSettingFactsChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("entries".equals(isolatedScene)) {
            pending = PlatformEntryPresentationChecks.run(clientRegistration).toCompletableFuture();
            stage = 35;
            return;
          }
          if ("references".equals(isolatedScene)) {
            pending =
                PlatformReferencePresentationChecks.run(clientRegistration).toCompletableFuture();
            stage = 34;
            return;
          }
          if ("captions".equals(isolatedScene)) {
            pending = PlatformChoiceCaptionChecks.run(clientRegistration).toCompletableFuture();
            stage = 33;
            return;
          }
          if ("controls".equals(isolatedScene)) {
            pending = PlatformControlAdapterChecks.run(clientRegistration).toCompletableFuture();
            stage = 32;
            return;
          }
          if ("operations".equals(isolatedScene)) {
            pending =
                PlatformOperationPresentationChecks.run(clientRegistration).toCompletableFuture();
            stage = 31;
            return;
          }
          if (chooserScenario) {
            pending = PlatformChooserChecks.run(clientRegistration).toCompletableFuture();
            stage = 24;
            return;
          }
          if (nativeRecipeScenario) {
            pending = PlatformNativeRecipeChecks.run(clientRegistration).toCompletableFuture();
            stage = 30;
            return;
          }
          if (recipeLinksScenario) {
            pending = PlatformRecipeLinkChecks.run(clientRegistration).toCompletableFuture();
            stage = 28;
            return;
          }
          if (workspaceScenario) {
            pending = PlatformWorkspaceChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 26;
            return;
          }
          if (workflowScenario) {
            pending = PlatformWorkflowChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 27;
            return;
          }
          if (authoringScenario) {
            if (!PlatformStructuredChecks.readyToOpen()) return;
            pending =
                PlatformStructuredChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 10;
            return;
          }
          if (recipeScenario) {
            pending = PlatformRecipeChecks.run(clientRegistration, reopen).toCompletableFuture();
            stage = 9;
            return;
          }
          if (commandScenario) {
            pending =
                PlatformClientCommandChecks.runWorld(clientRegistration).toCompletableFuture();
            stage = 25;
            return;
          }
          if (worldScenario) {
            pending =
                PlatformWorldChecks.run(clientRegistration, settings, reopen).toCompletableFuture();
            stage++;
            return;
          }
          beginShutdown();
        }
        case 8 -> {
          if (!pending.isDone()) return;
          report.add("world", (JsonObject) pending.join());
          beginShutdown();
        }
        case 9 -> {
          if (!pending.isDone()) return;
          report.add("recipe", (JsonObject) pending.join());
          beginShutdown();
        }
        case 25 -> {
          if (!pending.isDone()) return;
          report.add("clientCommands", (JsonObject) pending.join());
          beginShutdown();
        }
        case 10 -> {
          if (!pending.isDone()) return;
          report.add("authoring", (JsonObject) pending.join());
          pending = PlatformNumericChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 11;
        }
        case 11 -> {
          if (!pending.isDone()) return;
          authoringResult("numeric");
          pending = PlatformReferenceChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 12;
        }
        case 12 -> {
          if (!pending.isDone()) return;
          authoringResult("references");
          pending = PlatformCollectionChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 13;
        }
        case 13 -> {
          if (!pending.isDone()) return;
          authoringResult("collections");
          pending = PlatformDependencyChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 14;
        }
        case 14 -> {
          if (!pending.isDone()) return;
          authoringResult("dependencies");
          pending = PlatformImportChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 15;
        }
        case 15 -> {
          if (!pending.isDone()) return;
          authoringResult("imports");
          pending = PlatformConflictChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 16;
        }
        case 16 -> {
          if (!pending.isDone()) return;
          authoringResult("conflicts");
          client.options.guiScale().set(2);
          NativeClientProbe.resize(client, 960, 640);
          NativeClientProbe.reflow(client);
          stage = 17;
        }
        case 17 -> {
          if (NativeScreens.current(client).width < 400) return;
          check(
              "catalog starts from the native title screen",
              NativeScreens.current(client) instanceof TitleScreen);
          pending = PlatformCatalogChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 18;
        }
        case 18 -> {
          if (!pending.isDone()) return;
          authoringResult("catalog");
          pending = PlatformReviewChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 21;
        }
        case 21 -> {
          if (!pending.isDone()) return;
          authoringResult("review");
          pending = PlatformReviewCommands.run(clientRegistration).toCompletableFuture();
          stage = 22;
        }
        case 22 -> {
          if (!pending.isDone()) return;
          authoringResult("reviewCommand");
          client.options.guiScale().set(2);
          NativeClientProbe.resize(client, 960, 640);
          NativeClientProbe.reflow(client);
          stage = 23;
        }
        case 23 -> {
          if (!(NativeScreens.current(client) instanceof TitleScreen)
              || NativeScreens.current(client).width < 400) return;
          pending = PlatformWorkflowChecks.run(clientRegistration, reopen).toCompletableFuture();
          stage = 20;
        }
        case 20 -> {
          if (!pending.isDone()) return;
          authoringResult("workflow");
          beginShutdown();
        }
        case 26 -> {
          if (!pending.isDone()) return;
          var result = (JsonObject) pending.join();
          check(
              "native single-workspace scenario completed",
              result.get("status").getAsString().equals("PASS"));
          report.add("workspace", result);
          beginShutdown();
        }
        case 27 -> {
          if (!pending.isDone()) return;
          var result = (JsonObject) pending.join();
          check(
              "native retained workflow regression completed",
              result.get("status").getAsString().equals("PASS"));
          report.add("workflow", result);
          beginShutdown();
        }
        case 24 -> {
          if (!pending.isDone()) return;
          var result = (JsonObject) pending.join();
          check(
              "actual native file chooser completes",
              result.get("status").getAsString().equals("PASS"));
          report.add("chooser", result);
          beginShutdown();
        }
        case 19 -> {
          if (form.editorView().availability() != EditorActor.Availability.READY
              || form.editorView().snapshot().isEmpty()) return;
          check(
              "a fresh native editor is ready before shutdown",
              NativeScreens.current(client) == form);
          report.addProperty("shutdownEditorReady", true);
          if (workspaceScenario) {
            nativeItemShutdown = new PlatformNativeItemShutdownChecks(report);
            stage = 29;
            return;
          }
          report.addProperty("status", "PASS");
          finished = true;
          client.stop();
        }
        case 28 -> {
          if (!pending.isDone()) return;
          report.add("recipeLinks", (JsonObject) pending.join());
          beginShutdown();
        }
        case 30 -> {
          if (!pending.isDone()) return;
          report.add("nativeRecipes", (JsonObject) pending.join());
          beginShutdown();
        }
        case 35 -> {
          if (!pending.isDone()) return;
          report.add(
              "segmented".equals(isolatedScene)
                  ? "segmented"
                  : "author-starter".equals(isolatedScene)
                      ? "authorStarter"
                      : "subject-proposals".equals(isolatedScene)
                          ? "subjectProposals"
                          : "subject-catalogue".equals(isolatedScene)
                              ? "subjectCatalogue"
                              : "managed-hosts".equals(isolatedScene)
                                  ? "managedHosts"
                                  : "versioned-settings".equals(isolatedScene)
                                      ? "versionedSettings"
                                      : "workflow-recovery".equals(isolatedScene)
                                          ? "workflowRecovery"
                                          : "setting-facts".equals(isolatedScene)
                                              ? "settingFacts"
                                              : "entrySlots",
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 36 -> {
          if (!pending.isDone()) return;
          report.add("batchFailures", (JsonObject) pending.join());
          beginShutdown();
        }
        case 45 -> {
          if (!pending.isDone()) return;
          report.add("semanticPreviewSection", (JsonObject) pending.join());
          beginShutdown();
        }
        case 44 -> {
          if (!pending.isDone()) return;
          report.add("semanticPreviewGrid", (JsonObject) pending.join());
          beginShutdown();
        }
        case 43 -> {
          if (!pending.isDone()) return;
          report.add("semanticPreviewLayout", (JsonObject) pending.join());
          beginShutdown();
        }
        case 42 -> {
          if (!pending.isDone()) return;
          report.add("semanticPreviewSelections", (JsonObject) pending.join());
          beginShutdown();
        }
        case 41 -> {
          if (!pending.isDone()) return;
          report.add(
              "preview-readonly".equals(isolatedScene)
                  ? "semanticPreviewReadonly"
                  : "semanticPreviewBasis",
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 40 -> {
          if (!pending.isDone()) return;
          report.add(
              "preview-keyboard".equals(isolatedScene)
                  ? "semanticPreviewKeyboard"
                  : "preview-cancel".equals(isolatedScene)
                      ? "semanticPreviewCancel"
                      : "semanticPreviews",
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 39 -> {
          if (!pending.isDone()) return;
          report.add("semanticAuditions", (JsonObject) pending.join());
          beginShutdown();
        }
        case 63 -> {
          if (!pending.isDone()) return;
          report.add("semanticThemes", (JsonObject) pending.join());
          beginShutdown();
        }
        case 156 -> {
          if (!pending.isDone()) return;
          report.add("colorPersistence", (JsonObject) pending.join());
          beginShutdown();
        }
        case 155 -> {
          if (!pending.isDone()) return;
          report.add("quantities", (JsonObject) pending.join());
          beginShutdown();
        }
        case 154 -> {
          if (!pending.isDone()) return;
          report.add("colors", (JsonObject) pending.join());
          beginShutdown();
        }
        case 153 -> {
          if (!pending.isDone()) return;
          report.add("multiline", (JsonObject) pending.join());
          beginShutdown();
        }
        case 158 -> {
          if (!pending.isDone()) return;
          var key =
              switch (isolatedScene) {
                case "custom-json-owner-close" -> "customJsonOwnerClose";
                case "custom-json-save" -> "customJsonSave";
                case "recursive-mapped" -> "recursiveMapped";
                default -> "customJson";
              };
          report.add(key, (JsonObject) pending.join());
          beginShutdown();
        }
        case 159 -> {
          if (!pending.isDone()) return;
          report.add("structuredFields", (JsonObject) pending.join());
          beginShutdown();
        }
        case 162 -> {
          if (!pending.isDone()) return;
          report.add("reviewFeedback", (JsonObject) pending.join());
          beginShutdown();
        }
        case 161 -> {
          if (!pending.isDone()) return;
          report.add(
              switch (isolatedScene) {
                case "time-lane-point-reflow" -> "timeLanePointReflow";
                case "time-lane-point-paint" -> "timeLanePointPaint";
                case "time-lane-point-entry" -> "timeLanePointEntry";
                default -> "timeLanePoints";
              },
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 160 -> {
          if (!pending.isDone()) return;
          report.add(
              "time-transport".equals(isolatedScene)
                  ? "timeTransport"
                  : "time-lane-window".equals(isolatedScene)
                      ? "timeLaneWindow"
                      : "time-lane-overlap".equals(isolatedScene) ? "timeLaneOverlap" : "timeLane",
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 157 -> {
          if (!pending.isDone()) return;
          report.add("ownerGestures", (JsonObject) pending.join());
          beginShutdown();
        }
        case 152 -> {
          if (!pending.isDone()) return;
          report.add("callerGestures", (JsonObject) pending.join());
          beginShutdown();
        }
        case 150, 151 -> {
          if (!pending.isDone()) return;
          report.add(stage == 151 ? "gesturesField" : "gestures", (JsonObject) pending.join());
          beginShutdown();
        }
        case 92 -> {
          if (!pending.isDone()) return;
          report.add("composedPreviews", (JsonObject) pending.join());
          beginShutdown();
        }
        case 91 -> {
          if (!pending.isDone()) return;
          report.add("popupHosts", (JsonObject) pending.join());
          beginShutdown();
        }
        case 90 -> {
          if (!pending.isDone()) return;
          report.add("viewportNavigation", (JsonObject) pending.join());
          beginShutdown();
        }
        case 89 -> {
          if (!pending.isDone()) return;
          report.add("workflowInspection", (JsonObject) pending.join());
          beginShutdown();
        }
        case 88 -> {
          if (!pending.isDone()) return;
          report.add("semanticInspection", (JsonObject) pending.join());
          beginShutdown();
        }
        case 87 -> {
          if (!pending.isDone()) return;
          report.add("typedEditor", (JsonObject) pending.join());
          beginShutdown();
        }
        case 86 -> {
          if (!pending.isDone()) return;
          report.add("rootBatch", (JsonObject) pending.join());
          beginShutdown();
        }
        case 85 -> {
          if (!pending.isDone()) return;
          report.add(
              "history-focus".equals(isolatedScene) ? "historyFocus" : "historyHeader",
              (JsonObject) pending.join());
          beginShutdown();
        }
        case 64 -> {
          if (!pending.isDone()) return;
          report.add("semanticPadding", (JsonObject) pending.join());
          beginShutdown();
        }
        case 65 -> {
          if (!pending.isDone()) return;
          report.add("semanticBackground", (JsonObject) pending.join());
          beginShutdown();
        }
        case 66 -> {
          if (!pending.isDone()) return;
          report.add("semanticChildGeometry", (JsonObject) pending.join());
          beginShutdown();
        }
        case 67 -> {
          if (!pending.isDone()) return;
          report.add("semanticPreviewClose", (JsonObject) pending.join());
          beginShutdown();
        }
        case 71 -> {
          if (!pending.isDone()) return;
          report.add("semanticClipCompletion", (JsonObject) pending.join());
          beginShutdown();
        }
        case 74 -> {
          if (!pending.isDone()) return;
          report.add("semanticFieldDisclosure", (JsonObject) pending.join());
          beginShutdown();
        }
        case 73 -> {
          if (!pending.isDone()) return;
          report.add("semanticCallerClipPreview", (JsonObject) pending.join());
          beginShutdown();
        }
        case 72 -> {
          if (!pending.isDone()) return;
          report.add("semanticClipPreview", (JsonObject) pending.join());
          beginShutdown();
        }
        case 70 -> {
          if (!pending.isDone()) return;
          report.add("semanticClipOverlays", (JsonObject) pending.join());
          beginShutdown();
        }
        case 69 -> {
          if (!pending.isDone()) return;
          report.add("semanticClipControls", (JsonObject) pending.join());
          beginShutdown();
        }
        case 68 -> {
          if (!pending.isDone()) return;
          report.add("semanticClipping", (JsonObject) pending.join());
          beginShutdown();
        }
        case 62 -> {
          if (!pending.isDone()) return;
          report.add("semanticCallerBrowser", (JsonObject) pending.join());
          beginShutdown();
        }
        case 61 -> {
          if (!pending.isDone()) return;
          report.add("semanticCallerGraphics", (JsonObject) pending.join());
          beginShutdown();
        }
        case 60 -> {
          if (!pending.isDone()) return;
          report.add("semanticProfileBrowser", (JsonObject) pending.join());
          beginShutdown();
        }
        case 59 -> {
          if (!pending.isDone()) return;
          report.add("semanticUnavailable", (JsonObject) pending.join());
          beginShutdown();
        }
        case 58 -> {
          if (!pending.isDone()) return;
          report.add("semanticQueuedStatus", (JsonObject) pending.join());
          beginShutdown();
        }
        case 57 -> {
          if (!pending.isDone()) return;
          report.add("semanticFlows", (JsonObject) pending.join());
          beginShutdown();
        }
        case 56 -> {
          if (!pending.isDone()) return;
          report.add("semanticFieldText", (JsonObject) pending.join());
          beginShutdown();
        }
        case 55 -> {
          if (!pending.isDone()) return;
          report.add("semanticWithdrawals", (JsonObject) pending.join());
          beginShutdown();
        }
        case 54 -> {
          if (!pending.isDone()) return;
          report.add("semanticQueries", (JsonObject) pending.join());
          beginShutdown();
        }
        case 38 -> {
          if (!pending.isDone()) return;
          report.add("semanticPickers", (JsonObject) pending.join());
          beginShutdown();
        }
        case 48 -> {
          if (!pending.isDone()) return;
          report.add("semanticBrowser", (JsonObject) pending.join());
          beginShutdown();
        }
        case 47 -> {
          if (!pending.isDone()) return;
          report.add("semanticLoading", (JsonObject) pending.join());
          beginShutdown();
        }
        case 46 -> {
          if (!pending.isDone()) return;
          report.add("semanticErrors", (JsonObject) pending.join());
          beginShutdown();
        }
        case 37 -> {
          if (!pending.isDone()) return;
          report.add("semanticComponents", (JsonObject) pending.join());
          beginShutdown();
        }
        case 34 -> {
          if (!pending.isDone()) return;
          report.add("referencePresentation", (JsonObject) pending.join());
          beginShutdown();
        }
        case 33 -> {
          if (!pending.isDone()) return;
          report.add("choiceCaptions", (JsonObject) pending.join());
          beginShutdown();
        }
        case 32 -> {
          if (!pending.isDone()) return;
          report.add("customControls", (JsonObject) pending.join());
          beginShutdown();
        }
        case 31 -> {
          if (!pending.isDone()) return;
          report.add("operations", (JsonObject) pending.join());
          beginShutdown();
        }
        case 29 -> nativeItemShutdown.tick();
        default -> throw new AssertionError("Unknown native client stage");
      }
    } catch (Exception | AssertionError failure) {
      fail(failure);
    }
  }

  static void nativeItemStop(JsonObject facts) {
    finished = true;
    report.add("nativeItemShutdown", facts);
    report.addProperty(
        "status", "RUNNING"); // Only actual renderer RETURN + JVM epilogue can qualify.
    Minecraft.getInstance().stop();
  }

  private static void beginShutdown() {
    boolean managed = "managed-hosts".equals(isolatedScene);
    var parent = managed ? PlatformManagedHostChecks.shutdownParent(clientRegistration) : null;
    form = (SettingsScreen<?>) settings.screen(parent, Component.literal("Shutdown editor"));
    if (managed) PlatformManagedHostChecks.shutdownChild(form);
    else NativeScreens.open(Minecraft.getInstance(), form);
    stage = 19;
  }

  private static void authoringResult(String name) {
    var result = (JsonObject) pending.join();
    check(
        "native " + name + " scenario completed",
        result.get("status").getAsString().equals("PASS"));
    var authoring = report.getAsJsonObject("authoring");
    authoring.add(name, result);
    authoring.getAsJsonArray("captures").addAll(result.getAsJsonArray("captures"));
  }

  private static void check(String name, boolean valid) {
    if (!valid) throw new AssertionError(name);
    passed.add(name);
  }

  private static int labelPixels(Path screenshot) throws java.io.IOException {
    var image = javax.imageio.ImageIO.read(screenshot.toFile());
    if (image == null) throw new java.io.IOException("No native PNG image");
    var bounds = report.getAsJsonObject("labelBounds");
    double sx = image.getWidth() / (double) form.width,
        sy = image.getHeight() / (double) form.height;
    int left = (int) Math.ceil((bounds.get("x").getAsInt() + 4) * sx);
    int right =
        (int) Math.floor((bounds.get("x").getAsInt() + bounds.get("width").getAsInt() - 4) * sx);
    int top = (int) Math.ceil((bounds.get("y").getAsInt() + 3) * sy);
    int bottom =
        (int) Math.floor((bounds.get("y").getAsInt() + bounds.get("height").getAsInt() - 3) * sy);
    int visible = 0;
    for (int y = top; y < bottom; y++)
      for (int x = left; x < right; x++) {
        int rgb = image.getRGB(x, y), r = rgb >>> 16 & 255, g = rgb >>> 8 & 255, b = rgb & 255;
        if (Math.min(r, Math.min(g, b)) >= 220
            && Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 20) visible++;
      }
    return visible;
  }

  private static void fail(Throwable failure) {
    finished = true;
    report.addProperty("status", "FAIL");
    var trace = new java.io.StringWriter();
    failure.printStackTrace(new java.io.PrintWriter(trace));
    report.addProperty("failure", trace.toString());
    failure.printStackTrace(System.err);
    var client = Minecraft.getInstance();
    if (client == null) {
      try {
        Files.writeString(
            Path.of("platform-report.json"),
            new GsonBuilder().setPrettyPrinting().create().toJson(report));
      } catch (java.io.IOException failed) {
        failure.addSuppressed(failed);
      }
      throw new IllegalStateException(
          "Platform client setup failed before Minecraft started", failure);
    }
    client.stop();
  }

  public static void stopped() {
    try {
      if (recipeScenario && report.has("recipe")) PlatformAdvancedRecipeChecks.stopped();
      if (commandScenario && report.has("clientCommands"))
        report
            .getAsJsonObject("clientCommands")
            .addProperty("shutdownOwnerClosed", PlatformClientCommandChecks.stopped());
      if (report.has("authoring") && report.getAsJsonObject("authoring").has("workflow")) {
        var owner = report.getAsJsonObject("authoring");
        var outcome = PlatformWorkflowChecks.stopped(owner.getAsJsonObject("workflow"));
        owner.add("workflow", outcome);
        if (!outcome.get("shutdownClosed").getAsBoolean()) {
          report.addProperty("status", "FAIL");
          report.addProperty("failure", "Native shutdown retained the managed workflow");
        }
      }
      if (report.has("workflow")) {
        var outcome = PlatformWorkflowChecks.stopped(report.getAsJsonObject("workflow"));
        report.add("workflow", outcome);
        if (!outcome.get("shutdownClosed").getAsBoolean()) {
          report.addProperty("status", "FAIL");
          report.addProperty("failure", "Native shutdown retained the regression workflow");
        }
      }
      if (report.has("workspace")) {
        var outcome = PlatformWorkspaceChecks.stopped(report.getAsJsonObject("workspace"));
        report.add("workspace", outcome);
        if (!outcome.get("shutdownClosed").getAsBoolean()) {
          report.addProperty("status", "FAIL");
          report.addProperty("failure", "Native shutdown retained the mixed-owner workspace");
        }
      }
      if (report.has("managedHosts")
          && !PlatformManagedHostChecks.stopped(report.getAsJsonObject("managedHosts"))) {
        report.addProperty("status", "FAIL");
        report.addProperty(
            "failure", "Native shutdown retained the managed parent or presentation");
      }
      report.addProperty(
          "shutdownClosed",
          settings != null && settings.status().lifecycle() == ClientFileSettings.Lifecycle.CLOSED);
      report.addProperty(
          "shutdownEditorClosed",
          form != null && form.editorView().availability() == EditorActor.Availability.CLOSED);
      report.add("controls", new com.google.gson.Gson().toJsonTree(passed));
      report.addProperty("ticks", ticks);
      Files.writeString(
          Path.of("platform-report.json"),
          new GsonBuilder().setPrettyPrinting().create().toJson(report));
    } catch (Exception failure) {
      throw new IllegalStateException("Could not retain native client result", failure);
    }
  }

  private PlatformClient() {}
}
