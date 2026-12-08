package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.reference.ReferenceAudition;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.validation.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Explicitly owned preview admission and observation over actual OperationScope jobs. */
public final class ClientGraphicHost implements AutoCloseable {
  /** Shared visible help for caller-owned preview layouts; it does not mount another control. */
  public static Component navigationHelp() {
    return GraphicViewportInput.help();
  }

  public enum State {
    IDLE,
    QUEUED,
    PREPARING,
    CANCELLING,
    READY,
    STALE,
    UNAVAILABLE,
    REFUSED,
    FAILED,
    CANCELLED,
    CLOSED
  }

  public record Result(
      State state,
      Optional<GraphicSourceStamp> stamp,
      List<GraphicSceneData.Fact> facts,
      Optional<GraphicCamera> camera,
      ValidationReport report,
      Optional<Throwable> cause) {
    public Result {
      Objects.requireNonNull(state);
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(camera);
      Objects.requireNonNull(report);
      Objects.requireNonNull(cause);
      facts = List.copyOf(facts);
    }

    static Result from(GraphicScenePreparation value) {
      if (value instanceof GraphicScenePreparation.Contribution graphic
          && (graphic instanceof GraphicScenePreparation.Ready
              || graphic instanceof GraphicScenePreparation.ChangingReady
              || graphic instanceof NativeGraphicContribution<?>)) {
        return new Result(
            State.READY,
            Optional.of(graphic.stamp()),
            graphic.facts(),
            Optional.of(graphic.camera()),
            ValidationReport.VALID,
            Optional.empty());
      }
      if (value instanceof GraphicScenePreparation.Unavailable unavailable)
        return plain(State.UNAVAILABLE, unavailable.reason(), null);
      if (value instanceof GraphicScenePreparation.Refused refused)
        return plain(State.REFUSED, refused.report(), null);
      if (value instanceof GraphicScenePreparation.Failed failed)
        return plain(State.FAILED, failed.report(), failed.cause());
      if (value instanceof GraphicScenePreparation.Cancelled)
        return plain(State.CANCELLED, ValidationReport.VALID, null);
      return plain(
          State.UNAVAILABLE,
          problem(
              "preview.provider_unavailable", "This native contribution has no admitted adapter"),
          null);
    }

    static Result plain(State state, ValidationReport report, Throwable cause) {
      return new Result(
          state, Optional.empty(), List.of(), Optional.empty(), report, Optional.ofNullable(cause));
    }
  }

  public record Snapshot(
      State state,
      boolean visible,
      ValidationReport report,
      Optional<OperationSnapshot<Result>> operation) {}

  /** Pending requests have no invented operation handle; entry binds the real scope handle. */
  public static class Attempt {
    volatile OperationHandle<Result> operation;
    final CompletableFuture<Result> completion = new CompletableFuture<>();

    public Optional<OperationHandle<Result>> operation() {
      return Optional.ofNullable(operation);
    }

    public CompletionStage<Result> completion() {
      return completion.minimalCompletionStage();
    }
  }

  private interface Pending {
    UUID view();

    void start();

    void superseded();

    void cancelBeforeStart();

    void cancel();

    boolean current();
  }

  private final OwnerContext context;
  private final Predicate<ClientEditor<?>> owns;
  private final GraphicLedger nativeLedger, outputLedger, inputLedger;
  private final int maximumViews;
  private final Map<UUID, View<?, ?>> views = new LinkedHashMap<>();
  private final LinkedHashMap<UUID, Pending> pending = new LinkedHashMap<>();
  private final ClientRegistration.Subscription ticking;
  private OwnerContext.CloseHook lifetimeHook;
  private Pending active;
  private boolean closed;
  private Throwable releaseFailure;
  private int releaseFailures;

  public Optional<Throwable> releaseFailure() {
    return Optional.ofNullable(releaseFailure);
  }

  public int releaseFailureCount() {
    return releaseFailures;
  }

  static ClientGraphicHost borrow(
      OwnerContext context,
      GraphicLimits limits,
      int maximumViews,
      List<? extends ClientEditor<?>> editors) {
    ClientSettingsRuntime.requireClientThread();
    Objects.requireNonNull(limits);
    Objects.requireNonNull(editors);
    if (editors.size() > 32)
      throw new IllegalArgumentException("A graphics host admits at most 32 retained editors");
    Set<ClientEditor<?>> admitted = Collections.newSetFromMap(new IdentityHashMap<>());
    for (var editor : editors) {
      Objects.requireNonNull(editor);
      if (!editor.isOpen() || !admitted.add(editor))
        throw new IllegalArgumentException("Supply distinct open retained editors");
    }
    // Reserve cleanup admission before subscribing to the native tick service. No owner/editor is
    // opened here. The copied identity set cannot be changed by the caller after admission.
    var selected = new ClientGraphicHost[1];
    var hook =
        context.onClose(
            () -> {
              if (selected[0] != null) selected[0].close();
            });
    try {
      var host = new ClientGraphicHost(context, admitted::contains, limits, maximumViews);
      selected[0] = host;
      host.lifetimeHook = hook;
      return host;
    } catch (RuntimeException | Error failed) {
      hook.close();
      throw failed;
    }
  }

  ClientGraphicHost(
      OwnerContext context,
      Predicate<ClientEditor<?>> owns,
      GraphicLimits limits,
      int maximumViews) {
    ClientSettingsRuntime.requireClientThread();
    if (maximumViews < 1 || maximumViews > 16)
      throw new IllegalArgumentException("A graphics host supports between 1 and 16 preview views");
    this.context = context;
    this.owns = owns;
    this.maximumViews = maximumViews;
    nativeLedger = new GraphicLedger(limits);
    inputLedger = GraphicLedger.inputs(limits);
    outputLedger =
        new GraphicLedger(
            new GraphicLimits(
                limits.inputBytes(),
                limits.outputBytes(),
                limits.decodedPixels(),
                limits.resources(),
                limits.outputBytes()));
    ticking = ClientSettingsRuntime.onTick(this::tick);
  }

  public int maximumViews() {
    return maximumViews;
  }

  public GraphicLimits limits() {
    return nativeLedger.limits();
  }

  public GraphicLedger.State nativeOwnership() {
    return nativeLedger.state();
  }

  /** Known copied base/alternate input retained by preparing or retiring consumers. */
  public GraphicLedger.State retainedInput() {
    return inputLedger.state();
  }

  /** Known retained scene payload, distinct from the native image/buffer payload ledger. */
  public GraphicLedger.State retainedOutput() {
    return outputLedger.state();
  }

  public <T, S> View<T, S> open(ClientEditor<T> editor, ClientGraphicProvider<T, S> provider) {
    requireOpen();
    if (!owns.test(editor) || !editor.isOpen())
      throw new IllegalArgumentException(
          "Use an actual retained editor admitted by this graphics host");
    if (views.size() >= maximumViews)
      throw new PolicyRefusal(
          "preview.budget", "The graphics host's preview-view allowance is full");
    var view = new View<T, S>(editor, Objects.requireNonNull(provider), null);
    views.put(view.id, view);
    return view;
  }

  /** Read-only loaded resources, with no hidden document admission or synthetic draft. */
  public <S> View<Void, S> openLoaded(ClientLoadedGraphicProvider<S> provider) {
    return openSource(null, null, provider);
  }

  // Typed internal source entry. Public factories retain the actual editor type; loaded sources
  // have no editor or document, and the unused type parameter never reaches a fabricated owner.
  <T, S> View<T, S> openSource(
      ClientEditor<T> editor,
      ClientGraphicProvider<T, S> draft,
      ClientLoadedGraphicProvider<S> loaded) {
    if (editor != null) return open(editor, Objects.requireNonNull(draft));
    requireOpen();
    if (views.size() >= maximumViews)
      throw new PolicyRefusal(
          "preview.budget", "The graphics host's preview-view allowance is full");
    var view = new View<T, S>(null, null, Objects.requireNonNull(loaded));
    views.put(view.id, view);
    return view;
  }

  private OperationScope openOperations(OwnerContext.Access access) {
    try {
      return new OperationScope(
          context,
          access,
          new OperationScope.Limits(1, 1, 1, OperationScope.Limits.STANDARD.input()));
    } catch (RuntimeException | Error failed) {
      access.close();
      throw failed;
    }
  }

  private static final class CameraState {
    GraphicCamera camera = GraphicCamera.STANDARD, defaultCamera = GraphicCamera.STANDARD;
    boolean edited, initialized;
    Object revision = new Object();
  }

  public final class View<T, S> implements AutoCloseable {
    private final UUID id = UUID.randomUUID();
    private final ClientEditor<T> editor;
    private final ClientGraphicProvider<T, S> provider;
    private final ClientLoadedGraphicProvider<S> loadedProvider;
    private final ClientGraphicSource<S> source;
    private final DocumentId providerId;
    private final GraphicLedger ledger, inputs;
    private final OwnerContext.Access access;
    private final OperationScope operations;
    private final OperationDescriptor<S, Result> descriptor;
    private Request<T, S> latest;
    private PreparedGraphic nativeGraphic;
    private final java.util.Set<PreviewWidget> presentationWidgets =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private long rasterPixels;
    private Result displayed;
    private CameraState cameraState = new CameraState();
    private boolean cameraFollower;
    private Object navigationEpoch;
    private GraphicViewportInput navigationOwner;
    private boolean visible = true, ended;
    private State state = State.IDLE;
    private ValidationReport report = ValidationReport.VALID;
    private ValidationReport cleanupReport = ValidationReport.VALID;
    private Throwable failure;
    private boolean presentationAllowed = true;
    private Component semanticDescription = Component.empty();
    private design.inherent.reform.presentation.ui.UiDisclosure descriptionDisclosure =
        design.inherent.reform.presentation.ui.UiDisclosure.OPEN;
    private Component comparisonDescription = Component.empty();
    private design.inherent.reform.presentation.ui.UiDisclosure comparisonDisclosure =
        design.inherent.reform.presentation.ui.UiDisclosure.OPEN;

    void presentationAllowed(boolean allowed) {
      ClientSettingsRuntime.requireClientThread();
      if (!allowed) cancelNavigation();
      presentationAllowed = allowed;
    }

    void description(
        Component description, design.inherent.reform.presentation.ui.UiDisclosure disclosure) {
      ClientSettingsRuntime.requireClientThread();
      semanticDescription = ClientReferenceTask.caption(description, 4096, true);
      descriptionDisclosure = Objects.requireNonNull(disclosure);
    }

    void comparisonDescription(
        Component description, design.inherent.reform.presentation.ui.UiDisclosure disclosure) {
      ClientSettingsRuntime.requireClientThread();
      comparisonDescription = ClientReferenceTask.caption(description, 4096, true);
      comparisonDisclosure = Objects.requireNonNull(disclosure);
    }

    private View(
        ClientEditor<T> editor,
        ClientGraphicProvider<T, S> provider,
        ClientLoadedGraphicProvider<S> loadedProvider) {
      this.editor = editor;
      this.provider = provider;
      this.loadedProvider = loadedProvider;
      source = provider == null ? Objects.requireNonNull(loadedProvider) : provider;
      providerId = Objects.requireNonNull(source.id());
      ledger = nativeLedger.child(Objects.requireNonNull(source.limits()));
      inputs = inputLedger.child(GraphicLedger.inputs(source.limits()).limits());
      var subjectType = Objects.requireNonNull(source.subjectType());
      access = context.access(this::readable, () -> false);
      operations = openOperations(access);
      descriptor =
          new OperationDescriptor<>(
              DocumentId.parse("reform:graphic/" + id),
              subjectType,
              OwnerContext.Right.READ,
              Set.of(OperationDescriptor.Effect.INSPECT),
              Set.of(OperationDescriptor.EntryPoint.GUI),
              editor == null ? Optional.empty() : Optional.of(editor.document()));
      operations.register(
          descriptor,
          (execution, subject) -> {
            var request = latest;
            if (request == null || active != request)
              throw new PolicyRefusal("preview.stale", "The entered preview request was replaced");
            return request.prepare(execution, subject);
          });
      operations.freeze();
    }

    private boolean readable() {
      return context.isOpen()
          && (editor == null || editor.isOpen() && editor.actions().mayInspect());
    }

    public Snapshot snapshot() {
      ClientSettingsRuntime.requireClientThread();
      return new Snapshot(
          state,
          visible,
          report.and(cleanupReport),
          latest == null ? Optional.empty() : latest.operation().map(OperationHandle::snapshot));
    }

    /** Current native result; historical operation receipts contain metadata, never this lease. */
    public Optional<GraphicPreparation> preparation() {
      ClientSettingsRuntime.requireClientThread();
      if (!readable())
        return Optional.of(
            new GraphicPreparation.Unavailable(
                problem("owner.permission", "Read access to this preview is unavailable")));
      if (state == State.READY && nativeGraphic != null && latest != null && latest.current())
        return Optional.of(new GraphicPreparation.Ready(nativeGraphic));
      return switch (state) {
        case UNAVAILABLE -> Optional.of(new GraphicPreparation.Unavailable(report));
        case REFUSED -> Optional.of(new GraphicPreparation.Refused(report));
        case FAILED ->
            Optional.of(
                new GraphicPreparation.Failed(
                    report.and(cleanupReport),
                    failure == null
                        ? new IllegalStateException("Native preview failed")
                        : failure));
        case CANCELLED -> Optional.of(new GraphicPreparation.Cancelled());
        case STALE ->
            Optional.of(
                new GraphicPreparation.Refused(
                    report.valid()
                        ? problem("preview.stale", "The preview input changed; prepare it again")
                        : report));
        default -> Optional.empty();
      };
    }

    public Optional<GraphicFramePort> frames() {
      ClientSettingsRuntime.requireClientThread();
      return !ended
              && readable()
              && state == State.READY
              && latest != null
              && latest.current()
              && nativeGraphic != null
          ? nativeGraphic.frames()
          : Optional.empty();
    }

    public Optional<Throwable> failure() {
      ClientSettingsRuntime.requireClientThread();
      return Optional.ofNullable(failure);
    }

    public List<GraphicSceneData.Fact> facts() {
      ClientSettingsRuntime.requireClientThread();
      if (!readable() || latest != null && !latest.current()) return List.of();
      return displayed == null ? List.of() : displayed.facts();
    }

    public Optional<GraphicSourceStamp> displayedStamp() {
      ClientSettingsRuntime.requireClientThread();
      if (!readable() || latest != null && !latest.current()) return Optional.empty();
      return displayed == null ? Optional.empty() : displayed.stamp();
    }

    public Attempt request(S subject) {
      return requestInput(subject, null, () -> true);
    }

    /** Explicitly audition one actual inspected reference against the complete retained draft. */
    public Attempt request(S subject, ReferenceAudition<T> audition) {
      requireOpen();
      Objects.requireNonNull(audition);
      if (provider == null || provider.inputs() != ClientGraphicProvider.Inputs.DRAFT_AND_AUDITION)
        throw new PolicyRefusal(
            "preview.audition_unsupported", "This provider supports draft previews only");
      return requestInput(subject, audition, () -> true);
    }

    // Only the library's subject coordinator can add this currentness restriction. It grants
    // neither READ nor preparation authority and cannot bypass the original draft/resource checks.
    Attempt requestControlled(S subject, ReferenceAudition<T> audition, BooleanSupplier current) {
      if (audition != null
          && (provider == null
              || provider.inputs() != ClientGraphicProvider.Inputs.DRAFT_AND_AUDITION))
        throw new PolicyRefusal(
            "preview.audition_unsupported", "This provider supports draft previews only");
      return requestInput(subject, audition, Objects.requireNonNull(current));
    }

    boolean hasCurrentRequest() {
      requireOpen();
      return latest != null && latest.current();
    }

    private Attempt requestInput(
        S subject, ReferenceAudition<T> audition, BooleanSupplier current) {
      requireOpen();
      if (!current.getAsBoolean())
        throw new PolicyRefusal(
            "preview.subject_stale", "This subject proposal is no longer current.");
      if (ended || !visible)
        throw new PolicyRefusal("preview.closed", "This preview is closed or hidden");
      cancelNavigation();
      PreviewInputStamp input = null;
      if (editor != null) {
        var revision =
            DraftRevision.of(
                editor
                    .view()
                    .snapshot()
                    .orElseThrow(
                        () ->
                            new PolicyRefusal(
                                "editor.unavailable", "No current draft is available")));
        input = editor.presentation().previewInputStamp(revision);
        if (audition != null) audition.requireCurrent(editor.actions(), revision);
      }
      var frozen = descriptor.input().freeze(Objects.requireNonNull(subject));
      var resources = Objects.requireNonNull(source.resourceStamp());
      var request = new Request<T, S>(this, input, resources, frozen, audition, current);
      var old = latest;
      var previous = pending.put(id, request);
      latest = request;
      state = State.QUEUED;
      report = ValidationReport.VALID;
      failure = null;
      closeGraphic();
      if (old != null && active == old) old.cancel();
      if (previous != null) previous.superseded();
      startNext();
      return request;
    }

    /** Hiding cancels obsolete work; showing alone never recompiles or changes a setting. */
    public void visible(boolean visible) {
      ClientSettingsRuntime.requireClientThread();
      if (ended) return;
      this.visible = visible;
      if (!visible) {
        presentationWidgets.forEach(PreviewWidget::suspendLoading);
        invalidate();
        closeGraphic();
      }
    }

    public void cancel() {
      ClientSettingsRuntime.requireClientThread();
      var requested = latest;
      var waiting = pending.remove(id);
      if (waiting != null) {
        state = State.CANCELLED;
        waiting.cancelBeforeStart();
      }
      if (requested != null && active == requested) {
        state = State.CANCELLING;
        requested.cancel();
      }
    }

    /**
     * Retire the current subject or input without requesting another preparation. Entered work
     * still drains before its resources can be reused.
     */
    public void invalidate() {
      invalidate(problem("preview.stale", "The preview input changed; prepare it again"), null);
    }

    private void invalidateCurrent() {
      invalidate(
          latest == null
              ? problem("preview.stale", "The preview input changed; prepare it again")
              : latest.currentProblem(),
          latest == null ? null : latest.currentFailure);
    }

    private void invalidate(ValidationReport reason, Throwable cause) {
      ClientSettingsRuntime.requireClientThread();
      if (ended) return;
      cancelNavigation();
      state = State.STALE;
      report = reason;
      failure = cause;
      displayed = null;
      if (latest != null) latest.invalidated = true;
      var waiting = pending.remove(id);
      if (waiting != null) waiting.superseded();
      if (latest != null && active == latest) latest.cancel();
      closeGraphic();
    }

    public GraphicCamera camera() {
      return cameraState.camera;
    }

    void shareCamera(View<?, S> baseline) {
      ClientSettingsRuntime.requireClientThread();
      if (baseline == this || cameraState == baseline.cameraState) return;
      cancelNavigation();
      cameraFollower = true;
      cameraState = baseline.cameraState;
    }

    public void orbit(double yaw, double pitch) {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.camera.orbit(yaw, pitch), true);
    }

    /** Restore explicit view-local camera state without preparing or changing a subject. */
    public void camera(GraphicCamera camera) {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(Objects.requireNonNull(camera), true);
    }

    private void changeCamera(GraphicCamera next, boolean edited) {
      var nextRevision = new Object();
      cameraState.camera = next;
      cameraState.edited = edited;
      cameraState.revision = nextRevision;
    }

    boolean cameraEdited() {
      return cameraState.edited;
    }

    Object cameraRevision() {
      return cameraState.revision;
    }

    Object navigationSource() {
      return !ended
              && visible
              && presentationAllowed
              && context.isOpen()
              && (editor == null || editor.isOpen())
              && state == State.READY
              && nativeGraphic != null
              && !nativeGraphic.state().closing()
              && latest != null
              && latest.current()
          ? navigationEpoch
          : null;
    }

    void beginNavigation(GraphicViewportInput next) {
      cancelNavigation();
      navigationOwner = next;
    }

    void endNavigation(GraphicViewportInput input) {
      if (navigationOwner == input) navigationOwner = null;
    }

    void cancelNavigation() {
      if (navigationOwner != null) navigationOwner.cancel();
    }

    void restoreNavigation(
        Object source, Object expectedRevision, GraphicCamera original, boolean edited) {
      // Retirement may follow READ withdrawal. Discard only this original resource's unchanged
      // local proposal; never restore across a replacement resource or a newer camera command.
      if (source != null && source == navigationEpoch && expectedRevision == cameraState.revision)
        changeCamera(original, edited);
    }

    /** Recheck actual currentness on the client thread; this never captures or prepares input. */
    public void refreshCurrentness() {
      ClientSettingsRuntime.requireClientThread();
      if (ended) return;
      observeClosedLease();
      if (!context.isOpen() || editor != null && !editor.isOpen()) {
        close();
        return;
      }
      if (latest != null && !latest.current()) {
        invalidateCurrent();
        closeGraphic();
      }
    }

    public void zoom(double factor) {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.camera.zoom(factor), true);
    }

    /** View-only screen-space pan; no source capture, preparation, or document change. */
    public void pan(double x, double y) {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.camera.pan(x, y), true);
    }

    /** Zoom at a point in the actual normalized raster; input admission belongs to the host. */
    public void zoomAt(double factor, double x, double y) {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.camera.zoomAt(factor, x, y), true);
    }

    /** Fit the normalized subject without replacing the current viewing orientation. */
    public void frame() {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.camera.framed(), true);
    }

    public void resetCamera() {
      ClientSettingsRuntime.requireClientThread();
      changeCamera(cameraState.defaultCamera, true);
    }

    /** Shared read-only focusable viewport. Preparation and camera controls remain explicit. */
    public PreviewWidget widget(Component description, PreviewPresentation presentation) {
      return widget(description, presentation, true, () -> false);
    }

    // Scheduled input belongs to the original controller; this is presentation timing only.
    PreviewWidget widget(
        Component description,
        PreviewPresentation presentation,
        boolean showPreparationStatus,
        java.util.function.BooleanSupplier scheduled) {
      ClientSettingsRuntime.requireClientThread();
      var widget =
          new PreviewWidget(description, presentation, System::nanoTime) {
            private final Component unprepared =
                Component.translatableWithFallback(
                    "reform.preview.unprepared", "No prepared preview.");
            private GraphicRasterViewport raster;
            private int rasterWidth, rasterHeight;
            private double rasterScale;
            private long rasterAllowance = -1;
            private boolean rasterRendered;
            private boolean rendererWaiting;

            private boolean unresolved() {
              return !ended
                  && View.this.visible
                  && visible
                  && readable()
                  && cleanupReport.issues().isEmpty()
                  && report.issues().stream()
                      .allMatch(issue -> issue.code().equals("preview.stale"))
                  && switch (state) {
                    case QUEUED, PREPARING -> true;
                    case IDLE, STALE -> scheduled.getAsBoolean();
                    case READY -> !presentationAllowed || rendererWaiting;
                    default -> false;
                  };
            }

            @Override
            protected Component graphicNarration() {
              var message = getMessage().copy();
              if (!report.issues().isEmpty() && !unresolved()
                  || !cleanupReport.issues().isEmpty()
                  || switch (state) {
                    case IDLE -> !scheduled.getAsBoolean();
                    case QUEUED, PREPARING, READY -> false;
                    case STALE -> !unresolved();
                    default -> true;
                  }) message.append("\n").append(statusNarration());
              var loading = loadingNarration(unresolved());
              if (!loading.getString().isBlank()) message.append("\n").append(loading);
              if (readable()
                  && descriptionDisclosure.allowed()
                  && !semanticDescription.getString().isBlank())
                message.append("\n").append(semanticDescription);
              if (readable()
                  && comparisonDisclosure.allowed()
                  && !comparisonDescription.getString().isBlank())
                message.append("\n").append(comparisonDescription);
              if (hasFlexibleRaster()
                  && rasterRendered
                  && raster != null
                  && nativeGraphic != null
                  && state == State.READY
                  && (raster.width() < rasterWidth || raster.height() < rasterHeight))
                message
                    .append("\n")
                    .append(
                        Component.translatableWithFallback(
                            "reform.preview.image_fitted",
                            "The preview uses a smaller draw area to stay within its image allowance."));
              return message;
            }

            @Override
            protected void drawGraphic(FormCanvas canvas) {
              observeClosedLease();
              if (state == State.READY && latest != null && !latest.current()) {
                invalidateCurrent();
                closeGraphic();
              }
              if (!presentationAllowed) {
                rendererWaiting = false;
                boolean pending = unresolved();
                loadingFeedback(canvas, !ended && View.this.visible, pending);
                if (!pending) feedback(canvas, statusText());
                return;
              }
              if (nativeGraphic != null
                  && state == State.READY
                  && latest != null
                  && latest.current()) {
                try {
                  int x = getX(), y = getY(), width = getWidth(), height = getHeight();
                  if (hasFlexibleRaster()) {
                    double scale = Minecraft.getInstance().getWindow().getGuiScale();
                    if (raster == null
                        || rasterWidth != width
                        || rasterHeight != height
                        || rasterScale != scale
                        || rasterAllowance != rasterPixels) {
                      raster =
                          GraphicRasterViewport.fit(width, height, scale, rasterPixels)
                              .orElseThrow(
                                  () ->
                                      new PolicyRefusal(
                                          "preview.budget",
                                          "This preview has no usable native image allowance"));
                      rasterWidth = width;
                      rasterHeight = height;
                      rasterScale = scale;
                      rasterAllowance = rasterPixels;
                    }
                    x += raster.x();
                    y += raster.y();
                    width = raster.width();
                    height = raster.height();
                  }
                  var outcome = nativeGraphic.draw(canvas, x, y, width, height, cameraState.camera);
                  rasterRendered = outcome == ClientMeshGraphic.DrawOutcome.RENDERED;
                  rendererWaiting = outcome == ClientMeshGraphic.DrawOutcome.WAITING;
                  loadingFeedback(canvas, !ended && View.this.visible, rendererWaiting);
                  if (outcome == ClientMeshGraphic.DrawOutcome.EMPTY)
                    feedback(canvas, "No visible geometry");
                  return;
                } catch (RuntimeException failed) {
                  failure = failed;
                  if (failed instanceof PolicyRefusal refused) {
                    report = refused.report();
                    state = State.REFUSED;
                  } else {
                    report =
                        problem(
                            "preview.prepare_failed",
                            "The native preview failed; prepare it again");
                    state = State.FAILED;
                  }
                  closeGraphic();
                }
              }
              rendererWaiting = false;
              boolean pending = unresolved();
              loadingFeedback(canvas, !ended && View.this.visible, pending);
              if (!pending) {
                if (showPreparationStatus
                    || !report.issues().isEmpty()
                    || !cleanupReport.issues().isEmpty()) feedback(canvas, statusText());
                else feedback(canvas, unprepared);
              }
            }

            private String statusText() {
              return report.issues().isEmpty()
                  ? cleanupReport.issues().isEmpty()
                      ? label(state)
                      : cleanupReport.issues().getFirst().fallback()
                  : report.issues().getFirst().fallback();
            }

            private void feedback(FormCanvas canvas, String message) {
              feedback(canvas, Component.literal(message));
            }

            private void feedback(FormCanvas canvas, Component message) {
              canvas.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
              try {
                canvas.drawWordWrap(
                    Minecraft.getInstance().font,
                    message,
                    getX() + 4,
                    getY() + 4,
                    Math.max(1, getWidth() - 8),
                    0xffbbbbbb);
              } finally {
                canvas.disableScissor();
              }
            }
          };
      widget.navigation(
          new GraphicViewportInput(
              this,
              widget,
              () -> {
                if (!widget.hasFlexibleRaster())
                  return new GraphicRasterViewport(0, 0, widget.getWidth(), widget.getHeight());
                return GraphicRasterViewport.fit(
                        widget.getWidth(),
                        widget.getHeight(),
                        Minecraft.getInstance().getWindow().getGuiScale(),
                        rasterPixels)
                    .orElse(null);
              }));
      presentationWidgets.add(widget);
      return widget;
    }

    Component statusNarration() {
      var message = Component.literal(label(state));
      var problems = report.and(cleanupReport);
      if (!problems.issues().isEmpty())
        message.append("\n").append(ClientStatusScreen.reason(problems, Component.empty()));
      return message;
    }

    private void closeGraphic() {
      var previous = nativeGraphic;
      nativeGraphic = null;
      if (previous != null) closeOne(previous);
    }

    private void observeClosedLease() {
      if (nativeGraphic == null || !nativeGraphic.state().closing()) return;
      nativeGraphic = null;
      if (state == State.READY) state = State.IDLE;
    }

    private void recordReleaseFailure(UUID request, Throwable failed) {
      ClientSettingsRuntime.requireClientThread();
      cleanupReport =
          problem(
              "preview.release_failed",
              "Preview cleanup failed; its remaining resources are still accounted for");
      releaseFailures++;
      if (releaseFailure == null) releaseFailure = failed;
      // A retired interest cannot replace a newer request's outcome or reopen a closed view.
      if (latest == null || latest.id.equals(request)) {
        if (failure == null) failure = failed;
        if (!ended && (state == State.READY || state == State.IDLE)) state = State.FAILED;
      }
    }

    private void closeOne(PreparedGraphic previous) {
      try {
        previous.close();
      } catch (RuntimeException | Error failed) {
        // RenderLifetime settles its callback before propagating synchronous release failure.
        // Non-release close failures have no such callback and still need their own report.
        if (previous.state().releaseFailure().isEmpty())
          recordReleaseFailure(previous.stamp().request(), failed);
      }
    }

    @Override
    public void close() {
      ClientSettingsRuntime.requireClientThread();
      if (ended) return;
      cancelNavigation();
      ended = true;
      presentationWidgets.forEach(PreviewWidget::suspendLoading);
      state = State.CLOSED;
      var waiting = pending.remove(id);
      if (waiting != null) waiting.superseded();
      try {
        if (latest != null && active == latest) latest.cancel();
        operations.close();
      } finally {
        try {
          closeGraphic();
        } finally {
          displayed = null;
          access.close();
          views.remove(id);
        }
      }
    }
  }

  private final class Request<T, S> extends Attempt implements Pending {
    private final View<T, S> view;
    private final UUID id = UUID.randomUUID();
    private final PreviewInputStamp initial;
    private final ReferenceStamp resources;
    private final S subject;
    private final Map<DocumentId, ReferenceStamp> observedReferences;
    private final ReferenceAudition<T> audition;
    private final BooleanSupplier subjectCurrent;
    private DraftGraphicCapture<T> draftCapturing;
    private DraftGraphicCapture.Use<T> draftUse;
    private AuditionCapture<T> auditionCapturing;
    private AuditionCapture.Use<T> capturedUse;
    private PreparedGraphic enteredGraphic;
    private boolean finished, invalidated;
    private Throwable failure;
    private Throwable currentFailure;

    Request(
        View<T, S> view,
        PreviewInputStamp initial,
        ReferenceStamp resources,
        S subject,
        ReferenceAudition<T> audition,
        BooleanSupplier subjectCurrent) {
      this.view = view;
      this.initial = initial;
      this.resources = resources;
      this.subject = subject;
      this.audition = audition;
      this.subjectCurrent = subjectCurrent;
      observedReferences =
          view.editor == null ? Map.of() : view.editor.presentation().previewReferenceStamps();
    }

    @Override
    public UUID view() {
      return view.id;
    }

    @Override
    public boolean current() {
      if (closed
          || invalidated
          || view.ended
          || !view.visible
          || view.latest != this
          || !view.readable()) return false;
      try {
        if (!subjectCurrent.getAsBoolean()) return false;
        if (audition != null) audition.requireCurrent(view.editor.actions(), initial.draft());
        return resources.equals(view.source.resourceStamp())
            && (view.editor == null
                || initial.equals(view.editor.presentation().previewInputStamp(initial.draft()))
                    && observedReferences.equals(
                        view.editor.presentation().previewReferenceStamps()));
      } catch (RuntimeException unavailable) {
        currentFailure = unavailable;
        return false;
      }
    }

    private ValidationReport currentProblem() {
      return currentFailure instanceof PolicyRefusal refused
          ? refused.report()
          : problem(
              "preview.stale",
              "The preview input or resource generation changed; prepare it again");
    }

    private void requireCurrent() {
      ClientSettingsRuntime.requireClientThread();
      if (!current()) throw new PolicyRefusal(currentProblem());
    }

    @Override
    public void superseded() {
      completion.complete(
          Result.plain(
              State.STALE,
              problem("preview.stale", "The preview request was replaced before preparation"),
              null));
    }

    @Override
    public void cancelBeforeStart() {
      // Only a request removed from the pending lane reaches this branch. Entered operations
      // retain their existing cancellation/drain path and all copied-input/native charges.
      completion.complete(Result.plain(State.CANCELLED, ValidationReport.VALID, null));
    }

    @Override
    public void cancel() {
      if (operation != null && !operation.snapshot().terminal()) {
        try {
          operation.requestCancellation();
        } catch (PolicyRefusal unavailable) {
          view.operations.close();
        }
      }
      if (auditionCapturing != null) auditionCapturing.close();
      if (draftCapturing != null) draftCapturing.close();
    }

    @Override
    public void start() {
      try {
        requireCurrent();
        view.state = State.PREPARING;
        operation =
            view.operations.submit(view.descriptor, OperationDescriptor.EntryPoint.GUI, subject);
        operation
            .completion()
            .whenComplete(
                (outcome, failed) ->
                    Minecraft.getInstance().execute(() -> finish(outcome, failed)));
      } catch (RuntimeException failed) {
        finish(null, failed);
      }
    }

    private CompletionStage<Result> prepare(OperationScope.Execution execution, S frozen) {
      requireCurrent();
      execution.checkpoint();
      if (view.editor == null) {
        var stamp =
            new LoadedGraphicRequest.Stamp(view.providerId, view.id, id, context.id(), resources);
        var work = new ClientGraphicWork(context, execution, view.ledger, this::requireCurrent);
        try {
          return prepareResult(
              stamp,
              Objects.requireNonNull(
                  view.loadedProvider.prepare(
                      new LoadedGraphicRequest<>(stamp, frozen, view.ledger.limits()), work)),
              execution);
        } catch (RuntimeException | Error failed) {
          failure = failed;
          throw failed;
        }
      }
      final CompletionStage<? extends CapturedGraphicInput<T>> input;
      if (audition == null) {
        draftCapturing =
            view.editor.captureGraphicDraft(
                OperationDescriptor.EntryPoint.GUI, initial.draft(), view.inputs);
        input =
            draftCapturing
                .completion()
                .thenCompose(
                    capture ->
                        context.onOwner(
                            () -> {
                              requireCurrent();
                              execution.checkpoint();
                              draftUse = capture.borrow();
                              capture.close();
                              var data = draftUse.value();
                              return new DraftPreviewInput<>(
                                  initial,
                                  data.candidate(),
                                  data.base().observation().provenance(),
                                  observedReferences);
                            }));
      } else {
        auditionCapturing =
            view.editor.captureAudition(
                OperationDescriptor.EntryPoint.GUI, initial.draft(), audition, view.inputs);
        input =
            auditionCapturing
                .completion()
                .thenCompose(
                    capture ->
                        context.onOwner(
                            () -> {
                              requireCurrent();
                              execution.checkpoint();
                              capturedUse = capture.borrow();
                              capture
                                  .close(); // Its actual entered Use keeps the copy charged through
                              // provider drain.
                              return new AuditionPreviewInput<>(
                                  initial, capturedUse.value(), observedReferences);
                            }));
      }
      return input
          .thenCompose(
              captured -> {
                requireCurrent();
                execution.checkpoint();
                var stamp =
                    new GraphicRequest.Stamp(
                        view.providerId,
                        view.id,
                        id,
                        initial.draft().context(),
                        captured.stamp(),
                        resources,
                        captured.basis());
                var request =
                    new CapturedGraphicRequest<T, S>(stamp, captured, frozen, view.ledger.limits());
                var work =
                    new ClientGraphicWork(context, execution, view.ledger, this::requireCurrent);
                return prepareResult(
                    stamp,
                    Objects.requireNonNull(view.provider.prepareCaptured(request, work)),
                    execution);
              })
          .whenComplete(
              (ignored, failed) -> {
                var use = capturedUse;
                capturedUse = null;
                if (use != null) use.close();
                var draft = draftUse;
                draftUse = null;
                if (draft != null) draft.close();
                if (draftCapturing != null) draftCapturing.close();
                if (auditionCapturing != null) auditionCapturing.close();
                failure = failed;
              });
    }

    private CompletionStage<Result> prepareResult(
        GraphicSourceStamp stamp,
        CompletionStage<GraphicScenePreparation> preparation,
        OperationScope.Execution execution) {
      return preparation
          .thenCompose(
              result ->
                  context.onOwner(
                      () -> {
                        requireCurrent();
                        execution.checkpoint();
                        if (result instanceof GraphicScenePreparation.Cancelled)
                          throw new PolicyRefusal(
                              "operation.cancelled",
                              "Preview preparation was cancelled after entered work drained");
                        if (result instanceof GraphicScenePreparation.Contribution prepared) {
                          if (!(prepared instanceof GraphicScenePreparation.Ready)
                              && !(prepared instanceof GraphicScenePreparation.ChangingReady)
                              && !(prepared instanceof NativeGraphicContribution<?>))
                            return Result.from(result);
                          if (!stamp.equals(prepared.stamp()))
                            throw new PolicyRefusal(
                                "preview.stale",
                                "The provider returned a different preview identity");
                          if (prepared instanceof GraphicScenePreparation.Ready ready)
                            ready.graphic().scene().requireBudget(view.ledger.limits());
                          if (prepared instanceof GraphicScenePreparation.ChangingReady moving)
                            moving.graphic().requireBudget(view.ledger.limits());
                          if (prepared.outputBytes() > view.ledger.limits().outputBytes())
                            throw new PolicyRefusal(
                                "preview.budget",
                                "The prepared scene and facts exceed the provider output allowance");
                          var output = outputLedger.reserve(prepared.outputBytes(), 1);
                          var observed = new java.util.concurrent.atomic.AtomicBoolean();
                          try {
                            java.util.function.Consumer<
                                    design.inherent.reform.presentation.graphics.RenderLifetime>
                                observe =
                                    lifetime -> {
                                      observed.set(true);
                                      lifetime
                                          .releaseCompletion()
                                          .thenAccept(
                                              release -> {
                                                if (release.released()) {
                                                  try {
                                                    output.close();
                                                  } catch (RuntimeException | Error failed) {
                                                    view.recordReleaseFailure(id, failed);
                                                  }
                                                } else {
                                                  view.recordReleaseFailure(
                                                      id,
                                                      release
                                                          .releaseFailure()
                                                          .orElseGet(
                                                              () ->
                                                                  new IllegalStateException(
                                                                      "Native preview release did not complete")));
                                                }
                                              });
                                    };
                            if (prepared instanceof GraphicScenePreparation.Ready ready) {
                              var nativeGraphic =
                                  ClientMeshGraphic.prepare(
                                      ready.graphic().scene(),
                                      view.ledger,
                                      8,
                                      this::current,
                                      observe);
                              enteredGraphic = new PreparedGraphic(ready.graphic(), nativeGraphic);
                            } else if (prepared
                                instanceof GraphicScenePreparation.ChangingReady moving) {
                              var nativeGraphic =
                                  ClientMeshGraphic.prepare(
                                      moving.graphic(),
                                      view.ledger,
                                      outputLedger,
                                      8,
                                      this::current,
                                      observe);
                              enteredGraphic = new PreparedGraphic(moving.graphic(), nativeGraphic);
                            } else {
                              var contribution = (NativeGraphicContribution<?>) prepared;
                              var nativeGraphic =
                                  ClientNativeGraphic.prepare(
                                      contribution, view.ledger, 8, this::current, observe);
                              enteredGraphic = new PreparedGraphic(contribution, nativeGraphic);
                            }
                          } catch (NativeGraphicUnavailable unavailable) {
                            if (!observed.get()) output.close();
                            return Result.plain(State.UNAVAILABLE, unavailable.report(), null);
                          } catch (RuntimeException | Error failed) {
                            if (!observed.get()) output.close();
                            throw failed;
                          }
                          try {
                            requireCurrent();
                            execution.checkpoint();
                          } catch (RuntimeException | Error failed) {
                            enteredGraphic.close();
                            throw failed;
                          }
                        }
                        return Result.from(result);
                      }))
          .whenComplete((ignored, failed) -> failure = failed);
    }

    private void finish(OperationSnapshot<Result> outcome, Throwable failed) {
      if (finished) return;
      finished = true;
      Result result;
      if (failed != null)
        result =
            failed instanceof PolicyRefusal refused
                ? Result.plain(State.REFUSED, refused.report(), failed)
                : Result.plain(
                    State.FAILED,
                    problem(
                        "preview.prepare_failed",
                        "Preview preparation failed; inspect the cause and retry"),
                    failed);
      else if (outcome.state() == OperationSnapshot.State.CANCELLED)
        result = Result.plain(State.CANCELLED, outcome.report(), failure);
      else if (outcome.result().isPresent()) result = outcome.result().orElseThrow();
      else
        result =
            Result.plain(
                outcome.state() == OperationSnapshot.State.REFUSED ? State.REFUSED : State.FAILED,
                outcome.report(),
                failure);
      var cleanup = GraphicCleanupFailure.find(result.cause().orElse(failure));
      if (cleanup != null) {
        view.recordReleaseFailure(id, cleanup.getCause());
        if (result.state() == State.FAILED)
          result = Result.plain(State.FAILED, view.cleanupReport, cleanup.getCause());
      }
      boolean current = current();
      var nativeResult = enteredGraphic;
      enteredGraphic = null;
      if (current && result.state() == State.READY) {
        view.displayed = result;
        view.nativeGraphic = nativeResult;
        view.navigationEpoch = new Object();
        // Stable allowance at native admission excludes already charged geometry/resources.
        // Later aggregate contention remains subject to the actual ledger and renderer guards.
        view.rasterPixels =
            Math.max(0, view.ledger.limits().nativeBytes() - view.ledger.state().bytes()) / 8;
        if (!view.cameraFollower || !view.cameraState.initialized) {
          view.cameraState.defaultCamera = result.camera().orElse(GraphicCamera.STANDARD);
          if (!view.cameraState.edited) view.changeCamera(view.cameraState.defaultCamera, false);
          view.cameraState.initialized = true;
        }
        view.state = State.READY;
      } else {
        if (nativeResult != null) view.closeOne(nativeResult);
        if (view.latest == this && !view.ended) {
          view.state = current ? result.state() : State.STALE;
          view.report = current ? result.report() : currentProblem();
          view.failure = current ? result.cause().orElse(failure) : currentFailure;
        }
      }
      draftCapturing = null;
      auditionCapturing = null;
      completion.complete(result);
      if (active == this) active = null;
      if (!closed) startNext();
    }
  }

  private void startNext() {
    if (closed || active != null || pending.isEmpty()) return;
    var next = pending.entrySet().iterator().next();
    active = next.getValue();
    pending.remove(next.getKey());
    active.start();
  }

  private void tick() {
    if (closed) return;
    for (var view : List.copyOf(views.values())) {
      view.refreshCurrentness();
      if (view.navigationOwner != null) view.navigationOwner.poll();
      if (view.nativeGraphic != null && view.state == State.READY) {
        try {
          view.nativeGraphic.pumpFrames();
        } catch (RuntimeException failed) {
          view.failure = failed;
          view.report =
              failed instanceof PolicyRefusal refused
                  ? refused.report()
                  : problem(
                      "preview.frame_failed", "The changing preview failed; prepare it again");
          view.state = failed instanceof PolicyRefusal ? State.REFUSED : State.FAILED;
          view.closeGraphic();
        }
      }
    }
    startNext();
  }

  private void requireOpen() {
    ClientSettingsRuntime.requireClientThread();
    if (closed || !context.isOpen())
      throw new PolicyRefusal("preview.closed", "The graphics host is closed");
  }

  private static ValidationReport problem(String code, String text) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, text)), true);
  }

  private static String label(State state) {
    return switch (state) {
      case IDLE -> "Prepare a preview";
      case QUEUED -> "Waiting for earlier preview preparation";
      case READY -> "Preview ready";
      case PREPARING -> "Preparing preview";
      case CANCELLING -> "Cancellation requested; waiting for entered work";
      case STALE -> "Preview is stale; prepare it again";
      case CLOSED -> "Preview closed";
      case CANCELLED -> "Preview preparation cancelled";
      case REFUSED -> "Preview request refused";
      case FAILED -> "Preview failed";
      case UNAVAILABLE -> "Preview unavailable";
    };
  }

  @Override
  public void close() {
    ClientSettingsRuntime.requireClientThread();
    if (closed) return;
    closed = true;
    for (var request : List.copyOf(pending.values())) request.superseded();
    pending.clear();
    Throwable failure = null;
    for (var view : List.copyOf(views.values()))
      try {
        view.close();
      } catch (RuntimeException | Error failed) {
        if (failure == null) failure = failed;
        else failure.addSuppressed(failed);
      }
    try {
      ticking.close();
    } catch (RuntimeException | Error failed) {
      if (failure == null) failure = failed;
      else if (failure != failed) failure.addSuppressed(failed);
    } finally {
      if (lifetimeHook != null) {
        lifetimeHook.close();
        lifetimeHook = null;
      }
    }
    if (failure instanceof RuntimeException failed) throw failed;
    if (failure instanceof Error failed) throw failed;
  }
}
