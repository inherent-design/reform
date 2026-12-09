package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.edit.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.reference.*;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** One mounted preview interest over the actual workflow host; no executor or settings writer. */
public final class PreviewController<T, S> implements AutoCloseable {
  public enum Automatic {
    DISABLED,
    ACCEPTED_CHANGES,
    /** Accepted changes and quiet transient subject feedback after explicit preparation. */
    SUBJECT_PROPOSALS
  }

  public enum Phase {
    HIDDEN,
    IDLE,
    DEBOUNCING,
    WAITING_INSPECTION,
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

  public enum SubjectOutput {
    NONE,
    ACCEPTED,
    PROPOSAL
  }

  public record State(
      Phase phase,
      ClientGraphicHost.State host,
      boolean pending,
      boolean cancelable,
      ValidationReport report,
      String basisLabel,
      GraphicSourceStamp.Kind basis,
      SubjectOutput subjectOutput,
      boolean subjectProposed) {}

  /**
   * One presentation attachment. Hiding releases its actual view while retaining local controls.
   */
  public final class Slot implements AutoCloseable {
    private boolean closed;
    private PreviewWidget widget;
    private final PreviewPresentation presentation;

    private Slot(PreviewPresentation presentation) {
      this.presentation = Objects.requireNonNull(presentation);
    }

    public void update() {
      if (!closed) {
        if (compositionHidden) afterUpdate.run();
        else PreviewController.this.update();
      }
    }

    public Optional<AbstractWidget> widget() {
      require();
      if (closed) throw new PolicyRefusal("preview.closed", "This preview attachment has ended.");
      if (view == null) return Optional.empty();
      if (widget == null)
        widget =
            view.widget(title, presentation, false, PreviewController.this::presentationPending);
      return Optional.of(widget);
    }

    public void suspend() {
      if (!closed) {
        if (widget != null) widget.setVisible(false);
        hide();
        widget = null;
      }
    }

    public void close() {
      if (closed) return;
      closed = true;
      hide();
      slot = null;
      widget = null;
    }
  }

  public static <S> Composition<S> composition(
      UiScope parent,
      ClientGraphicHost host,
      SubjectForms.Form<S> subjects,
      Component title,
      List<PreviewBranch<S>> branches) {
    return new Composition<>(parent, host, subjects, title, branches);
  }

  public static final class Composition<S> implements AutoCloseable {
    private final UiScope scope;
    private final SubjectForms.Form<S> subjects;
    private final Component title;
    private final List<PreviewBranch<S>> branches;
    private final List<PreviewController<?, S>> controllers;
    private final UiReadKey<PreviewCompositionState> key;
    private final UiRead<PreviewCompositionState> state;
    private UiObservation<PreviewCompositionState> cached;
    private UiDisclosure compositionDisclosure = UiDisclosure.OPEN;
    private long revision = 1;
    private long admittedPhase = -1, installedPhase = -1;
    private Map<String, GraphicFramePort> pendingPhase = Map.of();
    private final Map<GraphicFramePort, Long> installedMembers = new IdentityHashMap<>();
    private ValidationReport batchReport = ValidationReport.VALID;
    private EqualityPolicy equality =
        (baseline, candidate) -> PreviewCompositionState.Equality.UNKNOWN;
    private Object equalityBasis;
    private boolean candidateHidden;
    private final UiRead<Boolean> candidateShown;
    private boolean closed;

    @FunctionalInterface
    public interface EqualityPolicy {
      PreviewCompositionState.Equality compare(
          PreviewCompositionState.Branch baseline, PreviewCompositionState.Branch candidate);
    }

    private Composition(
        UiScope parent,
        ClientGraphicHost host,
        SubjectForms.Form<S> subjects,
        Component title,
        List<PreviewBranch<S>> branches) {
      Objects.requireNonNull(host);
      this.subjects = Objects.requireNonNull(subjects);
      this.title = ClientReferenceTask.caption(title, 1024, false);
      this.branches = List.copyOf(branches);
      if (this.branches.isEmpty()
          || this.branches.size() > 2
          || this.branches.getFirst().role() != PreviewBranch.Role.BASELINE
          || this.branches.size() == 2
              && (this.branches.getLast().role() != PreviewBranch.Role.CANDIDATE
                  || this.branches.getLast().key().equals(this.branches.getFirst().key())))
        throw new IllegalArgumentException(
            "Declare one baseline and optionally one distinct candidate");
      for (var branch : this.branches)
        if (branch.source().provider().subjectType() != subjects.type())
          throw new IllegalArgumentException("Every branch needs the exact original subject type");
      scope = parent.child();
      var admitted = new ArrayList<PreviewController<?, S>>();
      try {
        for (var branch : this.branches) {
          var controller = branch.source().controller(scope, host, subjects, branch.title());
          controller.managedComposition = true;
          controller.prepareOnEntry = branch.entry() == PreviewBranch.Entry.WHEN_READY_ONCE;
          admitted.add(controller);
        }
        controllers = List.copyOf(admitted);
        var shownKey =
            new UiReadKey<Boolean>(
                DocumentId.parse("reform:preview_candidate_shown"),
                SnapshotPolicy.immutable(),
                SnapshotContext.Limits.CONFIGURATION,
                8,
                ignored -> 1);
        candidateShown =
            scope.observe(
                shownKey,
                new UiRead<>() {
                  public UiObservation<Boolean> snapshot() {
                    return new UiObservation.Available<>(
                        shownKey.capture(!candidateHidden), revision);
                  }

                  public UiDisclosure disclosure() {
                    return compositionDisclosure;
                  }
                });
        key =
            new UiReadKey<>(
                DocumentId.parse("reform:preview_composition"),
                SnapshotPolicy.immutable(),
                SnapshotContext.Limits.CONFIGURATION,
                131072,
                value ->
                    256L
                        + value.branches().stream()
                            .mapToLong(b -> 512L + 2L * b.toString().length())
                            .sum());
        compositionDisclosure =
            scope.captureDisclosure(controllers.stream().map(PreviewController::state).toList());
        cached = new UiObservation.Available<>(key.capture(observe()), revision);
        state =
            scope.observe(
                key,
                new UiRead<>() {
                  public UiObservation<PreviewCompositionState> snapshot() {
                    return cached;
                  }

                  public UiDisclosure disclosure() {
                    return compositionDisclosure;
                  }
                });
        for (int i = 0; i < controllers.size(); i++) {
          var controller = controllers.get(i);
          var branch = this.branches.get(i);
          controller.description(
              new PreviewDescription(
                  UiText.from(
                      controller.state(),
                      value ->
                          Component.translatableWithFallback(
                                  branch.role() == PreviewBranch.Role.BASELINE
                                      ? "reform.preview.applied_baseline"
                                      : "reform.preview.only_candidate",
                                  branch.role() == PreviewBranch.Role.BASELINE
                                      ? "Applied baseline"
                                      : "Preview-only candidate")
                              .append("\n")
                              .append(message(value)))));
          controller.comparisonDescription =
              new PreviewDescription(UiText.from(state, Composition::comparisonMessage));
          controller.afterUpdate = this::refresh;
        }
        scope.onRetire(this::close);
      } catch (RuntimeException | Error failed) {
        for (var controller : admitted) controller.close();
        scope.close();
        throw failed;
      }
    }

    public UiRead<PreviewCompositionState> state() {
      return state;
    }

    public Optional<GraphicCamera> camera() {
      scope.requireCurrent();
      var view = controllers.getFirst().view;
      return view == null ? Optional.empty() : Optional.of(view.camera());
    }

    public UiCommand<Void> prepare(String branch) {
      return controller(branch).prepare();
    }

    public UiCommand<Void> cancel(String branch) {
      return controller(branch).cancel();
    }

    private PreviewController<?, S> controller(String branch) {
      scope.requireCurrent();
      for (int i = 0; i < branches.size(); i++)
        if (branches.get(i).key().equals(branch)) return controllers.get(i);
      throw new IllegalArgumentException("Unknown preview branch");
    }

    private void refresh() {
      if (closed || !scope.isOpen()) return;
      try {
        if (controllers.size() == 2) {
          var baseline = controllers.getFirst().view;
          var candidate = controllers.getLast().view;
          if (baseline != null && candidate != null) candidate.shareCamera(baseline);
        }
        compare();
        pumpPhase();
        settlePresentation();
        // Source callbacks publish a captured lease; they must not recursively read other UiReads.
        var disclosure =
            scope.captureDisclosure(controllers.stream().map(PreviewController::state).toList());
        if (!compositionDisclosure.sameAdmission(disclosure)) compositionDisclosure = disclosure;
        var next = observe();
        if (!(cached instanceof UiObservation.Available<PreviewCompositionState>)
            || !next.equals(cached.value()))
          cached = new UiObservation.Available<>(key.capture(next), ++revision);
      } catch (RuntimeException failed) {
        var report =
            failed instanceof PolicyRefusal refused
                ? refused.report()
                : new PolicyRefusal(
                        "preview.composition_unavailable", "Comparison information is unavailable.")
                    .report();
        cached = new UiObservation.Unavailable<>(report, Optional.of(failed), ++revision);
      }
    }

    private static Component comparisonMessage(PreviewCompositionState value) {
      if (value.branches().size() == 1)
        return Component.translatableWithFallback(
            "reform.preview.baseline_only", "No candidate is declared.");
      var candidate = value.branches().getLast();
      if (candidate.visibility() == PreviewCompositionState.Visibility.EQUAL_HIDDEN)
        return Component.empty();
      if (candidate.visibility() == PreviewCompositionState.Visibility.WAITING_PHASE)
        return Component.empty();
      return switch (candidate.preparation().phase()) {
        case READY -> Component.empty();
        case UNAVAILABLE, REFUSED, FAILED ->
            Component.translatableWithFallback(
                "reform.preview.candidate_unavailable", "Candidate preview unavailable.");
        case DEBOUNCING, WAITING_INSPECTION, QUEUED, PREPARING -> Component.empty();
        case STALE ->
            candidate.preparation().pending()
                ? Component.empty()
                : Component.translatableWithFallback(
                    "reform.preview.candidate_stale", "Candidate preview is out of date.");
        case CLOSED ->
            Component.translatableWithFallback(
                "reform.preview.candidate_closed", "Candidate preview has ended.");
        default ->
            Component.translatableWithFallback(
                "reform.preview.candidate_unprepared", "No prepared candidate preview.");
      };
    }

    /**
     * Declare before mounting. UNKNOWN preserves distinct interests and makes no equality claim.
     */
    public void equivalence(EqualityPolicy policy) {
      scope.requireCurrent();
      if (controllers.stream().anyMatch(c -> c.slot != null))
        throw new IllegalStateException("Declare equivalence before mounting the composition");
      equality = Objects.requireNonNull(policy);
    }

    private Object comparisonBasis() {
      var values = new ArrayList<Object>();
      values.add(subjects.presentation().snapshot());
      for (var controller : controllers) {
        values.add(controller.currentInput());
        values.add(controller.source.resourceStamp());
        var denied = controller.state().disclosure().refusal();
        if (denied.isPresent()) throw denied.orElseThrow();
      }
      // List.of/copyOf forbid null, while loaded sources deliberately have no draft stamp.
      return Collections.unmodifiableList(values);
    }

    private void compare() {
      if (controllers.size() != 2) return;
      Object basis;
      try {
        basis = comparisonBasis();
      } catch (PolicyRefusal unavailable) {
        candidateHidden = false;
        equalityBasis = null;
        controllers.getLast().compositionHidden = false;
        return;
      }
      if (candidateHidden) {
        if (Objects.equals(equalityBasis, basis)) return;
        candidateHidden = false;
        equalityBasis = null;
        controllers.getLast().compositionHidden = false;
      }
      var observation = observe();
      if (observation.branches().stream()
          .anyMatch(b -> b.preparation().host() != ClientGraphicHost.State.READY)) return;
      var result =
          scope.project(
              controllers.stream().map(PreviewController::state).toList(),
              () ->
                  Objects.requireNonNull(
                      equality.compare(
                          observation.branches().getFirst(), observation.branches().getLast())));
      if (result == PreviewCompositionState.Equality.EQUAL) {
        equalityBasis = basis;
        candidateHidden = true;
        var candidate = controllers.getLast();
        candidate.compositionHidden = true;
        candidate.hide();
      }
    }

    public Map<String, GraphicFramePort> framePorts() {
      scope.requireCurrent();
      var ports = new LinkedHashMap<String, GraphicFramePort>();
      for (int i = 0; i < branches.size(); i++) {
        var view = controllers.get(i).view;
        if (view != null) {
          var frame = view.frames();
          if (frame.isPresent()) ports.put(branches.get(i).key(), frame.orElseThrow());
        }
      }
      return Collections.unmodifiableMap(ports);
    }

    public PreviewFrameBatch.Outcome offerFrames(PreviewFrameBatch batch) {
      scope.requireCurrent();
      Objects.requireNonNull(batch);
      var offers = new LinkedHashMap<GraphicFrameQueue, GraphicFrameQueue.Offer>();
      var locked = new ArrayList<GraphicFramePort>();
      try {
        if (closed || batch.phase() <= admittedPhase)
          throw new PolicyRefusal(
              "preview.frame_phase", "This phase is closed, duplicate, or out of order");
        var ports = framePorts();
        var drawable = new LinkedHashSet<String>();
        for (int i = 0; i < branches.size(); i++)
          if (controllers.get(i).view != null
              && controllers.get(i).view.snapshot().state() == ClientGraphicHost.State.READY)
            drawable.add(branches.get(i).key());
        if (!batch.frames().keySet().equals(drawable) || !ports.keySet().equals(drawable))
          throw new PolicyRefusal(
              "preview.frame_branches",
              "Supply changing frames for every currently drawable branch");
        for (var entry : ports.entrySet()) {
          var port = entry.getValue();
          port.group(this);
          locked.add(port);
          offers.put(port.queue, port.queue.reserve(batch.frames().get(entry.getKey())));
        }
        GraphicFrameQueue.stageAll(offers);
        for (var old : pendingPhase.values())
          if (!ports.containsValue(old)) {
            old.queue.discardPending();
            old.ungroup(this);
          }
        pendingPhase = ports;
        admittedPhase = batch.phase();
        batchReport = ValidationReport.VALID;
        pumpPhase();
        return new PreviewFrameBatch.Outcome(
            pendingPhase.isEmpty()
                ? GraphicFrameQueue.Admission.ADMITTED
                : GraphicFrameQueue.Admission.DEFERRED,
            batch.phase(),
            batchReport);
      } catch (PolicyRefusal refused) {
        for (var port : locked) if (!pendingPhase.containsValue(port)) port.ungroup(this);
        batchReport = refused.report();
        return new PreviewFrameBatch.Outcome(
            GraphicFrameQueue.Admission.REFUSED, batch.phase(), batchReport);
      } finally {
        for (var offer : offers.values()) offer.close();
        for (var port : locked) if (!pendingPhase.containsValue(port)) port.ungroup(this);
      }
    }

    private void pumpPhase() {
      if (pendingPhase.isEmpty()) return;
      try {
        if (!framePorts().equals(pendingPhase))
          throw new PolicyRefusal(
              "preview.frame_branches", "A grouped branch changed or ended before installation");
        for (var port : pendingPhase.values()) if (!port.queue.ready()) return;
        for (var port : pendingPhase.values()) port.queue.install();
        installedPhase = admittedPhase;
        installedMembers.clear();
        for (var port : pendingPhase.values()) {
          installedMembers.put(port, port.state().installed());
          port.ungroup(this);
        }
        pendingPhase = Map.of();
      } catch (PolicyRefusal refused) {
        batchReport = refused.report();
        discardPhase();
      }
    }

    private void settlePresentation() {
      var ports = framePorts();
      for (var port : ports.values()) port.coordinate(this);
      installedMembers.keySet().retainAll(ports.values());
      var baseline = ports.get(branches.getFirst().key());
      if (baseline != null && !installedMembers.containsKey(baseline)) {
        // Keep replacement A independently useful; old B is not silently synchronized to A's
        // initial pose.
        installedMembers.clear();
        installedMembers.put(baseline, baseline.state().installed());
        if (baseline.state().installed() == 0)
          for (var port : ports.values())
            if (port.state().installed() == 0) installedMembers.put(port, 0L);
      } else if (baseline != null && admittedPhase < 0 && baseline.state().installed() == 0) {
        for (var port : ports.values())
          if (port.state().installed() == 0) installedMembers.put(port, 0L);
      }
      for (int i = 0; i < controllers.size(); i++) {
        var view = controllers.get(i).view;
        if (view == null) continue;
        var port = ports.get(branches.get(i).key());
        view.presentationAllowed(
            port == null || Objects.equals(installedMembers.get(port), port.state().installed()));
      }
    }

    private void discardPhase() {
      for (var port : pendingPhase.values()) {
        port.queue.discardPending();
        port.ungroup(this);
      }
      pendingPhase = Map.of();
    }

    private PreviewCompositionState observe() {
      var values = new ArrayList<PreviewCompositionState.Branch>();
      for (int i = 0; i < branches.size(); i++) {
        var declaration = branches.get(i);
        var controller = controllers.get(i);
        try {
          var denied = controller.state().disclosure().refusal();
          if (denied.isPresent()) throw denied.orElseThrow();
          var preparation = controller.state().snapshot().value();
          var view = controller.view;
          values.add(
              new PreviewCompositionState.Branch(
                  declaration.key(),
                  declaration.role(),
                  declaration.title().getString(),
                  preparation,
                  closed
                      ? PreviewCompositionState.Visibility.CLOSED
                      : candidateHidden && declaration.role() == PreviewBranch.Role.CANDIDATE
                          ? PreviewCompositionState.Visibility.EQUAL_HIDDEN
                          : preparation.host() == ClientGraphicHost.State.READY
                              ? (view != null
                                      && view.frames().isPresent()
                                      && !Objects.equals(
                                          installedMembers.get(view.frames().orElseThrow()),
                                          view.frames().orElseThrow().state().installed())
                                  ? PreviewCompositionState.Visibility.WAITING_PHASE
                                  : PreviewCompositionState.Visibility.DRAWABLE)
                              : PreviewCompositionState.Visibility.NO_CURRENT_RESULT,
                  view == null ? Optional.empty() : view.displayedStamp(),
                  view == null ? List.of() : view.facts()));
        } catch (PolicyRefusal unavailable) {
          values.add(
              new PreviewCompositionState.Branch(
                  declaration.key(),
                  declaration.role(),
                  "",
                  new State(
                      Phase.UNAVAILABLE,
                      ClientGraphicHost.State.UNAVAILABLE,
                      false,
                      false,
                      unavailable.report(),
                      "",
                      GraphicSourceStamp.Kind.LOADED,
                      SubjectOutput.NONE,
                      false),
                  closed
                      ? PreviewCompositionState.Visibility.CLOSED
                      : PreviewCompositionState.Visibility.NO_CURRENT_RESULT,
                  Optional.empty(),
                  List.of()));
        }
      }
      return new PreviewCompositionState(
          values, admittedPhase, installedPhase, !pendingPhase.isEmpty(), batchReport, closed);
    }

    /** Declare once before mounting; geometry reflow retains the original branch leaves. */
    public ViewSpec content(PreviewPresentation presentation) {
      scope.requireCurrent();
      Objects.requireNonNull(presentation);
      var content = new ArrayList<ViewSpec>();
      if (presentation.sections().contains(PreviewPresentation.Section.SUBJECT_CONTROLS))
        content.add(subjectControls());
      content.add(panes("panes", presentation));
      if (presentation.sections().contains(PreviewPresentation.Section.CAMERA_ACTIONS))
        content.add(cameraControls());
      if (presentation.sections().contains(PreviewPresentation.Section.NAVIGATION_HELP))
        content.add(navigationHelp());
      return presentation.sections().contains(PreviewPresentation.Section.TITLE)
          ? Views.section("preview-composition", UiText.of(title), content)
          : Views.column("preview-composition", content);
    }

    /** Original subject content; mount here or in the complete content, never both. */
    public ViewSpec subjectControls() {
      scope.requireCurrent();
      return subjects.content();
    }

    /** Shared actions using the original baseline controller's guarded camera commands. */
    public ViewSpec cameraControls() {
      scope.requireCurrent();
      return controllers.getFirst().cameraControls();
    }

    /** Shared keyboard and pointer guidance; viewport narration remains independent. */
    public ViewSpec navigationHelp() {
      scope.requireCurrent();
      return controllers.getFirst().navigationHelp();
    }

    /** Pane-only embedding over the same original interests; do not mount a second copy. */
    public ViewSpec panes(String identity, PreviewPresentation presentation) {
      scope.requireCurrent();
      Objects.requireNonNull(presentation);
      var panes = new ArrayList<ViewSpec>();
      for (int i = 0; i < branches.size(); i++) {
        var branch = branches.get(i);
        var controller = controllers.get(i);
        ViewSpec viewport = Views.preview("viewport", controller, presentation);
        if (presentation.viewportHeight().isPresent())
          viewport =
              Views.viewport(
                  "viewport-height", presentation.viewportHeight().orElseThrow(), viewport);
        var content = new ArrayList<ViewSpec>();
        content.add(
            Views.text(
                "status",
                UiText.of(Component.empty()),
                UiText.from(controller.state(), PreviewController::message)));
        content.add(viewport);
        if (presentation.sections().contains(PreviewPresentation.Section.PREPARATION_ACTIONS))
          content.add(controller.preparationActions());
        var pane =
            presentation.sections().contains(PreviewPresentation.Section.TITLE)
                ? Views.section(branch.key(), UiText.of(branch.title()), content)
                : Views.column(branch.key(), content);
        panes.add(
            branch.role() == PreviewBranch.Role.CANDIDATE
                ? Views.show(
                    branch.key() + "-visibility",
                    candidateShown,
                    ignored -> pane,
                    ignored -> Views.column("equal", List.of()))
                : pane);
      }
      return presentation.layout() == PreviewPresentation.PaneLayout.STACKED
          ? Views.column(identity, panes)
          : Views.browser(identity, 8, 16, panes);
    }

    public void close() {
      design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
      if (closed) return;
      closed = true;
      discardPhase();
      Throwable failure = null;
      for (var controller : controllers)
        try {
          controller.close();
        } catch (RuntimeException | Error failed) {
          if (failure == null) failure = failed;
          else failure.addSuppressed(failed);
        }
      if (scope.isOpen())
        try {
          scope.close();
        } catch (RuntimeException | Error failed) {
          if (failure == null) failure = failed;
          else failure.addSuppressed(failed);
        }
      if (failure instanceof RuntimeException failed) throw failed;
      if (failure instanceof Error failed) throw failed;
    }
  }

  private final UiScope scope;
  private final ClientEditor<T> editor;
  private final ClientGraphicHost host;
  private final ClientGraphicProvider<T, S> provider;
  private final ClientLoadedGraphicProvider<S> loadedProvider;
  private final ClientGraphicSource<S> source;
  private boolean prepareOnEntry;
  private boolean entryDemand;
  private boolean commandEntry, compositionHidden, managedComposition;
  private PreviewDescription description;
  private PreviewDescription comparisonDescription;
  private Runnable afterUpdate = () -> {};
  private final SubjectForms.Form<S> subjects;
  private final Component title;
  private final Automatic automatic;
  private final LongSupplier clock;
  private final UiReadKey<State> statusKey;
  private final UiRead<State> status;
  private UiObservation<State> cached;
  private UiDisclosure statusDisclosure = UiDisclosure.OPEN;
  private ReferenceAudition<T> disclosedAudition;
  private DraftRevision disclosedRevision;
  private ReferenceStamp disclosedResources;
  private boolean privateBasis;
  private long revision = 1, subjectRevision, deadline;
  private boolean mounted, activated, pending, ended, explicitRequired;
  private boolean cancelledPending, waitingInspection;
  private ClientGraphicHost.View<T, S> view;
  private ClientGraphicHost.Attempt attempt;
  private ReferenceAudition<T> audition;
  private boolean auditionRequested;
  private ReferencePicker<T, ?> picker;
  private PickerRole<T> role;
  private Component roleTitle;
  private long inspectionGesture;
  private List<ReferencePicker<T, ?>> draftSelections = List.of();
  private final Map<ReferencePicker<T, ?>, UUID> observedSelections = new IdentityHashMap<>();
  private PreviewInputStamp input;
  private ReferenceStamp resources;
  private SubjectPresentation observedSubject;
  private SubjectPreviewInput<S> requestedSubject;
  private GraphicCamera camera;
  private ValidationReport failure = ValidationReport.VALID;
  private Component basisDescription = currentDraft();
  private String basisLabel = basisDescription.getString();
  private Slot slot;

  public static <T, S> PreviewController<T, S> open(
      UiScope parent,
      ClientEditor<T> editor,
      ClientGraphicHost host,
      ClientGraphicProvider<T, S> provider,
      SubjectForms.Form<S> subjects,
      Component title,
      Automatic automatic) {
    return new PreviewController<>(
        parent, editor, host, provider, subjects, title, automatic, System::nanoTime);
  }

  private PreviewController(
      UiScope parent,
      ClientEditor<T> editor,
      ClientGraphicHost host,
      ClientGraphicProvider<T, S> provider,
      SubjectForms.Form<S> subjects,
      Component title,
      Automatic automatic,
      LongSupplier clock) {
    this(
        parent,
        Objects.requireNonNull(editor),
        host,
        Objects.requireNonNull(provider),
        null,
        subjects,
        title,
        automatic,
        clock);
  }

  static <S> PreviewController<Void, S> loaded(
      UiScope parent,
      ClientGraphicHost host,
      ClientLoadedGraphicProvider<S> provider,
      SubjectForms.Form<S> subjects,
      Component title,
      Automatic automatic) {
    return new PreviewController<>(
        parent,
        null,
        host,
        null,
        Objects.requireNonNull(provider),
        subjects,
        title,
        automatic,
        System::nanoTime);
  }

  private PreviewController(
      UiScope parent,
      ClientEditor<T> editor,
      ClientGraphicHost host,
      ClientGraphicProvider<T, S> provider,
      ClientLoadedGraphicProvider<S> loadedProvider,
      SubjectForms.Form<S> subjects,
      Component title,
      Automatic automatic,
      LongSupplier clock) {
    this.editor = editor;
    this.host = Objects.requireNonNull(host);
    this.provider = provider;
    this.loadedProvider = loadedProvider;
    this.source = provider == null ? Objects.requireNonNull(loadedProvider) : provider;
    if (editor == null) {
      basisDescription =
          Component.translatableWithFallback("reform.ui.preview_loaded", "Applied resources");
      basisLabel = basisDescription.getString();
    }
    this.subjects = Objects.requireNonNull(subjects);
    this.title = ClientReferenceTask.caption(title, 1024, false);
    this.automatic = Objects.requireNonNull(automatic);
    this.clock = clock;
    if (source.subjectType() != subjects.type())
      throw new IllegalArgumentException("Use the provider's exact subject type");
    scope = parent.child();
    try {
      scope.onRetire(this::close);
      scope.project(List.of(subjects.value()), () -> subjects.value().snapshot());
      statusKey =
          new UiReadKey<>(
              DocumentId.parse("reform:preview_status"),
              SnapshotPolicy.immutable(),
              SnapshotContext.Limits.CONFIGURATION,
              32768,
              value ->
                  128L
                      + 2L * value.basisLabel().length()
                      + value.report().issues().stream()
                          .mapToLong(issue -> 64L + 2L * issue.toString().length())
                          .sum());
      cached =
          new UiObservation.Available<>(
              statusKey.capture(
                  new State(
                      Phase.HIDDEN,
                      ClientGraphicHost.State.IDLE,
                      false,
                      false,
                      ValidationReport.VALID,
                      basisLabel,
                      editor == null
                          ? GraphicSourceStamp.Kind.LOADED
                          : GraphicSourceStamp.Kind.DRAFT,
                      SubjectOutput.NONE,
                      false)),
              revision);
      status =
          scope.observe(
              statusKey,
              new UiRead<>() {
                public UiObservation<State> snapshot() {
                  return cached;
                }

                public UiDisclosure disclosure() {
                  return statusDisclosure;
                }
              });
    } catch (RuntimeException | Error failed) {
      scope.close();
      throw failed;
    }
  }

  /** Same original controller, subject, and slot under the declared presentation. */
  public ViewSpec content(PreviewPresentation presentation) {
    require();
    Objects.requireNonNull(presentation);
    ViewSpec viewport = Views.preview("viewport", this, presentation);
    if (presentation.viewportHeight().isPresent())
      viewport =
          Views.viewport("viewport-height", presentation.viewportHeight().orElseThrow(), viewport);
    if (presentation.viewportHeight().isPresent())
      viewport =
          Views.column(
              "sized-viewport",
              List.of(
                  viewport,
                  Views.text(
                      "image-policy",
                      UiText.of(Component.empty()),
                      UiText.of(
                          Component.translatableWithFallback(
                              "reform.ui.preview_image_policy",
                              "The preview may use a smaller draw area to stay within its image allowance.")))));
    var content = new ArrayList<ViewSpec>();
    if (presentation.sections().contains(PreviewPresentation.Section.SUBJECT_CONTROLS))
      content.add(subjectControls());
    content.add(
        Views.text(
            "preview-basis",
            UiText.of(Component.empty()),
            UiText.from(status, value -> Component.literal(value.basisLabel()))));
    content.add(
        Views.text(
            "preview-status",
            UiText.of(Component.empty()),
            UiText.from(status, PreviewController::message)));
    content.add(viewport);
    if (presentation.sections().contains(PreviewPresentation.Section.PREPARATION_ACTIONS))
      content.add(preparationActions());
    if (presentation.sections().contains(PreviewPresentation.Section.NAVIGATION_HELP))
      content.add(navigationHelp());
    if (presentation.sections().contains(PreviewPresentation.Section.CAMERA_ACTIONS))
      content.add(cameraControls());
    return presentation.sections().contains(PreviewPresentation.Section.TITLE)
        ? Views.section("preview", UiText.of(title), content)
        : Views.column("preview", content);
  }

  /** Original subject content; declare once in the mounted tree. */
  public ViewSpec subjectControls() {
    require();
    return subjects.content();
  }

  /** Original guarded Prepare/Cancel commands, independent of their visual placement. */
  private ViewSpec preparationActions() {
    return Views.actions(
        "preparation",
        List.of(
            Views.action("prepare", text("Prepare preview"), text(""), prepare()),
            Views.action("cancel", text("Cancel preparation"), text(""), cancel())));
  }

  /** Shared guidance content; omitting it does not remove the viewport's keyboard behavior. */
  public ViewSpec navigationHelp() {
    require();
    return Views.text(
        "navigation-help",
        UiText.of(Component.empty()),
        UiText.of(ClientGraphicHost.navigationHelp()));
  }

  /** Original guarded camera commands; ready, source, and retirement checks remain in force. */
  public ViewSpec cameraControls() {
    require();
    return Views.actions(
        "camera",
        List.of(
            Views.action("left", text("Rotate left"), text(""), camera(v -> v.orbit(-15, 0))),
            Views.action("right", text("Rotate right"), text(""), camera(v -> v.orbit(15, 0))),
            Views.action("zoom-in", text("Zoom in"), text(""), camera(v -> v.zoomAt(1.2, 0, 0))),
            Views.action(
                "zoom-out", text("Zoom out"), text(""), camera(v -> v.zoomAt(1 / 1.2, 0, 0))),
            Views.action(
                "frame",
                text("Frame subject"),
                text("Center and fit the subject, keeping the current viewing angle."),
                camera(ClientGraphicHost.View::frame)),
            Views.action(
                "reset",
                text("Reset view"),
                text("Restore the camera supplied with this preview."),
                camera(ClientGraphicHost.View::resetCamera))));
  }

  /**
   * Declare cached semantic text before mounting; no widget borrowing or preparation is involved.
   */
  public void description(PreviewDescription description) {
    require();
    if (slot != null)
      throw new IllegalStateException("Declare preview description before attachment");
    this.description = Objects.requireNonNull(description);
    scope.project(description.text().dependencies(), () -> null);
  }

  private void describe() {
    if (view == null) return;
    describe(description, view::description);
    describe(comparisonDescription, view::comparisonDescription);
  }

  private void describe(
      PreviewDescription description,
      java.util.function.BiConsumer<Component, UiDisclosure> publish) {
    if (description == null) return;
    var text = description.text();
    var disclosure = scope.captureDisclosure(text.dependencies());
    try {
      if (disclosure.allowed())
        publish.accept(scope.project(text.dependencies(), text::resolve), disclosure);
      else publish.accept(Component.empty(), disclosure);
    } catch (RuntimeException failed) {
      publish.accept(
          Component.translatableWithFallback(
              "reform.preview.description_unavailable", "Preview description unavailable."),
          UiDisclosure.OPEN);
    }
  }

  public UiRead<State> state() {
    return status;
  }

  public Optional<ClientGraphicHost.Attempt> attempt() {
    require();
    return Optional.ofNullable(attempt);
  }

  public Component title() {
    return title.copy();
  }

  public Slot attach(PreviewPresentation presentation) {
    require();
    if (slot != null)
      throw new PolicyRefusal("preview.duplicate_attachment", "Mount this preview only once.");
    return slot = new Slot(presentation);
  }

  /**
   * Follow this picker's resolved inspection for one explicit role. Construction/admission and
   * search remain the picker's responsibility; no source, writer, or second scheduler is made. A
   * role switch while visible is a deliberate audition gesture. Return alone never prepares.
   */
  public UiActionResult follow(
      ReferencePicker<T, ?> requested, PickerRole<T> requestedRole, Component requestedRoleTitle) {
    require();
    Objects.requireNonNull(requested);
    if (!requested.roles().contains(Objects.requireNonNull(requestedRole)))
      throw new IllegalArgumentException("Use one of the picker's declared roles");
    if (provider == null || provider.inputs() != ClientGraphicProvider.Inputs.DRAFT_AND_AUDITION)
      return refused("preview.audition_unsupported", "This provider supports draft previews only.");
    // Verify the shared presentation root without admitting a source or borrowing a native widget.
    scope.project(List.of(requested.state()), () -> requested.state().snapshot());
    var caption = ClientReferenceTask.caption(requestedRoleTitle, 128, false);
    draftSelections = List.of();
    observedSelections.clear();
    picker = requested;
    role = requestedRole;
    roleTitle = caption;
    auditionRequested = true;
    waitingInspection = false;
    audition = null;
    basisDescription = auditionUnavailable();
    privateBasis = false;
    pending = false;
    cancelledPending = false;
    if (view != null) view.invalidate();
    try {
      if (mounted) followInspection(true);
      publish();
      return new UiActionResult.Applied();
    } catch (PolicyRefusal refused) {
      return refuse(refused);
    }
  }

  /**
   * Declare shared picker edit results that activate this complete DRAFT preview. Binding itself
   * performs no admission, edit, or preparation. Sources may be collapsed/unadmitted; only a fresh
   * actual accepted edit at the current complete revision activates the existing demand lane.
   */
  public void activateAfterSelection(List<? extends ReferencePicker<T, ?>> selections) {
    require();
    if (auditionRequested)
      throw new IllegalStateException("Return to the draft before binding draft selections");
    if (selections.size() > 16)
      throw new IllegalArgumentException("Declare at most 16 selection controllers");
    var identities =
        Collections.newSetFromMap(new IdentityHashMap<ReferencePicker<T, ?>, Boolean>());
    for (var selection : selections) {
      Objects.requireNonNull(selection);
      if (!identities.add(selection))
        throw new IllegalArgumentException("Bind each actual selection controller once");
      scope.project(List.of(selection.state()), () -> selection.state().snapshot());
    }
    draftSelections = List.copyOf(selections);
    selectionBaseline();
  }

  private void selectionBaseline() {
    observedSelections.clear();
    for (var selection : draftSelections) {
      if (!selection.scope().isOpen()) continue;
      var state = selection.state().snapshot();
      observedSelections.put(
          selection,
          state instanceof UiObservation.Available<PickerState>
              ? state.value().accepted().map(PickerState.Accepted::operation).orElse(null)
              : null);
    }
  }

  private void pollSelections() {
    for (var selection : draftSelections) {
      if (!selection.scope().isOpen()) {
        observedSelections.remove(selection);
        continue;
      }
      var observed = selection.state().snapshot();
      if (!(observed instanceof UiObservation.Available<PickerState>)) continue;
      var state = observed.value();
      if (state.source() != PickerState.Source.READY || state.accepted().isEmpty()) continue;
      var accepted = state.accepted().orElseThrow();
      if (accepted.operation().equals(observedSelections.get(selection))) continue;
      observedSelections.put(selection, accepted.operation());
      if (state.stamp().filter(accepted.source()::equals).isPresent()
          && accepted.after().matches(editor.view().snapshot().orElseThrow())
          && automaticUpdates()
          && !explicitRequired) schedule();
    }
  }

  /** Pin an actual resolved audition; this never stages the inspected profile. */
  public UiActionResult audition(ReferenceAudition<T> requested, Component description) {
    require();
    if (!mounted) return refused("preview.hidden", "Open this preview before changing its basis.");
    if (provider == null || provider.inputs() != ClientGraphicProvider.Inputs.DRAFT_AND_AUDITION)
      return refused("preview.audition_unsupported", "This provider supports draft previews only.");
    try {
      requested.requireCurrent(
          editor.actions(), DraftRevision.of(editor.view().snapshot().orElseThrow()));
      draftSelections = List.of();
      observedSelections.clear();
      picker = null;
      auditionRequested = true;
      waitingInspection = false;
      audition = Objects.requireNonNull(requested);
      basisDescription = ClientReferenceTask.caption(description, 1024, false);
      privateBasis = true;
      cancelledPending = false;
      if (automaticUpdates() && !explicitRequired) schedule();
      else if (view != null) view.invalidate();
      return new UiActionResult.Applied();
    } catch (PolicyRefusal refused) {
      return refuse(refused);
    }
  }

  /**
   * Deliberately return to complete staged draft input; no silent fallback from a stale audition.
   */
  public UiActionResult draft() {
    require();
    picker = null;
    auditionRequested = false;
    waitingInspection = false;
    cancelledPending = false;
    audition = null;
    basisDescription = currentDraft();
    privateBasis = false;
    if (mounted && automaticUpdates() && !explicitRequired) schedule();
    else if (view != null) view.invalidate();
    return new UiActionResult.Applied();
  }

  public UiCommand<Void> prepare() {
    return command(
        () ->
            !mounted && (slot == null || slot.closed)
                ? UiAvailability.blocked("preview.hidden", "Open this preview before preparing it.")
                : waitingInspection
                    ? UiAvailability.blocked(
                        "preview.reference_pending", "Wait for the profile inspection to finish.")
                    : UiAvailability.READY,
        () -> {
          pending = false;
          cancelledPending = false;
          explicitRequired = false;
          if (picker != null && !followInspection(false)) {
            publish();
            return waitingInspection
                ? refused("preview.reference_pending", "Wait for the profile inspection to finish.")
                : new UiActionResult.Refused(failure, Optional.empty());
          }
          if (!mounted) {
            commandEntry = true;
            explicitRequired = false;
            try {
              update();
            } finally {
              commandEntry = false;
            }
          }
          request();
          return new UiActionResult.Applied();
        });
  }

  public UiCommand<Void> cancel() {
    return command(
        () ->
            status.snapshot().value().cancelable()
                ? UiAvailability.READY
                : UiAvailability.blocked(
                    "preview.not_cancelable", "No cancelable preparation is active."),
        () -> {
          cancelledPending = pending;
          pending = false;
          activated = false;
          entryDemand = false;
          if (view != null) view.cancel();
          publish();
          return new UiActionResult.Applied();
        });
  }

  private UiCommand<Void> camera(Consumer<ClientGraphicHost.View<T, S>> change) {
    return command(
        () ->
            view != null && status.snapshot().value().host() == ClientGraphicHost.State.READY
                ? UiAvailability.READY
                : UiAvailability.blocked("preview.not_ready", "Prepare a preview first."),
        () -> {
          change.accept(view);
          camera = view.camera();
          return new UiActionResult.Applied();
        });
  }

  private UiCommand<Void> command(
      java.util.function.Supplier<UiAvailability> availability,
      java.util.function.Supplier<UiActionResult> invoke) {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return List.of(status);
      }

      public UiAvailability availability() {
        require();
        return availability.get();
      }

      public UiActionResult invoke(Void ignored) {
        require();
        var ready = availability();
        if (!ready.available()) return new UiActionResult.Refused(ready.report(), Optional.empty());
        try {
          return invoke.get();
        } catch (PolicyRefusal refused) {
          return refuse(refused);
        }
      }
    };
  }

  private void update() {
    require();
    try {
      var denied = statusDisclosure.refusal();
      if (denied.isPresent()) {
        var code = denied.orElseThrow().report().issues().getFirst().code();
        boolean selectedNew =
            privateBasis
                && picker != null
                && code.equals("reference.selection_stale")
                && picker.inspectionGestures().snapshot().value() != inspectionGesture;
        boolean edited =
            privateBasis
                && code.equals("preview.stale")
                && input != null
                && !input.equals(currentInput());
        // A fresh cached resource identity invalidates the old publication, but remains an
        // ordinary generation transition. Actual READ denial still requires explicit recovery.
        boolean resourcesChanged =
            code.equals("preview.resources_stale")
                && !Objects.equals(disclosedResources, source.resourceStamp());
        if (!selectedNew && !edited && !resourcesChanged) {
          refuse(denied.orElseThrow());
          return;
        }
      }
      boolean entering = !mounted;
      if (entering && explicitRequired && !commandEntry) {
        publish();
        afterUpdate.run();
        return;
      }
      if (entering) {
        view = host.openSource(editor, provider, loadedProvider);
        if (managedComposition) view.presentationAllowed(false);
        if (camera != null) view.camera(camera);
        mounted = true;
        // Physical attachment can succeed before native input is accepted. Keep the declared
        // first-entry demand until a request is actually admitted, not just until the next tick.
        entryDemand = prepareOnEntry;
        waitingInspection = false;
        activated = false;
        pending = false;
        cancelledPending = false;
        failure = ValidationReport.VALID;
        subjectRevision = subjects.value().snapshot().revision();
        observedSubject = subjects.presentation().snapshot().value();
        requestedSubject = null;
        input = currentInput();
        resources = source.resourceStamp();
        if (picker != null) inspectionGesture = picker.inspectionGestures().snapshot().value();
        selectionBaseline();
      }
      view.refreshCurrentness();
      var nextResources = source.resourceStamp();
      if (!Objects.equals(resources, nextResources)) {
        resources = nextResources;
        entryDemand = false;
        pending = false;
        activated = false;
        cancelledPending = false;
        explicitRequired = true;
        if (editor == null && prepareOnEntry) {
          explicitRequired = false;
          schedule();
        }
      }
      var next = currentInput();
      if (!Objects.equals(input, next)) cancelledPending = false;
      if (!entering) pollSelections();
      if (picker != null && !followInspection(false)) {
        publish();
        return;
      }
      if (audition != null) audition.requireCurrent(editor.actions(), next.draft());
      var subject = subjects.value().snapshot();
      var presentation = subjects.presentation().snapshot().value();
      if (automatic == Automatic.SUBJECT_PROPOSALS) {
        if (!Objects.equals(observedSubject, presentation)) {
          cancelledPending = false;
          // Exact confirmed release may promote the existing immutable request. Draft/resources
          // still pass through the host's original currentness checks; equality is not authority.
          boolean retained =
              requestedSubject != null && requestedSubject.current() && view.hasCurrentRequest();
          if (!retained) {
            if (activated && !explicitRequired) schedule();
            else view.invalidate();
          }
        }
        if (!Objects.equals(input, next) && activated && !explicitRequired) schedule();
      } else if (subject.revision() != subjectRevision) {
        cancelledPending = false;
        if (automaticUpdates() && !explicitRequired) schedule();
        else view.invalidate();
      } else if (!Objects.equals(input, next)
          && activated
          && automaticUpdates()
          && !explicitRequired) schedule();
      subjectRevision = subject.revision();
      observedSubject = presentation;
      input = next;
      if (pending && clock.getAsLong() - deadline >= 0) {
        pending = false;
        request();
      }
      if (entryDemand && !pending && !explicitRequired && !commandEntry) request();
      publish();
      afterUpdate.run();
      describe();
    } catch (PolicyRefusal refused) {
      refuse(refused);
      afterUpdate.run();
      describe();
    }
  }

  private boolean followInspection(boolean roleGesture) {
    waitingInspection = false;
    long nextGesture = picker.inspectionGestures().snapshot().value();
    var value = picker.state().snapshot().value();
    if (value.source() != PickerState.Source.READY
        && value.source() != PickerState.Source.UNADMITTED
        && value.source() != PickerState.Source.SUSPENDED)
      throw new PolicyRefusal(
          "preview.reference_unavailable",
          "Refresh the available profiles before preparing again.");
    var inspected = value.inspection();
    if (value.source() == PickerState.Source.READY
        && (value.inspecting() == PickerState.Phase.RUNNING
            || value.inspecting() == PickerState.Phase.DRAINING)) {
      pending = false;
      waitingInspection = true;
      audition = null;
      basisDescription =
          Component.translatableWithFallback(
              "reform.ui.preview_inspection_pending", "Profile inspection pending");
      privateBasis = false;
      failure = ValidationReport.VALID;
      if (view != null) view.invalidate();
      return false;
    }
    if (value.source() != PickerState.Source.READY
        || value.inspecting() != PickerState.Phase.READY
        || inspected.filter(v -> v.status() == ReferenceResolution.Status.RESOLVED).isEmpty()) {
      pending = false;
      audition = null;
      basisDescription = auditionUnavailable();
      privateBasis = false;
      failure =
          new PolicyRefusal(
                  "preview.reference_unresolved", "Inspect a resolved profile before preparing it.")
              .report();
      if (view != null) view.invalidate();
      return false;
    }
    var next = picker.audition(role);
    next.requireCurrent(editor.actions(), DraftRevision.of(editor.view().snapshot().orElseThrow()));
    boolean changed = !next.sameSelection(audition);
    audition = next;
    privateBasis = true;
    var choice = inspected.orElseThrow();
    basisDescription =
        Component.translatableWithFallback(
            "reform.ui.preview_trying_profile",
            "Trying %s for %s",
            choice.title().orElse(choice.key()),
            roleTitle);
    if (changed) {
      cancelledPending = false;
      failure = ValidationReport.VALID;
      if ((roleGesture || nextGesture != inspectionGesture)
          && automaticUpdates()
          && !explicitRequired) schedule();
      else if (view != null) view.invalidate();
    }
    inspectionGesture = nextGesture;
    return true;
  }

  private PreviewInputStamp currentInput() {
    if (editor == null) return null;
    return editor
        .presentation()
        .previewInputStamp(
            DraftRevision.of(
                editor
                    .view()
                    .snapshot()
                    .orElseThrow(
                        () ->
                            new PolicyRefusal(
                                "editor.unavailable",
                                "No current draft is available for this preview"))));
  }

  private boolean automaticUpdates() {
    return automatic == Automatic.ACCEPTED_CHANGES
        || automatic == Automatic.SUBJECT_PROPOSALS && activated;
  }

  private void schedule() {
    cancelledPending = false;
    waitingInspection = false;
    activated = true;
    pending = true;
    deadline = clock.getAsLong() + 120_000_000L;
    failure = ValidationReport.VALID;
    if (view != null) view.invalidate();
    publish();
  }

  private void request() {
    cancelledPending = false;
    waitingInspection = false;
    if (view == null)
      throw new PolicyRefusal("preview.hidden", "Open this preview before preparing it.");
    var captured =
        automatic == Automatic.SUBJECT_PROPOSALS
            ? SubjectPreviewInput.capture(scope, subjects)
            : null;
    var frozen = captured == null ? subjects.value().snapshot().value() : captured.subject();
    if (auditionRequested && audition == null)
      throw new PolicyRefusal(
          "preview.reference_unresolved", "Inspect a resolved profile before preparing it.");
    attempt =
        captured == null
            ? (auditionRequested ? view.request(frozen, audition) : view.request(frozen))
            : view.requestControlled(
                frozen, auditionRequested ? audition : null, captured::current);
    entryDemand = false;
    requestedSubject = captured;
    observedSubject = subjects.presentation().snapshot().value();
    activated = true;
    failure = ValidationReport.VALID;
    subjectRevision = subjects.value().snapshot().revision();
    input = currentInput();
    publish();
  }

  private UiActionResult refuse(PolicyRefusal refused) {
    cancelledPending = false;
    pending = false;
    failure = refused.report();
    waitingInspection = false;
    if (failure.issues().stream().anyMatch(issue -> !issue.code().startsWith("preview.input_"))) {
      activated = false;
      explicitRequired = true;
      entryDemand = false;
    }
    if (auditionRequested) basisDescription = auditionUnavailable();
    privateBasis = false;
    if (view != null) {
      view.refreshCurrentness();
      view.invalidate();
    }
    publish();
    return new UiActionResult.Refused(failure, Optional.of(refused));
  }

  private void hide() {
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    mounted = false;
    entryDemand = false;
    pending = false;
    waitingInspection = false;
    activated = false;
    cancelledPending = false;
    if (view != null) {
      view.cancelNavigation();
      if (view.cameraEdited()) camera = view.camera();
      view.close();
      view = null;
    }
    attempt = null;
    requestedSubject = null;
    observedSubject = null;
    if (!ended) publish();
  }

  private void publish() {
    // Descendant attachments retire before this controller. Their cleanup must still release the
    // view after its editor/scope ends, but it cannot publish through that closed owner's actions.
    if (ended || !scope.isOpen() || editor != null && !editor.isOpen()) return;
    basisLabel = basisDescription.getString();
    var hostState = view == null ? ClientGraphicHost.State.IDLE : view.snapshot().state();
    var report = failure.valid() && view != null ? view.snapshot().report() : failure;
    var phase =
        ended
            ? Phase.CLOSED
            : !mounted
                ? Phase.HIDDEN
                : !failure.valid()
                    ? Phase.REFUSED
                    : waitingInspection
                        ? Phase.WAITING_INSPECTION
                        : pending ? Phase.DEBOUNCING : Phase.valueOf(hostState.name());
    // Debounce cancellation has no invented host operation. Retain its task acknowledgement,
    // while any actual unfinished attempt still reports draining and keeps its reservations.
    if (cancelledPending && (phase == Phase.IDLE || phase == Phase.STALE))
      phase = attempt != null && !attempt.completion.isDone() ? Phase.CANCELLING : Phase.CANCELLED;
    // An accepted automatic update already replaces this stale host input. Its old instruction to
    // prepare again is no longer actionable; retain every other diagnostic and the host's report.
    if (phase == Phase.DEBOUNCING || phase == Phase.WAITING_INSPECTION)
      report =
          new ValidationReport(
              report.issues().stream()
                  .filter(issue -> !issue.code().equals("preview.stale"))
                  .toList(),
              report.complete());
    boolean cancelable =
        pending
            || hostState == ClientGraphicHost.State.QUEUED
            || hostState == ClientGraphicHost.State.PREPARING;
    var next =
        new State(
            phase,
            hostState,
            pending,
            mounted && cancelable,
            report,
            basisLabel,
            editor == null
                ? GraphicSourceStamp.Kind.LOADED
                : auditionRequested
                    ? GraphicSourceStamp.Kind.AUDITION
                    : GraphicSourceStamp.Kind.DRAFT,
            hostState == ClientGraphicHost.State.READY && requestedSubject != null
                ? (subjects.presentation().snapshot().value().control().isPresent()
                    ? SubjectOutput.PROPOSAL
                    : SubjectOutput.ACCEPTED)
                : SubjectOutput.NONE,
            automatic == Automatic.SUBJECT_PROPOSALS
                && subjects.presentation().snapshot().value().control().isPresent());
    var selected = privateBasis ? audition : null;
    var expected =
        selected == null ? null : DraftRevision.of(editor.view().snapshot().orElseThrow());
    ReferenceStamp observedResources;
    PolicyRefusal resourceRefusal;
    try {
      observedResources = Objects.requireNonNull(source.resourceStamp());
      resourceRefusal = null;
    } catch (PolicyRefusal refused) {
      observedResources = null;
      resourceRefusal = refused;
    }
    var expectedResources = observedResources;
    var deniedResources = resourceRefusal;
    boolean sameBasis =
        selected == null
            ? disclosedAudition == null
            : selected.sameSelection(disclosedAudition)
                && Objects.equals(expected, disclosedRevision);
    boolean readmitted =
        selected == null
            && !statusDisclosure.allowed()
            && deniedResources == null
            && (editor == null || editor.actions().mayInspect());
    if (!next.equals(cached.value())
        || !sameBasis
        || !Objects.equals(expectedResources, disclosedResources)
        || readmitted) {
      statusDisclosure =
          UiDisclosure.capture(
              () -> {
                if (editor != null) {
                  var actual = editor.actions();
                  actual.requireInspection();
                  if (selected != null) selected.requireCurrent(actual, expected);
                }
                if (deniedResources != null) throw deniedResources;
                if (!expectedResources.equals(source.resourceStamp()))
                  throw new PolicyRefusal(
                      "preview.resources_stale", "The preview resources have changed.");
              });
      disclosedAudition = selected;
      disclosedRevision = expected;
      disclosedResources = expectedResources;
      cached = new UiObservation.Available<>(statusKey.capture(next), ++revision);
    }
  }

  private void require() {
    scope.requireCurrent();
    if (ended) throw new PolicyRefusal("preview.closed", "This preview has ended.");
  }

  public void close() {
    design.inherent.reform.minecraft.internal.ClientSettingsRuntime.requireClientThread();
    if (ended) return;
    ended = true;
    hide();
    waitingInspection = false;
    if (scope.isOpen()) scope.close();
  }

  private static UiActionResult refused(String code, String fallback) {
    return new UiActionResult.Refused(new PolicyRefusal(code, fallback).report(), Optional.empty());
  }

  private static Component auditionUnavailable() {
    return Component.translatableWithFallback(
        "reform.ui.preview_audition_unavailable", "Profile audition unavailable");
  }

  private static Component currentDraft() {
    return Component.translatableWithFallback("reform.ui.preview_current_draft", "Current draft");
  }

  private static UiText text(String value) {
    return UiText.of(
        value.isEmpty()
            ? Component.empty()
            : Component.translatableWithFallback(
                "reform.ui." + value.toLowerCase(Locale.ROOT).replace(' ', '_'), value));
  }

  private boolean presentationPending() {
    return !ended && (pending || waitingInspection);
  }

  private static Component message(State state) {
    if (state.report().issues().isEmpty()
        && switch (state.phase()) {
          case IDLE, READY, DEBOUNCING, WAITING_INSPECTION, QUEUED, PREPARING -> true;
          case STALE -> state.pending();
          default -> false;
        }) return Component.empty();
    String caption =
        switch (state.phase()) {
          case HIDDEN -> "Preview is hidden.";
          case IDLE -> "Prepare a preview to see this subject.";
          case DEBOUNCING -> "Preview update pending…";
          case WAITING_INSPECTION -> "Waiting for profile inspection…";
          case QUEUED -> "Preview preparation queued…";
          case PREPARING -> "Preparing preview…";
          case CANCELLING -> "Waiting for preparation to stop…";
          case READY ->
              state.subjectOutput() == SubjectOutput.PROPOSAL
                  ? "Drag proposal preview ready."
                  : "Preview ready.";
          case STALE -> "The preview changed. Prepare it again.";
          case UNAVAILABLE -> "Preview unavailable.";
          case REFUSED -> "Preview preparation refused.";
          case FAILED -> "Preview preparation failed.";
          case CANCELLED -> "Preview preparation cancelled.";
          case CLOSED -> "Preview closed.";
        };
    var result =
        Component.translatableWithFallback(
            "reform.ui.preview_"
                + state.phase().name().toLowerCase(Locale.ROOT)
                + (state.phase() == Phase.READY && state.subjectOutput() == SubjectOutput.PROPOSAL
                    ? "_proposal"
                    : ""),
            caption);
    for (var issue : state.report().issues()) result.append("\n").append(issue.fallback());
    return result;
  }
}
