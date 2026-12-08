package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Actual native gesture -> original controller/host -> prepared mesh -> native draw. */
final class PlatformSubjectProposalChecks implements PlatformFormProbe.Scene {
  private static final DocumentId PROVIDER = DocumentId.parse("fixture:subject_proposals");
  private static final ValueType<Double> TYPE =
      ValueTypes.numericDisplay(
          ValueTypes.decimal(0, 1),
          new NumericDisplay(
                  "ratio",
                  List.of(new NumericDisplay.Unit("ratio", "Fraction", BigDecimal.ONE)),
                  new BigDecimal("0.001"),
                  Optional.empty(),
                  design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION)
              .withSlider());
  private static final GraphicLimits LIMITS =
      new GraphicLimits(65536, 65536, 1024 * 1024, 64, 16 * 1024 * 1024);
  private static PlatformSubjectProposalChecks observing;

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration, "SUBJECT_PROPOSALS", PlatformSubjectProposalChecks::new);
  }

  /** Passive existing mesh draw seam; only a completed render for this provider counts. */
  static void draw(Object graphic, Object outcome) {
    var scene = observing;
    if (scene != null
        && graphic instanceof PreparedGraphic prepared
        && prepared.stamp().provider().equals(PROVIDER)
        && outcome == ClientMeshGraphic.DrawOutcome.RENDERED)
      scene.drawn.add(prepared.stamp().request());
  }

  private record Entry(UUID request, double subject, String geometry) {}

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), observations = new JsonArray();
  private final List<Entry> entries = new ArrayList<>();
  private final Set<UUID> drawn = new HashSet<>();
  private final UUID context = UUID.randomUUID();
  private UUID generation = UUID.randomUUID();
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformWorkflowExample.Preferences> editor;
  private ClientGraphicHost host;
  private Caller caller;
  private SubjectForms.Form<Double> form;
  private PreviewController<PlatformWorkflowExample.Preferences, Double> preview;
  private boolean holdNext, closed, focusRequested;
  private int focusRequests;
  private final JsonObject inputFacts = new JsonObject();
  private volatile GraphicScenePreparation latePrepared;
  private CompletableFuture<GraphicScenePreparation> delivery;
  private AbstractSliderButton slider;
  private UUID obsolete;
  private byte[] original;
  private Object actions;
  private double x, y, proposal;
  private int stage, expectedCount;
  private long frame;

  private PlatformSubjectProposalChecks(PlatformFormProbe.Driver driver) {
    this.driver = driver;
    observing = this;
  }

  private byte[] bytes() throws Exception {
    return Files.readAllBytes(
        client
            .gameDirectory
            .toPath()
            .resolve("config/reform_platform_example/workflow_preferences.json"));
  }

  private void check(String name, boolean result) {
    if (!result) throw new AssertionError(name);
    checks.add(name);
  }

  private void next(int value) {
    stage = value;
    frame = PlatformFrameObservations.sequence();
  }

  private void observe(String phase) {
    var row = new JsonObject();
    row.addProperty("phase", phase);
    row.addProperty("preparations", entries.size());
    row.addProperty("accepted", form.value().snapshot().value());
    row.addProperty("display", form.displayValue().snapshot().value());
    row.addProperty("output", preview.state().snapshot().value().subjectOutput().name());
    row.addProperty("request", entries.getLast().request().toString());
    row.addProperty("drawn", drawn.contains(entries.getLast().request()));
    observations.add(row);
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() - frame >= 8;
  }

  private boolean ready(double value) {
    return !entries.isEmpty()
        && entries.getLast().subject() == value
        && drawn.contains(entries.getLast().request())
        && preview.state().snapshot().value().phase() == PreviewController.Phase.READY;
  }

  private boolean inputReady() {
    if (!painted()) return false;
    if (!client.isWindowActive()) {
      if (!focusRequested) {
        if (++focusRequests > 8) throw new AssertionError("Owned window did not regain focus");
        inputFacts.addProperty(
            "focusRequest" + focusRequests, NativeClientProbe.requestWindowFocus(client));
        focusRequested = true;
      }
      return false;
    }
    if (focusRequested) {
      focusRequested = false;
      frame = PlatformFrameObservations.sequence();
      return false;
    }
    return true;
  }

  private void drag(int distance) {
    slider =
        widgets(caller).stream()
            .filter(AbstractSliderButton.class::isInstance)
            .map(AbstractSliderButton.class::cast)
            .filter(w -> w.active && w.visible)
            .findFirst()
            .orElseThrow();
    check("actual subject slider has native focus at stage " + stage, focus(caller, slider));
    inputFacts.addProperty("activeWindow-stage" + stage, client.isWindowActive());
    x = slider.getX() + slider.getWidth() / 2d;
    y = slider.getY() + slider.getHeight() / 2d;
    check(
        "actual subject slider primary press admitted at stage " + stage,
        NativeClientProbe.pointerDown(caller, x, y));
    inputFacts.addProperty("captured-stage" + stage, caller.mount.hasCapturedInteraction());
    inputFacts.addProperty(
        "lastAction-stage" + stage, caller.mount.lastAction().map(Object::toString).orElse("none"));
    for (int i = 0; i < distance; i++) {
      check(
          "actual captured subject motion " + stage + ":" + i,
          NativeClientProbe.drag(caller, x + 1, y, 1, 0));
      x++;
    }
    proposal = form.displayValue().snapshot().value();
  }

  private void escape() {
    check(
        "native Escape discards the actual gesture at stage " + stage,
        NativeClientProbe.key(caller, "key.keyboard.escape", true));
    NativeClientProbe.key(caller, "key.keyboard.escape", false);
    NativeClientProbe.pointerUp(caller, x, y);
  }

  private void prepareWithKeyboard() {
    var control = button(caller, "Prepare preview");
    check("Prepare is enabled at stage " + stage, control.active);
    check("Prepare accepts native focus at stage " + stage, focus(caller, control));
    check(
        "Prepare native key admitted at stage " + stage,
        NativeClientProbe.key(caller, "key.keyboard.space", true));
    NativeClientProbe.key(caller, "key.keyboard.space", false);
    inputFacts.addProperty(
        "prepareResult-stage" + stage,
        caller.mount.lastAction().map(Object::toString).orElse("none"));
    check(
        "explicit Prepare command completed at stage " + stage,
        caller.mount.lastAction().orElse(null) instanceof UiActionResult.Applied);
  }

  public boolean tick() throws Exception {
    if ((stage == 2 || stage == 4 || stage == 7 || stage == 9) && !inputReady()) return false;
    switch (stage) {
      case 0 -> {
        if (!PlatformWorkflowExample.settings().initialization().toCompletableFuture().isDone())
          return false;
        original = bytes();
        workflow =
            ClientEditingWorkflow.open(
                parent,
                Component.literal("Subject preview owner"),
                List.of(PlatformWorkflowExample.settings().form(Component.literal("Preferences"))));
        NativeScreens.open(client, workflow.screen());
        workflow.show(PlatformWorkflowExample.DEFINITION.id());
        editor = workflow.editor(PlatformWorkflowExample.DEFINITION);
        next(1);
      }
      case 1 -> {
        if (editor.busy() || editor.view().snapshot().isEmpty()) return false;
        actions = editor.actions();
        host = workflow.graphics(LIMITS, 1);
        caller = new Caller();
        editor.openAuxiliary(caller);
        next(2);
      }
      case 2 -> {
        if (!painted()) return false;
        check("new subject policy performs no initial implicit preparation", entries.isEmpty());
        drag(20);
        check("pointer proposals do not enter the provider", entries.isEmpty());
        next(3);
      }
      case 3 -> {
        if (!painted()) return false;
        check(
            "unactivated proposal remains explicit",
            entries.isEmpty() && form.value().snapshot().value() == .2);
        escape();
        next(31);
      }
      case 31 -> {
        if (!inputReady()) return false;
        prepareWithKeyboard();
        next(4);
      }
      case 4 -> {
        if (!ready(.2)) return false;
        check("explicit initial preparation consumes accepted subject", entries.size() == 1);
        observe("initial");
        drag(20);
        check("many pointer proposals coalesce without per-event preparation", entries.size() == 1);
        check(
            "accepted subject stays unchanged during native drag",
            form.value().snapshot().value() == .2 && proposal != .2);
        next(5);
      }
      case 5 -> {
        if (!ready(proposal)) return false;
        check(
            "quiet preparation consumes actual non-preset projected subject", entries.size() == 2);
        check(
            "native ready status identifies proposal output",
            preview.state().snapshot().value().subjectOutput()
                == PreviewController.SubjectOutput.PROPOSAL);
        check(
            "subject geometry differs from initial geometry",
            !entries.getFirst().geometry().equals(entries.getLast().geometry()));
        observe("proposal");
        driver.capture("subject-proposals-drag.png", () -> next(6));
        stage = 50;
      }
      case 6 -> {
        escape();
        next(7);
      }
      case 7 -> {
        if (!ready(.2)) return false;
        check(
            "Escape prepares the original accepted subject through the same lane",
            entries.size() == 3);
        check(
            "accepted output is reported after cancellation",
            preview.state().snapshot().value().subjectOutput()
                == PreviewController.SubjectOutput.ACCEPTED);
        observe("restored");
        drag(35);
        next(8);
      }
      case 8 -> {
        if (!ready(proposal)) return false;
        expectedCount = entries.size();
        NativeClientProbe.pointerUp(caller, x, y);
        next(9);
      }
      case 9 -> {
        if (!painted() || !ready(proposal)) return false;
        check(
            "actual release accepts final input once", form.value().snapshot().value() == proposal);
        check(
            "confirmed equivalent release does not prepare a duplicate",
            entries.size() == expectedCount);
        check(
            "same rendered request is now confirmed accepted",
            preview.state().snapshot().value().subjectOutput()
                == PreviewController.SubjectOutput.ACCEPTED);
        observe("released");
        holdNext = true;
        drag(10);
        next(10);
      }
      case 10 -> {
        if (latePrepared == null) return false;
        obsolete = entries.getLast().request();
        check("held request has entered but has not drawn", !drawn.contains(obsolete));
        NativeClientProbe.drag(caller, x + 10, y, 10, 0);
        x += 10;
        proposal = form.displayValue().snapshot().value();
        delivery.complete(latePrepared);
        next(11);
      }
      case 11 -> {
        if (!ready(proposal)) return false;
        check("late obsolete prepared scene never reaches native draw", !drawn.contains(obsolete));
        observe("late-refused");
        NativeClientProbe.pointerUp(caller, x, y);
        next(12);
      }
      case 12 -> {
        if (!painted()) return false;
        generation = UUID.randomUUID();
        expectedCount = entries.size();
        next(13);
      }
      case 13 -> {
        if (!painted()) return false;
        check(
            "resource generation change does not silently prepare",
            entries.size() == expectedCount);
        prepareWithKeyboard();
        next(14);
      }
      case 14 -> {
        if (!ready(proposal)) return false;
        check("explicit resource preparation enters once", entries.size() == expectedCount + 1);
        check(
            "preview leaves the original settings bytes untouched",
            Arrays.equals(original, bytes()));
        observe("resources");
        driver.capture("subject-proposals-accepted.png", () -> next(15));
        stage = 50;
      }
      case 15 -> {
        caller.closeHost();
        check(
            "borrowed host closure preserves original editor and actions",
            editor.isOpen() && editor.actions() == actions);
        NativeScreens.open(client, workflow.screen());
        next(16);
      }
      case 16 -> {
        if (host.nativeOwnership().resources() != 0
            || host.retainedInput().resources() != 0
            || host.retainedOutput().resources() != 0) return false;
        check(
            "retired subject view releases actual host ledgers",
            host.nativeOwnership().bytes() == 0
                && host.retainedInput().bytes() == 0
                && host.retainedOutput().bytes() == 0);
        workflow.close();
        NativeScreens.open(client, parent);
        closed = true;
        next(17);
        return true;
      }
      default -> {}
    }
    return false;
  }

  private ViewSpec content(UiScope scope) {
    form =
        SubjectForms.of(
            scope,
            DocumentId.parse("fixture:proposal_subject"),
            TYPE,
            .2,
            ui ->
                ui.number("amount", TYPE, new UiLens<Double, Double>(v -> v, (before, v) -> v))
                    .label(UiText.of(Component.literal("Amount")))
                    .presentation(NumberControlMode.SLIDER_WITH_INPUT));
    var provider =
        new ClientGraphicProvider<PlatformWorkflowExample.Preferences, Double>() {
          public DocumentId id() {
            return PROVIDER;
          }

          public ValueType<Double> subjectType() {
            return TYPE;
          }

          public GraphicLimits limits() {
            return LIMITS;
          }

          public ReferenceStamp resourceStamp() {
            return new ReferenceStamp(context, PROVIDER, generation, "native-proposal-fixture");
          }

          public CompletionStage<GraphicScenePreparation> prepare(
              GraphicRequest<PlatformWorkflowExample.Preferences, Double> request,
              ClientGraphicWork work) {
            check(
                "provider remains on actual native thread " + entries.size(),
                client.isSameThread());
            var base = PlatformMeshChecks.pattern();
            var vertices =
                base.mesh().vertices().stream()
                    .map(
                        v ->
                            new GraphicMesh.Vertex(
                                v.x(),
                                v.y(),
                                v.z(),
                                v.u(),
                                v.v(),
                                (v.argb() & 0xff000000)
                                    | (((int) (request.subject() * 255)) << 16)
                                    | 0x004080,
                                v.nx(),
                                v.ny(),
                                v.nz()))
                    .toList();
            var scene =
                new GraphicScene(
                    new GraphicMesh(LIMITS, vertices, base.mesh().triangles()),
                    base.materials(),
                    base.textures());
            entries.add(
                new Entry(request.stamp().request(), request.subject(), vertices.toString()));
            var prepared =
                work.<GraphicScenePreparation>onWorker(
                    () ->
                        new GraphicScenePreparation.Ready(
                            new GraphicSceneData(
                                request.stamp(),
                                scene,
                                new GraphicCamera(0, 0, .8, 0, 0),
                                List.of(
                                    new GraphicSceneData.Fact(
                                        DocumentId.parse("fixture:amount"),
                                        "Consumed amount",
                                        Double.toString(request.subject()))))));
            if (!holdNext) return prepared;
            holdNext = false;
            delivery = new CompletableFuture<>();
            prepared.whenComplete(
                (result, failure) -> {
                  if (failure != null) delivery.completeExceptionally(failure);
                  else latePrepared = result;
                });
            return delivery;
          }
        };
    preview =
        PreviewController.open(
            scope,
            editor,
            host,
            provider,
            form,
            Component.literal("Projected subject"),
            PreviewController.Automatic.SUBJECT_PROPOSALS);
    return preview.content(
        PreviewPresentation.standard().withViewportHeight(new UiLayout.Offer(80, 160, 240, 1, 1)));
  }

  private final class Caller extends NativeFormScreen {
    final OwnerContext owner =
        new OwnerContext(
            client::execute,
            NativeClientProbe.ioPool(),
            () -> {
              if (!client.isSameThread()) throw new IllegalStateException("Client thread required");
            },
            OwnerContext.Limits.STANDARD);
    ClientUiMount mount;

    Caller() {
      super(Component.literal("Projected subject preview"));
    }

    protected void init() {
      var bounds =
          new FormGeometry.Placement(8, 8, Math.max(1, width - 16), Math.max(1, height - 16));
      if (mount == null)
        mount =
            ClientUiMount.builder(ClientViewContext.borrow(owner))
                .component(PlatformSubjectProposalChecks.this::content)
                .bounds(bounds)
                .theme(theme())
                .build();
      else mount.reflow(bounds, theme());
      addRenderableWidget(mount);
    }

    public void tick() {
      if (mount != null && mount.isOpen()) mount.update();
    }

    public void removed() {
      if (mount != null && mount.isOpen()) mount.visible(false);
    }

    void closeHost() {
      if (mount != null) mount.close();
      if (owner.isOpen()) owner.close();
    }
  }

  public JsonObject report() {
    var report = new JsonObject();
    report.addProperty("status", closed ? "PASS" : "INCOMPLETE");
    report.addProperty("stage", stage);
    report.add("checks", checks.deepCopy());
    report.add("inputFacts", inputFacts.deepCopy());
    if (preview != null && caller != null && caller.mount != null && caller.mount.isOpen()) {
      report.add("preview", new Gson().toJsonTree(preview.state().snapshot().value()));
      report.addProperty(
          "lastAction", caller.mount.lastAction().map(Object::toString).orElse("none"));
      report.addProperty("captureActive", caller.mount.hasCapturedInteraction());
    }
    report.add("observations", observations.deepCopy());
    report.addProperty("obsolete", obsolete == null ? "" : obsolete.toString());
    report.add("consumed", new Gson().toJsonTree(entries));
    report.add("drawn", new Gson().toJsonTree(drawn));
    report.addProperty(
        "scope",
        "Actual fixture-dispatched native gestures, quiet controller, original owner/host, mesh preparation/draw and retirement; not physical input, animation, or full target matrix");
    return report;
  }

  public void close() {
    if (observing == this) observing = null;
    if (delivery != null && !delivery.isDone() && latePrepared != null)
      delivery.complete(latePrepared);
    if (caller != null) caller.closeHost();
    if (workflow != null) workflow.close();
    NativeScreens.open(client, parent);
  }
}
