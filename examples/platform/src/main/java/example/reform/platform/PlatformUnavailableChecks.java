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

/** Actual unavailable observations, distinct from view-evaluation failures or authority denials. */
public final class PlatformUnavailableChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:unavailable");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final ViewStateKey<Integer> KEY =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));
  private static final List<String> MODES = List.of("plain", "disclosure", "cleanup");

  private static Component text(String value) {
    return Component.literal(value);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "UNAVAILABLE", PlatformUnavailableChecks::new);
  }

  private static final class Source implements UiRead<String> {
    final ViewStateKey<String> key =
        new ViewStateKey<>(DocumentId.parse("fixture:unavailable_source"), ValueTypes.text(128));
    boolean allowed = true, ready;
    UiDisclosure admission = capture();
    String value = "Private source Cedar";
    final IllegalStateException cause = new IllegalStateException(value);
    long revision = 1;
    int polls;

    private UiDisclosure capture() {
      return UiDisclosure.capture(
          () -> {
            if (!allowed) throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
          });
    }

    void recover() {
      allowed = true;
      admission = capture();
      ready = true;
      value = "Recovered source Cedar";
      revision++;
    }

    public UiObservation<String> snapshot() {
      polls++;
      return ready
          ? new UiObservation.Available<>(key.capture(value), revision)
          : new UiObservation.Unavailable<>(
              new PolicyRefusal("fixture.source_unavailable", value).report(),
              Optional.of(cause),
              revision);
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
    UiDisclosureFailure packet;
    UiViewFailure releaseFailure;
    int closed, released, actions;

    State(int index) {
      framework = index < MODES.size();
      mode = MODES.get(index % MODES.size());
      source.ready = mode.equals("cleanup");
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
  private int index, stage;
  private long frame;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private boolean complete;

  private PlatformUnavailableChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String message, boolean valid) {
    if (!valid) throw new AssertionError(state.name() + ": " + message);
    checks.add(state.name() + ": " + message);
  }

  private boolean denied(Supplier<?> read) {
    try {
      read.get();
      return false;
    } catch (PolicyRefusal refused) {
      return true;
    }
  }

  private Screen screen() {
    return state.framework ? workflow.screen() : external;
  }

  private UiReadingContent reading() {
    return state.framework
        ? workflow.componentReadingContent(DESTINATION)
        : external.mount.readingContent();
  }

  private Optional<UiViewFailure> failure() {
    return state.framework ? workflow.componentFailure(DESTINATION) : external.mount.viewFailure();
  }

  private List<UiDisclosureFailure> packets() {
    return state.framework
        ? workflow.componentDisclosureFailures(DESTINATION)
        : external.mount.disclosureFailures();
  }

  private ViewSpec nested(UiRead<String> read) {
    return Views.column(
        "outer",
        List.of(
            Views.section(
                "public_section",
                UiText.of(text("Public heading")),
                List.of(
                    Views.column(
                        "inner",
                        List.of(
                            Views.text(
                                "value",
                                UiText.of(Component.empty()),
                                UiText.from(read, Component::literal))))))));
  }

  private ViewSpec content(UiScope scope, State s) {
    s.scope = scope;
    scope.onRetire(() -> s.closed++);
    var read = scope.observe(s.source.key, s.source);
    ViewSpec body;
    if (s.mode.equals("cleanup")) {
      var items =
          scope.derive(
              new ViewStateKey<>(
                  DocumentId.parse("fixture:unavailable_rows"),
                  ValueTypes.list(ValueTypes.text(128), 2)),
              List.of(read),
              values -> List.of(values.value(read)));
      body =
          Views.forEach(
              "rows",
              items,
              ValueTypes.text(128),
              2,
              value -> "stable",
              (child, id, item, position) -> {
                child.onRetire(
                    () -> {
                      s.released++;
                      throw new IllegalStateException("Private owned row release failed");
                    });
                return Views.text("value", Component.empty(), text(item.snapshot().value()));
              });
    } else if (s.mode.equals("disclosure")) {
      var expanded =
          scope.local(
              new ViewStateKey<>(
                  DocumentId.parse("fixture:unavailable_expanded"), ValueTypes.bool()),
              true);
      body =
          Views.disclosure(
              "details",
              UiBindings.local(expanded),
              DisclosureParts.retained(
                  UiText.of(text("Public details")),
                  UiText.of(Component.empty()),
                  UiText.of(Component.empty()),
                  child -> nested(read)));
    } else body = nested(read);
    return Views.column(
        "all",
        List.of(
            Views.action(
                "public_action",
                UiText.of(text("Public action")),
                UiText.of(Component.empty()),
                new UiCommand<Void>() {
                  public UiAvailability availability() {
                    return UiAvailability.READY;
                  }

                  public UiActionResult invoke(Void ignored) {
                    s.actions++;
                    return new UiActionResult.Applied();
                  }
                }),
            body,
            Views.text("public", Component.empty(), text("Public sibling"))));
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
                            PAGE, text("Unavailable inputs"), Component.empty())),
                    List.of(),
                    List.of()),
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            DocumentId.parse("fixture:unavailable_owner"),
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
                    DocumentId.parse("fixture:unavailable_workspace"), text("Unavailable inputs")))
            .withView(view);
    workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
    NativeScreens.open(client, workflow.screen());
    check(
        "Home opens no source or document",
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

  private void publicAction() {
    var action = button(screen(), "Public action");
    check("public native action focused and active", action.active && focus(screen(), action));
    check("native Space activation", NativeClientProbe.key(screen(), "key.keyboard.space", true));
    NativeClientProbe.key(screen(), "key.keyboard.space", false);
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
        "owned state and scopes retired",
        state.closed == 1
            && state.scope.usage().stateBytes() == 0
            && state.scope.usage().scopes() == 0);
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
              "actual component revealed",
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        if (state.mode.equals("cleanup")) {
          state.source.ready = false;
          state.source.revision++;
          frame = PlatformFrameObservations.sequence();
          stage = 5;
        } else {
          if (state.mode.equals("disclosure")) {
            state.packet = packets().getFirst();
            check(
                "actual unavailable packet useful while admitted",
                state
                    .packet
                    .report()
                    .issues()
                    .getFirst()
                    .fallback()
                    .contains("Private source Cedar"));
          } else
            check(
                "actual unavailable root feedback useful while admitted",
                reading().narrationMessage().getString().contains("Private source Cedar"));
          check("service unavailable is not a construction failure", failure().isEmpty());
          int polls = state.source.polls;
          state.source.allowed = false;
          if (state.packet != null)
            check(
                "old report and cause denied before update",
                denied(state.packet::report) && denied(state.packet::cause) && packets().isEmpty());
          var current = reading().narrationMessage().getString();
          check(
              "root reading withdraws private report before update",
              !current.contains("Private source Cedar") && current.contains("Public sibling"));
          check("inspection never polls source", polls == state.source.polls);
          publicAction();
          check("independent action still dispatches", state.actions == 1);
          if (state.packet != null)
            check(
                "independent disclosure trigger remains active",
                button(screen(), "Hide Public details").active);
          state.source.recover();
          frame = PlatformFrameObservations.sequence();
          stage = 3;
        }
      }
      case 3 -> {
        if (PlatformFrameObservations.sequence() - frame < 6) return false;
        if (!reading().narrationMessage().getString().contains("Recovered source Cedar"))
          return false;
        if (state.packet != null)
          check(
              "fresh admission never revives old diagnostic",
              denied(state.packet::report) && denied(state.packet::cause));
        check(
            "actual recovery retains same owner and unopened editor",
            state.closed == 0
                && failure().isEmpty()
                && (!state.framework
                    || workflow.documents().stream()
                        .noneMatch(ClientEditingWorkflow.DocumentState::opened)));
        stage = 4;
        driver.capture("unavailable-" + state.name() + ".png", () -> {});
      }
      case 4 -> finishCase();
      case 5 -> {
        if (PlatformFrameObservations.sequence() - frame < 6) return false;
        state.releaseFailure = failure().orElseThrow();
        check(
            "failed row release classified as cleanup",
            state.releaseFailure.kind() == UiViewFailure.Kind.CLEANUP
                && state
                    .releaseFailure
                    .summary()
                    .issues()
                    .getFirst()
                    .code()
                    .equals("ui.cleanup_failed")
                && state.released == 1);
        state.source.allowed = false;
        int polls = state.source.polls;
        check(
            "partial release cause and report fail closed",
            denied(state.releaseFailure::cause) && denied(state.releaseFailure::report));
        check(
            "cleanup feedback remains nonprivate",
            !reading().narrationMessage().getString().contains("Private source Cedar"));
        check("cleanup inspection never polls source", polls == state.source.polls);
        stage = 4;
        driver.capture("unavailable-" + state.name() + ".png", () -> {});
      }
      case 6 -> {
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "source bytes time and identity unchanged",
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

  private void finishCase() {
    var row = new JsonObject();
    row.addProperty("case", state.name());
    row.addProperty("guarded", true);
    row.addProperty("inspectionPolls", 0);
    row.addProperty("cleanup", state.mode.equals("cleanup"));
    row.addProperty("recovered", !state.mode.equals("cleanup"));
    closeCase();
    row.addProperty("retired", true);
    cases.add(row);
    stage = ++index < MODES.size() * 2 ? 1 : 6;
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
      super(text("Caller-owned unavailable inputs"));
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
        "Actual public framework/caller mounts with unavailable cached service observations, native sibling actions, bounded recovery and throwing row retirement. No arbitrary Throwable sandbox, entered resource/GPU release, spoken audio or consumer qualification.");
    return out;
  }

  public String diagnostic() {
    return "unavailable index=" + index + " stage=" + stage;
  }

  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    NativeScreens.open(client, parent);
  }
}
