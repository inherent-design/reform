package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.FormLayout;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Actual retained file owner with explicitly illustrative side/policy examples, not remote policy.
 */
final class PlatformSettingFactsChecks implements PlatformFormProbe.Scene {
  record Preferences(
      String label,
      String shared,
      String world,
      String newWorlds,
      String optional,
      String failed,
      String policy,
      String unknown) {}

  private static final List<String> NAMES =
      List.of("label", "shared", "world", "newWorlds", "optional", "failed", "policy", "unknown");
  private static final List<FieldKey<String>> KEYS =
      NAMES.stream().map(name -> FieldKey.of(name, ValueTypes.text(128))).toList();
  private static final List<FieldPath> PATHS = NAMES.stream().map(FieldPath.ROOT::field).toList();
  private static final Schema<Preferences> DEFINITION;

  static {
    var type =
        RecordType.<Preferences>builder(
            v ->
                new Preferences(
                    v.get(KEYS.get(0)),
                    v.get(KEYS.get(1)),
                    v.get(KEYS.get(2)),
                    v.get(KEYS.get(3)),
                    v.get(KEYS.get(4)),
                    v.get(KEYS.get(5)),
                    v.get(KEYS.get(6)),
                    v.get(KEYS.get(7))));
    type.field(KEYS.get(0), Preferences::label)
        .field(KEYS.get(1), Preferences::shared)
        .field(KEYS.get(2), Preferences::world)
        .field(KEYS.get(3), Preferences::newWorlds)
        .field(KEYS.get(4), Preferences::optional)
        .field(KEYS.get(5), Preferences::failed)
        .field(KEYS.get(6), Preferences::policy)
        .field(KEYS.get(7), Preferences::unknown);
    DEFINITION =
        Schema.of(
            DocumentId.parse("reform_platform_example:setting_facts"),
            1,
            type.build(),
            () ->
                new Preferences(
                    "Example",
                    "On",
                    "Default",
                    "Future worlds",
                    "On",
                    "On",
                    "External policy",
                    "Unknown"));
  }

  private static ClientFileSettings<Preferences> settings;
  private static Path path, preferencePath;

  static void register(ClientRegistration registration) {
    path =
        registration.configurationDirectory().resolve("reform_platform_example/setting_facts.json");
    preferencePath =
        registration.configurationDirectory().resolve("reform-client-presentation.txt");
    settings =
        ClientFileSettings.stagedFile(
            registration,
            new JsonStore<>(
                DEFINITION,
                new OwnedFile(
                    StorageBinding.relative(
                        registration.configurationDirectory(),
                        "reform_platform_example",
                        "setting_facts.json"),
                    262144),
                JsonStore.Format.NEW_ENVELOPE,
                new JsonLimits(262144, 64, 16384, 32768, 128, 4096),
                DraftLimits.CONFIGURATION),
            FileOwner.Initialization.CREATE_DEFAULTS,
            ApplicationEffects.root(
                ApplicationEffects.Timing.GAME_RESTART,
                "This example saves inputs for a separate startup owner; it does not apply them now."));
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration, boolean reopen) {
    return PlatformFormProbe.run(
        registration, "SETTING_FACTS", driver -> new PlatformSettingFactsChecks(driver, reopen));
  }

  private final PlatformFormProbe.Driver driver;
  private final boolean reopen;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private final JsonArray footerObservations = new JsonArray();
  private final JsonArray tooltipObservations = new JsonArray();
  private final RuntimeException failure =
      new IllegalStateException("controlled cached-facts failure");
  private ClientEditingWorkflow workflow;
  private ClientEditor<?> editor;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private int stage, calls, infoCalls, initialScale, informationScale;
  private int guiWidth;
  private final int[] width = {0}, height = {0};
  private boolean failProvider, complete;
  private long version;
  private byte[] initialBytes;
  private EditBox input;
  private AbstractWidget retiredFact;
  private ClientEntryFacts lastLabelFacts;

  private PlatformSettingFactsChecks(PlatformFormProbe.Driver driver, boolean reopen) {
    this.driver = driver;
    this.reopen = reopen;
  }

  private void check(String label, boolean valid) {
    if (!valid) throw new AssertionError(label);
    checks.add(label);
  }

  private ClientEntryFacts facts(FieldPath path, EditorActor.View<Preferences> view) {
    calls++;
    int i = PATHS.indexOf(path);
    if (i == 5 && failProvider) throw failure;
    var side =
        switch (i) {
          case 1 -> ClientEntryFacts.Applicability.CLIENT_AND_SERVER;
          case 2, 3 -> ClientEntryFacts.Applicability.SERVER;
          case 6 -> ClientEntryFacts.Applicability.DEDICATED_SERVER;
          default -> ClientEntryFacts.Applicability.CLIENT;
        };
    var application =
        switch (i) {
          case 1 -> ClientEntryFacts.Application.MOD_RELOAD;
          case 2 -> ClientEntryFacts.Application.WORLD_REOPEN;
          case 3 -> ClientEntryFacts.Application.NEW_WORLDS_ONLY;
          case 7 -> ClientEntryFacts.Application.MIXED;
          default -> ClientEntryFacts.Application.MINECRAFT_RESTART;
        };
    var routine = new ArrayList<ClientEntryFacts.Fact>();
    routine.add(
        ClientEntryFacts.applicability(
            side,
            Component.literal(
                "Illustrative installation applicability; this local file grants no remote authority or synchronization.")));
    routine.add(
        ClientEntryFacts.application(
            application,
            Component.literal(
                "Declared application example. Saving this fixture file does not execute a world or startup change.")));
    if (i == 2)
      routine.add(
          new ClientEntryFacts.Fact(
              ClientEntryMetadata.Kind.EDITING_CONTEXT,
              Component.literal("World policy example"),
              Component.literal(
                  "A world is an editing context, not another execution side. No running-world binding is selected here.")));
    ClientEntryFacts.Status status =
        switch (i) {
          case 4 ->
              new ClientEntryFacts.Status(
                  ClientEntryFacts.State.UNAVAILABLE,
                  Component.literal(
                      "Unavailable: example provider is absent. Your On choice is retained."),
                  Component.literal(
                      "Illustrative optional-provider observation; no foreign integration is installed."));
          case 5 ->
              new ClientEntryFacts.Status(
                  ClientEntryFacts.State.FAILED,
                  Component.literal(
                      "Inactive: example hook was not found. Disable it or choose a compatible provider."),
                  Component.literal(
                      "Illustrative failed admission; the local setting remains editable."));
          case 6 ->
              new ClientEntryFacts.Status(
                  ClientEntryFacts.State.READ_ONLY,
                  Component.literal("Read only: example policy requires an operator."),
                  Component.literal(
                      "Illustrative external policy status; the separate local draft retains its original permissions."));
          case 7 ->
              new ClientEntryFacts.Status(
                  ClientEntryFacts.State.UNKNOWN,
                  Component.literal("Effective value unavailable."),
                  Component.literal("No runtime observation is supplied."));
          default -> null;
        };
    if (i == 0
        && view.lastReceipt()
            .filter(
                r ->
                    r.persistence() == CommitReceipt.Persistence.SAVED
                        && r.application() == CommitReceipt.Application.STAGED)
            .isPresent())
      status =
          new ClientEntryFacts.Status(
              ClientEntryFacts.State.PENDING_APPLICATION,
              Component.literal(
                  "Saved; application is still pending. Restart Minecraft to finish."),
              Component.literal(
                  "The actual file receipt is SAVED and STAGED; no effective value was observed."));
    var value = new ClientEntryFacts(routine, Optional.ofNullable(status));
    if (i == 0) lastLabelFacts = value;
    return value;
  }

  private List<AbstractWidget> factWidgets() {
    return widgets(workflow.screen()).stream()
        .filter(w -> w.getClass().getSimpleName().equals("EntryFactWidget"))
        .toList();
  }

  private AbstractWidget fact(String text) {
    return factWidgets().stream()
        .filter(w -> w.getMessage().getString().equals(text))
        .findFirst()
        .orElseThrow();
  }

  private void observeFooters(String phase) {
    var rows = new JsonArray();
    observeFooters(workflow.screen(), rows);
    check("fact and status footers follow committed row geometry at " + phase, !rows.isEmpty());
    var observation = new JsonObject();
    observation.addProperty("phase", phase);
    observation.add("rows", rows);
    footerObservations.add(observation);
  }

  @SuppressWarnings("unchecked")
  private void observeFooters(
      net.minecraft.client.gui.components.events.ContainerEventHandler root, JsonArray result) {
    for (var child : root.children()) {
      if (!(child
          instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested))
        continue;
      if (child.getClass().getSimpleName().equals("FormPanel")) {
        var layouts = (List<?>) observed(child, "layout");
        var positions = (List<?>) observed(child, "positions");
        var owned = (Map<String, List<AbstractWidget>>) observed(child, "entryFactWidgets");
        for (var layout : layouts) {
          var row = observed(layout, "row");
          var key = (String) observed(row, "key");
          var facts = owned.getOrDefault(key, List.of());
          var placed =
              positions.stream()
                  .filter(position -> facts.contains(observed(position, "widget")))
                  .toList();
          if (placed.isEmpty()) continue;
          int first = placed.stream().mapToInt(p -> (int) observed(p, "y")).min().orElseThrow();
          int expected = (int) observed(layout, "y") + (int) observed(layout, "metadataY");
          if (first != expected) throw new AssertionError("Fact footer detached from row: " + key);
          var controls = (List<?>) observed(row, "controls");
          for (var position : positions) {
            var widget = (AbstractWidget) observed(position, "widget");
            if (controls.contains(widget)
                && (int) observed(position, "y") + widget.getHeight() > first)
              throw new AssertionError("Fact footer overlaps original control: " + key);
          }
          var report = new JsonObject();
          report.addProperty("key", key);
          report.addProperty("rowX", (int) observed(layout, "x"));
          report.addProperty("rowY", (int) observed(layout, "y"));
          report.addProperty("footerY", first);
          report.addProperty("metadataY", (int) observed(layout, "metadataY"));
          report.addProperty("widgets", placed.size());
          report.addProperty("stacked", (boolean) observed(layout, "stacked"));
          result.add(report);
        }
      }
      observeFooters(nested, result);
    }
  }

  private void choose(String label) {
    var control = ownerAction(workflow.screen(), label);
    click(actionHost(workflow.screen()), control);
  }

  private String raw() {
    return ((DraftNode.Scalar) editor.view().snapshot().orElseThrow().draft().at(PATHS.getFirst()))
        .raw();
  }

  private void checkFactTooltips(String mode) throws ReflectiveOperationException {
    var kinds = new HashSet<String>();
    int routine = 0, statuses = 0;
    for (var widget : factWidgets()) {
      String detailed = ((Component) observed(widget, "explanation")).getString();
      var holder = observed(widget, "tooltip");
      var tooltip = holder.getClass().getMethod("get").invoke(holder);
      check("fact native tooltip exists", tooltip != null);
      String actual = ((Component) observed(tooltip, "message")).getString();
      String first = detailed.split("\\n", 2)[0];
      String kind =
          List.of("Applies to: ", "Takes effect: ", "Editing: ").stream()
              .filter(first::startsWith)
              .findFirst()
              .orElse(null);
      if (kind != null) {
        check(
            "routine native tooltip contains only its complete labeled summary",
            actual.equals(first) && !actual.contains("\n"));
        kinds.add(kind);
        routine++;
      } else {
        check("status native tooltip retains its actual details", actual.equals(detailed));
        statuses++;
      }
    }
    check(
        "native tooltip checks cover all three fact kinds and separate status",
        kinds.size() == 3 && routine == 17 && statuses == 4);
    var row = new JsonObject();
    row.addProperty("mode", mode);
    row.addProperty("routine", routine);
    row.addProperty("status", statuses);
    tooltipObservations.add(row);
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (settings.status().lifecycle() != ClientFileSettings.Lifecycle.READY) return false;
        initialBytes = Files.readAllBytes(path);
        var information =
            FormInformation.of(
                    DEFINITION,
                    (observed, view) -> {
                      infoCalls++;
                      return new FormInformation.Subject(
                          Component.literal("Original purpose and exact owner information."),
                          List.of(
                              new FormInformation.Fact(
                                  Component.literal("Actual draft"),
                                  Component.literal(
                                      ((DraftNode.Scalar)
                                              view.snapshot()
                                                  .orElseThrow()
                                                  .draft()
                                                  .at(observed.path()))
                                          .raw()))),
                          List.of(),
                          Optional.of(observed.path().toString()));
                    })
                .withEntryFacts(FormEntryFacts.of(DEFINITION, Set.copyOf(PATHS), this::facts));
        var presentation =
            FormPresentation.EMPTY
                .withLayout(
                    new FormLayout(
                        List.of(new FormLayout.Row("facts-alignment", PATHS.subList(0, 3))),
                        List.of()))
                .withFieldText(
                    List.of(
                        new FormPresentation.FieldText(
                            PATHS.getFirst(),
                            "example.setting_facts.label",
                            "Label",
                            "A deliberately longer explanation wraps above this original input, while the related fields retain short labels. Their independent facts and status must remain below the aligned controls.")));
        var options =
            new ClientFormOptions<Preferences>(presentation, Map.of())
                .withInformation(definition -> Optional.of(information));
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Setting facts example"),
                List.of(settings.form(Component.literal("Illustrative setting facts"), options)));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(DEFINITION.id()))
                .completion()
                .toCompletableFuture();
        stage++;
      }
      case 1 -> {
        if (!navigation.isDone() || factWidgets().isEmpty()) return false;
        editor = workflow.editor(DEFINITION.id());
        if (!editor.canSubmit()) return false;
        input = (EditBox) editor.form().fieldControl(PATHS.getFirst()).orElseThrow();
        check(
            "grouped facts retain ordinary text controls and exact document owner",
            !editor.dirty() && factWidgets().size() == 21);
        check(
            "new worlds restriction remains visible",
            factWidgets().stream()
                .anyMatch(w -> w.getMessage().getString().contains("New worlds only")));
        check(
            "unknown effective state stays explicit",
            factWidgets().stream()
                .anyMatch(w -> w.getMessage().getString().equals("Effective value unavailable.")));
        check(
            "fresh process restores the saved presentation choice",
            reopen
                ? factWidgets().stream()
                    .anyMatch(w -> w.getMessage().getString().equals("Applies to: Client"))
                : factWidgets().stream()
                    .anyMatch(w -> w.getMessage().getString().equals("Client")));
        check(
            "reading facts does not create a preference file",
            reopen || !Files.exists(preferencePath));
        checkFactTooltips(reopen ? "restored-labeled" : "quiet");
        version = editor.view().snapshot().orElseThrow().version();
        var widget = fact(reopen ? "Applies to: Client" : "Client");
        check(
            "fact has exact keyboard narration",
            NativeNarrationProbe.read(widget).contains("Illustrative installation applicability"));
        check(
            "fact participates in the original native focus tree",
            focus(workflow.screen(), widget));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.tab", true);
        NativeClientProbe.key(workflow.screen(), "key.keyboard.tab", false);
        check(
            "fact focus does not open Information or edit the value",
            workflow.inspectedField().isEmpty()
                && editor.view().snapshot().orElseThrow().version() == version);
        geometry(workflow.screen());
        observeFooters("wide");
        driver.capture("setting-facts-wide.png", () -> stage = 2);
        stage = 99;
      }
      case 2 -> {
        input = (EditBox) editor.form().fieldControl(PATHS.getFirst()).orElseThrow();
        click(workflow.screen(), Objects.requireNonNull(informationFor(workflow.screen(), input)));
        stage++;
      }
      case 3 -> {
        if (workflow.inspectedField().isEmpty()) return false;
        check(
            "Information keeps the original selected field",
            workflow.inspectedField().orElseThrow().path().equals(PATHS.getFirst()));
        check(
            "Information contains the same cached fact explanation",
            measuredText(workflow.screen()).stream()
                .anyMatch(t -> t.contains("Illustrative installation applicability")));
        var other =
            factWidgets().stream()
                .filter(w -> w.getMessage().getString().contains("New worlds only"))
                .findFirst()
                .orElseThrow();
        check("another fact can receive keyboard focus", focus(workflow.screen(), other));
        // Native mouse movement stays within this fixture; it never sends an Information action.
        var visible =
            factWidgets().stream()
                .filter(
                    w ->
                        w.getX() >= 0
                            && w.getY() >= 0
                            && w.getX() + w.getWidth() <= workflow.screen().width
                            && w.getY() + w.getHeight() <= workflow.screen().height)
                .findFirst()
                .orElseThrow();
        NativeClientProbe.movePointer(
            client, workflow.screen(), visible.getX() + 1, visible.getY() + 1);
        check(
            "hover and focus preserve Information subject",
            workflow.inspectedField().orElseThrow().path().equals(PATHS.getFirst())
                && infoCalls == 1);
        driver.capture(
            "setting-facts-information.png",
            () -> {
              check(
                  "Information close action receives native focus",
                  focus(workflow.screen(), button(workflow.screen(), "Close information")));
              informationScale = client.options.guiScale().get();
              client.options.guiScale().set(4);
              NativeClientProbe.reflow(client);
              stage = 30;
            });
        stage = 99;
      }
      case 30 -> {
        if (workflow.screen().width >= 488) return false;
        var close = button(workflow.screen(), "Close information");
        var field = editor.form().fieldControl(PATHS.getFirst()).orElseThrow();
        check(
            "compact Information shares the original editing surface",
            workflow.screen().children().stream()
                .filter(
                    net.minecraft.client.gui.components.events.ContainerEventHandler.class
                        ::isInstance)
                .map(net.minecraft.client.gui.components.events.ContainerEventHandler.class::cast)
                .anyMatch(
                    parent -> widgets(parent).contains(close) && widgets(parent).contains(field)));
        check(
            "compact Information keeps its subject, native focus, and original capture",
            workflow.inspectedField().orElseThrow().path().equals(PATHS.getFirst())
                && close.isFocused()
                && infoCalls == 1);
        geometry(workflow.screen());
        observeFooters("compact-information");
        driver.capture(
            "setting-facts-information-compact.png",
            () -> {
              client.options.guiScale().set(informationScale);
              NativeClientProbe.reflow(client);
              stage = 4;
            });
        stage = 99;
      }
      case 4 -> {
        click(workflow.screen(), button(workflow.screen(), "Close information"));
        replace(
            workflow.screen(),
            (EditBox) editor.form().fieldControl(PATHS.getFirst()).orElseThrow(),
            reopen ? "Reopened edit" : "Edited draft");
        stage++;
      }
      case 5 -> {
        if (editor.busy() || !raw().equals(reopen ? "Reopened edit" : "Edited draft")) return false;
        version = editor.view().snapshot().orElseThrow().version();
        choose("Labeled facts");
        stage++;
      }
      case 6 -> {
        if (factWidgets().stream()
            .noneMatch(w -> w.getMessage().getString().equals("Applies to: Client"))) return false;
        checkFactTooltips("labeled");
        check(
            "mode changes preserve the original dirty draft and history",
            editor.dirty() && editor.view().snapshot().orElseThrow().version() == version);
        check(
            "explicit mode choice writes only the library preference",
            Files.readString(preferencePath).contains("facts=labeled_facts")
                && Arrays.equals(initialBytes, Files.readAllBytes(path)));
        NativeClientProbe.size(client, width, height);
        guiWidth = workflow.screen().width;
        initialScale = client.options.guiScale().get();
        NativeClientProbe.resize(client, 640, 480);
        stage++;
      }
      case 7 -> {
        if (workflow.screen().width >= guiWidth) return false;
        geometry(workflow.screen());
        observeFooters("narrow");
        check(
            "narrow labels retain the original draft and native input",
            raw().equals(reopen ? "Reopened edit" : "Edited draft")
                && editor.view().snapshot().orElseThrow().version() == version);
        driver.capture(
            "setting-facts-narrow.png",
            () -> {
              client.options.guiScale().set(4);
              NativeClientProbe.reflow(client);
              stage = 8;
            });
        stage = 99;
      }
      case 8 -> {
        geometry(workflow.screen());
        observeFooters("high-scale");
        check(
            "high scale retains explicit restrictions and owner identity",
            factWidgets().stream()
                    .anyMatch(w -> w.getMessage().getString().contains("New worlds only"))
                && workflow.editor(DEFINITION.id()) == editor);
        driver.capture(
            "setting-facts-scaled.png",
            () -> {
              client.options.guiScale().set(initialScale);
              NativeClientProbe.resize(client, width[0], height[0]);
              NativeClientProbe.reflow(client);
              stage = 9;
            });
        stage = 99;
      }
      case 9 -> {
        if (workflow.screen().width != guiWidth) return false;
        failProvider = true;
        stage++;
      }
      case 10 -> {
        // A retained workflow exposes its actual SettingsView through SettingsForm. Observe the
        // same original failure map without pretending that the borrowed view is a native screen.
        var failures = (Map<?, ?>) observed(editor.form(), "entryFactFailures");
        if (!failures.containsKey(PATHS.get(5))) return false;
        check(
            "failed fact provider retains its original cause without invalidating editing",
            failures.get(PATHS.get(5)) == failure && editor.canSubmit());
        check(
            "failed provider has one persistent local action line",
            factWidgets().stream()
                .anyMatch(
                    w ->
                        w.getMessage()
                            .getString()
                            .equals("Setting information could not be updated.")));
        choose("Save settings");
        stage++;
      }
      case 11 -> {
        if (editor.busy() || editor.dirty() || editor.view().lastReceipt().isEmpty()) return false;
        var receipt = editor.view().lastReceipt().orElseThrow();
        check(
            "save remains independently SAVED and STAGED",
            receipt.persistence() == CommitReceipt.Persistence.SAVED
                && receipt.application() == CommitReceipt.Application.STAGED
                && settings.runtime().isEmpty());
        if (lastLabelFacts.status().isEmpty()) return false;
        check(
            "saved pending line reflects the actual receipt without invented running state",
            lastLabelFacts.status().orElseThrow().state()
                == ClientEntryFacts.State.PENDING_APPLICATION);
        retiredFact = factWidgets().getFirst();
        driver.capture("setting-facts-saved.png", () -> stage = 12);
        stage = 99;
      }
      case 12 -> {
        workflow.close();
        NativeScreens.open(client, parent);
        check(
            "retirement removes the original Information subject and input tree",
            !editor.isOpen() && !widgets(parent).contains(retiredFact));
        check(
            "source save survives UI retirement",
            !Arrays.equals(initialBytes, Files.readAllBytes(path)));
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
    report.add("tooltipObservations", tooltipObservations);
    report.add("checks", checks);
    report.add("footerObservations", footerObservations);
    report.addProperty("providerCalls", calls);
    report.addProperty("informationCalls", infoCalls);
    report.addProperty("reopen", reopen);
    report.addProperty(
        "scope",
        "Actual local staged-file owner, measured native facts/modes/focus/Information/save/retirement. Side/world/optional-policy examples are illustrative declarations, not remote authority, startup application, or dependency admission.");
    return report;
  }

  public String diagnostic() {
    return "setting facts stage=" + stage + ", calls=" + calls + ", information=" + infoCalls;
  }

  public void close() {
    if (workflow != null) workflow.close();
  }
}
