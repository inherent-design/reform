package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Local recovery through the actual framework and caller-owned native component hosts. */
final class PlatformErrorBoundaryChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:error_boundary");
  private static final ViewStateKey<Integer> STATE =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));
  private static final ViewStateKey<String> INPUT =
      new ViewStateKey<>(DocumentId.parse("fixture:error_input"), ValueTypes.text(64));
  private static final ViewStateKey<String> PROJECTED =
      new ViewStateKey<>(DocumentId.parse("fixture:error_projected"), ValueTypes.text(64));

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "ERROR_BOUNDARY", PlatformErrorBoundaryChecks::new);
  }

  private static final class State {
    UiScope scope;
    UiLocal<String> input;
    UiLocal<Boolean> privacy;
    UiViewFailure privateFailure;
    UiCommand<Void> privateReset;
    PrivateSource privateSource;
    int privateBuilds, privateCloses;
    boolean privateWithdrawn, privateRecovered;
    int sourceReadsAtDenial;
    UiLocal<Boolean> focusEnabled;
    net.minecraft.client.gui.components.Button retiredFocus;
    int transientEffects;
    boolean disabledFocusRecovered;
    UiCommand<Void> reset;
    int builds, closes, failures;
    int failedAfter, readyAfter;
    boolean focusRecovered, statusesRequested;
    String failedNarration = "", recoveredNarration = "";
    final RuntimeException cause =
        new IllegalArgumentException("fixture presentation calculation failed");
  }

  private static final String PRIVATE = "Private fixture diagnostic: Cedar";
  private static final ViewStateKey<String> PRIVATE_INPUT =
      new ViewStateKey<>(DocumentId.parse("fixture:private_error_input"), ValueTypes.text(128));

  private static final class PrivateSource implements UiRead<String> {
    boolean readable = true;
    String value = PRIVATE;
    long revision = 1;
    int reads;
    UiDisclosure admission = fresh();

    UiDisclosure fresh() {
      return UiDisclosure.capture(
          () -> {
            if (!readable)
              throw new design.inherent.reform.owner.PolicyRefusal(
                  "fixture.read_denied", "Read access ended.");
          });
    }

    public UiObservation<String> snapshot() {
      reads++;
      return new UiObservation.Available<>(PRIVATE_INPUT.capture(value), revision);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private final State framework = new State(), caller = new State();
  private final int[] width = {0}, height = {0};
  private ClientEditingWorkflow workflow;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private ExternalScreen external;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private long frame;
  private long deferredSince;
  private boolean editingDeferred;
  private int requestsAtClose;
  private long closedAt;
  private boolean lateStatusSuppressed;
  private int stage;
  private boolean complete;

  private PlatformErrorBoundaryChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    PlatformStatusObservations.begin();
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private void check(String title, boolean valid) {
    if (!valid) throw new AssertionError(title);
    checks.add(title);
  }

  private UiCommand<Void> replace(State state, String value) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        state.input.replace(value);
        return new UiActionResult.Applied();
      }
    };
  }

  private ViewSpec content(UiScope scope, State state) {
    state.scope = scope;
    state.input = scope.local(INPUT, "Ready");
    state.privacy =
        scope.local(
            new ViewStateKey<>(DocumentId.parse("fixture:test_error_privacy"), ValueTypes.bool()),
            false);
    state.focusEnabled =
        scope.local(
            new ViewStateKey<>(DocumentId.parse("fixture:focus_enabled"), ValueTypes.bool()), true);
    var stamp =
        scope.derive(
            UiStatusStamp.key(DocumentId.parse("fixture:recovery_status")),
            List.of(state.input),
            values ->
                new UiStatusStamp(
                    "fixture:recovery",
                    state.input.snapshot().revision(),
                    values.value(state.input).equals("bad") ? "needs_attention" : "ready"));
    return Views.focusRegion(
        "whole",
        "repair",
        List.of(
            Views.liveStatus(
                "status",
                stamp,
                UiText.from(
                    state.input,
                    value ->
                        text(
                            "Recovery status: "
                                + (value.equals("bad") ? "Needs attention" : "Ready"))),
                UiText.of(Component.empty())),
            Views.text(
                "context", text("Retained context"), text("View recovery does not save settings.")),
            Views.action(
                "fail",
                UiText.of(text("Fail view")),
                UiText.of(Component.empty()),
                replace(state, "bad")),
            Views.action(
                "repair",
                UiText.of(text("Repair input")),
                UiText.from(
                    state.input,
                    value -> text("Current input " + value + ". Restore the view input.")),
                replace(state, "Ready")),
            Views.action(
                "transient",
                UiText.of(text("Transient action")),
                UiText.of(Component.empty()),
                new UiCommand<Void>() {
                  public UiAvailability availability() {
                    return state.focusEnabled.snapshot().value()
                        ? UiAvailability.READY
                        : UiAvailability.blocked(
                            "fixture.disabled", "This action is no longer available.");
                  }

                  public List<UiRead<?>> dependencies() {
                    return List.of(state.focusEnabled);
                  }

                  public UiActionResult invoke(Void ignored) {
                    state.transientEffects++;
                    return new UiActionResult.Applied();
                  }
                }),
            Views.errored(
                "boundary",
                child -> {
                  state.builds++;
                  child.onRetire(() -> state.closes++);
                  var value =
                      child.derive(
                          PROJECTED,
                          List.of(state.input),
                          inputs -> {
                            if (inputs.value(state.input).equals("bad")) throw state.cause;
                            return inputs.value(state.input);
                          });
                  return Views.text(
                      "value",
                      UiText.of(text("Current projection")),
                      UiText.from(value, Component::literal));
                },
                (child, failure, reset) -> {
                  state.failures++;
                  check(
                      "fallback retains the original presentation cause",
                      failure.cause() == state.cause);
                  state.reset = reset;
                  return Views.column(
                      "failure",
                      List.of(
                          Views.text(
                              "diagnosis",
                              text("View unavailable"),
                              text(failure.report().issues().getFirst().fallback())),
                          Views.action(
                              "reset",
                              UiText.of(text("Reset view")),
                              UiText.of(
                                  text(
                                      failure.report().issues().getFirst().fallback()
                                          + " Rebuild this view only.")),
                              reset)));
                }),
            Views.show(
                "private-case",
                state.privacy,
                child -> privateCase(child, state),
                child -> Views.column("unopened", List.of()))));
  }

  private ViewSpec privateCase(UiScope scope, State state) {
    state.privateSource = new PrivateSource();
    var source = scope.observe(PRIVATE_INPUT, state.privateSource);
    return Views.column(
        "private-error",
        List.of(
            Views.action(
                "repair-private",
                UiText.of(text("Recover private view")),
                UiText.of(text("Refresh the admitted fixture input and reset only this view.")),
                new UiCommand<Void>() {
                  public UiAvailability availability() {
                    return UiAvailability.READY;
                  }

                  public UiActionResult invoke(Void ignored) {
                    state.privateSource.value = "Private view recovered";
                    state.privateSource.revision++;
                    state.privateSource.admission = state.privateSource.fresh();
                    return state.privateReset.invoke(null);
                  }
                }),
            Views.errored(
                "private-boundary",
                child -> {
                  state.privateBuilds++;
                  child.onRetire(() -> state.privateCloses++);
                  var value =
                      child.derive(
                          PROJECTED,
                          List.of(source),
                          values -> {
                            var current = values.value(source);
                            if (current.equals(PRIVATE))
                              throw new IllegalArgumentException(PRIVATE);
                            return current;
                          });
                  return Views.text(
                      "private-value",
                      UiText.of(text("View result")),
                      UiText.from(value, Component::literal));
                },
                (child, failure, reset) -> {
                  state.privateFailure = failure;
                  state.privateReset = reset;
                  return Views.text(
                      "copied-diagnostic",
                      text("Scoped error"),
                      text(failure.cause().getMessage()));
                })));
  }

  private UiReadingContent privateReading(State state) {
    return state == framework
        ? workflow.componentReadingContent(new DestinationId(PAGE))
        : external.mount.readingContent();
  }

  private void updatePrivate(State state) {
    if (state == caller) external.mount.update();
    // Framework updates through its actual screen tick; immediate exposure checks do not force it.
  }

  private boolean privateDenied(java.util.function.Supplier<?> diagnostic) {
    try {
      diagnostic.get();
      return false;
    } catch (design.inherent.reform.owner.PolicyRefusal refused) {
      return refused.report().issues().getFirst().code().equals("fixture.read_denied")
          || refused.report().issues().getFirst().code().equals("ui.scope_closed");
    }
  }

  private void beginPrivate(State state) {
    state.privacy.replace(true);
    updatePrivate(state);
    frame = PlatformFrameObservations.sequence();
  }

  private void press(Screen screen, String label) {
    var action = button(screen, label);
    check(
        "native action is enabled and in the focus tree: " + label,
        action.active && focus(screen, action));
    check(
        "native Space activates the action: " + label,
        NativeClientProbe.key(screen, "key.keyboard.space", true));
    NativeClientProbe.key(screen, "key.keyboard.space", false);
  }

  private String focusedNarration(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent,
      net.minecraft.client.gui.components.Button control) {
    if (parent.children().contains(control)
        && parent instanceof net.minecraft.client.gui.narration.NarratableEntry narrated)
      return NativeClientProbe.narration(narrated::updateNarration);
    for (var child : parent.children())
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested
          && widgets(nested).contains(control)) return focusedNarration(nested, control);
    throw new AssertionError("Focused native narration parent is missing");
  }

  private void fail(Screen screen, State state) {
    state.failedAfter = PlatformStatusObservations.size();
    press(screen, "Fail view");
    check(
        "failure retires only one child and exposes native recovery",
        state.builds == 1 && state.closes == 1 && button(screen, "Reset view").active);
    var reset = button(screen, "Reset view");
    check("recovery control has a current native focus path", focus(screen, reset));
    state.failedNarration = focusedNarration(screen, reset);
    check(
        "focused recovery narrates the failed projection and view-only recovery",
        state.failedNarration.contains("Reset view")
            && state.failedNarration.contains("presentation projection failed")
            && state.failedNarration.contains("Rebuild this view only"));
  }

  private void recover(Screen screen, State state) {
    state.readyAfter = PlatformStatusObservations.size();
    press(screen, "Repair input");
    check(
        "repair does not implicitly rerun the failed declaration",
        state.builds == 1 && state.failures == 1);
    var stale = state.reset;
    press(screen, "Reset view");
    check(
        "explicit reset constructs exactly one replacement",
        state.builds == 2 && state.closes == 1 && state.input.snapshot().value().equals("Ready"));
    check(
        "old reset is refused after recovery",
        stale.invoke(null) instanceof UiActionResult.Refused);
    var repair = button(screen, "Repair input");
    state.focusRecovered = focusedControl(screen) == repair;
    check(
        "retired reset returns actual focus to the declared repair control", state.focusRecovered);
    state.recoveredNarration = focusedNarration(screen, repair);
    check(
        "focused retained control narrates the current recovered input",
        state.recoveredNarration.contains("Repair input")
            && state.recoveredNarration.contains("Current input Ready"));
  }

  private static net.minecraft.client.gui.components.events.GuiEventListener focusedControl(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent) {
    var current = parent.getFocused();
    while (current
        instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested)
      current = nested.getFocused();
    return current;
  }

  private boolean requested(State state, boolean failed) {
    return PlatformStatusObservations.since(
        failed ? state.failedAfter : state.readyAfter,
        "Recovery status: " + (failed ? "Needs attention" : "Ready"));
  }

  private void disableFocused(Screen screen, State state) {
    state.retiredFocus = button(screen, "Transient action");
    check(
        "actual transient control owns focus before becoming disabled",
        focus(screen, state.retiredFocus));
    state.focusEnabled.replace(false);
    frame = PlatformFrameObservations.sequence();
  }

  private void checkDisabledFocus(Screen screen, State state) {
    state.disabledFocusRecovered =
        focusedControl(screen) == button(screen, "Repair input")
            && !button(screen, "Transient action").active;
    check(
        "same-identity disabled control returns focus to the declared fallback",
        state.disabledFocusRecovered);
    NativeClientProbe.pressRetired(state.retiredFocus);
    check(
        "retired disabled callback cannot invoke or steal focus",
        state.transientEffects == 0 && focusedControl(screen) == button(screen, "Repair input"));
  }

  @Override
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
        NativeClientProbe.size(client, width, height);
        var form = PlatformWorkflowExample.settings().form(text("Unopened owner"));
        var category =
            new ClientWorkflowLayout.Category(PAGE, text("Error boundary"), Component.empty());
        var layout =
            new ClientWorkflowLayout(
                List.of(
                    new ClientWorkflowLayout.Group(List.of(category), List.of(), List.of()),
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                DocumentId.parse("fixture:unused_settings"),
                                text("Settings"),
                                Component.empty())),
                        List.of(
                            new ClientWorkflowLayout.Placement(
                                form.route(), form.route(), form.title(), Optional.empty())),
                        List.of())),
                List.of());
        var body =
            ClientCustomView.component(
                new ViewKey<>(new DestinationId(PAGE), STATE),
                0,
                UiLimits.STANDARD,
                (scope, current) -> content(scope, framework));
        var presentation =
            ClientWorkspacePresentation.standard(
                    new WorkspaceIdentity(
                        DocumentId.parse("fixture:error_workspace"), text("Error recovery")))
                .withView(body);
        workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
        NativeScreens.open(client, workflow.screen());
        check(
            "Home leaves view and document owner unopened",
            framework.scope == null
                && workflow.documents().stream()
                    .noneMatch(ClientEditingWorkflow.DocumentState::opened));
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.View(new DestinationId(PAGE)))
                .completion()
                .toCompletableFuture();
        stage = 1;
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        check(
            "framework component is actually revealed",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        fail(workflow.screen(), framework);
        stage = 11;
      }
      case 11 -> {
        if (!requested(framework, true)) return false;
        check("framework failed status reaches native non-interrupting request", true);
        driver.capture("errors-framework-failed.png", () -> stage = 2);
        stage = -1;
      }
      case 2 -> {
        recover(workflow.screen(), framework);
        stage = 21;
      }
      case 21 -> {
        if (!requested(framework, false)) return false;
        framework.statusesRequested = true;
        disableFocused(workflow.screen(), framework);
        stage = 22;
      }
      case 22 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        checkDisabledFocus(workflow.screen(), framework);
        driver.capture("errors-framework-recovered.png", () -> stage = 3);
        stage = -1;
      }
      case 3 -> {
        NativeClientProbe.resize(client, 320, 240);
        frame = PlatformFrameObservations.sequence();
        stage = 4;
      }
      case 4 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "framework reflow retains recovered scope and child",
            framework.scope.isOpen()
                && framework.builds == 2
                && framework.input.snapshot().value().equals("Ready"));
        check(
            "view reset opens no document actor",
            workflow.documents().stream().noneMatch(ClientEditingWorkflow.DocumentState::opened));
        driver.capture("errors-framework-narrow.png", () -> stage = 5);
        stage = -1;
      }
      case 5 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        beginPrivate(framework);
        stage = 51;
      }
      case 6 -> {
        if (external.mount == null || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        fail(external, caller);
        check("native sibling text field accepts editing input", focus(external, external.editing));
        check("native sibling character is accepted", NativeClientProbe.character(external, 'r'));
        deferredSince = System.nanoTime();
        stage = 60;
      }
      case 60 -> {
        if (System.nanoTime() - deferredSince < 1_200_000_000L) return false;
        editingDeferred = !requested(caller, true) && external.editing.getValue().equals("r");
        check("polite status is deferred while a native sibling input owns focus", editingDeferred);
        check(
            "leaving text editing restores actual recovery-control focus",
            focus(external, button(external, "Reset view")));
        stage = 61;
      }
      case 61 -> {
        if (!requested(caller, true)) return false;
        driver.capture("errors-caller-failed.png", () -> stage = 7);
        stage = -1;
      }
      case 7 -> {
        recover(external, caller);
        stage = 71;
      }
      case 71 -> {
        if (!requested(caller, false)) return false;
        caller.statusesRequested = true;
        disableFocused(external, caller);
        stage = 72;
      }
      case 72 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        checkDisabledFocus(external, caller);
        driver.capture("errors-caller-recovered.png", () -> stage = 8);
        stage = -1;
      }
      case 8 -> {
        beginPrivate(caller);
        stage = 51;
      }
      case 51 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        var state = workflow.isOpen() ? framework : caller;
        check(
            "admitted fallback copies useful original cause after failed child retirement",
            state.privateBuilds == 1
                && state.privateCloses == 1
                && state.privateFailure.cause().getMessage().equals(PRIVATE)
                && privateReading(state).narrationMessage().getString().contains(PRIVATE));
        state.sourceReadsAtDenial = state.privateSource.reads;
        state.privateSource.readable = false;
        check(
            "private fallback text and current diagnostics withdraw BEFORE host update",
            !privateReading(state).narrationMessage().getString().contains(PRIVATE)
                && privateDenied(state.privateFailure::cause)
                && privateDenied(state.privateFailure::report)
                && !state.privateFailure.toString().contains(PRIVATE)
                && state.privateSource.reads == state.sourceReadsAtDenial);
        state.privateWithdrawn = true;
        frame = PlatformFrameObservations.sequence();
        stage = 52;
      }
      case 52 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        var state = workflow.isOpen() ? framework : caller;
        state.privateSource.readable = true;
        frame = PlatformFrameObservations.sequence();
        stage = 53;
      }
      case 53 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        var state = workflow.isOpen() ? framework : caller;
        check(
            "restored predicate cannot revive old copied diagnostics or retry factory",
            state.privateBuilds == 1
                && !privateReading(state).narrationMessage().getString().contains(PRIVATE)
                && privateDenied(state.privateFailure::cause));
        var current = state == framework ? workflow.screen() : external;
        press(current, "Recover private view");
        frame = PlatformFrameObservations.sequence();
        stage = 54;
      }
      case 54 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        var state = workflow.isOpen() ? framework : caller;
        check(
            "explicit native independent recovery constructs one fresh admitted view",
            state.privateBuilds == 2
                && state.privateCloses == 1
                && privateReading(state)
                    .narrationMessage()
                    .getString()
                    .contains("Private view recovered")
                && state.privateReset.invoke(null) instanceof UiActionResult.Refused);
        state.privateRecovered = true;
        if (state == framework) {
          workflow.close();
          check(
              "framework close retires ordinary and private UI children",
              framework.closes == 2
                  && framework.privateCloses == 2
                  && framework.scope.usage().scopes() == 0
                  && framework.scope.usage().stateBytes() == 0);
          external = new ExternalScreen();
          NativeScreens.open(client, external);
          frame = PlatformFrameObservations.sequence();
          stage = 6;
        } else stage = 86;
      }
      case 86 -> {
        caller.input.replace("bad");
        external.mount.update();
        requestsAtClose = PlatformStatusObservations.size();
        external.removed();
        closedAt = System.nanoTime();
        check(
            "caller close retires all child UI data",
            caller.closes == 2
                && caller.privateCloses == 2
                && caller.scope.usage().scopes() == 0
                && caller.scope.usage().stateBytes() == 0);
        check(
            "old reset refuses after caller lifetime closes",
            caller.reset.invoke(null) instanceof UiActionResult.Refused);
        frame = PlatformFrameObservations.sequence();
        stage = 81;
      }
      case 81 -> {
        if (PlatformFrameObservations.sequence() - frame < 8
            || System.nanoTime() - closedAt < 1_250_000_000L) return false;
        lateStatusSuppressed = requestsAtClose == PlatformStatusObservations.size();
        check(
            "closed caller drops its pending status without clearing global narration",
            lateStatusSuppressed);
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "view recovery preserves source bytes, modification time, and file identity",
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
    net.minecraft.client.gui.components.EditBox editing;

    ExternalScreen() {
      super(text("Caller-owned error recovery"));
    }

    @Override
    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 36, Math.max(1, width - 16), Math.max(1, height - 44));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(host))
                .limits(UiLimits.STANDARD)
                .component((scope, props) -> content(scope, caller), "fixed")
                .bounds(bounds)
                .theme(ClientTheme.standard())
                .build();
      else mount.reflow(bounds, ClientTheme.standard());
      addRenderableWidget(mount);
      mount.statusAnnouncements(this);
      editing =
          new net.minecraft.client.gui.components.EditBox(
              client.font, 8, 8, 160, 20, text("Other text input"));
      addRenderableWidget(editing);
    }

    @Override
    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    @Override
    public void removed() {
      if (mount != null) mount.close();
      host.close();
    }
  }

  @Override
  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    report.add("checks", checks.deepCopy());
    report.addProperty("frameworkPrivateWithdrawn", framework.privateWithdrawn);
    report.addProperty("callerPrivateWithdrawn", caller.privateWithdrawn);
    report.addProperty("frameworkPrivateRecovered", framework.privateRecovered);
    report.addProperty("callerPrivateRecovered", caller.privateRecovered);
    report.addProperty("frameworkPrivateCloses", framework.privateCloses);
    report.addProperty("callerPrivateCloses", caller.privateCloses);
    report.addProperty("frameworkBuilds", framework.builds);
    report.addProperty("callerBuilds", caller.builds);
    report.addProperty("frameworkFailureNarration", framework.failedNarration);
    report.addProperty("frameworkRecoveredNarration", framework.recoveredNarration);
    report.addProperty("callerFailureNarration", caller.failedNarration);
    report.addProperty("callerRecoveredNarration", caller.recoveredNarration);
    report.addProperty(
        "narrationScope",
        "Actual native non-interrupting request entries before option/audio gating; explicit region focus recovery, not physical audio or complete accessibility.");
    report.addProperty("frameworkFocusRecovered", framework.focusRecovered);
    report.addProperty("callerFocusRecovered", caller.focusRecovered);
    report.addProperty("frameworkStatusRequested", framework.statusesRequested);
    report.addProperty("callerStatusRequested", caller.statusesRequested);
    report.addProperty("editingDeferred", editingDeferred);
    report.addProperty("lateStatusSuppressed", lateStatusSuppressed);
    report.addProperty("frameworkDisabledFocusRecovered", framework.disabledFocusRecovered);
    report.addProperty("callerDisabledFocusRecovered", caller.disabledFocusRecovered);
    report.addProperty("transientEffects", framework.transientEffects + caller.transientEffects);
    report.add("nativeStatusRequests", PlatformStatusObservations.report());
    report.addProperty("frameworkCloses", framework.closes);
    report.addProperty("callerCloses", caller.closes);
    report.addProperty(
        "frameworkBytes", framework.scope == null ? -1 : framework.scope.usage().stateBytes());
    report.addProperty(
        "callerBytes", caller.scope == null ? -1 : caller.scope.usage().stateBytes());
    report.addProperty("sourceUnchanged", complete);
    report.addProperty("retired", complete && framework.closes == 2 && caller.closes == 2);
    report.addProperty("stage", stage);
    return report;
  }

  @Override
  public void close() {
    PlatformStatusObservations.end();
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    if (width[0] > 0 && height[0] > 0) NativeClientProbe.resize(client, width[0], height[0]);
    NativeScreens.open(client, parent);
  }
}
