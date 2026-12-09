package example.reform.platform;

import static example.reform.platform.PlatformWidgets.*;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.storage.StorageBinding;
import design.inherent.reform.value.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * Original settings owner plus independent loaded/candidate sources and actual changing native
 * meshes.
 */
public final class PlatformComposedPreviewChecks implements PlatformFormProbe.Scene {
  private static final Schema<PlatformData.Values> SCHEMA =
      PlatformData.definition("composed_previews");
  private static final ValueType<Double> SUBJECT = ValueTypes.decimal(0, 1);
  private static final DocumentId BASE = DocumentId.parse("fixture:composed_baseline"),
      EDITED = DocumentId.parse("fixture:composed_candidate"),
      MATERIAL = DocumentId.parse("fixture:composed_material"),
      TEXTURE = DocumentId.parse("fixture:composed_texture"),
      INPUT = DocumentId.parse("fixture:composed_input");
  private static final GraphicLimits LIMITS =
      new GraphicLimits(16777216, 33554432, 16777216, 256, 134217728);
  private static ClientPreferences<PlatformData.Values> preferences;
  private static PlatformComposedPreviewChecks observing;

  static void register(ClientRegistration registration) {
    preferences = ClientReform.using(registration).preferences(SCHEMA);
  }

  static CompletionStage<JsonObject> run(ClientRegistration registration) {
    return PlatformFormProbe.run(
        registration,
        "COMPOSED_PREVIEWS",
        driver -> new PlatformComposedPreviewChecks(registration, driver));
  }

  static boolean holdRetirement() {
    return observing != null && observing.holdUses;
  }

  /** Verification-only, one-shot pre-admission fault; never modifies a guard or accepted input. */
  public static void initialInputPreflight(Object controller) {
    var scene = observing;
    if (scene == null
        || !scene.initialInputRefusal
        || controller != scene.candidateController
        || scene.initialInputInjected) return;
    scene.initialInputInjected = true;
    scene.blockedInitialInput = observed(controller, "input");
    scene.blockedInitialView = observed(controller, "view");
    scene.driver.progress("controlled initial pre-admission refusal injected");
    throw new PolicyRefusal(
        "preview.input_unaccepted", "Controlled initial input preflight refusal");
  }

  /** Normal return means the original request passed its own guards and admitted an attempt. */
  public static void initialRequestAdmitted(Object controller) {
    var scene = observing;
    if (scene != null && scene.initialInputRefusal && controller == scene.candidateController)
      scene.candidateAdmissions++;
  }

  static void pointerEntry(Object widget, boolean accepted) {
    var scene = observing;
    if (scene == null || scene.stage != 9) return;
    var row = new JsonObject();
    row.addProperty("event", "native-press-return");
    row.addProperty("targetB", widget == scene.dragged);
    row.addProperty("accepted", accepted);
    if (widget instanceof AbstractWidget nativeWidget) {
      row.addProperty("target", nativeWidget.getMessage().getString());
      row.addProperty("active", nativeWidget.active);
      row.addProperty("visible", nativeWidget.visible);
      try {
        var input = observed(widget, "navigation");
        var bounds = input.getClass().getDeclaredMethod("bounds");
        bounds.setAccessible(true);
        row.addProperty("rasterBounds", String.valueOf(bounds.invoke(input)));
        var viewField = input.getClass().getDeclaredField("view");
        viewField.setAccessible(true);
        var view = viewField.get(input);
        var admission = view.getClass().getDeclaredMethod("navigationSource");
        admission.setAccessible(true);
        row.addProperty("sourceAdmitted", admission.invoke(view) != null);
        for (var key : List.of("visible", "presentationAllowed", "ended", "state")) {
          var value = view.getClass().getDeclaredField(key);
          value.setAccessible(true);
          row.addProperty("view_" + key, String.valueOf(value.get(view)));
        }
      } catch (ReflectiveOperationException failure) {
        throw new AssertionError("Passive navigation discriminator failed", failure);
      }
    }
    scene.observations.add(row);
    scene.driver.progress(row.toString());
  }

  static void draw(Object graphic, Object outcome, GraphicCamera camera) {
    var active = observing;
    if (active == null
        || !(graphic instanceof PreparedGraphic prepared)
        || outcome != ClientMeshGraphic.DrawOutcome.RENDERED) return;
    String branch =
        prepared.stamp().provider().equals(BASE)
            ? "a"
            : prepared.stamp().provider().equals(EDITED) ? "b" : null;
    if (branch != null) {
      active.draws.merge(branch, 1, Integer::sum);
      active.cameras.put(branch, camera);
      active.prepared.put(branch, prepared);
    }
  }

  private final Minecraft client = Minecraft.getInstance();
  private final Screen parent = NativeScreens.current(client);
  private final ClientRegistration registration;
  private final PlatformFormProbe.Driver driver;
  private final JsonArray checks = new JsonArray(), observations = new JsonArray();
  private final Map<String, Integer> draws = new LinkedHashMap<>();
  private final Map<String, GraphicCamera> cameras = new LinkedHashMap<>();
  private final Map<String, PreparedGraphic> prepared = new LinkedHashMap<>();
  private final UUID resourceContext = UUID.randomUUID();
  private UUID generation = UUID.randomUUID();
  private int resourceEpoch;
  private final int originalWidth, originalHeight;
  private ClientEditingWorkflow workflow;
  private ClientEditor<PlatformData.Values> editor;
  private ClientGraphicHost graphics;
  private UiScope scope;
  private SubjectForms.Form<Double> subject;
  private PreviewController.Composition<Double> composition;
  private CompletableFuture<NavigationAttempt.Result> navigation;
  private CompletableFuture<?> operation;
  private final CompletableFuture<Void> initialPreparation = new CompletableFuture<>();
  private int loadingStage;
  private long loadingStarted, loadingCaptureAt;
  private final PreviewPresentation presentation;
  private final boolean customSections;
  private final boolean initialInputRefusal;
  private PreviewController<PlatformData.Values, Double> candidateController;
  private boolean initialInputInjected, initialDemandVerified;
  private Object blockedInitialInput, blockedInitialView;
  private int candidateAdmissions, initialAdmissions;
  private UiCommand<Void> sharedRotate, sharedReset;
  private boolean sectionSelectionVerified;
  private final JsonArray loadingGeometry = new JsonArray();
  private final JsonArray loadingObservations = new JsonArray();
  private Path source;
  private String originalSource;
  private Object originalActions;
  private Map<String, GraphicFramePort> oldPorts;
  private int stage, baselinePreparations, candidatePreparations, phase, stableFrames;
  private long frame;
  private boolean complete, holdUses, holdArmed, heldChecked;
  private boolean resourceRead = true, semanticDescriptions = true, privateMetadataWithdrawn;
  private int semanticStage = -1;
  private long semanticFrame;
  private GraphicCamera beforeDrag;
  private AbstractWidget dragged;
  private AbstractWidget keyboardViewport;
  private GraphicCamera keyboardBefore;
  private GraphicFramePort replacedBaseline, historyBaseline, historyEditedPort;
  private UiBinding<Double> lid;
  private GraphicFramePort replacedSubject;
  private GraphicCamera hiddenCamera;
  private int preparationsBeforeHide, preparationsBeforeScale;
  private final int originalScale;
  private final Language originalLanguage = Language.getInstance();
  private boolean lifecycleVerified, localizedScaled, obsoleteBatchInvalidated, historyVerified;
  private static final String LOCALIZED_TITLE =
      "Localized applied preview from the currently loaded resource generation";

  private PlatformComposedPreviewChecks(
      ClientRegistration registration, PlatformFormProbe.Driver driver) throws java.io.IOException {
    this.registration = registration;
    this.driver = driver;
    observing = this;
    originalWidth = client.getWindow().getWidth();
    originalHeight = client.getWindow().getHeight();
    originalScale = client.options.guiScale().get();
    var input =
        JsonParser.parseString(
                Files.readString(client.gameDirectory.toPath().resolve("platform-input.json")))
            .getAsJsonObject();
    customSections =
        input.has("previewCustomSections") && input.get("previewCustomSections").getAsBoolean();
    initialInputRefusal =
        input.has("previewInitialInputRefusal")
            && input.get("previewInitialInputRefusal").getAsBoolean();
    boolean stacked =
        input.has("previewPresentationStacked")
            && input.get("previewPresentationStacked").getAsBoolean();
    boolean reduced =
        !input.has("previewPresentationReducedMotion")
            || input.get("previewPresentationReducedMotion").getAsBoolean();
    presentation =
        PreviewPresentation.standard()
            .withViewportHeight(UiLayout.Offer.fixed(130))
            .withLayout(
                stacked
                    ? PreviewPresentation.PaneLayout.STACKED
                    : PreviewPresentation.PaneLayout.AUTOMATIC)
            .withMotion(
                reduced ? UiHostEnvironment.Motion.REDUCED : UiHostEnvironment.Motion.NORMAL);
  }

  private ReferenceStamp resources() {
    if (!resourceRead)
      throw new PolicyRefusal("fixture.resource_read", "Resource inspection is unavailable");
    var active = preferences.active();
    return new ReferenceStamp(
        resourceContext,
        DocumentId.parse("fixture:composed_resources"),
        generation,
        active.effectiveRevision().map(Object::toString).orElse("unavailable")
            + ":"
            + resourceEpoch);
  }

  private ClientLoadedGraphicProvider<Double> baseline() {
    return new ClientLoadedGraphicProvider<>() {
      public DocumentId id() {
        return BASE;
      }

      public ValueType<Double> subjectType() {
        return SUBJECT;
      }

      public GraphicLimits limits() {
        return LIMITS;
      }

      public ReferenceStamp resourceStamp() {
        return resources();
      }

      public CompletionStage<GraphicScenePreparation> prepare(
          LoadedGraphicRequest<Double> request, ClientGraphicWork work) {
        baselinePreparations++;
        var active =
            preferences
                .active()
                .value()
                .orElseThrow(() -> new PolicyRefusal("fixture.unavailable", "No applied values"));
        return (baselinePreparations == 1
                ? initialPreparation
                : CompletableFuture.<Void>completedFuture(null))
            .thenCompose(
                ignored ->
                    work.onWorker(
                        () ->
                            new GraphicScenePreparation.ChangingReady(
                                data(request.stamp(), active, 0))));
      }
    };
  }

  private ClientGraphicProvider<PlatformData.Values, Double> candidate() {
    return new ClientGraphicProvider<>() {
      public DocumentId id() {
        return EDITED;
      }

      public ValueType<Double> subjectType() {
        return SUBJECT;
      }

      public GraphicLimits limits() {
        return LIMITS;
      }

      public ReferenceStamp resourceStamp() {
        return resources();
      }

      public CompletionStage<GraphicScenePreparation> prepare(
          GraphicRequest<PlatformData.Values, Double> request, ClientGraphicWork work) {
        candidatePreparations++;
        var value = request.input().candidate().value();
        return work.onWorker(
            () -> new GraphicScenePreparation.ChangingReady(data(request.stamp(), value, 0)));
      }
    };
  }

  private static GraphicMesh mesh(double phase) {
    float topY = (float) (-.4 + .8 * Math.cos(phase)), topZ = (float) (.8 * Math.sin(phase));
    return new GraphicMesh(
        LIMITS,
        List.of(
            new GraphicMesh.Vertex(-.5f, -.4f, 0, 0, 1, -1, 0, 0, 1),
            new GraphicMesh.Vertex(.5f, -.4f, 0, 1, 1, -1, 0, 0, 1),
            new GraphicMesh.Vertex(.5f, topY, topZ, 1, 0, -1, 0, 0, 1),
            new GraphicMesh.Vertex(-.5f, topY, topZ, 0, 0, -1, 0, 0, 1),
            new GraphicMesh.Vertex(-1, -1, -1, 0, 0, -1, 0, 0, 1),
            new GraphicMesh.Vertex(1, 1, 1, 0, 0, -1, 0, 0, 1)),
        List.of(
            new GraphicMesh.Triangle(0, 1, 2, MATERIAL),
            new GraphicMesh.Triangle(0, 2, 3, MATERIAL)));
  }

  private GraphicMotionData data(
      GraphicSourceStamp stamp, PlatformData.Values values, double phase) {
    int color =
        resourceEpoch == 0 ? (values.distance() == 7 ? 0xffff7040 : 0xff40b0ff) : 0xff60c040;
    return new GraphicMotionData(
        stamp,
        mesh(phase),
        Map.of(
            MATERIAL,
            new GraphicMaterial(
                TEXTURE,
                GraphicMaterial.Alpha.OPAQUE,
                0,
                GraphicMaterial.Cull.NONE,
                GraphicMaterial.Filter.NEAREST,
                GraphicMaterial.Wrap.CLAMP)),
        Map.of(TEXTURE, new GraphicPixels(LIMITS, TEXTURE, 1, 1, new int[] {color})),
        new GraphicGeometryCapacity(6, 2, 4096),
        GraphicCamera.STANDARD,
        List.of(
            new GraphicSceneData.Fact(
                INPUT,
                "Complete fixture input",
                values.toString() + ":hinge-v1:" + resourceEpoch)));
  }

  private UiLocal<Boolean> previewVisible;

  private ViewSpec controls(UiScope root, ClientEditor<PlatformData.Values> actual) {
    editor = actual;
    scope = root;
    graphics = workflow.graphics(LIMITS, 2);
    previewVisible = root.local("preview-visible", ValueTypes.bool(), false);
    subject =
        SubjectForms.compose(
            root,
            DocumentId.parse("fixture:composed_subject"),
            SUBJECT,
            .25,
            context -> {
              var lens = new UiLens<Double, Double>(value -> value, (before, value) -> value);
              var content =
                  new SubjectForms.NumberControl<>(
                          "lid",
                          UiText.of(Component.literal("Lid")),
                          UiText.of(Component.empty()),
                          SUBJECT,
                          lens,
                          design.inherent.reform.minecraft.client.ui.NumberControlMode.INPUT)
                      .build(context.scope(), context);
              lid = context.binding("lid", SUBJECT, lens);
              return Views.column("subject-controls", List.of(content));
            });
    composition =
        PreviewController.composition(
            root,
            graphics,
            subject,
            Component.literal("Applied and edited"),
            List.of(
                new PreviewBranch<>(
                    "a",
                    Component.translatableWithFallback("fixture.composed.applied", "Applied A"),
                    PreviewSource.loaded(baseline()),
                    PreviewBranch.Role.BASELINE,
                    PreviewBranch.Entry.WHEN_READY_ONCE),
                new PreviewBranch<>(
                    "b",
                    Component.literal("Candidate B"),
                    PreviewSource.draft(editor, candidate(), value -> candidateController = value),
                    PreviewBranch.Role.CANDIDATE,
                    PreviewBranch.Entry.WHEN_READY_ONCE)));
    composition.equivalence(
        (a, b) ->
            a.facts().equals(b.facts())
                    && a.stamp().isPresent()
                    && b.stamp().isPresent()
                    && a.stamp().get().resources().equals(b.stamp().get().resources())
                ? PreviewCompositionState.Equality.EQUAL
                : PreviewCompositionState.Equality.DIFFERENT);
    var camera = (ViewSpec.Actions) composition.cameraControls();
    sharedRotate = ((ViewSpec.Action) camera.children().getFirst()).command();
    sharedReset = ((ViewSpec.Action) camera.children().getLast()).command();
    if (customSections) {
      var empty = presentation.withSections(Set.of());
      var minimal = (ViewSpec.Column) composition.content(empty);
      check("empty selection leaves only mandatory pane content", minimal.children().size() == 1);
      var group = minimal.children().getFirst();
      var panes =
          group instanceof ViewSpec.Column column
              ? column.children()
              : ((ViewSpec.Browser) group).children();
      var a = (ViewSpec.Column) panes.getFirst();
      var b = (ViewSpec.Column) ((ViewSpec.Show) panes.getLast()).yes().build(root);
      check(
          "both titleless panes retain status and original viewport",
          mandatoryPane(a) && mandatoryPane(b));
      var baselineController =
          ((ViewSpec.Preview) ((ViewSpec.Viewport) a.children().getLast()).content()).controller();
      var single = (ViewSpec.Column) baselineController.content(empty);
      check(
          "standalone controller retains basis status and image allowance with no optional sections",
          single.children().size() == 3
              && single.children().getFirst() instanceof ViewSpec.Text basis
              && basis.key().equals("preview-basis")
              && single.children().get(1) instanceof ViewSpec.Text status
              && status.key().equals("preview-status")
              && single.children().getLast() instanceof ViewSpec.Column sized
              && sized.children().size() == 2);
      for (int mask = 0; mask < 32; mask++) {
        var selected = EnumSet.noneOf(PreviewPresentation.Section.class);
        for (var section : PreviewPresentation.Section.values())
          if ((mask & (1 << section.ordinal())) != 0) selected.add(section);
        var declaration = composition.content(presentation.withSections(selected));
        var children =
            declaration instanceof ViewSpec.Section section
                ? section.children()
                : ((ViewSpec.Column) declaration).children();
        int expected = 1;
        for (var section :
            List.of(
                PreviewPresentation.Section.SUBJECT_CONTROLS,
                PreviewPresentation.Section.CAMERA_ACTIONS,
                PreviewPresentation.Section.NAVIGATION_HELP))
          if (selected.contains(section)) expected++;
        check(
            "section subset " + mask + " preserves selected shared content once",
            children.size() == expected);
        check(
            "section subset " + mask + " controls only declared heading",
            (declaration instanceof ViewSpec.Section)
                == selected.contains(PreviewPresentation.Section.TITLE));
      }
      var standard = (ViewSpec.Section) composition.content(presentation);
      check(
          "standard retains subjects panes shared camera and help once",
          standard.children().size() == 4);
      check(
          "building content never prepares or accepts a subject",
          baselinePreparations == 0
              && candidatePreparations == 0
              && subject.value().snapshot().value().equals(.25));
      check(
          "shared camera refuses before a prepared preview",
          sharedRotate.invoke(null) instanceof UiActionResult.Refused);
      sectionSelectionVerified = true;
    }
    return Views.show(
        "admitted-comparison",
        previewVisible,
        branch ->
            customSections
                ? Views.column(
                    "custom-preview",
                    List.of(
                        composition.subjectControls(),
                        composition.panes("panes", presentation.withSections(Set.of())),
                        composition.cameraControls(),
                        composition.navigationHelp(),
                        Views.actions(
                            "external-preparation",
                            List.of(
                                Views.action(
                                    "prepare-edited",
                                    UiText.of(Component.literal("Prepare edited preview")),
                                    UiText.of(Component.empty()),
                                    composition.prepare("b")),
                                Views.action(
                                    "cancel-edited",
                                    UiText.of(Component.literal("Cancel edited preparation")),
                                    UiText.of(Component.empty()),
                                    composition.cancel("b"))))))
                : composition.content(presentation),
        branch -> Views.column("not-entered", List.of()));
  }

  private boolean mandatoryPane(ViewSpec.Column pane) {
    return pane.children().size() == 2
        && pane.children().getFirst() instanceof ViewSpec.Text text
        && text.key().equals("status")
        && pane.children().getLast() instanceof ViewSpec.Viewport frame
        && frame.content() instanceof ViewSpec.Preview;
  }

  private void check(String name, boolean passed) {
    if (!passed) throw new AssertionError(name);
    checks.add(name);
  }

  /** Real held preparation and painted widget; the clock and loading state are never replaced. */
  private boolean loadingChecked() {
    if (initialPreparation.isDone()) return true;
    if (baselinePreparations == 0 || !painted()) return false;
    var widget = (PreviewWidget) viewport("Applied A");
    boolean showing = (boolean) observed(widget, "showingLoading");
    long now = System.nanoTime();
    if (loadingStarted == 0) loadingStarted = now;
    long elapsed = now - loadingStarted;
    switch (loadingStage) {
      case 0 -> {
        if (elapsed < 150_000_000L) return false;
        check(
            "short native preparation is quiet",
            !showing && !narration(widget).contains("Loading preview"));
        loadingObservations.add("short-wait-quiet");
        loadingStage = 1;
      }
      case 1 -> {
        if (elapsed < 1_000_000_000L) return false;
        check(
            "long native preparation has the shared accessible loading mark",
            showing && narration(widget).contains("Loading preview"));
        loadingObservations.add("long-wait-visible");
        loadingStage = -1;
        loadingBounds("initial", widget);
        driver.capture(
            "composed-loading-initial.png",
            () -> {
              loadingCaptureAt = System.nanoTime();
              loadingStage = 11;
            });
      }
      case 11 -> {
        if (now - loadingCaptureAt < 1_600_000_000L) return false;
        check("same unresolved native episode retains its mark", showing);
        loadingBounds("turn", widget);
        loadingStage = -1;
        driver.capture(
            "composed-loading-turn.png",
            () -> {
              loadingObservations.add("same-episode-later");
              widget.setVisible(false);
              check(
                  "explicit native hide immediately clears feedback",
                  !(boolean) observed(widget, "showingLoading"));
              widget.setVisible(true);
              loadingStarted = System.nanoTime();
              loadingStage = 2;
            });
      }
      case 2 -> {
        if (elapsed < 150_000_000L) return false;
        check(
            "reveal starts a fresh native episode",
            !showing && !narration(widget).contains("Loading preview"));
        loadingObservations.add("reveal-fresh");
        loadingStage = 3;
      }
      case 3 -> {
        if (elapsed < 1_000_000_000L) return false;
        check("revealed unresolved preparation reaches the threshold again", showing);
        loadingBounds("revealed", widget);
        loadingStage = -1;
        driver.capture(
            "composed-loading-revealed.png",
            () -> {
              loadingObservations.add("reveal-long-wait-visible");
              initialPreparation.complete(null);
              loadingStage = 4;
            });
      }
      default -> {}
    }
    return false;
  }

  private void loadingBounds(String name, PreviewWidget widget) {
    var row = new JsonObject();
    row.addProperty("capture", name);
    row.addProperty("x", widget.getX());
    row.addProperty("y", widget.getY());
    row.addProperty("width", widget.getWidth());
    row.addProperty("height", widget.getHeight());
    row.addProperty("scale", client.getWindow().getGuiScale());
    row.addProperty("motion", presentation.motion().name());
    row.addProperty("layout", presentation.layout().name());
    row.addProperty("nanos", System.nanoTime());
    loadingGeometry.add(row);
  }

  private void next(int value) {
    stage = value;
    stableFrames = 0;
    driver.progress(diagnostic());
    frame = PlatformFrameObservations.sequence();
  }

  private boolean painted() {
    return PlatformFrameObservations.sequence() >= frame + 3;
  }

  private boolean descriptionsSettled() {
    if (semanticStage != stage) {
      semanticStage = stage;
      semanticFrame = PlatformFrameObservations.sequence();
    }
    return PlatformFrameObservations.sequence() >= semanticFrame + 4;
  }

  private void description(String expected) {
    var actual = narration(viewport("Applied A"));
    var row = new JsonObject();
    row.addProperty("event", "comparison-description");
    row.addProperty("stage", stage);
    row.addProperty("expected", expected);
    row.addProperty("actual", actual);
    observations.add(row);
    semanticDescriptions &= actual.contains(expected);
  }

  private boolean operationDone() {
    return operation != null && operation.isDone();
  }

  private boolean twoReady() {
    return composition.framePorts().size() == 2;
  }

  private boolean sourceUnchanged() throws Exception {
    return Objects.equals(originalSource, Files.exists(source) ? Files.readString(source) : null);
  }

  private void edit(int distance) {
    operation =
        editor
            .actions()
            .edit(EntryPoint.GUI, "distance", Integer.toString(distance))
            .completion()
            .toCompletableFuture();
  }

  private AbstractWidget viewport(String title) {
    return widgets(workflow.screen()).stream()
        .filter(widget -> widget.getMessage().getString().equals(title))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No viewport " + title));
  }

  private String narration(AbstractWidget widget) {
    focus(workflow.screen(), widget);
    return NativeClientProbe.narration(widget::updateNarration);
  }

  private void observePointer(String event) throws ReflectiveOperationException {
    var row = new JsonObject();
    row.addProperty("event", event);
    var method = dragged.getClass().getMethod("hasPointerCapture");
    method.setAccessible(true);
    row.addProperty("nativeCapture", (Boolean) method.invoke(dragged));
    row.addProperty("widgetFocused", dragged.isFocused());
    row.addProperty("widgetStillMounted", widgets(workflow.screen()).contains(dragged));
    row.addProperty("windowActive", client.isWindowActive());
    row.addProperty("widgetIdentity", System.identityHashCode(dragged));
    row.addProperty("widgetClass", dragged.getClass().getName());
    row.addProperty(
        "box",
        dragged.getX()
            + ","
            + dragged.getY()
            + ","
            + dragged.getWidth()
            + ","
            + dragged.getHeight());
    var path = new JsonArray();
    net.minecraft.client.gui.components.events.ContainerEventHandler container = workflow.screen();
    for (int depth = 0; depth < 64; depth++) {
      var child = container.getFocused();
      if (child == null || !container.children().contains(child)) break;
      path.add(
          child.getClass().getSimpleName()
              + ":"
              + System.identityHashCode(child)
              + (child == dragged ? ":B" : "")
              + (child instanceof AbstractWidget widget
                  ? ":" + widget.getMessage().getString()
                  : ""));
      if (!(child
          instanceof net.minecraft.client.gui.components.events.ContainerEventHandler nested))
        break;
      container = nested;
    }
    row.add("focusPath", path);
    observations.add(row);
    driver.progress(row.toString());
  }

  private void observeGeneration() throws ReflectiveOperationException {
    observe("generation-wait");
    var field = composition.getClass().getDeclaredField("controllers");
    field.setAccessible(true);
    var row = new JsonObject();
    row.addProperty("event", "generation-controller-state");
    row.addProperty("actualResources", resources().toString());
    var values = new JsonArray();
    for (var controller : (List<?>) field.get(composition)) {
      var value = new JsonObject();
      for (var name :
          List.of(
              "mounted",
              "activated",
              "pending",
              "explicitRequired",
              "prepareOnEntry",
              "resources",
              "disclosedResources",
              "failure",
              "view")) {
        var member = controller.getClass().getDeclaredField(name);
        member.setAccessible(true);
        value.addProperty(name, String.valueOf(member.get(controller)));
      }
      var disclosure = controller.getClass().getDeclaredField("statusDisclosure");
      disclosure.setAccessible(true);
      value.addProperty(
          "disclosure", ((UiDisclosure) disclosure.get(controller)).refusal().toString());
      values.add(value);
    }
    row.add("controllers", values);
    var sections = editor.form().getClass().getDeclaredField("composedSections");
    sections.setAccessible(true);
    var mounts = new JsonArray();
    for (var section : ((Map<?, ?>) sections.get(editor.form())).values()) {
      var treeField = section.getClass().getDeclaredField("tree");
      treeField.setAccessible(true);
      var tree = treeField.get(section);
      var mount = new JsonObject();
      for (var name : List.of("attached", "failure", "retirementFailure")) {
        var member = tree.getClass().getDeclaredField(name);
        member.setAccessible(true);
        var actual = member.get(tree);
        mount.addProperty(name, String.valueOf(actual));
        if (actual instanceof Throwable cause) {
          var trace = new java.io.StringWriter();
          cause.printStackTrace(new java.io.PrintWriter(trace));
          mount.addProperty(name + "Trace", trace.toString());
        }
      }
      mounts.add(mount);
    }
    row.add("mounts", mounts);
    observations.add(row);
    driver.progress(row.toString());
  }

  private void observe(String event) {
    var row = new JsonObject();
    row.addProperty("event", event);
    row.addProperty("stage", stage);
    var state = composition.state().snapshot().value();
    row.addProperty("admittedPhase", state.admittedPhase());
    row.addProperty("installedPhase", state.installedPhase());
    row.addProperty("pendingPhase", state.pendingPhase());
    var branches = new JsonArray();
    for (var branch : state.branches()) {
      var entry = new JsonObject();
      entry.addProperty("key", branch.key());
      entry.addProperty("phase", branch.preparation().phase().name());
      entry.addProperty("visibility", branch.visibility().name());
      entry.addProperty("kind", branch.stamp().map(stamp -> stamp.kind().name()).orElse("none"));
      var port = composition.framePorts().get(branch.key());
      if (port != null) {
        entry.addProperty("admitted", port.state().admitted());
        entry.addProperty("installed", port.state().installed());
        entry.addProperty("submitted", port.state().submitted());
      }
      branches.add(entry);
    }
    row.add("branches", branches);
    row.add("cameras", new Gson().toJsonTree(cameras));
    row.add("native", new Gson().toJsonTree(graphics.nativeOwnership()));
    row.add("output", new Gson().toJsonTree(graphics.retainedOutput()));
    observations.add(row);
  }

  private PreviewFrameBatch.Outcome offer(long revision, double angle) {
    var frames = new LinkedHashMap<String, GraphicFrame>();
    composition
        .framePorts()
        .forEach(
            (key, port) -> frames.put(key, new GraphicFrame(port.stamp(), revision, mesh(angle))));
    var outcome = composition.offerFrames(new PreviewFrameBatch(revision, frames));
    check(
        "phase " + revision + " admitted",
        outcome.admission() != GraphicFrameQueue.Admission.REFUSED);
    if (revision == 1)
      check(
          "actual held native uses defer the complete phase",
          outcome.admission() == GraphicFrameQueue.Admission.DEFERRED);
    return outcome;
  }

  public boolean tick() throws Exception {
    switch (stage) {
      case 0 -> {
        if (!preferences.initialization().toCompletableFuture().isDone()) return false;
        source = StorageBinding.newJson(registration.configurationDirectory(), SCHEMA.id()).path();
        originalSource = Files.exists(source) ? Files.readString(source) : null;
        var spec =
            FormSpec.forSchema(SCHEMA)
                .title(Component.literal("Preview settings"))
                .section(
                    "settings",
                    Component.literal("Settings"),
                    FieldViews.number(SCHEMA.field("distance", Integer.class))
                        .label(Component.literal("Distance")))
                .custom("settings", "comparison", this::controls)
                .build();
        workflow =
            ClientEditingWorkflow.open(
                parent, Component.literal("Original owner"), List.of(preferences.form(spec)));
        NativeScreens.open(client, workflow.screen());
        navigation =
            workflow
                .navigation()
                .open(new ClientDestination.Document(SCHEMA.id()))
                .completion()
                .toCompletableFuture();
        next(1);
      }
      case 1 -> {
        if (!navigation.isDone()) return false;
        editor = workflow.editor(SCHEMA);
        if (editor.busy() || editor.view().snapshot().isEmpty()) return false;
        originalActions = editor.actions();
        edit(77);
        next(2);
      }
      case 2 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        check(
            "invalid draft is retained by the original editor",
            editor.view().snapshot().orElseThrow().inspect().candidate().isEmpty());
        NativeClientProbe.resize(client, 1600, 1000);
        scope.update(() -> previewVisible.replace(true));
        next(3);
      }
      case 3 -> {
        if (!loadingChecked()) return false;
        if (!painted()
            || !composition.framePorts().keySet().equals(Set.of("a"))
            || draws.getOrDefault("a", 0) < 2
            || composition
                .state()
                .snapshot()
                .value()
                .branches()
                .getLast()
                .preparation()
                .report()
                .valid()
            || !descriptionsSettled()) return false;
        if (initialInputRefusal) {
          var initial = new JsonObject();
          initial.addProperty("event", "controlled-initial-demand");
          initial.addProperty("injected", initialInputInjected);
          initial.addProperty("admitted", candidateAdmissions);
          initial.addProperty(
              "sameView", blockedInitialView == observed(candidateController, "view"));
          initial.addProperty(
              "sameInput",
              blockedInitialInput != null
                  && blockedInitialInput.equals(observed(candidateController, "input")));
          observations.add(initial);
          driver.progress(initial.toString());
          check("controlled initial preflight refusal actually occurred", initialInputInjected);
          check(
              "initial demand admits exactly one request after preflight refusal",
              candidateAdmissions == 1);
          check(
              "initial recovery retains the same physical view",
              blockedInitialView == observed(candidateController, "view"));
          check(
              "initial recovery requires no changed accepted input stamp",
              blockedInitialInput != null
                  && blockedInitialInput.equals(observed(candidateController, "input")));
          initialAdmissions = candidateAdmissions;
          initialDemandVerified = true;
        }
        if (customSections) {
          var before = composition.camera().orElseThrow();
          int prepared = baselinePreparations;
          check(
              "public shared camera uses original guarded command",
              sharedRotate.invoke(null) instanceof UiActionResult.Applied);
          check(
              "shared camera changes without preparation or another owner",
              !before.equals(composition.camera().orElseThrow())
                  && baselinePreparations == prepared);
          check(
              "shared camera reset retains original command",
              sharedReset.invoke(null) instanceof UiActionResult.Applied);
          check(
              "required invalid candidate diagnostic survives empty section selection",
              !composition
                  .state()
                  .snapshot()
                  .value()
                  .branches()
                  .getLast()
                  .preparation()
                  .report()
                  .valid());
        }
        check(
            "resolution clears loading without a minimum visible hold",
            !(boolean) observed(viewport("Applied A"), "showingLoading")
                && !narration(viewport("Applied A")).contains("Loading preview"));
        loadingObservations.add("resolved-immediately-quiet");
        check(
            "invalid B cannot prevent initial applied A",
            baselinePreparations == 1 && candidatePreparations == 0);
        check(
            "previews retain one original editor and source",
            editor.actions() == originalActions && sourceUnchanged());
        check(
            "baseline records loaded provenance",
            composition.framePorts().get("a").stamp().kind() == GraphicSourceStamp.Kind.LOADED);
        description("Candidate preview unavailable.");
        observe("invalid-b-baseline");
        next(4);
        driver.capture("composed-applied-only.png", () -> edit(9));
      }
      case 4 -> {
        if (!operationDone()) return false;
        var requested = composition.prepare("b").invoke(null);
        check(
            "explicit candidate preparation is admitted at stage " + stage + ": " + requested,
            !(requested instanceof design.inherent.reform.presentation.ui.UiActionResult.Refused));
        next(5);
      }
      case 5 -> {
        if (!painted() || !twoReady() || draws.getOrDefault("b", 0) < 2) {
          if (++stableFrames % 40 == 0)
            driver.progress("waiting B: " + composition.state().snapshot() + " draws=" + draws);
          return false;
        }
        if (!descriptionsSettled()) return false;
        check(
            "repaired B uses validated draft provenance",
            composition.framePorts().get("b").stamp().kind() == GraphicSourceStamp.Kind.DRAFT);
        check(
            "A remains applied while B is unsaved",
            preferences.active().value().orElseThrow().distance() == 7 && sourceUnchanged());
        check(
            "focused viewports name the two semantic roles",
            narration(viewport("Applied A")).contains("Applied baseline")
                && narration(viewport("Candidate B")).contains("Preview-only candidate"));
        description("Applied baseline");
        check(
            "ordinary ready comparison is quiet",
            !narration(viewport("Applied A")).contains("Comparing a preview-only candidate."));
        observe("different-inputs");
        next(6);
        driver.capture("composed-initial.png", () -> {});
      }
      case 6 -> {
        if (!painted()) return false;
        if (phase == 0 && !holdArmed) {
          holdArmed = true;
          holdUses = true;
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        if (phase == 0)
          check(
              "both native adapters retain real prior uses",
              prepared.size() == 2
                  && prepared.values().stream()
                      .allMatch(graphic -> graphic.state().outstandingUses() > 0));
        if (phase == 1 && !heldChecked) {
          check(
              "held uses preserve the previous installed poses",
              composition.framePorts().values().stream()
                  .allMatch(port -> port.state().installed() == 0));
          offer(2, .5);
          offer(3, 1);
          phase = 3;
          check(
              "rapid grouped poses coalesce without claiming rendered work",
              composition.framePorts().values().stream()
                  .allMatch(port -> port.state().superseded().orElse(-1) == 2));
          observe("actual-use-held");
          heldChecked = true;
          holdUses = false;
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        if (phase < 40) {
          phase++;
          offer(phase, phase / 40.0 * 1.45);
          frame = PlatformFrameObservations.sequence();
          return false;
        }
        var ports = composition.framePorts();
        if (composition.state().snapshot().value().pendingPhase()
            || ports.values().stream().anyMatch(port -> port.state().submitted() < 40))
          return false;
        check(
            "both native panes submit the same installed phase",
            ports.values().stream().allMatch(port -> port.state().installed() == 40));
        check(
            "both native panes use the original shared camera",
            Objects.equals(cameras.get("a"), cameras.get("b")));
        observe("motion-final");
        next(7);
        driver.capture("composed-motion.png", () -> {});
      }
      case 7 -> {
        if (!painted()) return false;
        if (++stableFrames < 6) return false;
        check(
            "paused sampling retains the installed pose",
            composition.framePorts().values().stream()
                .allMatch(port -> port.state().installed() == 40));
        offer(41, 0);
        next(8);
      }
      case 8 -> {
        if (!painted()
            || composition.framePorts().values().stream()
                .anyMatch(port -> port.state().submitted() < 41)) return false;
        var ports = composition.framePorts();
        oldPorts = ports;
        var a = ports.get("a");
        var b = ports.get("b");
        check(
            "foreign frame cannot replace installed geometry",
            a.offer(new GraphicFrame(b.stamp(), 99, mesh(0))).admission()
                    == GraphicFrameQueue.Admission.REFUSED
                && a.state().installed() == 41);
        check(
            "out of order phase preserves both panes",
            composition
                    .offerFrames(
                        new PreviewFrameBatch(
                            40,
                            Map.of(
                                "a",
                                new GraphicFrame(a.stamp(), 99, mesh(0)),
                                "b",
                                new GraphicFrame(b.stamp(), 99, mesh(0)))))
                    .admission()
                == GraphicFrameQueue.Admission.REFUSED);
        keyboardViewport = viewport("Applied A");
        keyboardBefore = composition.camera().orElseThrow();
        var keyObservation = new JsonObject();
        keyObservation.addProperty("event", "keyboard-before-window-admission");
        keyObservation.addProperty("windowActive", client.isWindowActive());
        observations.add(keyObservation);
        next(80);
        driver.progress("keyboard-ready");
      }
      case 80 -> {
        if (!client.isWindowActive() || !painted()) return false;
        var view = keyboardViewport;
        check("native focus targets original viewport", focus(workflow.screen(), view));
        var keyObservation = new JsonObject();
        keyObservation.addProperty("event", "keyboard-target");
        keyObservation.addProperty("windowActive", client.isWindowActive());
        keyObservation.addProperty("x", view.getX());
        keyObservation.addProperty("y", view.getY());
        keyObservation.addProperty("width", view.getWidth());
        keyObservation.addProperty("height", view.getHeight());
        keyObservation.addProperty("focused", view.isFocused());
        keyObservation.addProperty("active", view.active);
        keyObservation.addProperty("visible", view.visible);
        var input = observed(view, "navigation");
        var inputView = observed(input, "view");
        for (var key : List.of("visible", "presentationAllowed", "ended", "state"))
          keyObservation.addProperty("view_" + key, String.valueOf(observed(inputView, key)));
        var source = inputView.getClass().getDeclaredMethod("navigationSource");
        source.setAccessible(true);
        keyObservation.addProperty("sourceAdmitted", source.invoke(inputView) != null);
        observations.add(keyObservation);
        check(
            "original viewport keyboard remains usable",
            NativeClientProbe.key(workflow.screen(), "key.keyboard.right", true));
        NativeClientProbe.key(workflow.screen(), "key.keyboard.right", false);
        check(
            "keyboard edits the shared view camera",
            !keyboardBefore.equals(composition.camera().orElseThrow()));
        observe("scrub-and-camera");
        next(9);
        driver.capture("composed-scrub.png", () -> {});
      }
      case 9 -> {
        if (!painted()) return false;
        check(
            "pointer and keyboard share the camera in both rendered panes",
            Objects.equals(cameras.get("a"), cameras.get("b")));
        dragged = viewport("Candidate B");
        beforeDrag = composition.camera().orElseThrow();
        check(
            "native B viewport starts the original pointer capture",
            NativeClientProbe.pointerDown(
                workflow.screen(),
                dragged.getX() + dragged.getWidth() / 2.0,
                dragged.getY() + dragged.getHeight() / 2.0,
                InputConstants.MOUSE_BUTTON_LEFT));
        observePointer("pointer-after-press");
        next(90);
      }
      case 90 -> {
        if (!painted()) return false;
        observePointer("pointer-after-updates");
        // The modern native host routes retained pointer capture independently of
        // Screen.isDragging.
        check(
            "shared camera linking preserves B drag across updates",
            NativeClientProbe.drag(
                workflow.screen(),
                dragged.getX() + dragged.getWidth() / 2.0 + 20,
                dragged.getY() + dragged.getHeight() / 2.0 + 10,
                InputConstants.MOUSE_BUTTON_LEFT,
                20,
                10));
        NativeClientProbe.pointerUp(
            workflow.screen(), -200, -200, InputConstants.MOUSE_BUTTON_LEFT);
        check(
            "B drag changes the original shared camera",
            !beforeDrag.equals(composition.camera().orElseThrow()));
        next(91);
      }
      case 91 -> {
        if (!painted()) return false;
        check(
            "both panes consume B camera input",
            Objects.equals(cameras.get("a"), cameras.get("b")));
        var before = composition.camera().orElseThrow();
        workflow
            .screen()
            .mouseScrolled(
                dragged.getX() + dragged.getWidth() / 2.0,
                dragged.getY() + dragged.getHeight() / 2.0,
                0,
                .5);
        check(
            "plain root wheel does not zoom either pane",
            before.equals(composition.camera().orElseThrow()));
        observe("b-pointer-shared-camera");
        NativeClientProbe.resize(client, 720, 600);
        next(10);
      }
      case 10 -> {
        if (!painted()) return false;
        check(
            "native reflow retains the editor subject and prepared ports",
            editor.actions() == originalActions
                && subject.value().snapshot().value() == .25
                && twoReady());
        observe("narrow");
        next(11);
        driver.capture("composed-narrow.png", () -> {});
      }
      case 11 -> {
        if (!painted()) return false;
        NativeClientProbe.resize(client, 1600, 1000);
        holdUses = true;
        next(92);
      }
      case 92 -> {
        if (!painted()
            || prepared.size() != 2
            || prepared.values().stream()
                .anyMatch(graphic -> graphic.state().outstandingUses() == 0)) return false;
        var outcome = offer(42, .6);
        check(
            "two-branch replacement waits behind actual native uses",
            outcome.admission() == GraphicFrameQueue.Admission.DEFERRED
                && composition.framePorts().values().stream()
                    .allMatch(port -> port.state().pending().orElse(-1) == 42));
        edit(77);
        next(93);
      }
      case 93 -> {
        if (!operationDone()
            || !painted()
            || !composition.framePorts().keySet().equals(Set.of("a"))
            || composition.state().snapshot().value().pendingPhase()) return false;
        check(
            "candidate removal invalidates the obsolete complete batch",
            composition.framePorts().get("a") == oldPorts.get("a")
                && oldPorts.get("a").state().installed() == 41
                && oldPorts.get("b").state().closed());
        obsoleteBatchInvalidated = true;
        holdUses = false;
        next(94);
      }
      case 94 -> {
        if (!painted()) return false;
        var a = composition.framePorts().get("a");
        var outcome =
            composition.offerFrames(
                new PreviewFrameBatch(43, Map.of("a", new GraphicFrame(a.stamp(), 43, mesh(.2)))));
        check(
            "remaining baseline admits a fresh independent phase",
            outcome.admission() != GraphicFrameQueue.Admission.REFUSED);
        next(95);
      }
      case 95 -> {
        var a = composition.framePorts().get("a");
        if (!painted() || a == null || a.state().submitted() != 43) return false;
        observe("obsolete-batch-invalidated");
        edit(7);
        next(12);
      }
      case 12 -> {
        if (!operationDone()) return false;
        var requested = composition.prepare("b").invoke(null);
        check(
            "explicit candidate preparation is admitted at stage " + stage + ": " + requested,
            !(requested instanceof design.inherent.reform.presentation.ui.UiActionResult.Refused));
        next(13);
      }
      case 13 -> {
        if (!painted()
            || composition.state().snapshot().value().branches().getLast().visibility()
                != PreviewCompositionState.Visibility.EQUAL_HIDDEN
            || !descriptionsSettled()) return false;
        check(
            "proven equal inputs release redundant B without discarding draft",
            composition.framePorts().keySet().equals(Set.of("a"))
                && editor.view().snapshot().orElseThrow().inspect().candidate().isPresent());
        check(
            "old candidate port cannot publish after equality retirement",
            oldPorts
                    .get("b")
                    .offer(new GraphicFrame(oldPorts.get("b").stamp(), 100, mesh(0)))
                    .admission()
                == GraphicFrameQueue.Admission.REFUSED);
        description("Applied baseline");
        check(
            "equal candidate stays quiet while the original baseline role remains available",
            !narration(viewport("Applied A")).contains("same prepared inputs"));
        observe("equal-hidden");
        historyBaseline = composition.framePorts().get("a");
        next(96);
        driver.capture("composed-equal.png", () -> {});
      }
      case 96 -> {
        if (!painted()) return false;
        edit(9);
        next(97);
      }
      case 97 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        operation.join();
        // Consecutive text edits to one field are one typing group. A real second field gives
        // Undo/Redo an original document boundary, rather than an invented per-keystroke history.
        operation =
            editor
                .actions()
                .edit(EntryPoint.GUI, "label", "history")
                .completion()
                .toCompletableFuture();
        next(971);
      }
      case 971 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        operation.join();
        var value =
            editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
        check(
            "second original field establishes a separate history boundary",
            value.distance() == 9
                && value.label().equals("history")
                && composition.framePorts().get("a") == historyBaseline
                && sourceUnchanged());
        check(
            "history candidate inspection uses the original explicit command",
            !(composition.prepare("b").invoke(null) instanceof UiActionResult.Refused));
        next(972);
      }
      case 972 -> {
        if (!painted()
            || !twoReady()
            || composition.state().snapshot().value().branches().getLast().preparation().phase()
                != PreviewController.Phase.READY) return false;
        historyEditedPort = composition.framePorts().get("b");
        operation = editor.actions().undo(EntryPoint.GUI).completion().toCompletableFuture();
        next(98);
      }
      case 98 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        operation.join();
        var value =
            editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
        check(
            "original Undo restores the previous field while A stays prepared",
            value.distance() == 9
                && value.label().equals("platform")
                && composition.framePorts().get("a") == historyBaseline
                && sourceUnchanged());
        check(
            "Undo candidate inspection uses the original explicit command",
            !(composition.prepare("b").invoke(null) instanceof UiActionResult.Refused));
        next(99);
      }
      case 99 -> {
        if (!painted()
            || !twoReady()
            || composition.state().snapshot().value().branches().getLast().preparation().phase()
                != PreviewController.Phase.READY) return false;
        check(
            "Undo captures its own candidate rather than relabeling the old request",
            composition.framePorts().get("b") != historyEditedPort
                && composition.framePorts().get("a") == historyBaseline);
        observe("undo-original-field-baseline-retained");
        operation = editor.actions().redo(EntryPoint.GUI).completion().toCompletableFuture();
        next(100);
      }
      case 100 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        operation.join();
        var value =
            editor.view().snapshot().orElseThrow().inspect().candidate().orElseThrow().value();
        check(
            "original Redo restores its field without replacing the baseline",
            value.distance() == 9
                && value.label().equals("history")
                && composition.framePorts().get("a") == historyBaseline
                && sourceUnchanged());
        check(
            "Redo candidate inspection uses the original explicit command",
            !(composition.prepare("b").invoke(null) instanceof UiActionResult.Refused));
        next(101);
      }
      case 101 -> {
        if (!painted()
            || !twoReady()
            || composition.state().snapshot().value().branches().getLast().preparation().phase()
                != PreviewController.Phase.READY) return false;
        observe("redo-original-field-baseline-retained");
        operation = editor.actions().revert(EntryPoint.GUI).completion().toCompletableFuture();
        next(102);
      }
      case 102 -> {
        if (!operationDone() || editor.busy() || !painted()) return false;
        check(
            "original Revert restores its captured document without a write",
            !editor.dirty() && sourceUnchanged());
        check(
            "Revert candidate inspection uses the original explicit command",
            !(composition.prepare("b").invoke(null) instanceof UiActionResult.Refused));
        next(103);
      }
      case 103 -> {
        if (!painted()
            || composition.state().snapshot().value().branches().getLast().visibility()
                != PreviewCompositionState.Visibility.EQUAL_HIDDEN) return false;
        check(
            "Revert equality retires B and retains the same applied request",
            composition.framePorts().keySet().equals(Set.of("a"))
                && composition.framePorts().get("a") == historyBaseline
                && baselinePreparations == 1
                && editor.actions() == originalActions
                && sourceUnchanged());
        historyVerified = true;
        observe("revert-equal-baseline-retained");
        next(14);
      }
      case 14 -> {
        if (!painted()) return false;
        var retainedViewport = viewport("Applied A");
        resourceRead = false;
        try {
          try {
            privateMetadataWithdrawn =
                composition.state().snapshot() instanceof UiObservation.Unavailable<?>;
          } catch (PolicyRefusal denied) {
            privateMetadataWithdrawn = true;
          }
          var deniedText = NativeClientProbe.narration(retainedViewport::updateNarration);
          privateMetadataWithdrawn &= !deniedText.contains("same prepared inputs");
        } finally {
          resourceRead = true;
        }
        driver.progress("immediate private metadata withdrawal=" + privateMetadataWithdrawn);
        var readmission = composition.prepare("a").invoke(null);
        check(
            "fresh explicit source readmission is admitted",
            !(readmission instanceof UiActionResult.Refused));
        edit(77);
        next(15);
      }
      case 15 -> {
        if (!operationDone()) return false;
        if (!widgets(workflow.screen()).stream()
            .anyMatch(widget -> widget.getMessage().getString().equals("Candidate B"))) {
          if (++stableFrames % 40 == 0)
            driver.progress(
                "waiting readmitted candidate attachment: " + composition.state().snapshot());
          return false;
        }
        var requested = composition.prepare("b").invoke(null);
        check(
            "explicit candidate preparation is admitted at stage " + stage + ": " + requested,
            !(requested instanceof design.inherent.reform.presentation.ui.UiActionResult.Refused));
        next(16);
      }
      case 16 -> {
        if (!painted() || !composition.framePorts().keySet().equals(Set.of("a"))) return false;
        check(
            "later invalid B leaves applied A usable",
            draws.getOrDefault("a", 0) > 10 && sourceUnchanged());
        replacedBaseline = composition.framePorts().get("a");
        generation = UUID.randomUUID();
        resourceEpoch++;
        next(18);
      }
      case 18 -> {
        var state = composition.state().snapshot();
        if (++stableFrames % 20 == 0) observeGeneration();
        if (stableFrames > 60)
          check("actual applied generation replacement prepares without an implicit Retry", false);
        var current = composition.framePorts().get("a");
        if (current == null
            || current == replacedBaseline
            || !current.stamp().resources().snapshot().equals(generation)
            || prepared.get("a") == null
            || !prepared.get("a").stamp().resources().snapshot().equals(generation)
            || !painted()) return false;
        check(
            "same provider ID with changed resource bytes replaces applied A",
            current.stamp().provider().equals(replacedBaseline.stamp().provider())
                && baselinePreparations >= 2
                && state.value().branches().getFirst().facts().stream()
                    .anyMatch(fact -> fact.value().endsWith(":hinge-v1:1")));
        check(
            "old generation port refuses late frames",
            replacedBaseline
                    .offer(new GraphicFrame(replacedBaseline.stamp(), 101, mesh(0)))
                    .admission()
                == GraphicFrameQueue.Admission.REFUSED);
        observe("generation-replaced");
        next(19);
        driver.capture("composed-generation.png", () -> {});
      }
      case 19 -> {
        if (!painted()) return false;
        replacedSubject = composition.framePorts().get("a");
        scope.update(
            () ->
                check(
                    "original subject accepts the new complete value",
                    lid.changes().invoke(.5) instanceof UiActionResult.Applied));
        check(
            "subject replacement refuses an obsolete grouped frame",
            composition
                    .offerFrames(
                        new PreviewFrameBatch(
                            44,
                            Map.of("a", new GraphicFrame(replacedSubject.stamp(), 44, mesh(0)))))
                    .admission()
                == GraphicFrameQueue.Admission.REFUSED);
        next(20);
      }
      case 20 -> {
        var current = composition.framePorts().get("a");
        if (current == null
            || current == replacedSubject
            || !painted()
            || !prepared.get("a").stamp().equals(current.stamp())) return false;
        check(
            "replacement subject keeps its source and original owner",
            lid.value().snapshot().value().equals(.5)
                && current.stamp().resources().equals(replacedSubject.stamp().resources())
                && editor.actions() == originalActions
                && sourceUnchanged());
        hiddenCamera = composition.camera().orElseThrow();
        preparationsBeforeHide = baselinePreparations;
        scope.update(() -> previewVisible.replace(false));
        next(21);
      }
      case 21 -> {
        if (!painted()
            || graphics.nativeOwnership().resources() != 0
            || graphics.retainedInput().resources() != 0
            || graphics.retainedOutput().resources() != 0) return false;
        check(
            "hidden composition retires graphics without starting more preparation",
            baselinePreparations == preparationsBeforeHide
                && lid.value().snapshot().value().equals(.5)
                && replacedSubject
                        .offer(new GraphicFrame(replacedSubject.stamp(), 102, mesh(0)))
                        .admission()
                    == GraphicFrameQueue.Admission.REFUSED);
        scope.update(() -> previewVisible.replace(true));
        next(22);
      }
      case 22 -> {
        var current = composition.framePorts().get("a");
        if (current == null || !painted() || !prepared.get("a").stamp().equals(current.stamp()))
          return false;
        check(
            "reopened composition retains the subject camera editor and source",
            baselinePreparations == preparationsBeforeHide + 1
                && lid.value().snapshot().value().equals(.5)
                && composition.camera().orElseThrow().equals(hiddenCamera)
                && editor.actions() == originalActions
                && sourceUnchanged());
        lifecycleVerified = true;
        preparationsBeforeScale = baselinePreparations;
        Language.inject(
            new Language() {
              public String getOrDefault(String key, String fallback) {
                return key.equals("fixture.composed.applied")
                    ? LOCALIZED_TITLE
                    : key.equals("reform.preview.applied_baseline")
                        ? "Localized applied baseline"
                        : originalLanguage.getOrDefault(key, fallback);
              }

              public boolean has(String key) {
                return key.equals("fixture.composed.applied")
                    || key.equals("reform.preview.applied_baseline")
                    || originalLanguage.has(key);
              }

              public boolean isDefaultRightToLeft() {
                return originalLanguage.isDefaultRightToLeft();
              }

              public net.minecraft.util.FormattedCharSequence getVisualOrder(
                  net.minecraft.network.chat.FormattedText text) {
                return originalLanguage.getVisualOrder(text);
              }
            });
        client.options.guiScale().set(originalScale == 3 ? 2 : 3);
        NativeClientProbe.reflow(client);
        next(23);
      }
      case 23 -> {
        if (!painted()) return false;
        var current = viewport(LOCALIZED_TITLE);
        check(
            "translated scaled viewport retains native focus and original state",
            narration(current).contains("Localized applied baseline")
                && current.getWidth() > 0
                && current.getX() >= 0
                && current.getX() + current.getWidth() <= workflow.screen().width
                && baselinePreparations == preparationsBeforeScale
                && lid.value().snapshot().value().equals(.5)
                && editor.actions() == originalActions
                && sourceUnchanged());
        localizedScaled = true;
        observe("localized-scaled");
        next(24);
        driver.capture("composed-scaled.png", () -> {});
      }
      case 24 -> {
        if (!painted()) return false;
        Language.inject(originalLanguage);
        client.options.guiScale().set(originalScale);
        NativeClientProbe.reflow(client);
        next(25);
      }
      case 25 -> {
        if (!painted()) return false;
        var current = composition.framePorts().get("a");
        composition.close();
        NativeScreens.open(client, parent);
        workflow.close();
        check(
            "retired callbacks cannot revive a closed port",
            current.offer(new GraphicFrame(current.stamp(), 101, mesh(0))).admission()
                == GraphicFrameQueue.Admission.REFUSED);
        next(17);
      }
      case 17 -> {
        if (graphics.nativeOwnership().resources() != 0
            || graphics.retainedInput().resources() != 0
            || graphics.retainedOutput().resources() != 0) return false;
        check(
            "actual native retirement releases all three ledgers",
            graphics.nativeOwnership().bytes() == 0
                && graphics.retainedOutput().bytes() == 0
                && graphics.retainedInput().bytes() == 0);
        check("previewing never writes settings", sourceUnchanged());
        check(
            "focused descriptions include invalid distinct and equal comparison states",
            semanticDescriptions);
        check(
            "resource READ withdrawal immediately withholds cached metadata and private description",
            privateMetadataWithdrawn);
        if (customSections) {
          boolean refused = false;
          try {
            sharedRotate.invoke(null);
          } catch (PolicyRefusal | IllegalStateException retired) {
            refused = true;
          }
          check("retired public camera command cannot revive closed preview", refused);
        }
        complete = true;
        return true;
      }
      default -> throw new AssertionError("Unexpected composed preview stage " + stage);
    }
    return false;
  }

  public int tickBudget() {
    return 1200;
  }

  public String diagnostic() {
    return "composed stage="
        + stage
        + " phase="
        + phase
        + " scopeOpen="
        + (scope != null && scope.isOpen());
  }

  public JsonObject report() {
    var result = new JsonObject();
    result.addProperty("status", complete ? "PASS" : "RUNNING");
    result.addProperty("customSections", customSections);
    result.addProperty("initialInputRefusalRequested", initialInputRefusal);
    result.addProperty("initialInputRefusalInjected", initialInputInjected);
    result.addProperty("initialDemandVerified", initialDemandVerified);
    result.addProperty("initialAdmissions", initialAdmissions);
    result.addProperty("sectionSelectionVerified", sectionSelectionVerified);
    result.addProperty("stage", stage);
    result.addProperty("phases", phase);
    result.addProperty("baselinePreparations", baselinePreparations);
    result.addProperty("candidatePreparations", candidatePreparations);
    result.addProperty("semanticDescriptions", semanticDescriptions);
    result.addProperty("privateMetadataWithdrawn", privateMetadataWithdrawn);
    result.addProperty("lifecycleVerified", lifecycleVerified);
    result.addProperty("localizedScaled", localizedScaled);
    result.addProperty("obsoleteBatchInvalidated", obsoleteBatchInvalidated);
    result.addProperty("historyVerified", historyVerified);
    if (graphics != null) {
      var ownership = new JsonObject();
      ownership.add("native", new Gson().toJsonTree(graphics.nativeOwnership()));
      ownership.add("output", new Gson().toJsonTree(graphics.retainedOutput()));
      ownership.add("input", new Gson().toJsonTree(graphics.retainedInput()));
      result.add("finalOwnership", ownership);
    }
    result.add("loadingObservations", loadingObservations);
    result.addProperty(
        "loadingReducedMotion", presentation.motion() == UiHostEnvironment.Motion.REDUCED);
    result.addProperty("paneLayout", presentation.layout().name());
    result.add("loadingGeometry", loadingGeometry);
    result.add("checks", checks);
    result.add("observations", observations);
    return result;
  }

  public void close() {
    holdUses = false;
    initialPreparation.cancel(false);
    observing = null;
    Language.inject(originalLanguage);
    client.options.guiScale().set(originalScale);
    if (composition != null) composition.close();
    if (workflow != null && workflow.isOpen()) workflow.close();
    NativeScreens.open(client, parent);
    NativeClientProbe.resize(client, originalWidth, originalHeight);
  }
}
