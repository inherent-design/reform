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
    UiCommand<Void> reset;
    int builds, closes, failures;
    String failedNarration = "", recoveredNarration = "";
    final RuntimeException cause =
        new IllegalArgumentException("fixture presentation calculation failed");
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
  private int stage;
  private boolean complete;

  private PlatformErrorBoundaryChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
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
    return Views.column(
        "whole",
        List.of(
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
                })));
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
    check("retained repair action remains in the native focus tree", focus(screen, repair));
    state.recoveredNarration = focusedNarration(screen, repair);
    check(
        "focused retained control narrates the current recovered input",
        state.recoveredNarration.contains("Repair input")
            && state.recoveredNarration.contains("Current input Ready"));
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
        driver.capture("errors-framework-failed.png", () -> stage = 2);
        stage = -1;
      }
      case 2 -> {
        recover(workflow.screen(), framework);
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
        workflow.close();
        check(
            "framework close retires all child UI data",
            framework.closes == 2
                && framework.scope.usage().scopes() == 0
                && framework.scope.usage().stateBytes() == 0);
        external = new ExternalScreen();
        NativeScreens.open(client, external);
        frame = PlatformFrameObservations.sequence();
        stage = 6;
      }
      case 6 -> {
        if (external.mount == null || PlatformFrameObservations.sequence() - frame < 8)
          return false;
        fail(external, caller);
        driver.capture("errors-caller-failed.png", () -> stage = 7);
        stage = -1;
      }
      case 7 -> {
        recover(external, caller);
        driver.capture("errors-caller-recovered.png", () -> stage = 8);
        stage = -1;
      }
      case 8 -> {
        external.removed();
        check(
            "caller close retires all child UI data",
            caller.closes == 2
                && caller.scope.usage().scopes() == 0
                && caller.scope.usage().stateBytes() == 0);
        check(
            "old reset refuses after caller lifetime closes",
            caller.reset.invoke(null) instanceof UiActionResult.Refused);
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

    ExternalScreen() {
      super(text("Caller-owned error recovery"));
    }

    @Override
    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.mount(
                ClientViewContext.borrow(host),
                UiLimits.STANDARD,
                (scope, props) -> content(scope, caller),
                "fixed",
                bounds,
                ClientTheme.standard());
      else mount.reflow(bounds, ClientTheme.standard());
      addRenderableWidget(mount);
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
    report.addProperty("frameworkBuilds", framework.builds);
    report.addProperty("callerBuilds", caller.builds);
    report.addProperty("frameworkFailureNarration", framework.failedNarration);
    report.addProperty("frameworkRecoveredNarration", framework.recoveredNarration);
    report.addProperty("callerFailureNarration", caller.failedNarration);
    report.addProperty("callerRecoveredNarration", caller.recoveredNarration);
    report.addProperty(
        "narrationScope",
        "Explicitly focused native control and its contextual help; not whole-body narration or automatic focus recovery.");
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
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    if (width[0] > 0 && height[0] > 0) NativeClientProbe.resize(client, width[0], height[0]);
    NativeScreens.open(client, parent);
  }
}
