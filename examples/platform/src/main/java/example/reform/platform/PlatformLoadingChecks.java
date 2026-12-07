package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Existing service operations, stale result interests, and retirement in both real native hosts.
 */
final class PlatformLoadingChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:loading");
  private static final ViewStateKey<Integer> STATE =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));
  private static final UiReadKey<String> RESULT =
      new UiReadKey<>(
          DocumentId.parse("fixture:loading_result"),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          4096,
          value -> 2L * value.length());

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(registration, "LOADING", PlatformLoadingChecks::new);
  }

  private final PlatformFormProbe.Driver driver;
  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final JsonArray checks = new JsonArray();
  private final int[] width = {0}, height = {0};
  private final State framework = new State("framework"), caller = new State("caller");
  private ClientEditingWorkflow workflow;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private ExternalScreen external;
  private Path source;
  private byte[] original;
  private BasicFileAttributes attributes;
  private int stage;
  private boolean complete;

  private PlatformLoadingChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private void check(String message, boolean valid) {
    if (!valid) throw new AssertionError(message);
    checks.add(message);
  }

  private final class State implements AutoCloseable {
    final String name;
    final OwnerContext host =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual owner thread required");
            },
            OwnerContext.Limits.STANDARD);
    boolean allowed = true;
    final OwnerContext.Access access = host.access(() -> allowed, () -> allowed);
    final OperationScope operations =
        new OperationScope(host, access, OperationScope.Limits.STANDARD);
    final OperationDescriptor<Integer, String> descriptor =
        new OperationDescriptor<>(
            DocumentId.parse("fixture:read_result"),
            ValueTypes.integer(1, 5),
            OwnerContext.Right.READ,
            Set.of(OperationDescriptor.Effect.INSPECT),
            Set.of(OperationDescriptor.EntryPoint.GUI));
    final Map<Integer, CompletableFuture<String>> work = new HashMap<>();
    OperationHandle<String> current;
    Optional<OperationSnapshot<String>> previous = Optional.empty();
    UiScope scope, resultScope;
    UiRead<UiAsyncState<String>> read;
    Button retired;
    int sequence, calls, factories, closes, uses, updates, suspends, reads;
    int step, staleUpdates, paintReads, paints;
    long frame;
    String pendingNarration = "", failedNarration = "", cancelledNarration = "";
    String pendingReading = "", failedReading = "";
    boolean readingStable, readingWithdrawn;
    final JsonArray inspections = new JsonArray();
    UiInspectionSnapshot lastInspection;

    State(String name) {
      this.name = name;
      operations.register(
          descriptor,
          (execution, request) -> {
            calls++;
            return work.get(request)
                .thenApply(
                    value -> {
                      execution.checkpoint();
                      return value;
                    });
          });
      operations.freeze();
    }

    void start() {
      if (current != null && current.snapshot().state() == OperationSnapshot.State.COMPLETED)
        previous = Optional.of(current.snapshot());
      work.put(++sequence, new CompletableFuture<>());
      current = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, sequence);
    }

    boolean running() {
      return current.snapshot().state() == OperationSnapshot.State.RUNNING;
    }

    void finish() {
      work.get(sequence).complete("Result " + sequence);
    }

    @Override
    public void close() {
      operations.close();
      for (var pending : work.values())
        pending.completeExceptionally(
            new design.inherent.reform.owner.PolicyRefusal(
                "operation.cancelled", "Fixture read retired."));
      host.close();
    }
  }

  private UiCommand<Void> action(State state, String action) {
    return new UiCommand<>() {
      public UiAvailability availability() {
        try {
          state.access.require(OwnerContext.Right.READ);
        } catch (design.inherent.reform.owner.PolicyRefusal denied) {
          return new UiAvailability(false, denied.report());
        }
        boolean terminal = state.current.snapshot().terminal();
        boolean ready = action.equals("start") ? terminal && state.sequence < 5 : !terminal;
        return ready
            ? UiAvailability.READY
            : UiAvailability.blocked(
                "fixture.not_ready", "This action is not available in the current request state.");
      }

      public UiActionResult invoke(Void ignored) {
        var ready = availability();
        if (!ready.available()) return new UiActionResult.Refused(ready.report(), Optional.empty());
        switch (action) {
          case "start" -> state.start();
          case "finish" -> state.finish();
          case "fail" ->
              state
                  .work
                  .get(state.sequence)
                  .completeExceptionally(new IllegalStateException("The example read failed"));
          case "cancel" -> state.current.requestCancellation();
          default -> throw new AssertionError(action);
        }
        return new UiActionResult.Applied();
      }

      public List<UiRead<?>> dependencies() {
        return List.of(state.read);
      }
    };
  }

  private String label(UiAsyncState<String> state) {
    return switch (state.current().state()) {
      case QUEUED -> "Waiting to start";
      case RUNNING -> "Working";
      case CANCELLATION_REQUESTED -> "Cancellation requested";
      case COMPLETED -> "Result available";
      case FAILED -> "Request failed";
      case REFUSED -> "Request refused";
      case CANCELLED -> "Request cancelled";
    };
  }

  private ViewSpec content(UiScope scope, State state) {
    state.scope = scope;
    state.read =
        UiOperations.observe(
            scope,
            DocumentId.parse("fixture:loading_state"),
            RESULT,
            () -> {
              state.reads++;
              return state.current.snapshot();
            },
            () -> state.previous,
            () -> state.access.require(OwnerContext.Right.READ));
    var help =
        UiText.from(state.read, data -> text(label(data) + ". Existing read operation only"));
    return Views.column(
        "whole",
        List.of(
            Views.actions(
                "requests",
                List.of(
                    Views.action(
                        "start",
                        UiText.of(text("Start next request")),
                        help,
                        action(state, "start")),
                    Views.action(
                        "finish", UiText.of(text("Finish request")), help, action(state, "finish")),
                    Views.action(
                        "fail", UiText.of(text("Fail request")), help, action(state, "fail")),
                    Views.action(
                        "cancel",
                        UiText.of(text("Cancel request")),
                        help,
                        action(state, "cancel")))),
            Views.loading(
                "loading",
                state.read,
                RESULT,
                LoadingParts.standard(
                    (child, value) -> {
                      state.factories++;
                      state.resultScope = child;
                      child.onRetire(() -> state.closes++);
                      return Views.managed(
                          "result-interest",
                          new UiMountLifecycle() {
                            public void update() {
                              state.updates++;
                            }

                            public void suspend() {
                              state.suspends++;
                            }
                          },
                          Views.column(
                              "result",
                              List.of(
                                  Views.text(
                                      "value",
                                      UiText.of(text("Observed result")),
                                      UiText.from(value, Component::literal)),
                                  Views.action(
                                      "use",
                                      UiText.of(text("Use result")),
                                      UiText.from(
                                          value, result -> text("Observed result " + result)),
                                      new UiCommand<>() {
                                        public UiAvailability availability() {
                                          return UiAvailability.READY;
                                        }

                                        public UiActionResult invoke(Void ignored) {
                                          state.uses++;
                                          return new UiActionResult.Applied();
                                        }
                                      }))));
                    }),
                UiAsyncState.PreviousPolicy.SHOW_STALE)));
  }

  private void press(Screen screen, String title) {
    var button = button(screen, title);
    check("current keyboard focus path: " + title, button.active && focus(screen, button));
    check(
        "native Space activates: " + title,
        NativeClientProbe.key(screen, "key.keyboard.space", true));
    NativeClientProbe.key(screen, "key.keyboard.space", false);
  }

  private String narration(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent, Button button) {
    if (parent.children().contains(button)
        && parent instanceof net.minecraft.client.gui.narration.NarratableEntry entry)
      return NativeClientProbe.narration(entry::updateNarration);
    for (var child : parent.children())
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested
          && widgets(nested).contains(button)) return narration(nested, button);
    throw new AssertionError("Native narration parent missing");
  }

  private void capture(State state, String role, int next) {
    driver.capture("loading-" + state.name + "-" + role + ".png", () -> state.step = next);
    state.step = -1;
  }

  private boolean observed(State state, OperationSnapshot.State expected) {
    if (state.current.snapshot().state() != expected || state.read == null) return false;
    var observation = state.read.snapshot();
    return observation instanceof UiObservation.Available<UiAsyncState<String>> available
        && available.data().value().current().state() == expected
        && available.data().value().current().id().equals(state.current.snapshot().id());
  }

  private UiReadingContent reading(State state) {
    return state == framework
        ? workflow.componentReadingContent(new DestinationId(PAGE))
        : external.mount.readingContent();
  }

  private static void clearFocus(
      net.minecraft.client.gui.components.events.ContainerEventHandler parent) {
    for (var child : parent.children())
      if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested)
        clearFocus(nested);
    parent.setFocused(null);
  }

  private String unfocusedReading(Screen screen, State state) {
    clearFocus(screen);
    return state == framework
        ? screen.getNarrationMessage().getString()
        : NativeClientProbe.narration(external.mount::updateNarration);
  }

  private void inspect(State state, boolean disclosed) {
    int reads = state.reads, entries = state.calls, factories = state.factories;
    var usage = state.scope.usage();
    long revision = state.scope.revision();
    var expected = disclosed ? state.current.snapshot() : null;
    if (!disclosed) {
      boolean refused = false;
      try {
        state.lastInspection.metadata();
      } catch (design.inherent.reform.owner.PolicyRefusal expectedRefusal) {
        refused = true;
      }
      check("READ loss revokes the previously admitted inspection packet", refused);
    }
    var packet = state.scope.inspect(UiInspectionSnapshot.Limits.STANDARD);
    var metadata = packet.metadata();
    check(
        "inspection preserves original operation and UI work",
        state.reads == reads
            && state.calls == entries
            && state.factories == factories
            && state.scope.revision() == revision
            && state.scope.usage().equals(usage));
    check(
        "native inspector observes versioned admitted payload charges",
        metadata.formatVersion() == UiInspectionSnapshot.FORMAT_VERSION
            && metadata.includedStateBytes().isPresent()
            && metadata.includedStateBytes().orElseThrow() <= usage.stateBytes());
    var ids = metadata.nodes().stream().map(UiInspectionSnapshot.Node::identity).toList();
    check(
        "operation observations belong only to included nodes",
        metadata.operations().stream().allMatch(value -> ids.contains(value.node())));
    if (disclosed) {
      check(
          "native operation metadata matches the original published service state",
          !metadata.operations().isEmpty()
              && metadata.operations().stream()
                  .allMatch(
                      value ->
                          value.current().revision() == expected.revision()
                              && value.current().state() == expected.state()
                              && value.current().started() == expected.started()
                              && value.current().cancellationRequested()
                                  == expected.cancellationRequested()));
      state.lastInspection = packet;
    } else {
      check(
          "READ loss withholds private operation metadata",
          metadata.operations().isEmpty() && metadata.redactedNodes() > 0);
    }
    check(
        "native metadata omits operation role IDs and result text",
        !metadata.toString().contains("fixture:")
            && !metadata.toString().contains("Result ")
            && !metadata.toString().contains("Observed result"));
    var sample = new JsonObject();
    sample.addProperty("disclosed", disclosed);
    sample.addProperty("formatVersion", metadata.formatVersion());
    sample.addProperty("sourceReads", state.reads - reads);
    sample.addProperty("providerEntries", state.calls - entries);
    sample.addProperty("valueFactories", state.factories - factories);
    sample.addProperty("includedStateBytes", metadata.includedStateBytes().orElseThrow());
    sample.addProperty("redactedNodes", metadata.redactedNodes());
    sample.addProperty("operationObservations", metadata.operations().size());
    if (disclosed) {
      sample.addProperty("state", expected.state().name());
      sample.addProperty("operationRevision", expected.revision());
      sample.addProperty("started", expected.started());
      sample.addProperty("cancellationRequested", expected.cancellationRequested());
    }
    state.inspections.add(sample);
  }

  private boolean exercise(Screen screen, State state) {
    switch (state.step) {
      case 0 -> {
        if (!observed(state, OperationSnapshot.State.RUNNING)) return false;
        inspect(state, true);
        check(
            "first pending state constructs no result view",
            state.factories == 0
                && state.read.snapshot().value().phase() == UiAsyncState.Phase.PENDING);
        var reading = reading(state);
        int reads = state.reads;
        state.pendingReading = unfocusedReading(screen, state);
        state.readingStable = reading == reading(state) && state.reads == reads;
        check(
            "unfocused status is readable without source polling",
            state.readingStable
                && state.pendingReading.contains("Working")
                && reading.entries().stream()
                    .anyMatch(entry -> entry.role() == UiReadingContent.Role.STATUS)
                && !reading.narrationMessage().getString().contains("Finish request"));
        var control = button(screen, "Finish request");
        check("pending control is focusable", focus(screen, control));
        state.pendingNarration = narration(screen, control);
        check("focused operation context is narrated", state.pendingNarration.contains("Working"));
        capture(state, "pending", 1);
      }
      case 1 -> {
        press(screen, "Finish request");
        state.step = 2;
      }
      case 2 -> {
        if (!observed(state, OperationSnapshot.State.COMPLETED)) return false;
        inspect(state, true);
        check(
            "delivered result has one view and its actual operation identity",
            state.factories == 1
                && state.read.snapshot().value().phase() == UiAsyncState.Phase.READY);
        state.retired = button(screen, "Use result");
        press(screen, "Use result");
        check("current result action runs once", state.uses == 1);
        capture(state, "ready", 3);
      }
      case 3 -> {
        press(screen, "Start next request");
        state.staleUpdates = state.updates;
        state.frame = PlatformFrameObservations.sequence();
        state.step = 4;
      }
      case 4 -> {
        if (!observed(state, OperationSnapshot.State.RUNNING)
            || PlatformFrameObservations.sequence() - state.frame < 8) return false;
        inspect(state, true);
        check(
            "previous result is retained but disabled",
            state.factories == 1 && state.closes == 0 && !button(screen, "Use result").active);
        check(
            "previous result managed updates are suspended",
            state.updates == state.staleUpdates && state.suspends > 0);
        NativeClientProbe.pressRetired(state.retired);
        check("old current callback cannot activate a stale result", state.uses == 1);
        capture(state, "stale", state == framework ? 41 : 5);
      }
      case 41 -> {
        NativeClientProbe.resize(client, 320, 240);
        state.frame = PlatformFrameObservations.sequence();
        state.step = 42;
      }
      case 42 -> {
        int[] w = {0}, h = {0};
        NativeClientProbe.size(client, w, h);
        if (w[0] != 320 || h[0] != 240 || PlatformFrameObservations.sequence() - state.frame < 8)
          return false;
        check(
            "compact reflow retains disabled result and no stale work",
            state.factories == 1
                && state.scope.isOpen()
                && !button(screen, "Use result").active
                && state.updates == state.staleUpdates);
        capture(state, "stale-narrow", 43);
      }
      case 43 -> {
        NativeClientProbe.resize(client, width[0], height[0]);
        state.step = 5;
      }
      case 5 -> {
        press(screen, "Fail request");
        state.step = 6;
      }
      case 6 -> {
        if (!observed(state, OperationSnapshot.State.FAILED)) return false;
        inspect(state, true);
        check(
            "failure remains typed data alongside disabled previous result",
            state.read.snapshot().value().phase() == UiAsyncState.Phase.FAILED
                && state.factories == 1
                && !button(screen, "Use result").active);
        state.failedReading = unfocusedReading(screen, state);
        check(
            "unfocused failure and previous result stay readable",
            state.failedReading.contains("Request failed")
                && state.failedReading.contains("Previous result (not current)")
                && state.failedReading.contains("Observed result"));
        var start = button(screen, "Start next request");
        focus(screen, start);
        state.failedNarration = narration(screen, start);
        check(
            "failed operation context is narrated",
            state.failedNarration.contains("Request failed"));
        capture(state, "failed", 7);
      }
      case 7 -> {
        press(screen, "Start next request");
        state.step = 8;
      }
      case 8 -> {
        if (!observed(state, OperationSnapshot.State.RUNNING)) return false;
        press(screen, "Cancel request");
        state.step = 9;
      }
      case 9 -> {
        if (!observed(state, OperationSnapshot.State.CANCELLATION_REQUESTED)) return false;
        inspect(state, true);
        check(
            "cancellation request stays pending until actual drain",
            state.read.snapshot().value().phase() == UiAsyncState.Phase.PENDING
                && !state.current.completion().toCompletableFuture().isDone());
        press(screen, "Finish request");
        state.step = 10;
      }
      case 10 -> {
        if (!observed(state, OperationSnapshot.State.CANCELLED)) return false;
        inspect(state, true);
        check(
            "terminal cancellation is observed without a rollback claim",
            state.read.snapshot().value().phase() == UiAsyncState.Phase.CANCELLED
                && !button(screen, "Use result").active);
        var start = button(screen, "Start next request");
        focus(screen, start);
        state.cancelledNarration = narration(screen, start);
        check(
            "terminal cancelled context is narrated",
            state.cancelledNarration.contains("Request cancelled"));
        capture(state, "cancelled", 11);
      }
      case 11 -> {
        press(screen, "Start next request");
        state.step = 12;
      }
      case 12 -> {
        if (!observed(state, OperationSnapshot.State.RUNNING)) return false;
        press(screen, "Finish request");
        state.step = 13;
      }
      case 13 -> {
        if (!observed(state, OperationSnapshot.State.COMPLETED)) return false;
        inspect(state, true);
        check(
            "new result identity retires old scope once",
            state.factories == 2 && state.closes == 1 && button(screen, "Use result").active);
        NativeClientProbe.pressRetired(state.retired);
        check("retired ready callback cannot activate a different result", state.uses == 1);
        state.allowed = false;
        state.frame = PlatformFrameObservations.sequence();
        state.step = 14;
      }
      case 14 -> {
        if (PlatformFrameObservations.sequence() - state.frame < 4) return false;
        inspect(state, false);
        check(
            "READ loss withdraws current and previous private widgets",
            state.read.snapshot() instanceof UiObservation.Unavailable<?>
                && widgets(screen).stream()
                    .noneMatch(w -> w.getMessage().getString().equals("Use result")));
        var withdrawn = reading(state).narrationMessage().getString();
        state.readingWithdrawn =
            !withdrawn.contains("Observed result")
                && !withdrawn.contains("Result 1")
                && !withdrawn.contains("Result 4");
        check(
            "READ loss also withdraws current and previous reading content",
            state.readingWithdrawn);
        state.allowed = true;
        state.frame = PlatformFrameObservations.sequence();
        state.step = 15;
      }
      case 15 -> {
        if (PlatformFrameObservations.sequence() - state.frame < 4) return false;
        check(
            "read restoration retains current result scope",
            state.factories == 2 && button(screen, "Use result").active);
        boolean refused = false;
        try {
          state.lastInspection.metadata();
        } catch (design.inherent.reform.owner.PolicyRefusal expectedRefusal) {
          refused = true;
        }
        check("READ restoration does not revive the old inspection packet", refused);
        inspect(state, true);
        capture(state, "restored", 16);
      }
      case 16 -> {
        press(screen, "Start next request");
        state.step = 17;
      }
      case 17 -> {
        return observed(state, OperationSnapshot.State.RUNNING);
      }
      default -> {}
    }
    return false;
  }

  @Override
  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        source =
            client
                .gameDirectory
                .toPath()
                .resolve("config/reform_platform_example/workflow_preferences.json");
        original = Files.readAllBytes(source);
        attributes = Files.readAttributes(source, BasicFileAttributes.class);
        NativeClientProbe.size(client, width, height);
        var form = PlatformWorkflowExample.settings().form(text("Unopened owner"));
        var layout =
            new ClientWorkflowLayout(
                List.of(
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                PAGE, text("Loading"), Component.empty())),
                        List.of(),
                        List.of()),
                    new ClientWorkflowLayout.Group(
                        List.of(
                            new ClientWorkflowLayout.Category(
                                DocumentId.parse("fixture:unopened"),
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
        workflow =
            ClientEditingWorkflow.open(
                parent,
                List.of(form),
                layout,
                ClientWorkspacePresentation.standard(
                        new WorkspaceIdentity(
                            DocumentId.parse("fixture:loading_workspace"), text("Loading states")))
                    .withView(body));
        NativeScreens.open(client, workflow.screen());
        check(
            "Home does not mount loading or start work",
            framework.scope == null
                && framework.calls == 0
                && workflow.componentReadingContent(new DestinationId(PAGE)).entries().isEmpty()
                && workflow.componentFailure(new DestinationId(PAGE)).isEmpty()
                && workflow.documents().stream()
                    .noneMatch(ClientEditingWorkflow.DocumentState::opened));
        framework.start();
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
            "actual loading page is revealed",
            navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        stage = 2;
      }
      case 2 -> {
        if (!exercise(workflow.screen(), framework)) return false;
        workflow.close();
        afterUiClose(framework);
        stage = 3;
      }
      case 3 -> {
        if (!framework.current.snapshot().terminal()) return false;
        check(
            "late completion cannot reopen framework view",
            !workflow.isOpen() && framework.factories == 2 && framework.calls == 5);
        caller.start();
        external = new ExternalScreen();
        NativeScreens.open(client, external);
        stage = 4;
      }
      case 4 -> {
        if (external.mount == null || !exercise(external, caller)) return false;
        external.removed();
        afterUiClose(caller);
        stage = 5;
      }
      case 5 -> {
        if (!caller.current.snapshot().terminal()) return false;
        check(
            "late completion cannot recreate caller view",
            !external.mount.isOpen() && caller.factories == 2 && caller.calls == 5);
        check(
            "native painting performs no observation callbacks",
            caller.paints >= 8 && caller.paintReads == 0);
        var after = Files.readAttributes(source, BasicFileAttributes.class);
        check(
            "source bytes time and identity unchanged",
            Arrays.equals(original, Files.readAllBytes(source))
                && attributes.lastModifiedTime().equals(after.lastModifiedTime())
                && Objects.equals(attributes.fileKey(), after.fileKey()));
        complete = true;
        return true;
      }
      default -> {}
    }
    return false;
  }

  private void afterUiClose(State state) {
    check(
        "UI close leaves entered service work uncancelled",
        !state.current.snapshot().cancellationRequested()
            && !state.current.completion().toCompletableFuture().isDone());
    check(
        "UI data retires without waiting for unrelated service work",
        state.closes == 2
            && state.scope.usage().scopes() == 0
            && state.scope.usage().stateBytes() == 0);
    state.finish();
  }

  private final class ExternalScreen extends NativeFormScreen {
    final OwnerContext host =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread())
                throw new IllegalStateException("Actual owner thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    ExternalScreen() {
      super(text("Caller-owned loading"));
    }

    @Override
    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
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
    }

    @Override
    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    @Override
    public void render(FormCanvas canvas, int x, int y, float delta) {
      int before = caller.reads;
      super.render(canvas, x, y, delta);
      caller.paintReads += caller.reads - before;
      caller.paints++;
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
    for (var state : List.of(framework, caller)) {
      var facts = new JsonObject();
      facts.addProperty("requests", state.sequence);
      facts.addProperty("providerEntries", state.calls);
      facts.addProperty("valueFactories", state.factories);
      facts.addProperty("valueCloses", state.closes);
      facts.addProperty("uses", state.uses);
      facts.addProperty("uiBytes", state.scope == null ? -1 : state.scope.usage().stateBytes());
      facts.addProperty("uiScopes", state.scope == null ? -1 : state.scope.usage().scopes());
      facts.addProperty("managedUpdates", state.updates);
      facts.addProperty("managedSuspends", state.suspends);
      facts.addProperty("paintReads", state.paintReads);
      facts.addProperty("paints", state.paints);
      facts.addProperty("pendingNarration", state.pendingNarration);
      facts.addProperty("failedNarration", state.failedNarration);
      facts.addProperty("cancelledNarration", state.cancelledNarration);
      facts.addProperty("pendingReading", state.pendingReading);
      facts.addProperty("failedReading", state.failedReading);
      facts.addProperty("readingStable", state.readingStable);
      facts.addProperty("readingWithdrawn", state.readingWithdrawn);
      facts.addProperty("step", state.step);
      facts.add("inspections", state.inspections.deepCopy());
      report.add(state.name, facts);
    }
    report.addProperty("sourceUnchanged", complete);
    report.addProperty("stage", stage);
    return report;
  }

  @Override
  public String diagnostic() {
    return "host=" + stage + ",framework=" + framework.step + ",caller=" + caller.step;
  }

  @Override
  public int tickBudget() {
    return 1200;
  }

  @Override
  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    framework.close();
    caller.close();
    if (width[0] > 0 && height[0] > 0) NativeClientProbe.resize(client, width[0], height[0]);
    NativeScreens.open(client, parent);
  }
}
