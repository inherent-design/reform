package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Review feedback over one original storage-only owner; no invented effective publication. */
final class PlatformReviewFeedbackChecks implements PlatformFormProbe.Scene {
  private record Document(boolean enabled) {}

  private static ClientFileSettings<Document> settings;
  private static Path path;

  static void register(ClientRegistration registration) {
    var enabled = FieldKey.of("enabled", ValueTypes.bool());
    var type =
        RecordType.<Document>builder(v -> new Document(v.get(enabled)))
            .field(enabled, Document::enabled)
            .build();
    var definition =
        new DocumentDefinition<>(
            DocumentId.parse("reform_platform_example:review_feedback"),
            1,
            type,
            () -> new Document(true));
    path =
        registration
            .configurationDirectory()
            .resolve("reform_platform_example/review_feedback.json");
    settings =
        ClientFileSettings.stagedFile(
            registration,
            new JsonStore<>(
                definition,
                new OwnedFile(
                    StorageBinding.relative(
                        registration.configurationDirectory(),
                        "reform_platform_example",
                        "review_feedback.json"),
                    262144),
                JsonStore.Format.NEW_ENVELOPE,
                new JsonLimits(262144, 64, 16384, 32768, 128, 4096),
                DraftLimits.CONFIGURATION),
            FileOwner.Initialization.CREATE_DEFAULTS,
            ApplicationEffects.root(
                ApplicationEffects.Timing.GAME_RESTART,
                "A separate owner may apply this saved source after restarting the game."));
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "REVIEW_FEEDBACK", PlatformReviewFeedbackChecks::new);
  }

  private final Minecraft client = Minecraft.getInstance();
  private final PlatformFormProbe.Driver driver;
  private final Screen parent = NativeScreens.current(client);
  private SettingsScreen<Document> form;
  private final JsonArray checks = new JsonArray();
  private final JsonObject report = new JsonObject();
  private ReviewScreen<?> view;
  private byte[] source;
  private DraftRevision original;
  private int stage;
  private boolean complete;

  private PlatformReviewFeedbackChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  @SuppressWarnings("unchecked") // The ready public factory opens this exact declared document.
  private void openForm() {
    form =
        (SettingsScreen<Document>)
            settings.screen(parent, Component.literal("Storage-only review feedback"));
    NativeScreens.open(client, form);
  }

  private void check(String label, boolean valid) {
    if (!valid) throw new AssertionError(label);
    checks.add(label);
  }

  private void press(Button button) {
    check("actual native control receives focus", focus(NativeScreens.current(client), button));
    click(NativeScreens.current(client), button);
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (form == null) {
          if (settings.status().lifecycle() == ClientFileSettings.Lifecycle.UNAVAILABLE)
            throw new AssertionError(settings.status().report());
          if (settings.status().lifecycle() != ClientFileSettings.Lifecycle.READY) return false;
          openForm();
          return false;
        }
        if (form.editorView().availability() != EditorActor.Availability.READY) return false;
        if (NativeScreens.current(client) != form || !button(form, "Inspect…").active) return false;
        source = Files.readAllBytes(path);
        original = DraftRevision.of(form.editorView().snapshot().orElseThrow());
        check(
            "storage-only owner publishes no invented effective handle",
            settings.runtime().isEmpty());
        check("original draft starts clean", !form.editorView().dirty());
        press(button(form, "Inspect…"));
        check(
            "inspection opens the original native review",
            NativeScreens.current(client) instanceof ReviewScreen<?>);
        view = (ReviewScreen<?>) NativeScreens.current(client);
        stage++;
      }
      case 1 -> {
        if (view.reviewedInput().isEmpty()) return false;
        var captured = view.reviewedInput().orElseThrow();
        check(
            "capture belongs to the same original actor and draft",
            captured.target().equals(original));
        check("owner reports no effective observation", captured.effective().isEmpty());
        check(
            "field has no fabricated effective details",
            captured.entries().stream().allMatch(e -> e.effective().isEmpty()));
        var text = measuredText(view);
        check(
            "native value feedback uses plain missing-details text",
            text.contains("Value details unavailable"));
        check(
            "native review contains no qualified-value jargon",
            text.stream().noneMatch(s -> s.contains("qualified")));
        driver.capture("review-feedback-values.png", () -> stage++);
      }
      case 2 -> {
        press(button(view, "Source details"));
        stage++;
      }
      case 3 -> {
        var text = measuredText(view);
        check(
            "source metadata reports absence without inferring a value",
            text.contains("No effective value was reported for this capture."));
        report.addProperty(
            "sourceAbsenceText", "No effective value was reported for this capture.");
        report.addProperty("valueAbsenceText", "Value details unavailable");
        // Position the actual detail viewport for its screenshot; this is native frame input,
        // not a replacement router, field edit, or physical wheel claim.
        var frame =
            view.children().stream()
                .filter(ScrollFrame.class::isInstance)
                .map(ScrollFrame.class::cast)
                .reduce((a, b) -> b)
                .orElseThrow();
        double x = ((Number) observed(frame, "right")).doubleValue() - 4;
        double y =
            ((Number) observed(frame, "top")).doubleValue()
                + ((Number) observed(frame, "height")).doubleValue() / 2;
        frame.mouseScrolled(x, y, 0, -4);
        driver.capture("review-feedback-source.png", () -> stage++);
      }
      case 4 -> {
        view.onClose();
        stage++;
      }
      case 5 -> {
        if (NativeScreens.current(client) != form) return false;
        check(
            "inspection returns to the same original editor",
            DraftRevision.of(form.editorView().snapshot().orElseThrow()).equals(original));
        check("review did not edit the original draft", !form.editorView().dirty());
        check(
            "source bytes remain unchanged after inspection",
            Arrays.equals(source, Files.readAllBytes(path)));
        check("no effective handle was created by opening review", settings.runtime().isEmpty());
        report.addProperty(
            "sourceSHA256",
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source)));
        press(button(form, "Done"));
        stage++;
      }
      case 6 -> {
        check(
            "closing form retires the actual editor",
            form.editorView().availability() == EditorActor.Availability.CLOSED);
        check(
            "closing preserves the original source",
            Arrays.equals(source, Files.readAllBytes(path)));
        check("native return reaches the original parent", NativeScreens.current(client) == parent);
        complete = true;
        stage++;
        return true;
      }
      default -> throw new AssertionError("Unexpected review feedback stage");
    }
    return false;
  }

  public JsonObject report() {
    report.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    report.addProperty("complete", complete);
    report.addProperty("stage", stage);
    report.add("checks", checks);
    return report;
  }

  public String diagnostic() {
    return "review feedback stage=" + stage;
  }
}
