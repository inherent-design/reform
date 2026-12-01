package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Explicit custom JSON control over one actual file owner; no production consumer dependency. */
final class PlatformCustomJsonChecks implements PlatformFormProbe.Scene {
  record Payload(String label, int count) {}

  record Document(Payload payload, int other) {}

  private static final FieldPath PATH = FieldPath.ROOT.field("payload");
  private static final String RAW = "{\r\n\"label\":\"edited😀\",\"count\":3\r\n}";
  private static final Document INITIAL = new Document(new Payload("original", 1), 2);
  private static final Document EDITED = new Document(new Payload("edited😀", 3), 2);
  private static final DocumentDefinition<Document> DEFINITION = definition();
  private static ClientFileSettings<Document> settings;

  private static DocumentDefinition<Document> definition() {
    var label = FieldKey.of("label", ValueTypes.text(64));
    var count = FieldKey.of("count", ValueTypes.integer(0, 8));
    var record =
        RecordType.<Payload>builder(v -> new Payload(v.get(label), v.get(count)))
            .field(label, Payload::label)
            .field(count, Payload::count)
            .build();
    var custom =
        ValueType.of(
            record.codec(), new ValueShape.Custom("example:payload_json"), record.snapshotPolicy());
    var payload = FieldKey.of("payload", custom);
    var other = FieldKey.of("other", ValueTypes.integer(0, 8));
    var type =
        RecordType.<Document>builder(v -> new Document(v.get(payload), v.get(other)))
            .field(payload, Document::payload)
            .field(other, Document::other)
            .build();
    return new DocumentDefinition<>(
        DocumentId.parse("reform_platform_example:custom_json"), 1, type, () -> INITIAL);
  }

  static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return run(registration, false);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration, boolean ownerClose) {
    return PlatformFormProbe.run(
        registration,
        ownerClose ? "CUSTOM_JSON_OWNER_CLOSE" : "CUSTOM_JSON",
        driver -> new PlatformCustomJsonChecks(driver, ownerClose, false, false));
  }

  static CompletionStage<JsonObject> runSaved(ClientRegistration registration, boolean reopened) {
    return PlatformFormProbe.run(
        registration,
        "CUSTOM_JSON_SAVE",
        driver -> new PlatformCustomJsonChecks(driver, false, true, reopened));
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final boolean ownerClose;
  private final boolean saveChanges, reopened;
  private final JsonArray checks = new JsonArray();
  private final JsonObject facts = new JsonObject();
  private final int[] width = new int[1], height = new int[1];
  private ClientEditingWorkflow workflow;
  private ClientEditor<Document> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private OwnerContext observationOwner;
  private UiScope scope;
  private ClientTextInput input;
  private MultiLineEditBox retained;
  private design.inherent.reform.operation.OperationHandle<?> history;
  private design.inherent.reform.operation.OperationHandle<
          design.inherent.reform.owner.EditorActor.Commit<Document>>
      save;
  private ClientTextInput.State before;
  private byte[] source;
  private String baseline;
  private int stage, priorWidth;
  private long frame, version;

  private PlatformCustomJsonChecks(
      PlatformFormProbe.Driver driver, boolean ownerClose, boolean saveChanges, boolean reopened) {
    this.driver = driver;
    this.ownerClose = ownerClose;
    this.saveChanges = saveChanges;
    this.reopened = reopened;
  }

  private void check(String name, boolean accepted) {
    if (!accepted) throw new AssertionError(name);
    checks.add(name);
  }

  private byte[] source() throws Exception {
    var path =
        client.gameDirectory.toPath().resolve("config/reform_platform_example/custom_json.json");
    return Files.exists(path) ? Files.readAllBytes(path) : null;
  }

  private static String digest(byte[] bytes) throws Exception {
    return bytes == null
        ? "MISSING"
        : java.util.HexFormat.of()
            .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
  }

  private void finish() throws Exception {
    input.close();
    scope.close();
    observationOwner.close();
    workflow.close();
    check(
        "custom native buffer retires and withdraws text",
        !retained.active && !retained.visible && retained.getValue().isEmpty());
    check("closing does not save", Arrays.equals(source, source()));
    NativeScreens.open(client, parent);
    next(11);
  }

  private ClientTextInput.State state() {
    scope.refreshObservation(input.state());
    return input.state().snapshot().value();
  }

  private UiActionResult replace(String raw, int caret, int anchor) {
    var current = state();
    return input
        .replacements()
        .invoke(
            new ClientTextInput.Replacement(
                current.stamp(), 0, current.raw().length(), raw, caret, anchor));
  }

  private boolean settled() {
    return !editor.busy() && PlatformFrameObservations.sequence() - frame >= 4;
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        NativeClientProbe.size(client, width, height);
        var options =
            new ClientFormOptions<Document>(FormPresentation.EMPTY, Map.of())
                .withControl(
                    PATH,
                    binding -> {
                      var control = ClientControlAdapter.customJson(4).create(binding);
                      return new ClientControlAdapter.Control(
                          control.widget(),
                          new design.inherent.reform.presentation.FormGeometry.Size(
                              320, control.preferred().height()),
                          control.synchronize(),
                          control.selection(),
                          control.dispose(),
                          control.textInput());
                    });
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Custom JSON draft"),
                List.of(settings.form(Component.literal("Custom JSON field"), options)));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(DEFINITION);
        if (editor.busy() || editor.form().fieldControl(PATH).isEmpty()) return false;
        retained = (MultiLineEditBox) editor.form().fieldControl(PATH).orElseThrow();
        check("explicit custom adapter mounts the native multiline widget", retained != null);
        check(
            "actual original file owner loads defaults",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .equals(saveChanges && reopened ? EDITED : INITIAL));
        source = source();
        facts.addProperty("sourceInitiallyPresent", source != null);
        if (saveChanges) {
          facts.addProperty("sourceAtOpenSHA256", digest(source));
          facts.addProperty("reopenedSavedSource", reopened);
        }
        observationOwner =
            new OwnerContext(
                client::execute,
                NativeClientProbe.ioPool(),
                () -> {
                  if (!client.isSameThread())
                    throw new IllegalStateException("Native thread required");
                },
                OwnerContext.Limits.STANDARD);
        scope = UiScope.borrow(observationOwner, UiLimits.STANDARD);
        input = ClientTextInput.bind(scope, editor, PATH);
        check("custom JSON input accepts native focus", focus(workflow.screen(), retained));
        if (saveChanges && reopened) {
          check(
              "fresh JVM reads actual saved custom payload and sibling",
              editor
                  .view()
                  .snapshot()
                  .orElseThrow()
                  .inspect()
                  .candidate()
                  .orElseThrow()
                  .value()
                  .equals(EDITED));
          next(90);
          driver.capture("custom-json-saved-reopen.png", () -> next(13));
          return false;
        }
        next(2);
      }
      case 2 -> {
        if (!settled()) return false;
        before = state();
        baseline = before.raw();
        check(
            "custom input retains focused JSON from original draft",
            before.focused() && before.editable() && before.maximumCharacters() >= 32768);
        check(
            "invalid JSON enters original command",
            !(replace("{", 1, 1) instanceof UiActionResult.Refused));
        next(3);
      }
      case 3 -> {
        if (!settled()) return false;
        check(
            "invalid custom raw remains exact and unaccepted",
            state().raw().equals("{")
                && editor.view().snapshot().orElseThrow().inspect().candidate().isEmpty());
        check(
            "old actual input stamp refuses",
            input
                    .replacements()
                    .invoke(
                        new ClientTextInput.Replacement(
                            before.stamp(), 0, before.raw().length(), "null", 0, 0))
                instanceof UiActionResult.Refused);
        check(
            "native character routes into custom multiline",
            NativeClientProbe.character(workflow.screen(), '"'));
        next(4);
      }
      case 4 -> {
        if (!settled()) return false;
        check(
            "native character keeps exact invalid custom JSON",
            state().raw().equals("{\"")
                && editor.view().snapshot().orElseThrow().inspect().candidate().isEmpty());
        check(
            "valid CRLF JSON enters original command",
            !(replace(RAW, 4, 2) instanceof UiActionResult.Refused));
        next(5);
      }
      case 5 -> {
        if (!settled()) return false;
        var current = state();
        check(
            "original complete codec accepts custom value and preserves sibling",
            editor
                .view()
                .snapshot()
                .orElseThrow()
                .inspect()
                .candidate()
                .orElseThrow()
                .value()
                .equals(EDITED));
        check(
            "native buffer retains CRLF Unicode and directed selection",
            current.raw().equals(RAW)
                && retained.getValue().equals(RAW)
                && current.caret() == 4
                && current.anchor() == 2);
        check("editing never saves original source", Arrays.equals(source, source()));
        version = editor.view().snapshot().orElseThrow().version();
        priorWidth = retained.getWidth();
        next(90);
        driver.capture("custom-json-wide.png", () -> next(6));
      }
      case 6 -> {
        NativeClientProbe.resize(client, 480, 360);
        NativeClientProbe.reflow(client);
        next(7);
      }
      case 7 -> {
        if (!settled()) return false;
        facts.addProperty(
            "sameNativeWidgetAfterReflow",
            editor.form().fieldControl(PATH).orElseThrow() == retained);
        facts.addProperty("controlWidthBeforeReflow", priorWidth);
        facts.addProperty("retainedControlWidthAfterReflow", retained.getWidth());
        facts.addProperty(
            "currentControlWidthAfterReflow",
            editor.form().fieldControl(PATH).orElseThrow().getWidth());
        facts.addProperty("windowWidthBeforeReflow", width[0]);
        facts.addProperty("windowHeightBeforeReflow", height[0]);
        var actualWidth = new int[1];
        var actualHeight = new int[1];
        NativeClientProbe.size(client, actualWidth, actualHeight);
        facts.addProperty("windowWidthAfterReflow", actualWidth[0]);
        facts.addProperty("windowHeightAfterReflow", actualHeight[0]);
        check(
            "custom reflow retains same native widget",
            editor.form().fieldControl(PATH).orElseThrow() == retained
                && retained.getWidth() != priorWidth);
        var current = state();
        check(
            "custom reflow retains exact draft selection and owner version",
            current.raw().equals(RAW)
                && current.caret() == 4
                && current.anchor() == 2
                && editor.view().snapshot().orElseThrow().version() == version);
        check("reflow does not save original source", Arrays.equals(source, source()));
        next(90);
        driver.capture("custom-json-reflow.png", () -> next(8));
      }
      case 8 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        NativeClientProbe.reflow(client);
        history = editor.actions().undo(EntryPoint.GUI);
        next(9);
      }
      case 9 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        check(
            "one original Undo restores the complete initial JSON draft",
            state().raw().equals(baseline)
                && !editor.dirty()
                && editor
                    .view()
                    .snapshot()
                    .orElseThrow()
                    .inspect()
                    .candidate()
                    .orElseThrow()
                    .value()
                    .equals(INITIAL));
        history = editor.actions().redo(EntryPoint.GUI);
        next(10);
      }
      case 10 -> {
        if (!history.snapshot().terminal() || !settled()) return false;
        check(
            "original Redo restores exact custom raw and candidate",
            state().raw().equals(RAW)
                && editor
                    .view()
                    .snapshot()
                    .orElseThrow()
                    .inspect()
                    .candidate()
                    .orElseThrow()
                    .value()
                    .equals(EDITED));
        check("Undo and Redo do not save", Arrays.equals(source, source()));
        facts.addProperty("nativeRaw", state().raw());
        facts.addProperty("ownerVersion", editor.view().snapshot().orElseThrow().version());
        if (saveChanges) {
          check("explicit original owner Save is available", editor.canSubmit());
          save = editor.actions().save(EntryPoint.GUI);
          next(12);
          return false;
        }
        if (ownerClose) {
          var captured = input.state().snapshot();
          var disclosure = input.state().disclosure();
          var last = captured.value();
          check(
              "raw observation is admitted before actual editor close",
              disclosure.allowed() && last.raw().equals(RAW));
          editor.close();
          check("actual editor close keeps sibling observation scope open", scope.isOpen());
          check("actual editor close keeps owning workspace open", workflow.isOpen());
          check("actual editor close denies retained raw disclosure lease", !disclosure.allowed());
          boolean denied = false;
          try {
            input.state().snapshot().value();
          } catch (design.inherent.reform.owner.PolicyRefusal expected) {
            denied = true;
          }
          check("actual editor close refuses current raw access", denied);
          var refused =
              input
                  .replacements()
                  .invoke(
                      new ClientTextInput.Replacement(
                          last.stamp(), 0, last.raw().length(), "null", 0, 0));
          check(
              "closed original editor refuses stale input command",
              refused instanceof UiActionResult.Refused);
          scope.refreshObservation(input.state());
          check(
              "closed source observation stays unavailable in surviving scope",
              input.state().snapshot() instanceof UiObservation.Unavailable<?>);
          facts.addProperty("ownerCloseRawDenied", denied);
          facts.addProperty(
              "ownerCloseReplacementRefused", refused instanceof UiActionResult.Refused);
          facts.addProperty("siblingObservationScopeRemainedOpen", scope.isOpen());
          facts.addProperty("workspaceRemainedOpen", workflow.isOpen());
        }
        finish();
      }
      case 11 -> {
        return true;
      }
      case 12 -> {
        if (!save.snapshot().terminal() || !settled()) return false;
        facts.addProperty("saveOperationState", save.snapshot().state().toString());
        check(
            "explicit owner Save returns an actual receipt",
            save.snapshot().result().isPresent()
                && save.snapshot().result().orElseThrow().receipt().isPresent());
        var receipt = save.snapshot().result().orElseThrow().receipt().orElseThrow();
        check(
            "original owner confirms explicit Save without replacing sibling",
            receipt.persistence() == design.inherent.reform.owner.CommitReceipt.Persistence.SAVED
                && !editor.dirty()
                && editor
                    .view()
                    .snapshot()
                    .orElseThrow()
                    .inspect()
                    .candidate()
                    .orElseThrow()
                    .value()
                    .equals(EDITED));
        var persisted = source();
        check(
            "only explicit Save changes source bytes",
            persisted != null && !Arrays.equals(source, persisted));
        var envelope =
            com.google.gson.JsonParser.parseString(
                    new String(persisted, java.nio.charset.StandardCharsets.UTF_8))
                .getAsJsonObject();
        check(
            "original versioned JSON envelope is retained",
            envelope.keySet().equals(java.util.Set.of("schemaVersion", "values"))
                && envelope.get("schemaVersion").getAsInt() == 1);
        var values = envelope.getAsJsonObject("values");
        var payload = values.getAsJsonObject("payload");
        check(
            "actual stored codec data preserves custom payload and sibling",
            values.keySet().equals(java.util.Set.of("payload", "other"))
                && payload.get("label").getAsString().equals(EDITED.payload().label())
                && payload.get("count").getAsInt() == 3
                && values.get("other").getAsInt() == 2);
        facts.addProperty("persistence", receipt.persistence().toString());
        facts.addProperty("application", receipt.application().toString());
        facts.addProperty("savedSourceSHA256", digest(persisted));
        source = persisted;
        next(90);
        driver.capture("custom-json-saved.png", () -> next(13));
      }
      case 13 -> {
        if (!settled()) return false;
        check("saved source remains stable before close", Arrays.equals(source, source()));
        facts.addProperty("sourceAtCloseSHA256", digest(source()));
        finish();
      }
      case 90 -> {
        return false;
      }
      default -> throw new AssertionError("Unknown custom JSON stage " + stage);
    }
    return false;
  }

  public JsonObject report() {
    var value = new JsonObject();
    value.addProperty("status", stage == 11 ? "PASS" : "INCOMPLETE");
    value.addProperty("stage", stage);
    value.add("checks", checks.deepCopy());
    value.add("facts", facts.deepCopy());
    return value;
  }

  public String diagnostic() {
    return "custom JSON stage=" + stage;
  }

  public void close() {
    if (input != null) input.close();
    if (scope != null) scope.close();
    if (observationOwner != null) observationOwner.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
  }
}
