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

/** Controlled cached READ fault at the real queue boundaries; no replacement queue or narrator. */
public final class PlatformQueuedStatusChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:queued_status");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final ViewStateKey<Integer> KEY =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));
  private static final List<String> MODES = List.of("observe", "poll", "reentrant");
  private static PlatformQueuedStatusChecks active;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "QUEUED_STATUS", PlatformQueuedStatusChecks::new);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static final class Source implements UiRead<String> {
    final ViewStateKey<String> key;
    boolean allowed = true;
    UiDisclosure admission = capture();
    String value;
    long revision = 1;
    int polls;

    Source(String name) {
      key = new ViewStateKey<>(DocumentId.parse("fixture:queued_" + name), ValueTypes.text(160));
      value = "Private " + name;
    }

    private UiDisclosure capture() {
      return UiDisclosure.capture(
          () -> {
            if (!allowed) throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
          });
    }

    void readmit(String next) {
      allowed = true;
      admission = capture();
      value = next;
      revision++;
    }

    public UiObservation<String> snapshot() {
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
    final Source a = new Source("a"), b = new Source("b");
    final IllegalStateException first = new IllegalStateException("Private first cleanup"),
        second = new IllegalStateException("Private second cleanup");
    UiScope scope;
    UiLocal<Boolean> live;
    UiViewFailure early, latest, boundaryPacket;
    boolean boundaryPacketGuarded;
    int closed, actions, injections, inspectionPolls;
    final int[] updates = new int[2], suspends = new int[2];
    boolean armed;
    long firstObservedAt = -1;

    State(int index) {
      framework = index < MODES.size();
      mode = MODES.get(index % MODES.size());
    }

    String name() {
      return (framework ? "framework-" : "caller-") + mode;
    }

    String oldText() {
      return "Recovery status: Private old " + name();
    }

    String currentText() {
      return "Recovery status: Private current " + name();
    }

    String publicText() {
      return "Recovery status: Public " + name();
    }
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray(), cases = new JsonArray();
  private final java.util.Set<String> recordedChecks = new java.util.LinkedHashSet<>();
  private State state;
  private ClientEditingWorkflow workflow;
  private ExternalScreen external;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private int index, stage, statusOffset;
  private long frame;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private boolean complete;

  private PlatformQueuedStatusChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    active = this;
    PlatformStatusObservations.begin();
  }

  private void check(String message, boolean valid) {
    if (!valid) throw new AssertionError((state == null ? "" : state.name() + ": ") + message);
    var label = (state == null ? "" : state.name() + ": ") + message;
    if (recordedChecks.add(label)) checks.add(label);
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

  private UiViewFailure failure() {
    return (state.framework ? workflow.componentFailure(DESTINATION) : external.mount.viewFailure())
        .orElseThrow();
  }

  /** Test-only boundary injection changes only this fixture's cached authority predicate. */
  public static void observedQueue(long now) {
    var run = active;
    if (run == null || run.state == null || !run.state.armed || !run.state.mode.equals("observe"))
      return;
    if (NativeScreens.current(run.client) != run.screen()) return;
    int polls = run.state.a.polls + run.state.b.polls;
    boolean live = run.reading().narrationMessage().getString().contains(run.state.oldText());
    run.state.inspectionPolls += run.state.a.polls + run.state.b.polls - polls;
    if (!live) return;
    if (run.state.firstObservedAt < 0) run.state.firstObservedAt = now;
    // Use the actual same monotonic observation timestamp, not an arbitrary sleep or guessed tick.
    if (now - run.state.firstObservedAt < 250) return;
    run.state.a.allowed = false;
    run.state.injections++;
    run.state.armed = false;
  }

  /** Runs after the real poll returned, before the actual native request callback. */
  public static void polledQueue(long now, boolean selected) {
    var run = active;
    if (run == null
        || run.state == null
        || !run.state.armed
        || !run.state.mode.equals("poll")
        || !selected) return;
    if (NativeScreens.current(run.client) != run.screen()) return;
    run.state.a.allowed = false;
    run.state.injections++;
    run.state.armed = false;
  }

  private ViewSpec content(UiScope scope, State s) {
    s.scope = scope;
    scope.onRetire(() -> s.closed++);
    var a = scope.observe(s.a.key, s.a);
    var b = scope.observe(s.b.key, s.b);
    s.live =
        scope.local(
            new ViewStateKey<>(DocumentId.parse("fixture:queued_live"), ValueTypes.bool()), false);
    ViewSpec body;
    if (s.mode.equals("reentrant")) {
      var sections = new java.util.ArrayList<ViewSpec>();
      sections.add(
          Views.errored(
              "retained_boundary",
              child -> {
                throw s.first;
              },
              (child, failure, reset) -> {
                s.boundaryPacket = failure;
                return Views.text("unavailable", Component.empty(), text("View unavailable"));
              }));
      for (int i = 0; i < 2; i++) {
        int item = i;
        var read = i == 0 ? a : b;
        sections.add(
            Views.section(
                "private" + i,
                UiText.from(read, Component::literal),
                List.of(
                    Views.managed(
                        "interest",
                        new UiMountLifecycle() {
                          public void update() {
                            s.updates[item]++;
                          }

                          public void suspend() {
                            s.suspends[item]++;
                            if (item == 1) s.early = failure();
                            throw item == 0 ? s.first : s.second;
                          }
                        },
                        Views.text("body", Component.empty(), text("Owned interest " + i))))));
      }
      body = Views.column("interests", sections);
    } else {
      var privateStamp =
          scope.derive(
              UiStatusStamp.key(DocumentId.parse("fixture:queued_private_stamp")),
              List.of(a),
              inputs -> new UiStatusStamp("fixture:private", a.snapshot().revision(), "ready"));
      var publicStamp =
          scope.derive(
              UiStatusStamp.key(DocumentId.parse("fixture:queued_public_stamp")),
              List.of(),
              inputs -> new UiStatusStamp("fixture:public", 1, "ready"));
      body =
          Views.show(
              "live",
              s.live,
              child ->
                  Views.column(
                      "statuses",
                      List.of(
                          Views.liveStatus(
                              "private",
                              privateStamp,
                              UiText.from(a, Component::literal),
                              UiText.of(Component.empty())),
                          Views.liveStatus(
                              "public",
                              publicStamp,
                              UiText.of(text(s.publicText())),
                              UiText.of(Component.empty())))),
              child ->
                  Views.text("waiting", Component.empty(), text("Status delivery not activated")));
    }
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
            body));
  }

  private void openCase() {
    state = new State(index);
    state.a.value = state.oldText();
    statusOffset = PlatformStatusObservations.size();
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
                            PAGE, text("Queued status"), Component.empty())),
                    List.of(),
                    List.of()),
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            DocumentId.parse("fixture:queued_unused_owner"),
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
                    DocumentId.parse("fixture:queued_workspace"), text("Queued status")))
            .withView(view);
    workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
    NativeScreens.open(client, workflow.screen());
    check(
        "Home opens no view/document/source",
        state.scope == null
            && state.a.polls == 0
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
    var current = screen();
    var action = button(current, "Public action");
    check("public native action enabled/focused", action.active && focus(current, action));
    check("native Space dispatch", NativeClientProbe.key(current, "key.keyboard.space", true));
    NativeClientProbe.key(current, "key.keyboard.space", false);
  }

  private void closeCase() {
    state.armed = false;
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
        "owned UI state/scopes retired",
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
        if (state.mode.equals("reentrant")) {
          if (state.updates[0] == 0 || state.updates[1] == 0) return false;
          check(
              "construction boundary retains the actual cause before later cleanup",
              state.boundaryPacket != null && state.boundaryPacket.cause() == state.first);
          if (state.framework) {
            try {
              workflow.navigation().open(new ClientDestination.Home());
            } catch (RuntimeException expected) {
              driver.progress("Actual native navigation cleanup reports " + expected);
            }
          } else {
            try {
              external.mount.visible(false);
            } catch (RuntimeException expected) {
              check("native caller hide reports real cleanup failure", expected == state.first);
            }
          }
          frame = PlatformFrameObservations.sequence();
          stage = 6;
        } else {
          publicAction();
          state.armed = true;
          state.live.replace(true);
          frame = PlatformFrameObservations.sequence();
          stage = 3;
        }
      }
      case 3 -> {
        check(
            "denied old status never reaches actual native request",
            !PlatformStatusObservations.since(statusOffset, state.oldText()));
        if (state.injections == 0
            || !PlatformStatusObservations.since(statusOffset, state.publicText())) return false;
        check(
            "exact controlled queue boundary injected once",
            state.injections == 1 && state.inspectionPolls == 0);
        int reads = state.a.polls + state.b.polls;
        check(
            "current private reading withdrawn and public reading retained",
            !reading().narrationMessage().getString().contains(state.oldText())
                && reading().narrationMessage().getString().contains(state.publicText()));
        check("current inspection polls no source", reads == state.a.polls + state.b.polls);
        publicAction();
        check("independent native action retained", state.actions == 2);
        state.a.readmit(state.currentText());
        stage = 4;
      }
      case 4 -> {
        check(
            "old status remains absent at native request boundary",
            !PlatformStatusObservations.since(statusOffset, state.oldText()));
        if (!PlatformStatusObservations.since(statusOffset, state.currentText())) return false;
        check("fresh admitted status reaches actual native request", true);
        check(
            "source recovery keeps same UI root and unopened document",
            state.closed == 0
                && (!state.framework
                    || workflow.documents().stream()
                        .noneMatch(ClientEditingWorkflow.DocumentState::opened)));
        stage = 5;
        driver.capture("queued-" + state.name() + ".png", () -> {});
      }
      case 5 -> {
        finishCase(false);
      }
      case 6 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "both real cleanup callbacks attempted exactly once",
            java.util.Arrays.equals(state.suspends, new int[] {1, 1}));
        check("later cleanup really retained a provisional packet", state.early != null);
        check(
            "same actual primary gained the second cause",
            java.util.Arrays.asList(state.first.getSuppressed()).contains(state.second));
        state.latest = failure();
        check(
            "completed aggregate remains useful while admitted",
            state.latest.cause() == state.first);
        int reads = state.a.polls + state.b.polls;
        check(
            "old packet cannot borrow later aggregate admission",
            denied(state.early::cause) && denied(state.early::report));
        check(
            "earlier construction packet cannot expose framework-added cleanup causes",
            denied(state.boundaryPacket::cause) && denied(state.boundaryPacket::report));
        state.boundaryPacketGuarded = true;
        state.b.allowed = false;
        check(
            "completed aggregate preserves suppressed source admission",
            denied(state.latest::cause) && denied(state.latest::report));
        check("diagnostic access polls no source", reads == state.a.polls + state.b.polls);
        state.b.allowed = true;
        check(
            "predicate restoration cannot revive old diagnostic",
            denied(state.early::cause) && denied(state.latest::cause));
        check(
            "nonprivate outcome remains available",
            state.early.summary().issues().getFirst().code().equals("ui.cleanup_failed"));
        finishCase(true);
      }
      case 7 -> {
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "unopened document file unchanged",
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

  private void finishCase(boolean diagnostic) {
    var row = new JsonObject();
    row.addProperty("case", state.name());
    row.addProperty("boundaryInjections", state.injections);
    row.addProperty("inspectionPolls", state.inspectionPolls);
    row.addProperty("reentrant", diagnostic);
    row.addProperty("constructionPacketGuarded", state.boundaryPacketGuarded);
    row.addProperty("guarded", true);
    row.addProperty("recovered", !diagnostic);
    closeCase();
    row.addProperty("retired", true);
    cases.add(row);
    if (++index < MODES.size() * 2) stage = 1;
    else stage = 7;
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
      super(text("Caller-owned queued status"));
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
      mount.statusAnnouncements(this);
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
    out.add("nativeStatusRequests", PlatformStatusObservations.report());
    out.addProperty("sourceUnchanged", complete);
    out.addProperty("retired", complete);
    out.addProperty("index", index);
    out.addProperty("stage", stage);
    out.addProperty(
        "scope",
        "Actual shared queue/native system-request and public framework/caller lifecycle; test-only source predicate injection after actual observe/poll. Reentrant diagnostic getters, not arbitrary Throwable mutation sandbox, audible output, entered worker/GPU release, or consumer integration.");
    return out;
  }

  public int tickBudget() {
    return 2400;
  }

  public String diagnostic() {
    return "queued status index="
        + index
        + " stage="
        + stage
        + " injections="
        + (state == null ? 0 : state.injections)
        + " requests="
        + PlatformStatusObservations.size();
  }

  public void close() {
    active = null;
    PlatformStatusObservations.end();
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    NativeScreens.open(client, parent);
  }
}
