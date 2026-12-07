package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Real native hosts over controlled cached READ admissions, never a document writer. */
final class PlatformFlowDisclosureChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:flow_disclosure");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final ViewStateKey<Integer> KEY =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));
  private static final List<String> MODES =
      List.of("show", "switch", "keyed", "row-failed", "key-failed", "disclosure");

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "FLOW_DISCLOSURE", PlatformFlowDisclosureChecks::new);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static final class Source implements UiRead<List<String>> {
    final ViewStateKey<List<String>> key =
        new ViewStateKey<>(
            DocumentId.parse("fixture:flow_items"), ValueTypes.list(ValueTypes.text(128), 4));
    boolean allowed = true;
    UiDisclosure admission = capture();
    List<String> value = List.of("Private stable key:Private old");
    long revision = 1;
    int polls;

    private UiDisclosure capture() {
      return UiDisclosure.capture(
          () -> {
            if (!allowed) throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
          });
    }

    void readmit() {
      allowed = true;
      admission = capture();
      value = List.of("Private stable key:Private current");
      revision++;
    }

    public UiObservation<List<String>> snapshot() {
      polls++;
      return new UiObservation.Available<>(key.capture(value), revision);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private static final class State {
    final boolean framework;
    final String mode;
    final Source source = new Source();
    UiScope scope;
    UiLocal<Integer> ancestor;
    UiRead<List<String>> read;
    UiRowFailure rowPacket;
    UiDisclosureFailure disclosurePacket;
    UiViewFailure viewPacket;
    int closed, actions, updates, suspends;
    boolean broken;

    State(int index) {
      framework = index < MODES.size();
      mode = MODES.get(index % MODES.size());
      broken = mode.equals("row-failed") || mode.equals("key-failed") || mode.equals("disclosure");
    }

    String name() {
      return (framework ? "framework-" : "caller-") + mode;
    }
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray(), cases = new JsonArray();
  private State state;
  private ClientEditingWorkflow workflow;
  private ExternalScreen external;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private int index, stage, frozenUpdates;
  private long frame;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private boolean complete;

  private PlatformFlowDisclosureChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean valid) {
    if (!valid) throw new AssertionError(state == null ? name : state.name() + ": " + name);
    checks.add((state == null ? "" : state.name() + ": ") + name);
  }

  private ViewSpec privateBody(UiScope scope, State s, String caption) {
    return Views.managed(
        "interest",
        new UiMountLifecycle() {
          public void update() {
            s.updates++;
          }

          public void suspend() {
            s.suspends++;
          }
        },
        Views.text("private", Component.empty(), text(caption)));
  }

  private ViewSpec content(UiScope scope, State s) {
    s.scope = scope;
    scope.onRetire(() -> s.closed++);
    s.ancestor =
        scope.local(
            new ViewStateKey<>(
                DocumentId.parse("fixture:flow_ancestor"), ValueTypes.integer(0, 10)),
            7);
    s.read = scope.observe(s.source.key, s.source);
    var yes =
        scope.local(
            new ViewStateKey<>(DocumentId.parse("fixture:flow_yes"), ValueTypes.bool()), true);
    var condition =
        scope.derive(
            new ViewStateKey<>(DocumentId.parse("fixture:flow_condition"), ValueTypes.bool()),
            List.of(s.read),
            inputs ->
                s.mode.equals("switch")
                    ? inputs.value(s.read).isEmpty()
                    : !inputs.value(s.read).isEmpty());
    ViewSpec selected =
        switch (s.mode) {
          case "show" ->
              Views.show(
                  "selection",
                  condition,
                  child -> privateBody(child, s, s.read.snapshot().value().getFirst()),
                  child -> Views.text("empty", Component.empty(), text("Empty selection")));
          case "switch" ->
              Views.switchOn(
                  "selection",
                  List.of(
                      new ViewSpec.Case(
                          "prefix",
                          condition,
                          child -> Views.text("unused", Component.empty(), text("Unused"))),
                      new ViewSpec.Case(
                          "selected",
                          yes,
                          child -> privateBody(child, s, s.read.snapshot().value().getFirst()))),
                  child -> Views.text("empty", Component.empty(), text("Empty selection")),
                  false);
          case "keyed", "row-failed", "key-failed" ->
              Views.forEach(
                  "items",
                  s.read,
                  ValueTypes.text(128),
                  4,
                  value -> {
                    if (s.mode.equals("key-failed") && s.broken)
                      throw new PolicyRefusal("fixture.key_failed", "Cannot identify " + value);
                    return value.substring(0, value.indexOf(':'));
                  },
                  (child, key, item, logicalIndex) -> {
                    if (s.mode.equals("row-failed") && s.broken)
                      throw new PolicyRefusal(
                          "fixture.row_failed", "Cannot show " + item.snapshot().value());
                    return privateBody(child, s, item.snapshot().value());
                  });
          case "disclosure" ->
              Views.disclosure(
                  "details",
                  UiBindings.local(yes),
                  DisclosureParts.retained(
                      UiText.of(text("Public details")),
                      UiText.of(Component.empty()),
                      UiText.of(Component.empty()),
                      child ->
                          Views.section(
                              "protected",
                              UiText.from(
                                  s.read,
                                  values -> {
                                    if (s.broken)
                                      throw new PolicyRefusal(
                                          "fixture.private_details",
                                          "Cannot show " + values.getFirst());
                                    return text(values.getFirst());
                                  }),
                              List.of(privateBody(child, s, "Admitted private interest")))));
          default -> throw new AssertionError("Unknown mode");
        };
    return Views.column(
        "all",
        List.of(
            Views.action(
                "public_action",
                UiText.of(text("Public action")),
                UiText.of(text("Independent native control")),
                new UiCommand<Void>() {
                  public UiAvailability availability() {
                    return UiAvailability.READY;
                  }

                  public UiActionResult invoke(Void ignored) {
                    s.actions++;
                    return new UiActionResult.Applied();
                  }
                }),
            Views.text("public_reading", Component.empty(), text("Public sibling")),
            selected));
  }

  private Screen screen() {
    return state.framework ? workflow.screen() : external;
  }

  private UiReadingContent reading() {
    return state.framework
        ? workflow.componentReadingContent(DESTINATION)
        : external.mount.readingContent();
  }

  private List<UiRowFailure> rows() {
    return state.framework
        ? workflow.componentRowFailures(DESTINATION)
        : external.mount.rowFailures();
  }

  private List<UiDisclosureFailure> disclosures() {
    return state.framework
        ? workflow.componentDisclosureFailures(DESTINATION)
        : external.mount.disclosureFailures();
  }

  private Optional<UiViewFailure> failure() {
    return state.framework ? workflow.componentFailure(DESTINATION) : external.mount.viewFailure();
  }

  private boolean denied(Supplier<?> read) {
    try {
      read.get();
      return false;
    } catch (PolicyRefusal refused) {
      return true;
    }
  }

  private void oldPacketsDenied() {
    if (state.rowPacket != null)
      check(
          "retained row key/report/cause denied",
          denied(state.rowPacket::rowKey)
              && denied(state.rowPacket::report)
              && denied(state.rowPacket::cause));
    if (state.disclosurePacket != null)
      check(
          "retained disclosure report/cause denied",
          denied(state.disclosurePacket::report) && denied(state.disclosurePacket::cause));
    if (state.viewPacket != null)
      check(
          "retained view report/cause denied",
          denied(state.viewPacket::report) && denied(state.viewPacket::cause));
  }

  private void publicAction() {
    var current = screen();
    var action = button(current, "Public action");
    check(
        "independent actual native control enabled/focused",
        action.active && focus(current, action));
    check("native Space dispatch", NativeClientProbe.key(current, "key.keyboard.space", true));
    NativeClientProbe.key(current, "key.keyboard.space", false);
  }

  private void openCase() {
    state = new State(index);
    if (!state.framework) {
      external = new ExternalScreen(state);
      NativeScreens.open(client, external);
      return;
    }
    var form = PlatformWorkflowExample.settings().form(text("Unopened owner"));
    var layout =
        new ClientWorkflowLayout(
            List.of(
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            PAGE, text("Flow admission"), Component.empty())),
                    List.of(),
                    List.of()),
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            DocumentId.parse("fixture:unused_flow_owner"),
                            text("Settings"),
                            Component.empty())),
                    List.of(
                        new ClientWorkflowLayout.Placement(
                            form.route(), form.route(), form.title(), Optional.empty())),
                    List.of())),
            List.of());
    var selected = state;
    var view =
        ClientCustomView.component(
            new ViewKey<>(DESTINATION, KEY),
            0,
            UiLimits.STANDARD,
            (scope, ignored) -> content(scope, selected));
    var presentation =
        ClientWorkspacePresentation.standard(
                new WorkspaceIdentity(
                    DocumentId.parse("fixture:flow_workspace"), text("Flow admission")))
            .withView(view);
    workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
    NativeScreens.open(client, workflow.screen());
    check(
        "unopened diagnostics empty without admission",
        workflow.componentRowFailures(DESTINATION).isEmpty()
            && workflow.componentDisclosureFailures(DESTINATION).isEmpty()
            && workflow.componentFailure(DESTINATION).isEmpty()
            && workflow.componentReadingContent(DESTINATION).equals(UiReadingContent.EMPTY));
    check(
        "Home observation opens no view/owner/source",
        state.scope == null
            && state.source.polls == 0
            && workflow.documents().stream()
                .noneMatch(ClientEditingWorkflow.DocumentState::opened));
    navigation =
        workflow
            .navigation()
            .open(new ClientDestination.View(DESTINATION))
            .completion()
            .toCompletableFuture();
  }

  private void closeCase() {
    if (workflow != null) {
      workflow.close();
      workflow = null;
    }
    if (external != null) {
      external.removed();
      external = null;
    }
    NativeScreens.open(client, parent);
    check(
        "actual owned UI scopes retired",
        state.closed == 1
            && state.scope.usage().scopes() == 0
            && state.scope.usage().stateBytes() == 0);
    oldPacketsDenied();
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        file =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/workflow_preferences.json");
        bytes = Files.readAllBytes(file);
        attributes = Files.readAttributes(file, BasicFileAttributes.class);
        stage = 1;
      }
      case 1 -> {
        openCase();
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (state.framework && (navigation == null || !navigation.isDone())) return false;
        if (state.scope == null || PlatformFrameObservations.sequence() - frame < 6) return false;
        if (state.framework)
          check(
              "actual view revealed",
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        if (state.mode.equals("row-failed")) {
          state.rowPacket = rows().getFirst();
          check(
              "actual row packet useful while admitted",
              state.rowPacket.rowKey().equals("Private stable key")
                  && state.rowPacket.cause().orElseThrow().getMessage().contains("Private old"));
        } else if (state.mode.equals("key-failed")) {
          state.viewPacket = failure().orElseThrow();
          check(
              "actual key failure useful while admitted",
              state.viewPacket.cause().getMessage().contains("Private old"));
        } else if (state.mode.equals("disclosure")) {
          state.disclosurePacket = disclosures().getFirst();
          check(
              "actual disclosure report useful while admitted",
              state
                  .disclosurePacket
                  .report()
                  .issues()
                  .getFirst()
                  .fallback()
                  .contains("Private old"));
        } else
          check(
              "copied private content admitted",
              reading().narrationMessage().getString().contains("Private old")
                  && state.updates > 0);
        int polls = state.source.polls;
        state.source.allowed = false;
        var current = reading().narrationMessage().getString();
        check(
            "immediate copied private reading withdrawn",
            !current.contains("Private old")
                && !current.contains("Private stable key")
                && current.contains("Public sibling"));
        oldPacketsDenied();
        check(
            "current private packet counts withdrawn", rows().isEmpty() && disclosures().isEmpty());
        check("inspection does not poll source", polls == state.source.polls);
        publicAction();
        frame = PlatformFrameObservations.sequence();
        stage = 3;
      }
      case 3 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check("independent native action survived withdrawal", state.actions == 1);
        frozenUpdates = state.updates;
        state.source.allowed = true;
        frame = PlatformFrameObservations.sequence();
        stage = 4;
      }
      case 4 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "predicate restoration cannot revive content or work",
            !reading().narrationMessage().getString().contains("Private old")
                && state.updates == frozenUpdates);
        oldPacketsDenied();
        state.broken = false;
        state.source.readmit();
        frame = PlatformFrameObservations.sequence();
        stage = 5;
      }
      case 5 -> {
        if (PlatformFrameObservations.sequence() - frame < 6 || state.updates <= frozenUpdates)
          return false;
        check(
            "fresh source admission rebuilds same-key content",
            reading().narrationMessage().getString().contains("Private current"));
        check(
            "ancestor scope/local retained without actor",
            state.closed == 0
                && state.ancestor.snapshot().value() == 7
                && (!state.framework
                    || workflow.documents().stream()
                        .noneMatch(ClientEditingWorkflow.DocumentState::opened)));
        oldPacketsDenied();
        publicAction();
        check("fresh recovery preserves independent action", state.actions == 2);
        frozenUpdates = state.updates;
        state.source.allowed = false;
        reading();
        frame = PlatformFrameObservations.sequence();
        stage = 6;
      }
      case 6 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        frozenUpdates = state.updates;
        frame = PlatformFrameObservations.sequence();
        stage = 7;
      }
      case 7 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "recovered private callbacks stop after actual withdrawal",
            state.updates == frozenUpdates && state.suspends > 0);
        stage = 8;
        if (state.mode.equals("disclosure"))
          driver.capture("flow-" + state.name() + ".png", () -> {});
      }
      case 8 -> {
        var result = new JsonObject();
        result.addProperty("case", state.name());
        for (var flag :
            List.of(
                "immediateWithdrawal",
                "noInspectionPolls",
                "oldPacketsDenied",
                "predicateCannotRevive",
                "freshAdmission",
                "ancestorRetained",
                "publicNativeAction",
                "callbacksStopped")) result.addProperty(flag, true);
        result.addProperty("actions", state.actions);
        result.addProperty("sourcePolls", state.source.polls);
        closeCase();
        result.addProperty("retired", true);
        cases.add(result);
        if (++index < MODES.size() * 2) {
          stage = 1;
          return false;
        }
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "unopened document source unchanged",
            java.util.Arrays.equals(bytes, Files.readAllBytes(file))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && java.util.Objects.equals(attributes.fileKey(), after.fileKey()));
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private final class ExternalScreen extends NativeFormScreen {
    final State selected;
    final OwnerContext host =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual native thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    ExternalScreen(State selected) {
      super(text("Caller-owned flow admission"));
      this.selected = selected;
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(host))
                .limits(UiLimits.STANDARD)
                .component((scope, ignored) -> content(scope, selected), "fixed")
                .bounds(bounds)
                .theme(ClientTheme.standard())
                .build();
      else mount.reflow(bounds, ClientTheme.standard());
      addRenderableWidget(mount);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (mount != null) mount.close();
      host.close();
    }
  }

  public JsonObject report() {
    var out = new JsonObject();
    out.addProperty("passed", complete);
    out.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    out.add("checks", checks.deepCopy());
    out.add("cases", cases.deepCopy());
    out.addProperty("sourceUnchanged", complete);
    out.addProperty("retired", complete);
    out.addProperty("index", index);
    out.addProperty("stage", stage);
    out.addProperty(
        "scope",
        "Actual framework/caller native mounts over controlled cached READ changes; callback/UI retirement, not entered worker/GPU release, physical audio, denied pixel erasure, or consumer integration.");
    return out;
  }

  public int tickBudget() {
    return 1500;
  }

  public String diagnostic() {
    return "flow admission index="
        + index
        + " stage="
        + stage
        + " polls="
        + (state == null ? 0 : state.source.polls)
        + " updates="
        + (state == null ? 0 : state.updates);
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    NativeScreens.open(client, parent);
  }
}
