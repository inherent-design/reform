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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Cached READ revocation during projection, with independent projection and cleanup failures. */
final class PlatformReadWithdrawalChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PAGE = DocumentId.parse("fixture:read_withdrawal");
  private static final DestinationId DESTINATION = new DestinationId(PAGE);
  private static final ViewStateKey<Integer> KEY =
      new ViewStateKey<>(PAGE, ValueTypes.integer(0, 1));

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "READ_WITHDRAWAL", PlatformReadWithdrawalChecks::new);
  }

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static final class State {
    final boolean framework, cleanupFails;
    final int mode;
    final AtomicBoolean readable = new AtomicBoolean(true),
        secondReadable = new AtomicBoolean(true);
    final int[] sourceReads = new int[2];
    int inspectionSourceReads;
    boolean hideCaught;
    final int[] updates = new int[3], suspends = new int[3];
    final RuntimeException projectionFailure =
        new IllegalArgumentException("Independent projection failed");
    final RuntimeException cleanupFailure =
        new IllegalStateException("One fixture interest did not release");
    final RuntimeException secondCleanupFailure =
        new IllegalStateException("Second protected fixture interest did not release");
    UiScope scope;
    UiLocal<Integer> step, cleanupWrites;
    int closed;

    State(int index) {
      framework = index < 4;
      mode = index < 8 ? index % 4 : index - 4;
      cleanupFails = mode != 0;
    }

    String name() {
      return (framework ? "framework" : "caller")
          + switch (mode) {
            case 0 -> "-clean";
            case 1 -> "-failed";
            case 2 -> "-independent-rows";
            case 3 -> "-independent-early";
            case 4 -> "-hide-a";
            case 5 -> "-hide-b";
            default -> throw new AssertionError("Unknown fixture mode");
          };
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
  private int[] frozenUpdates;
  private Path file;
  private byte[] bytes;
  private BasicFileAttributes attributes;
  private boolean complete;

  private PlatformReadWithdrawalChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
  }

  private void check(String name, boolean valid) {
    if (!valid) throw new AssertionError(name);
    checks.add(name);
  }

  private ViewSpec content(UiScope scope, State s) {
    s.scope = scope;
    scope.onRetire(() -> s.closed++);
    s.step =
        scope.local(
            new ViewStateKey<>(DocumentId.parse("fixture:withdraw_step"), ValueTypes.integer(0, 1)),
            0);
    s.cleanupWrites =
        scope.local(
            new ViewStateKey<>(
                DocumentId.parse("fixture:withdraw_writes"), ValueTypes.integer(0, 10)),
            0);
    var read = source(scope, s, 0);
    var secondRead = s.mode >= 2 ? source(scope, s, 1) : read;
    var interests = new java.util.ArrayList<ViewSpec>();
    for (int i = 0; i < 3; i++) {
      int interest = i;
      interests.add(
          Views.managed(
              "interest" + i,
              new UiMountLifecycle() {
                public void update() {
                  s.updates[interest]++;
                }

                public void suspend() {
                  // The scope-write witness applies to withdrawal while the view is live.
                  // Actual owner retirement has already revoked this scope's write authority.
                  boolean live = s.scope.isOpen();
                  if (live) s.cleanupWrites.replace(s.cleanupWrites.snapshot().value() + 1);
                  s.suspends[interest]++;
                  if (live && s.cleanupFails && interest == 0) throw s.cleanupFailure;
                  if (live && s.mode >= 2 && interest == 2) throw s.secondCleanupFailure;
                }
              },
              Views.text("label", text("Attached interest " + i), Component.empty())));
    }
    var revoke =
        new UiCommand<Void>() {
          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(Void ignored) {
            if (s.mode >= 4) {
              try {
                external.mount.visible(false);
              } catch (RuntimeException failed) {
                check(
                    "actual hidden mount reports its first failed cleanup",
                    failed == s.cleanupFailure);
                s.hideCaught = true;
              }
              return new UiActionResult.Refused(
                  new PolicyRefusal(
                          "fixture.cleanup_failed", "The fixture could not release its interests.")
                      .report(),
                  Optional.empty());
            }
            if (s.mode == 3) {
              s.readable.set(false);
              s.secondReadable.set(false);
            }
            s.step.replace(1);
            return new UiActionResult.Applied();
          }
        };
    return Views.column(
        "all",
        List.of(
            Views.action(
                "withdraw",
                UiText.of(text("Withdraw protected view")),
                UiText.of(text("Exercise cached READ withdrawal and independent view failure.")),
                revoke),
            Views.text(
                "transition",
                UiText.of(Component.empty()),
                UiText.from(
                    s.step,
                    value -> {
                      // Controlled external authority injection, not a source lookup, writer, or
                      // domain effect.
                      if (value == 1) {
                        s.readable.set(false);
                        s.secondReadable.set(false);
                      }
                      return text("Independent context remains readable");
                    })),
            Views.section(
                "first",
                UiText.from(read, Component::literal),
                List.copyOf(interests.subList(0, 2))),
            Views.section(
                "second", UiText.from(secondRead, Component::literal), List.of(interests.get(2))),
            Views.text(
                "independent",
                UiText.of(Component.empty()),
                UiText.from(
                    s.step,
                    value -> {
                      if (value == 1 && s.mode != 3) throw s.projectionFailure;
                      return text("Projection ready");
                    }))));
  }

  private UiRead<String> source(UiScope scope, State s, int index) {
    var key =
        new ViewStateKey<>(
            DocumentId.parse("fixture:private_caption_" + index), ValueTypes.text(64));
    return scope.observe(
        key,
        new UiRead<String>() {
          final UiDisclosure admission =
              UiDisclosure.capture(
                  () -> {
                    if (!(index == 0 ? s.readable : s.secondReadable).get())
                      throw new PolicyRefusal("fixture.read_denied", "Read access ended.");
                  });

          public UiObservation<String> snapshot() {
            s.sourceReads[index]++;
            return new UiObservation.Available<>(
                key.capture("Protected fixture section " + index), 1);
          }

          public UiDisclosure disclosure() {
            return admission;
          }
        });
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

  private boolean denied(java.util.function.Supplier<?> diagnostic) {
    try {
      diagnostic.get();
      return false;
    } catch (PolicyRefusal refused) {
      return true;
    }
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
                            PAGE, text("READ withdrawal"), Component.empty())),
                    List.of(),
                    List.of()),
                new ClientWorkflowLayout.Group(
                    List.of(
                        new ClientWorkflowLayout.Category(
                            DocumentId.parse("fixture:unused_owner"),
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
                    DocumentId.parse("fixture:withdraw_workspace"), text("READ withdrawal")))
            .withView(view);
    workflow = ClientEditingWorkflow.open(parent, List.of(form), layout, presentation);
    NativeScreens.open(client, workflow.screen());
    check(
        "Home opens no view or owner: " + state.name(),
        state.scope == null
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
        "actual host close retires only owned UI scopes: " + state.name(),
        state.closed == 1
            && state.scope.usage().scopes() == 0
            && state.scope.usage().stateBytes() == 0);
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
        stage = 1;
      }
      case 1 -> {
        openCase();
        frame = PlatformFrameObservations.sequence();
        stage = 2;
      }
      case 2 -> {
        if (state.framework && (navigation == null || !navigation.isDone())) return false;
        if (state.scope == null
            || PlatformFrameObservations.sequence() - frame < 6
            || Arrays.stream(state.updates).anyMatch(n -> n == 0)) return false;
        if (state.framework)
          check(
              "actual view admission revealed: " + state.name(),
              navigation.join().outcome() == NavigationAttempt.Outcome.REVEALED);
        check(
            "admitted native reading includes protected content: " + state.name(),
            reading().narrationMessage().getString().contains("Protected fixture section"));
        var current = screen();
        var action = button(current, "Withdraw protected view");
        check(
            "actual native withdrawal action is enabled/focusable: " + state.name(),
            action.active && focus(current, action));
        check(
            "native Space dispatches withdrawal: " + state.name(),
            NativeClientProbe.key(current, "key.keyboard.space", true));
        NativeClientProbe.key(current, "key.keyboard.space", false);
        frame = PlatformFrameObservations.sequence();
        stage = 3;
      }
      case 3 -> {
        if (PlatformFrameObservations.sequence() - frame < 4) return false;
        check(
            "all entered interests receive exactly one withdrawal: " + state.name(),
            Arrays.equals(state.suspends, new int[] {1, 1, 1})
                && state.cleanupWrites.snapshot().value() == 3);
        check(
            "current native reading withdraws protected content: " + state.name(),
            !reading().narrationMessage().getString().contains("Protected fixture section"));
        var failed = failure().orElseThrow();
        check(
            "actual public diagnostic keeps the outcome kind: " + state.name(),
            failed
                .summary()
                .issues()
                .getFirst()
                .code()
                .equals(state.cleanupFails ? "ui.cleanup_failed" : "ui.projection_failed"));
        if (state.mode >= 4) {
          check(
              "hidden cleanup keeps useful first and suppressed causes while admitted: "
                  + state.name(),
              state.hideCaught
                  && failed.cause() == state.cleanupFailure
                  && Arrays.asList(state.cleanupFailure.getSuppressed())
                      .contains(state.secondCleanupFailure));
          (state.mode == 4 ? state.readable : state.secondReadable).set(false);
        }
        int beforeReads = Arrays.stream(state.sourceReads).sum();
        check(
            "actual local failure preserves guarded attribution: " + state.name(),
            state.cleanupFails
                ? denied(failed::cause) && denied(failed::report)
                : failed.cause() == state.projectionFailure);
        state.inspectionSourceReads = Arrays.stream(state.sourceReads).sum() - beforeReads;
        check(
            "diagnostic inspection polls no source: " + state.name(),
            state.inspectionSourceReads == 0);
        if (state.mode >= 2)
          check(
              "the first failure retains the second independent cleanup cause: " + state.name(),
              Arrays.asList(state.cleanupFailure.getSuppressed())
                  .contains(state.secondCleanupFailure));
        if (state.mode == 1)
          check(
              "original failed cleanup feedback remains readable: " + state.name(),
              reading().narrationMessage().getString().contains("could not release its resources"));
        if (state.cleanupFails && state.mode <= 2)
          check(
              "projection attribution is retained: " + state.name(),
              Arrays.asList(state.cleanupFailure.getSuppressed())
                  .contains(state.projectionFailure));
        frozenUpdates = state.updates.clone();
        state.readable.set(true);
        state.secondReadable.set(true);
        frame = PlatformFrameObservations.sequence();
        stage = 4;
      }
      case 4 -> {
        if (PlatformFrameObservations.sequence() - frame < 8) return false;
        check(
            "old authority cannot revive entered work: " + state.name(),
            Arrays.equals(frozenUpdates, state.updates)
                && Arrays.equals(state.suspends, new int[] {1, 1, 1})
                && !reading().narrationMessage().getString().contains("Protected fixture section"));
        if (state.cleanupFails)
          check(
              "later current diagnostics keep the old denied admission: " + state.name(),
              denied(failure().orElseThrow()::cause) && denied(failure().orElseThrow()::report));
        var observed = new JsonObject();
        observed.addProperty("case", state.name());
        observed.addProperty("cleanupFailed", state.cleanupFails);
        observed.addProperty("cleanupWrites", state.cleanupWrites.snapshot().value());
        var suspends = new JsonArray();
        for (int n : state.suspends) suspends.add(n);
        observed.add("suspends", suspends);
        observed.addProperty("updatesStable", true);
        observed.addProperty("diagnosticAdmissionVerified", true);
        observed.addProperty("inspectionSourceReads", state.inspectionSourceReads);
        cases.add(observed);
        driver.capture("withdrawal-" + state.name() + ".png", () -> stage = 5);
        stage = -1;
      }
      case 5 -> {
        closeCase();
        index++;
        if (index < 10) {
          stage = 1;
          return false;
        }
        var after = Files.readAttributes(file, BasicFileAttributes.class);
        check(
            "all cases preserve actual source bytes time identity",
            Arrays.equals(bytes, Files.readAllBytes(file))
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
      super(text("Caller-owned READ withdrawal"));
      this.selected = selected;
    }

    @Override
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
    var out = new JsonObject();
    out.addProperty("passed", complete);
    out.addProperty("status", complete ? "PASS" : "INCOMPLETE");
    out.add("checks", checks.deepCopy());
    out.add("cases", cases.deepCopy());
    out.addProperty("sourceUnchanged", complete);
    out.addProperty("retired", complete);
    out.addProperty("stage", stage);
    out.addProperty(
        "scope",
        "Actual framework/caller native mounts; cached authority injection and managed callback accounting, not an entered worker/GPU release or physical audio proof. A failed callback is not proof of resource release.");
    return out;
  }

  @Override
  public String diagnostic() {
    return "read withdrawal index=" + index + " stage=" + stage;
  }

  @Override
  public void close() {
    if (workflow != null && workflow.isOpen()) workflow.close();
    if (external != null) external.removed();
    NativeScreens.open(client, parent);
  }
}
