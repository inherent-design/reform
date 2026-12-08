package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.DisclosureParts;
import design.inherent.reform.minecraft.client.ui.TextInputParts;
import design.inherent.reform.minecraft.client.ui.UiComponent;
import design.inherent.reform.minecraft.client.ui.UiDisclosureFailure;
import design.inherent.reform.minecraft.client.ui.UiReadingContent;
import design.inherent.reform.minecraft.client.ui.UiRowFailure;
import design.inherent.reform.minecraft.client.ui.UiViewFailure;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.FormTokens;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiAsyncState;
import design.inherent.reform.presentation.ui.UiAvailability;
import design.inherent.reform.presentation.ui.UiBindings;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiDisclosure;
import design.inherent.reform.presentation.ui.UiEvaluationFailure;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiLocal;
import design.inherent.reform.presentation.ui.UiProjectionAttempt;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.presentation.ui.UiTextBuffer;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** One mounted declaration/state tree, shared by framework and caller-owned native hosts. */
final class MountedUiTree implements AutoCloseable {
  private static final class ReadUnavailable extends RuntimeException {
    private static final long serialVersionUID = 1L;
    final transient design.inherent.reform.presentation.ui.UiObservation.Unavailable<?> observation;
    final transient UiEvaluationFailure evaluationFailure;
    // The actual missing source owns its report and cause, even below public wrappers.
    // Projection contexts may only strengthen this captured, bounded admission.
    transient UiDisclosure disclosure;

    ReadUnavailable(
        design.inherent.reform.presentation.ui.UiObservation.Unavailable<?> observation,
        UiEvaluationFailure evaluationFailure,
        UiDisclosure disclosure) {
      super("An admitted presentation input is unavailable", observation.cause().orElse(null));
      this.observation = observation;
      this.evaluationFailure = evaluationFailure;
      this.disclosure = Objects.requireNonNull(disclosure);
    }

    @java.io.Serial
    private void writeObject(java.io.ObjectOutputStream stream)
        throws java.io.NotSerializableException {
      throw new java.io.NotSerializableException(
          "Use bounded diagnostic reports, not Java exception transport");
    }

    @java.io.Serial
    private void readObject(java.io.ObjectInputStream stream)
        throws java.io.NotSerializableException {
      throw new java.io.NotSerializableException(
          "A local presentation observation cannot be deserialized");
    }
  }

  enum Kind {
    TEXT,
    ACTION,
    DISCLOSURE,
    CHOICE_LIST,
    SEGMENTED_CHOICE,
    QUERY_INPUT,
    TEXT_INPUT,
    TOGGLE,
    SCALAR_SLIDER,
    TIME_LANE,
    TIME_TRANSPORT,
    PREVIEW,
    COMPLETION,
    SURFACE,
    FIELD,
    LAYOUT_ROW,
    LAYOUT_GRID,
    LAYOUT_FRAME,
    LAYOUT_PADDING,
    LAYOUT_BACKGROUND,
    LAYOUT_CLIP,
    LAYOUT_ANCHOR,
    LAYOUT_CELL,
    LAYOUT_END,
    OPEN,
    CLOSE
  }

  record Row(
      Node node,
      Kind kind,
      Component label,
      Component body,
      UiAvailability availability,
      Node flow,
      boolean sectionAfter,
      Object projection,
      UiDisclosure disclosure,
      Component narration) {
    Row(Node node, Kind kind, Component label, Component body, UiAvailability availability) {
      this(
          node,
          kind,
          label,
          body,
          availability,
          null,
          false,
          new Object(),
          UiDisclosure.OPEN,
          Component.empty());
    }

    Row withFlow(Node owner) {
      return new Row(
          node,
          kind,
          label,
          body,
          availability,
          owner,
          sectionAfter,
          projection,
          disclosure,
          narration);
    }

    Row endDisclosure() {
      return new Row(
          node, kind, label, body, availability, flow, true, projection, disclosure, narration);
    }

    Row blocked(UiAvailability unavailable) {
      return new Row(
          node,
          kind,
          label,
          body,
          unavailable,
          flow,
          sectionAfter,
          projection,
          disclosure,
          narration);
    }

    Row withDisclosure(UiDisclosure admission) {
      return new Row(
          node,
          kind,
          label,
          body,
          availability,
          flow,
          sectionAfter,
          projection,
          admission,
          narration);
    }

    Row withNarration(Component text) {
      return new Row(
          node, kind, label, body, availability, flow, sectionAfter, projection, disclosure, text);
    }

    Row disclosed(UiDisclosure inherited) {
      return withDisclosure(
          UiDisclosure.all(List.of(disclosure, inherited), node.scope.disclosureLimit()));
    }
  }

  private record Keyed<I>(String key, ViewStateKey.Snapshot<I> value) {}

  private record Vector<I>(long revision, List<Keyed<I>> items) {}

  private final class ForMount<I> {
    private final Node owner;
    private final ViewSpec.ForEach<I> spec;
    private final ViewStateKey<I> itemKey;
    private final ViewStateKey<Integer> indexKey;
    private LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private long revision = -1;
    private RuntimeException problem;
    private UiDisclosure problemDisclosure = UiDisclosure.OPEN;

    private final class Entry {
      final UiScope scope;
      final UiLocalPair data;
      final Node node;
      final UiRowFailure failure;

      private final class UiLocalPair {
        final design.inherent.reform.presentation.ui.UiLocal<I> item;
        final design.inherent.reform.presentation.ui.UiLocal<Integer> index;

        UiLocalPair(UiScope scope, Keyed<I> current, int position) {
          item = scope.local(itemKey, current.value().value());
          index = scope.local(indexKey, position);
        }
      }

      Entry(Keyed<I> current, int position) {
        var admitted = owner.scope.child();
        Node content;
        UiLocalPair values;
        UiRowFailure problem = null;
        try {
          values = new UiLocalPair(admitted.child(), current, position);
          content =
              new Node(
                  spec.row().build(admitted, current.key(), values.item, values.index),
                  admitted,
                  owner.flowDisclosure,
                  owner.themePath);
        } catch (RuntimeException failed) {
          var admission =
              joinFailureAdmissions(
                  owner.flowDisclosure, takeProjectionDisclosure(failed, owner.flowDisclosure));
          try {
            admission = owner.scope.retireForFailure(admitted, admission);
          } catch (RuntimeException | Error releaseFailed) {
            if (releaseFailed != failed) failed.addSuppressed(releaseFailed);
            rememberRetirementFailure(failed, admission);
            projectedFailure = new ProjectionFailure(failed, admission);
            throw new DisclosureRetirementFailure(failed);
          }
          var report =
              new PolicyRefusal(
                      "ui.row_failed",
                      "This item could not be shown. Update the list to try again.")
                  .report();
          admitted = owner.scope.child();
          problem =
              new UiRowFailure(
                  owner.id,
                  current.key(),
                  report,
                  Optional.of(failed),
                  diagnosticAdmission(
                      failed,
                      joinFailureAdmissions(admission, admitted.captureDisclosure(List.of()))));
          values = null;
          try {
            content =
                new Node(
                    Views.text(
                        "unavailable",
                        Component.translatableWithFallback(
                            "reform.ui.item_unavailable", "Item unavailable"),
                        report(report)),
                    admitted,
                    owner.flowDisclosure,
                    owner.themePath);
          } catch (RuntimeException | Error fallbackFailed) {
            fallbackFailed.addSuppressed(failed);
            cleanup(admitted, fallbackFailed);
            throw fallbackFailed;
          }
        } catch (Error failed) {
          cleanup(admitted, failed);
          throw failed;
        }
        scope = admitted;
        data = values;
        node = content;
        failure = problem;
      }
    }

    ForMount(Node owner, ViewSpec.ForEach<I> spec) {
      this.owner = owner;
      this.spec = spec;
      itemKey = new ViewStateKey<>(DocumentId.parse("reform:ui_row_item"), spec.itemType());
      indexKey =
          new ViewStateKey<>(
              DocumentId.parse("reform:ui_row_index"),
              ValueTypes.integer(0, spec.maximumRows() - 1));
    }

    void reconcile() {
      try {
        applyVector();
        problem = null;
        problemDisclosure = UiDisclosure.OPEN;
      } catch (RuntimeException failed) {
        problem = failed;
        problemDisclosure = takeProjectionDisclosure(failed, owner.flowDisclosure);
        owner.flowDisclosure = problemDisclosure;
      }
    }

    private void applyVector() {
      final Vector<I> source;
      try {
        source =
            projectFor(
                owner,
                List.of(spec.items()),
                () -> {
                  var observation = spec.items().snapshot();
                  if (observation
                      instanceof
                      design.inherent.reform.presentation.ui.UiObservation.Unavailable<List<I>>
                          missing)
                    throw new ReadUnavailable(
                        missing,
                        spec.items().evaluationFailure().orElse(null),
                        spec.items().disclosure());
                  if (observation.revision() == revision) return new Vector<I>(revision, List.of());
                  var values = observation.value();
                  if (values.size() > spec.maximumRows())
                    throw new PolicyRefusal(
                        "ui.row_limit", "This list exceeds its declared view allowance.");
                  var keys = new HashSet<String>();
                  var next = new ArrayList<Keyed<I>>(values.size());
                  for (var item : values) {
                    String key = spec.itemKey().apply(item);
                    if (key == null || key.isBlank() || key.length() > 256)
                      throw new PolicyRefusal(
                          "ui.row_key", "Every item needs a bounded stable key.");
                    if (!keys.add(key))
                      throw new PolicyRefusal(
                          "ui.duplicate_row_key", "This list contains duplicate item keys.");
                    next.add(new Keyed<>(key, itemKey.capture(item)));
                  }
                  return new Vector<>(observation.revision(), List.copyOf(next));
                });
      } catch (ReadUnavailable missing) {
        var retired = entries;
        entries = new LinkedHashMap<>();
        owner.children.clear();
        revision = -1;
        for (var entry : retired.values())
          cleanup(
              entry.scope,
              missing,
              joinFailureAdmissions(
                  missing.disclosure, owner.flowDisclosure, entry.node.committedDisclosure));
        throw missing;
      }
      owner.captureFlowDisclosure(List.of(spec.items()));
      if (source.revision() == revision) return;
      var next = new LinkedHashMap<String, Entry>();
      var created = new ArrayList<Entry>();
      try {
        for (int i = 0; i < source.items().size(); i++) {
          var current = source.items().get(i);
          var entry = entries.get(current.key());
          if (entry == null || entry.failure != null || !entry.node.lifetimeDisclosure.allowed()) {
            entry = new Entry(current, i);
            created.add(entry);
          }
          next.put(current.key(), entry);
        }
        root.update(
            () -> {
              int position = 0;
              for (var current : source.items()) {
                var entry = next.get(current.key());
                if (entry.data != null) {
                  entry.data.item.replace(current.value().value());
                  entry.data.index.replace(position);
                }
                position++;
              }
            });
      } catch (RuntimeException | Error failed) {
        for (var entry : created) cleanup(entry.scope, failed);
        throw failed;
      }
      var previous = entries;
      entries = next;
      owner.children.clear();
      for (var entry : next.values()) owner.children.add(entry.node);
      revision = source.revision();
      Throwable retirement = null;
      for (var old : previous.entrySet()) {
        if (next.get(old.getKey()) == old.getValue()) continue;
        try {
          retire(old.getValue().scope);
        } catch (RuntimeException | Error failed) {
          if (retirement == null) retirement = failed;
          else if (retirement != failed) retirement.addSuppressed(failed);
        }
      }
      if (retirement instanceof RuntimeException failed) throw failed;
      if (retirement instanceof Error failed) throw failed;
    }

    void failures(List<UiRowFailure> into) {
      for (var entry : entries.values())
        if (entry.failure != null && entry.failure.disclosure().allowed()) into.add(entry.failure);
    }
  }

  /** Attempt every owned release, then retain the first failure with the others attached. */
  private final class CleanupAttempts {
    private final UiDisclosure context;
    private UiDisclosure admission = UiDisclosure.OPEN;
    private Throwable failed;

    CleanupAttempts(UiDisclosure context) {
      this.context = context;
    }

    void run(Runnable action) {
      try {
        action.run();
      } catch (RuntimeException | Error problem) {
        var contribution =
            joinFailureAdmissions(context, takeProjectionDisclosure(problem, context));
        admission = joinFailureAdmissions(admission, contribution);
        rememberRetirementFailure(problem, contribution);
        if (failed == null) failed = problem;
      }
    }

    void finish() {
      if (failed == null) return;
      projectedFailure = new ProjectionFailure(failed, admission);
      rememberRetirementFailure(failed, admission);
      if (failed instanceof RuntimeException problem) throw problem;
      throw (Error) failed;
    }
  }

  private static final class ThemePath {
    private final ThemePath parent;
    private final design.inherent.reform.presentation.ThemePatch patch;
    private final ViewSpec.ThemeMode mode;
    private final UiDisclosure admission;
    private ClientTheme previous, resolved;

    ThemePath(
        ThemePath parent,
        design.inherent.reform.presentation.ThemePatch patch,
        ViewSpec.ThemeMode mode,
        UiDisclosure admission) {
      this.parent = parent;
      this.patch = patch;
      this.mode = mode;
      this.admission = admission;
    }

    ClientTheme resolve(ClientTheme root) {
      var inherited = parent == null ? root : parent.resolve(root);
      // A public unavailable/fallback row may retain its old node identity. Never apply private
      // cached styling after that declaration's actual READ/lifetime admission has withdrawn.
      if (!admission.allowed()) return inherited;
      if (previous != inherited) {
        previous = inherited;
        resolved =
            mode == ViewSpec.ThemeMode.COMPONENT_DEFAULTS
                ? inherited.componentDefaults(patch)
                : inherited.child(patch);
      }
      return resolved;
    }
  }

  final class Node {
    final ThemePath themePath;
    final ViewSpec spec;
    final UiScope scope;
    final String id;
    final List<Node> children = new ArrayList<>();
    UiScope branchScope;
    Node branch;
    String selectedBranch;
    UiActionResult lastResult;
    UiDisclosure lastResultDisclosure = UiDisclosure.OPEN;
    private List<UiRead<?>> querySubmitReads = List.of();
    private CommandReadiness querySubmission;
    ForMount<?> repeated;
    final List<UiRead<?>> reads;
    final UiDisclosure lifetimeDisclosure;
    final UiDisclosure propDisclosure;
    private final ClientFieldParts.Surface<?> surfaceLink;
    private List<UiDisclosure> disclosureInputs = List.of();
    private UiDisclosure committedDisclosure;
    private ReadUnavailable readUnavailable;
    private boolean readWithdrawalPending;
    private boolean expanded;
    private boolean expansionObserved;
    private UiDisclosureFailure disclosureFailure;
    private UiDisclosure flowDisclosure = UiDisclosure.OPEN;
    private List<Row> disclosureRows = List.of();
    private List<Row> boundaryRows = List.of();
    private UiViewFailure boundaryFailure;
    private UiLocal<Boolean> resetSignal;
    private boolean resetPending;
    private long boundaryEpoch;
    private UiScope loadingStatusScope, loadingValueScope;
    private Node loadingStatus, loadingValue;
    private UiAsyncState.Phase loadingPhase;
    private java.util.UUID loadingValueId;
    private boolean loadingStale;
    private List<Row> loadingRows = List.of();
    private final java.util.Set<String> collapsedIds = new HashSet<>();
    private UiCommand<Void> disclosureCommand;
    private ChoiceListWidget listWidget;
    private long segmentedRevision;
    private Optional<String> listAnchor = Optional.empty();
    private NativeQueryInput queryWidget;
    private TextMount<?> textMount;
    private design.inherent.reform.minecraft.client.ui.ScalarSliderParts.Control<?> sliderControl;
    private ScalarSliderWidget<?> sliderWidget;
    private design.inherent.reform.presentation.ui.UiTimeLane<?> laneControl;
    private design.inherent.reform.presentation.ui.UiTimeLane<?>.Frame laneFrame;
    private design.inherent.reform.minecraft.client.ui.TimeLaneParts.Window laneWindow;
    private TimeLaneWidget laneWidget;
    private design.inherent.reform.presentation.ui.UiTimeTransport<?> transportControl;
    private design.inherent.reform.presentation.ui.UiTimeTransport<?>.Frame transportFrame;
    private design.inherent.reform.minecraft.client.ui.TimeTransportParts.Window transportWindow;
    private TimeTransportWidget transportWidget;
    private design.inherent.reform.minecraft.client.ui.TimeLaneNavigation<?> laneNavigation;
    private design.inherent.reform.minecraft.client.ui.TimeLaneParts.NavigationTuning
        laneNavigationTuning;
    private design.inherent.reform.presentation.ui.UiTimeLanePoint<?, ?> lanePointControl;
    private design.inherent.reform.presentation.ui.UiTimeLanePoint.Presentation lanePointValue;
    private design.inherent.reform.minecraft.client.ui.TimeLaneParts.PointSteps lanePointSteps;

    private design.inherent.reform.minecraft.client.ui.ScalarSliderParts.Presentation sliderValue;
    private design.inherent.reform.minecraft.client.ui.ScalarSliderParts.Tuning sliderTuning;
    private ClientIdCompletion completion;
    private design.inherent.reform.minecraft.client.ui.ChoiceListData listData;
    private Optional<String> listActive = Optional.empty();
    private java.util.Set<String> listAccepted = java.util.Set.of();
    private design.inherent.reform.presentation.ui.PickerState.Query queryValue;
    private boolean lifecycleActive;
    private boolean toggleValue;
    private PreviewController<?, ?>.Slot previewSlot;
    private design.inherent.reform.presentation.UiLayout.Offer viewportHeight;
    private Optional<design.inherent.reform.presentation.UiHostEnvironment> environmentValue =
        Optional.empty();
    private long environmentRevision = 1;
    private UiRead<Optional<design.inherent.reform.presentation.UiHostEnvironment>> environmentRead;
    private Row cachedRow;
    private java.util.EnumMap<Kind, Row> decorationRows;
    private long[] observed;
    private design.inherent.reform.presentation.ui.UiStatusStamp statusStamp;
    private java.util.Set<String> attachedFocusIds = java.util.Set.of();

    Node(ViewSpec spec, UiScope parent) {
      this(spec, parent, UiDisclosure.OPEN, null);
    }

    Node(ViewSpec spec, UiScope parent, UiDisclosure props, ThemePath inheritedTheme) {
      this(spec, parent, props, inheritedTheme, null);
    }

    private Node(
        ViewSpec spec,
        UiScope parent,
        UiDisclosure props,
        ThemePath inheritedTheme,
        ClientFieldParts.Surface<?> surfaceLink) {
      this.surfaceLink = surfaceLink;
      this.spec = Objects.requireNonNull(spec);
      scope = parent.child();
      propDisclosure = props;
      lifetimeDisclosure =
          UiDisclosure.all(
              List.of(scope.captureDisclosure(List.of()), props), root.disclosureLimit());
      committedDisclosure = lifetimeDisclosure;
      themePath =
          spec instanceof ViewSpec.Theme layer
              ? new ThemePath(inheritedTheme, layer.patch(), layer.mode(), lifetimeDisclosure)
              : inheritedTheme;
      id = nativePrefix + (sequence = Math.incrementExact(sequence));
      try {
        var declared = new ArrayList<UiRead<?>>();
        switch (spec) {
          case ViewSpec.Enabled enabled -> add(declared, List.of(enabled.condition()));
          case ViewSpec.Loading<?> loading -> add(declared, List.of(loading.state()));
          case ViewSpec.Errored errored -> {
            add(declared, errored.inputs());
            resetSignal =
                scope.local(
                    new ViewStateKey<>(
                        DocumentId.parse("reform:ui_error_reset"), ValueTypes.bool()),
                    false);
          }
          case ViewSpec.Text text -> {
            add(declared, text.title().dependencies());
            add(declared, text.body().dependencies());
            text.announcement().ifPresent(read -> add(declared, List.of(read)));
          }
          case ViewSpec.Action action -> {
            add(declared, action.label().dependencies());
            add(declared, action.help().dependencies());
            add(declared, action.command().dependencies());
          }
          case ViewSpec.SegmentedChoice<?> choice -> {
            add(declared, choice.parts().label().dependencies());
            add(declared, choice.parts().help().dependencies());
            add(declared, choice.parts().dependencies());
          }
          case ViewSpec.ChoiceList list -> {
            var parts = list.parts();
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.data(), parts.active().value(), parts.accepted()));
            add(declared, parts.active().changes().dependencies());
            add(declared, parts.accept().dependencies());
            parts.paging().ifPresent(command -> add(declared, command.dependencies()));
            parts
                .viewport()
                .ifPresent(
                    binding -> {
                      add(declared, List.of(binding.value()));
                      add(declared, binding.changes().dependencies());
                    });
          }
          case ViewSpec.QueryInput query -> {
            var parts = query.parts();
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.value()));
            add(declared, parts.changes().dependencies());
            querySubmitReads = List.copyOf(parts.submit().dependencies());
          }
          case ViewSpec.TextInput<?> input -> {
            textMount = new TextMount<>(this, input.parts());
            scope.onRetire(textMount::clear);
            add(declared, input.parts().label().dependencies());
            add(declared, input.parts().help().dependencies());
            add(declared, List.of(input.parts().value()));
          }
          case ViewSpec.Toggle toggle -> {
            var parts = toggle.parts();
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.binding().value()));
            add(declared, parts.binding().changes().dependencies());
          }
          case ViewSpec.ScalarSlider<?> slider -> {
            var parts = slider.parts();
            sliderControl = parts.attach(scope);
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.tuning()));
            add(declared, sliderControl.dependencies());
          }
          case ViewSpec.TimeLane<?> lane -> {
            var parts = lane.parts();
            laneControl = parts.attach(scope);
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.window()));
            add(declared, laneControl.dependencies());
          }
          case ViewSpec.TimeTransport<?> transport -> {
            var parts = transport.parts();
            transportControl = parts.attach(scope);
            add(declared, parts.label().dependencies());
            add(declared, parts.help().dependencies());
            add(declared, List.of(parts.window()));
            add(declared, transportControl.dependencies());
          }
          case ViewSpec.EditableTimeLane<?, ?> lane -> attachPointLane(lane, declared);
          case ViewSpec.WindowedTimeLane<?> lane -> attachWindowedLane(lane, declared);
          case ViewSpec.WindowedPointLane<?, ?> lane -> attachWindowedPointLane(lane, declared);
          case ViewSpec.PointLane<?, ?> lane -> {
            var editor = lane.editor();
            laneControl = editor.lane();
            lanePointControl = editor.point();
            lanePointSteps = editor.steps();
            add(declared, editor.parts().label().dependencies());
            add(declared, editor.parts().help().dependencies());
            add(declared, List.of(editor.parts().window()));
            add(declared, laneControl.dependencies());
            add(declared, lanePointControl.captureDependencies());
          }
          case ViewSpec.Preview preview -> {
            add(declared, List.of(preview.controller().state()));
            previewSlot = preview.controller().attach(preview.presentation());
          }
          case ViewSpec.Disclosure disclosure -> {
            disclosureCommand = UiBindings.toggle(disclosure.expanded());
            add(declared, disclosureCommand.dependencies());
            add(declared, disclosure.parts().label().dependencies());
            add(declared, disclosure.parts().description().dependencies());
            add(declared, disclosure.parts().collapsedSummary().dependencies());
            if (surfaceLink != null && surfaceLink.ownsDisclosure(spec))
              add(declared, List.of(surfaceLink.field().state()));
          }
          case ViewSpec.Section section -> add(declared, section.title().dependencies());
          case ViewSpec.FieldPart part -> {
            add(declared, List.of(part.field().state()));
            add(declared, part.field().labelText().dependencies());
            add(declared, part.field().descriptionText().dependencies());
          }
          case ViewSpec.FieldSurface surface ->
              add(declared, List.of(surface.surface().field().state()));
          case ViewSpec.NativeFieldInput input ->
              add(declared, List.of(input.surface().field().state()));
          case ViewSpec.FieldCompletion input -> {
            add(declared, List.of(input.surface().field().state()));
            add(declared, input.parts().label().dependencies());
          }
          default -> {}
        }
        reads = List.copyOf(declared);
        scope.onRetire(
            () -> {
              suspend();
              if (previewSlot != null) previewSlot.close();
              if (completion != null) completion.close();
              if (listWidget != null) listWidget.clear();
              if (queryWidget != null) {
                queryWidget.changed = () -> {};
                queryWidget.submit = () -> {};
                queryWidget.setValue("");
              }
              environmentValue = Optional.empty();
              environmentRead = null;
              cachedRow = null;
              statusStamp = null;
              attachedFocusIds = java.util.Set.of();
              observed = null;
              disclosureRows = List.of();
              collapsedIds.clear();
              disclosureFailure = null;
              boundaryRows = List.of();
              boundaryFailure = null;
              boundaryEpoch++;
              loadingRows = List.of();
              loadingStatus = null;
              loadingValue = null;
            });
        switch (spec) {
          case ViewSpec.Enabled enabled ->
              children.add(new Node(enabled.content(), scope, propDisclosure, themePath));
          case ViewSpec.Theme layer ->
              children.add(new Node(layer.content(), scope, propDisclosure, themePath));
          case ViewSpec.Viewport viewport -> {
            var leaf = new Node(viewport.content(), scope, propDisclosure, themePath);
            var intrinsic = leaf;
            while (intrinsic.spec instanceof ViewSpec.Theme)
              intrinsic = intrinsic.children.getFirst();
            intrinsic.viewportHeight = viewport.height();
            children.add(leaf);
          }
          case ViewSpec.Managed managed ->
              children.add(new Node(managed.content(), scope, propDisclosure, themePath));
          case ViewSpec.FieldSurface surface ->
              children.add(
                  new Node(
                      surface.surface().content(),
                      scope,
                      propDisclosure,
                      themePath,
                      surface.surface()));
          case ViewSpec.HostEnvironment environment -> {
            environmentValue = scopedEnvironment(hostEnvironment);
            var key =
                design.inherent.reform.presentation.UiHostEnvironment.key(
                    DocumentId.parse("reform:host_environment"));
            environmentRead =
                scope.observe(
                    key,
                    new UiRead<Optional<design.inherent.reform.presentation.UiHostEnvironment>>() {
                      public design.inherent.reform.presentation.ui.UiObservation<
                              Optional<design.inherent.reform.presentation.UiHostEnvironment>>
                          snapshot() {
                        return new design.inherent.reform.presentation.ui.UiObservation.Available<>(
                            key.capture(environmentValue), environmentRevision);
                      }

                      public UiDisclosure disclosure() {
                        return lifetimeDisclosure;
                      }
                    });
            children.add(
                new Node(
                    environment.factory().build(scope, environmentRead),
                    scope,
                    propDisclosure,
                    themePath));
          }
          case ViewSpec.Column column -> construct(column.children());
          case ViewSpec.FocusRegion region -> construct(region.children());
          case ViewSpec.Row row -> construct(row.children());
          case ViewSpec.Browser browser -> construct(browser.children());
          case ViewSpec.Grid grid ->
              construct(grid.children().stream().map(ViewSpec.GridChild::content).toList());
          case ViewSpec.Frame frame ->
              children.add(new Node(frame.content(), scope, propDisclosure, themePath));
          case ViewSpec.Padding padding ->
              children.add(new Node(padding.content(), scope, propDisclosure, themePath));
          case ViewSpec.Background background ->
              children.add(new Node(background.content(), scope, propDisclosure, themePath));
          case ViewSpec.Clip clip ->
              children.add(new Node(clip.content(), scope, propDisclosure, themePath));
          case ViewSpec.Anchor anchor ->
              children.add(new Node(anchor.content(), scope, propDisclosure, themePath));
          case ViewSpec.HeightFrame frame ->
              children.add(new Node(frame.content(), scope, propDisclosure, themePath));
          case ViewSpec.Actions actions -> construct(actions.children());
          case ViewSpec.Section section -> construct(section.children());
          case ViewSpec.Component<?> component -> children.add(component(component));
          case ViewSpec.ForEach<?> each -> repeated = new ForMount<>(this, each);
          case ViewSpec.Repeat repeat -> {
            var type =
                ValueTypes.integer(
                    repeat.from(), Math.addExact(repeat.from(), repeat.maximumSlots() - 1));
            var indices =
                scope.derive(
                    new ViewStateKey<>(
                        DocumentId.parse("reform:ui_repeat_slots"),
                        ValueTypes.list(type, repeat.maximumSlots())),
                    List.of(repeat.count()),
                    inputs -> {
                      int count = inputs.value(repeat.count());
                      if (count < 0 || count > repeat.maximumSlots())
                        throw new PolicyRefusal(
                            "ui.slot_limit",
                            "The decorative slot count exceeds its declared allowance.");
                      var values = new ArrayList<Integer>(count);
                      for (int i = 0; i < count; i++) values.add(repeat.from() + i);
                      return List.copyOf(values);
                    });
            repeated =
                new ForMount<>(
                    this,
                    new ViewSpec.ForEach<>(
                        repeat.key(),
                        indices,
                        type,
                        repeat.maximumSlots(),
                        Object::toString,
                        (slot, key, item, index) ->
                            repeat.row().build(slot, item.snapshot().value())));
          }
          default -> {}
        }
      } catch (RuntimeException | Error failed) {
        cleanup(scope, failed);
        if (scope.releaseFailure().isPresent()) throw new DisclosureRetirementFailure(failed);
        throw failed;
      }
    }

    boolean hasHostEnvironment() {
      if (environmentRead != null) return true;
      for (var child : children) if (child.hasHostEnvironment()) return true;
      return (branch != null && branch.hasHostEnvironment())
          || (loadingStatus != null && loadingStatus.hasHostEnvironment())
          || (loadingValue != null && loadingValue.hasHostEnvironment());
    }

    ClientTheme theme(ClientTheme root) {
      return themePath == null ? root : themePath.resolve(root);
    }

    private Optional<design.inherent.reform.presentation.UiHostEnvironment> scopedEnvironment(
        Optional<design.inherent.reform.presentation.UiHostEnvironment> value) {
      if (themePath == null) return value;
      return value.map(
          host -> {
            var base = environmentTheme;
            if (base == null) {
              // A complete detached host-facts value is authoritative for its supplied roles.
              var patch = design.inherent.reform.presentation.ThemePatch.empty();
              for (var role : design.inherent.reform.presentation.ThemeValues.Role.values())
                patch = patch.set(role, host.theme().get(role));
              base = ClientTheme.standard().child(patch);
            }
            var resolved = theme(base);
            var roles =
                new java.util.EnumMap<
                    design.inherent.reform.presentation.ThemeValues.Role, Integer>(
                    design.inherent.reform.presentation.ThemeValues.Role.class);
            for (var role : design.inherent.reform.presentation.ThemeValues.Role.values())
              roles.put(role, resolved.values().value(role));
            return new design.inherent.reform.presentation.UiHostEnvironment(
                host.body(),
                host.defaultFontLineHeight(),
                host.selectedLanguage(),
                host.direction(),
                host.textResourceEpoch(),
                roles,
                host.motion(),
                host.capabilities());
          });
    }

    void environment(Optional<design.inherent.reform.presentation.UiHostEnvironment> next) {
      if (!scope.isOpen()) return;
      var own = scopedEnvironment(next);
      if (environmentRead != null && !environmentValue.equals(own)) {
        environmentValue = own;
        environmentRevision++;
        scope.refreshObservation(environmentRead);
      }
      for (var child : children) child.environment(next);
      if (branch != null) branch.environment(next);
      if (loadingStatus != null) loadingStatus.environment(next);
      if (loadingValue != null) loadingValue.environment(next);
    }

    private <S, P> void attachPointLane(
        ViewSpec.EditableTimeLane<S, P> lane, List<UiRead<?>> declared) {
      var parts = lane.parts();
      var original = parts.attach(scope);
      laneControl = original;
      lanePointControl = original.editPoints(lane.point());
      lanePointSteps = lane.steps();
      add(declared, parts.label().dependencies());
      add(declared, parts.help().dependencies());
      add(declared, List.of(parts.window()));
      add(declared, laneControl.dependencies());
      add(declared, lanePointControl.captureDependencies());
    }

    private <S> void attachWindowedLane(
        ViewSpec.WindowedTimeLane<S> lane, List<UiRead<?>> declared) {
      var parts = lane.parts();
      laneControl = parts.attach(scope);
      laneNavigation = parts.navigation(scope, lane.navigation());
      laneNavigationTuning = lane.tuning();
      add(declared, parts.label().dependencies());
      add(declared, parts.help().dependencies());
      add(declared, laneControl.dependencies());
      add(declared, laneNavigation.dependencies());
    }

    private <S, P> void attachWindowedPointLane(
        ViewSpec.WindowedPointLane<S, P> lane, List<UiRead<?>> declared) {
      var editor = lane.editor();
      laneControl = editor.lane();
      lanePointControl = editor.point();
      lanePointSteps = editor.steps();
      laneNavigation = editor.parts().navigation(scope, lane.navigation());
      laneNavigationTuning = lane.tuning();
      add(declared, editor.parts().label().dependencies());
      add(declared, editor.parts().help().dependencies());
      add(declared, laneControl.dependencies());
      add(declared, lanePointControl.captureDependencies());
      add(declared, laneNavigation.dependencies());
    }

    private Row transportRow(
        design.inherent.reform.minecraft.client.ui.TimeTransportParts<?> parts) {
      transportWindow = parts.window().snapshot().value();
      if (!parts.domain().equals(transportWindow.domain()))
        throw new PolicyRefusal(
            "transport.window_domain", "This ruler belongs to a different time domain.");
      var attempt = transportControl.capture();
      if (attempt instanceof UiProjectionAttempt.Failed<?> failed) throw failed.cause();
      if (!(attempt instanceof UiProjectionAttempt.Value<?> value)
          || !(value.value()
              instanceof design.inherent.reform.presentation.ui.UiTimeTransport<?>.Frame frame))
        throw new IllegalStateException("Expected a captured transport frame");
      transportFrame = frame;
      var body = parts.help().resolve().copy();
      join(body, TimeTransportWidget.status(frame.source()));
      join(body, TimeTransportWidget.usage(parts));
      return new Row(
          this, Kind.TIME_TRANSPORT, parts.label().resolve(), body, frame.availability());
    }

    private Row laneRow(design.inherent.reform.minecraft.client.ui.TimeLaneParts<?> parts) {
      laneWindow = parts.window().snapshot().value();
      var attempt =
          laneControl.capture(
              laneWindow.plane(1, 1), design.inherent.reform.authoring.TimeCurve.MAXIMUM_KEYS);
      if (attempt instanceof UiProjectionAttempt.Failed<?> failed) throw failed.cause();
      if (!(attempt instanceof UiProjectionAttempt.Value<?> value)
          || !(value.value()
              instanceof design.inherent.reform.presentation.ui.UiTimeLane<?>.Frame frame))
        throw new IllegalStateException("Expected a captured lane frame");
      laneFrame = frame;
      var body = parts.help().resolve().copy();
      join(body, TimeLaneWidget.usage());
      if (laneNavigation != null) {
        join(body, TimeLaneWidget.windowUsage(laneNavigationTuning));
        var availability = laneNavigation.availability();
        if (!availability.available()) join(body, report(availability.report()));
      }
      if (!frame.selectionAvailability().available())
        join(body, report(frame.selectionAvailability().report()));
      lanePointValue = null;
      if (lanePointControl != null) {
        join(body, TimeLaneWidget.pointUsage());
        var point = lanePointControl.capture();
        if (point instanceof UiProjectionAttempt.Value<?> ready
            && ready.value()
                instanceof design.inherent.reform.presentation.ui.UiTimeLanePoint.Presentation v) {
          lanePointValue = v;
          if (!v.editing().available()) join(body, report(v.editing().report()));
        } else if (point instanceof UiProjectionAttempt.Failed<?> failed
            && failed.cause() instanceof PolicyRefusal refused)
          join(body, report(refused.report()));
        else if (point instanceof UiProjectionAttempt.Failed<?> failed) throw failed.cause();
      }
      return new Row(this, Kind.TIME_LANE, parts.label().resolve(), body, UiAvailability.READY);
    }

    private <P> Node component(ViewSpec.Component<P> component) {
      return new Node(
          component.factory().build(scope, component.props()), scope, propDisclosure, themePath);
    }

    private void construct(List<ViewSpec> descriptions) {
      for (var description : descriptions)
        children.add(new Node(description, scope, propDisclosure, themePath, surfaceLink));
    }

    void beforeObserve() {
      retainInputs();
      updateManaged();
    }

    void retainInputs() {
      if (readUnavailable != null || !committedDisclosure.allowed()) return;
      if (spec instanceof ViewSpec.Loading<?> loading) {
        var current = currentLoading(loading);
        if (loadingStatus != null && current != null && current.phase() == loadingPhase)
          loadingStatus.retainInputs();
        if (loadingValue != null && currentLoadingValue(current)) loadingValue.retainInputs();
        else if (loadingValue != null) loadingValue.suspend();
        return;
      }
      if (spec instanceof ViewSpec.QueryInput query && queryWidget != null && queryWidget.active)
        pollQuery(query);
      if (textMount != null) textMount.poll();
      if (sliderWidget != null) sliderWidget.poll();
      if (laneWidget != null) laneWidget.poll();
      if (transportWidget != null) transportWidget.poll();
      for (var child : children) child.retainInputs();
      if (branch != null && (!(spec instanceof ViewSpec.Disclosure) || expanded))
        branch.retainInputs();
    }

    private void updateManaged() {
      // The intrinsic controller must be able to retire an expired private preview and publish
      // nonprivate recovery controls. Its actual source/owner preflight still guards requests.
      // This is lifetime-admitted service maintenance, not permission to update denied authored
      // managed content or to read its old presentation. Ancestor withdrawal still stops traversal.
      if (previewSlot != null && lifetimeDisclosure.allowed()) previewSlot.update();
      if (readUnavailable != null || !committedDisclosure.allowed()) return;
      if (spec instanceof ViewSpec.Loading<?> loading) {
        var current = currentLoading(loading);
        if (loadingStatus != null && current != null && current.phase() == loadingPhase)
          loadingStatus.updateManaged();
        else if (loadingStatus != null) loadingStatus.suspend();
        if (loadingValue != null && currentLoadingValue(current)) loadingValue.updateManaged();
        else if (loadingValue != null) loadingValue.suspend();
        return;
      }
      if (spec instanceof ViewSpec.ChoiceList list && listWidget != null)
        listWidget
            .takeBoundary()
            .ifPresent(
                boundary ->
                    list.parts()
                        .paging()
                        .ifPresent(
                            command -> {
                              if (projectFor(this, command.dependencies(), command::availability)
                                  .available()) execute(this, command, boundary);
                            }));
      if (spec instanceof ViewSpec.Managed managed) {
        lifecycleActive = true;
        managed.lifecycle().update();
      }
      for (var child : children) child.updateManaged();
      if (branch != null && (!(spec instanceof ViewSpec.Disclosure) || expanded))
        branch.updateManaged();
    }

    private UiAsyncState<?> currentLoading(ViewSpec.Loading<?> loading) {
      return projectFor(
          this,
          List.of(loading.state()),
          () -> {
            var observed = loading.state().snapshot();
            return observed
                    instanceof
                    design.inherent.reform.presentation.ui.UiObservation.Available<?> available
                ? (UiAsyncState<?>) available.data().value()
                : null;
          });
    }

    private boolean currentLoadingValue(UiAsyncState<?> current) {
      return current != null
          && current.phase() == UiAsyncState.Phase.READY
          && Objects.equals(loadingValueId, current.current().id());
    }

    boolean hasLoading() {
      if (spec instanceof ViewSpec.Loading<?>) return true;
      for (var child : children) if (child.hasLoading()) return true;
      return branch != null
          && (!(spec instanceof ViewSpec.Disclosure) || expanded)
          && branch.hasLoading();
    }

    private void pollQuery(ViewSpec.QueryInput query) {
      var next =
          new design.inherent.reform.presentation.ui.PickerState.Query(
              queryWidget.getValue(), queryWidget.getCursorPosition(), queryWidget.selection());
      if (!next.equals(queryValue)) {
        execute(this, query.parts().changes(), next);
        // This is the observed native buffer, not an optimistic domain edit acknowledgement.
        queryValue = next;
      }
    }

    void suspend() {
      var cleanup = new CleanupAttempts(committedDisclosure);
      if (textMount != null) cleanup.run(textMount::suspend);
      if (sliderWidget != null) cleanup.run(sliderWidget::suspend);
      if (laneWidget != null) cleanup.run(laneWidget::suspend);
      if (transportWidget != null) cleanup.run(transportWidget::suspend);
      if (previewSlot != null) cleanup.run(previewSlot::suspend);
      if (completion != null) cleanup.run(completion::suspend);
      if (lifecycleActive && spec instanceof ViewSpec.Managed managed) {
        lifecycleActive = false;
        cleanup.run(managed.lifecycle()::suspend);
      }
      if (listWidget != null)
        cleanup.run(
            () -> {
              if (spec instanceof ViewSpec.ChoiceList list && list.parts().viewport().isPresent())
                listWidget.clear();
              else listWidget.detach();
            });
      if (queryWidget != null) {
        queryWidget.changed = () -> {};
        queryWidget.submit = () -> {};
      }
      for (var child : children) cleanup.run(child::suspend);
      if (branch != null) cleanup.run(branch::suspend);
      cleanup.finish();
    }

    void reconcile() {
      try {
        readUnavailable = null;
        requireDisclosure(lifetimeDisclosure);
        if (repeated == null)
          projectFor(
              this,
              reads,
              () -> {
                requireAvailable(reads);
                return null;
              });
        if (spec instanceof ViewSpec.QueryInput query) {
          var previous = querySubmission;
          querySubmission = readiness(this, query.parts().submit());
          if (previous != null
              && !previous.availability().available()
              && querySubmission.availability().available()
              && lastResult instanceof UiActionResult.Refused) {
            lastResult = null;
            lastResultDisclosure = UiDisclosure.OPEN;
          }
        }
        reconcileAvailable();
      } catch (ReadUnavailable missing) {
        if (missing.evaluationFailure != null) throw missing;
        missing.disclosure = takeProjectionDisclosure(missing, lifetimeDisclosure);
        withdrawRead(missing);
      }
    }

    private void reconcileAvailable() {
      if (spec instanceof ViewSpec.Loading<?> loading) {
        reconcileLoading(loading);
        return;
      }
      if (spec instanceof ViewSpec.Errored errored) {
        reconcileErrored(errored);
        return;
      }
      if (spec instanceof ViewSpec.Disclosure disclosure) {
        reconcileDisclosure(disclosure);
        return;
      }
      if (repeated != null) repeated.reconcile();
      if (spec instanceof ViewSpec.Show show) {
        boolean selected =
            projectFor(
                this,
                List.of(show.test()),
                () -> {
                  var current = show.test().snapshot();
                  if (current
                      instanceof
                      design.inherent.reform.presentation.ui.UiObservation.Unavailable<Boolean>
                          missing)
                    throw new ReadUnavailable(
                        missing,
                        show.test().evaluationFailure().orElse(null),
                        show.test().disclosure());
                  return current.value();
                });
        captureFlowDisclosure(List.of(show.test()));
        selectBranch(selected ? "yes" : "no", selected ? show.yes() : show.no());
      } else if (spec instanceof ViewSpec.Switch choice) {
        var dependencies = new ArrayList<UiRead<?>>();
        ViewSpec.Case selected = null;
        for (var candidate : choice.cases()) {
          add(dependencies, List.of(candidate.test()));
          boolean matched =
              projectFor(
                  this,
                  dependencies,
                  () -> {
                    var current = candidate.test().snapshot();
                    if (current
                        instanceof
                        design.inherent.reform.presentation.ui.UiObservation.Unavailable<Boolean>
                            missing)
                      throw new ReadUnavailable(
                          missing,
                          candidate.test().evaluationFailure().orElse(null),
                          candidate.test().disclosure());
                    return current.value();
                  });
          if (!matched) continue;
          if (selected != null) {
            captureFlowDisclosure(dependencies);
            var failed =
                new PolicyRefusal(
                    "ui.ambiguous_case", "More than one exclusive view case is selected.");
            projectedFailure = new ProjectionFailure(failed, flowDisclosure);
            throw failed;
          }
          selected = candidate;
          if (!choice.exclusive()) break;
        }
        captureFlowDisclosure(dependencies);
        selectBranch(
            selected == null ? "" : selected.key(),
            selected == null ? choice.fallback() : selected.content());
      }
      if (branch != null) branch.reconcile();
      for (var child : children) child.reconcile();
    }

    private <T> void reconcileLoading(ViewSpec.Loading<T> loading) {
      var observed =
          projectFor(
              this,
              List.of(loading.state()),
              () -> {
                requireAvailable(List.of(loading.state()));
                return loading.state().snapshot().value();
              });
      if (observed.valueKey() != loading.valueKey())
        throw new PolicyRefusal(
            "ui.binding_mismatch", "Loading content needs its exact result snapshot contract.");
      var displayed = observed.displayed(loading.previous());
      var valueId = displayed.map(value -> value.id()).orElse(null);
      var phase = observed.phase();
      boolean newStatus = loadingPhase != phase;
      boolean newValue = !Objects.equals(loadingValueId, valueId);
      UiScope nextStatusScope = loadingStatusScope, nextValueScope = loadingValueScope;
      Node nextStatus = loadingStatus, nextValue = loadingValue;
      try {
        if (newStatus) {
          nextStatusScope =
              phase == UiAsyncState.Phase.READY && loading.parts().readyStatus().isEmpty()
                  ? null
                  : scope.child();
          if (nextStatusScope == null) nextStatus = null;
          else {
            var factory =
                switch (phase) {
                  case PENDING -> loading.parts().pending();
                  case FAILED -> loading.parts().failed();
                  case CANCELLED -> loading.parts().cancelled();
                  case READY -> loading.parts().readyStatus().orElseThrow();
                };
            nextStatus =
                new Node(
                    factory.build(nextStatusScope, loading.state()),
                    nextStatusScope,
                    propDisclosure,
                    themePath);
          }
        }
        if (newValue) {
          nextValueScope = valueId == null ? null : scope.child();
          if (nextValueScope == null) nextValue = null;
          else {
            var value =
                nextValueScope
                    .child()
                    .derive(
                        loading.valueKey(),
                        List.of(loading.state()),
                        inputs -> {
                          var current = inputs.value(loading.state()).displayed(loading.previous());
                          if (current.isEmpty())
                            throw new PolicyRefusal(
                                "ui.loading_value_unavailable",
                                "This result is no longer offered.");
                          return current.orElseThrow().result().orElseThrow().value();
                        });
            nextValue =
                new Node(
                    loading.parts().ready().build(nextValueScope, value),
                    nextValueScope,
                    propDisclosure,
                    themePath);
          }
        }
      } catch (RuntimeException | Error failed) {
        if (newStatus && nextStatusScope != null) cleanup(nextStatusScope, failed);
        if (newValue && nextValueScope != null) cleanup(nextValueScope, failed);
        throw failed;
      }
      var oldStatusScope = loadingStatusScope;
      var oldValueScope = loadingValueScope;
      loadingPhase = phase;
      loadingValueId = valueId;
      loadingStatusScope = nextStatusScope;
      loadingValueScope = nextValueScope;
      loadingStatus = nextStatus;
      loadingValue = nextValue;
      loadingStale = phase != UiAsyncState.Phase.READY && loadingValue != null;
      children.clear();
      if (loadingStatus != null) children.add(loadingStatus);
      if (loadingValue != null) children.add(loadingValue);
      if (newStatus && oldStatusScope != null) retire(oldStatusScope);
      if (newValue && oldValueScope != null) retire(oldValueScope);
      for (var child : children) child.reconcile();
      requireHealthyRetirement();
      var inputs = new ArrayList<UiRead<?>>();
      for (var child : children) child.inputs(inputs);
      loadingRows =
          root.project(
              inputs,
              () -> {
                var rows = new ArrayList<Row>();
                if (loadingStatus != null) loadingStatus.rows(rows);
                if (loadingStale)
                  rows.add(
                      new Row(
                          this,
                          Kind.TEXT,
                          Component.translatableWithFallback(
                              "reform.ui.loading.previous", "Previous result (not current)"),
                          Component.translatableWithFallback(
                              "reform.ui.loading.previous_help",
                              "Controls for this result are unavailable."),
                          UiAvailability.READY));
                if (loadingValue != null)
                  loadingValue.rows(
                      rows,
                      loadingStale
                          ? UiAvailability.blocked(
                              "ui.loading_stale", "This previous result is not current.")
                          : UiAvailability.READY);
                return List.copyOf(rows);
              });
    }

    private void reconcileErrored(ViewSpec.Errored errored) {
      requireHealthyRetirement();
      if (resetPending) {
        resetPending = false;
        retireBoundary();
        boundaryFailure = null;
      }
      if (boundaryFailure != null) {
        projectBoundary(); // A failing fallback belongs to the enclosing boundary, if any.
        return;
      }
      try {
        if (branch == null) selectBranch("content", errored.content());
        projectBoundary();
      } catch (RuntimeException failed) {
        requireHealthyRetirement();
        if (failed instanceof DisclosureRetirementFailure) throw failed;
        if (failed instanceof ReadUnavailable missing && missing.evaluationFailure == null)
          throw failed; // READ/context loss is not a retryable view-construction failure.
        var evaluation =
            failed instanceof ReadUnavailable missing ? missing.evaluationFailure : null;
        var admission = takeProjectionDisclosure(failed, lifetimeDisclosure);
        var report =
            evaluation != null
                ? evaluation.report()
                : failed instanceof PolicyRefusal refused
                    ? refused.report()
                    : new PolicyRefusal(
                            "ui.view_failed",
                            "This view could not be shown. Reset the view to try again.")
                        .report();
        var cause = evaluation != null ? evaluation.cause() : failed;
        admission = retireBoundary(admission);
        boundaryFailure = new UiViewFailure(report, cause, diagnosticAdmission(cause, admission));
        long epoch = boundaryEpoch;
        var reset =
            new UiCommand<Void>() {
              public UiAvailability availability() {
                return scope.isOpen()
                        && retirementFailure == null
                        && boundaryEpoch == epoch
                        && boundaryFailure != null
                        && !resetPending
                    ? UiAvailability.READY
                    : UiAvailability.blocked(
                        "ui.reset_unavailable", "This view reset is no longer available.");
              }

              public UiActionResult invoke(Void ignored) {
                var ready = availability();
                if (!ready.available())
                  return new UiActionResult.Refused(ready.report(), Optional.empty());
                resetSignal.replace(!resetSignal.snapshot().value());
                resetPending = true;
                return new UiActionResult.Applied();
              }
            };
        if (boundaryFailure.disclosure().allowed())
          selectBranch(
              "fallback",
              child -> errored.fallback().build(child, boundaryFailure, reset),
              boundaryFailure.disclosure());
        projectBoundary();
      }
    }

    private void retireBoundary() {
      retireBoundary(null);
    }

    private UiDisclosure retireBoundary(UiDisclosure diagnostic) {
      boundaryEpoch++;
      boundaryRows = List.of();
      var previous = branchScope;
      branchScope = null;
      branch = null;
      selectedBranch = null;
      if (previous != null) {
        try {
          if (diagnostic == null) retire(previous);
          else diagnostic = scope.retireForFailure(previous, diagnostic);
        } catch (RuntimeException failed) {
          if (retirementFailure == null) retirementFailure = failed;
          throw new DisclosureRetirementFailure(failed);
        }
      }
      return diagnostic == null ? lifetimeDisclosure : diagnostic;
    }

    private void projectBoundary() {
      if (branch == null) {
        boundaryRows = List.of();
        return;
      }
      branch.reconcile();
      requireHealthyRetirement();
      var inputs = new ArrayList<UiRead<?>>();
      branch.inputs(inputs);
      boundaryRows =
          root.project(
              inputs,
              () -> {
                var current = new ArrayList<Row>();
                branch.rows(current);
                return List.copyOf(current);
              });
    }

    private void reconcileDisclosure(ViewSpec.Disclosure disclosure) {
      boolean next =
          projectFor(
              this,
              List.of(disclosure.expanded().value()),
              () -> {
                var value = disclosure.expanded().value().snapshot();
                if (value
                    instanceof
                    design.inherent.reform.presentation.ui.UiObservation.Unavailable<Boolean>
                        missing)
                  throw new ReadUnavailable(
                      missing,
                      disclosure.expanded().value().evaluationFailure().orElse(null),
                      disclosure.expanded().value().disclosure());
                return value.value();
              });
      boolean changed = !expansionObserved || next != expanded;
      expansionObserved = true;
      expanded = next;
      if (!expanded) {
        if (changed) {
          collapsedIds.clear();
          if (branch != null) branch.identities(collapsedIds);
          if (branch != null) {
            branch.retainInputs();
            branch.suspend();
            branch.clearProjectedRows();
          }
          disclosureRows = List.of();
          disclosureFailure = null;
          if (disclosure.parts().retention() == DisclosureParts.Retention.DISPOSE
              && branchScope != null) {
            var previous = branchScope;
            branchScope = null;
            branch = null;
            selectedBranch = null;
            retire(previous);
          }
        }
        return;
      }
      collapsedIds.clear();
      if (branch == null && !changed) return; // Explicit collapse/reopen retries failed admission.
      try {
        if (branch == null) selectBranch("content", disclosure.parts().content());
        branch.reconcile();
        var inputs = new ArrayList<UiRead<?>>();
        branch.inputs(inputs);
        disclosureRows =
            projectFor(
                this,
                inputs,
                () -> {
                  var current = new ArrayList<Row>();
                  branch.rows(current);
                  return List.copyOf(current);
                });
        var unavailable = branch.missingRead();
        disclosureFailure =
            unavailable == null
                ? null
                : new UiDisclosureFailure(
                    id,
                    unavailable.observation.report(),
                    Optional.of(unavailable),
                    diagnosticAdmission(
                        unavailable,
                        joinFailureAdmissions(
                            unavailable.disclosure,
                            branch.committedDisclosure,
                            branch.lifetimeDisclosure)));
      } catch (RuntimeException failed) {
        if (failed instanceof DisclosureRetirementFailure) throw failed;
        disclosureRows = List.of();
        if (branch != null) branch.clearProjectedRows();
        var report =
            failed instanceof ReadUnavailable missing
                ? missing.observation.report()
                : failed instanceof PolicyRefusal refused
                    ? refused.report()
                    : new PolicyRefusal(
                            "ui.disclosure_failed",
                            "This content could not be shown. Close and reopen it to try again.")
                        .report();
        var admission = takeProjectionDisclosure(failed, lifetimeDisclosure);
        disclosureFailure =
            new UiDisclosureFailure(
                id, report, Optional.of(failed), diagnosticAdmission(failed, admission));
      }
    }

    private void identities(java.util.Set<String> into) {
      if (!into.add(id)) return;
      for (var child : children) child.identities(into);
      if (branch != null) branch.identities(into);
      if (repeated != null) for (var entry : repeated.entries.values()) entry.node.identities(into);
      for (var row : disclosureRows) row.node().identities(into);
      for (var row : boundaryRows) row.node().identities(into);
      for (var row : loadingRows) row.node().identities(into);
    }

    void focusRedirects(FormPanel panel) {
      focusRedirects(panel, new java.util.HashSet<>());
    }

    private void focusRedirects(FormPanel panel, java.util.Set<Node> visited) {
      if (!visited.add(this)) return;
      if (spec instanceof ViewSpec.Disclosure && !expanded) {
        for (var hidden : collapsedIds) panel.redirectFocus(hidden, id);
        return;
      }
      for (var child : children) child.focusRedirects(panel, visited);
      if (branch != null) branch.focusRedirects(panel, visited);
      if (repeated != null)
        for (var entry : repeated.entries.values()) entry.node.focusRedirects(panel, visited);
      for (var row : disclosureRows) row.node().focusRedirects(panel, visited);
      for (var row : boundaryRows) row.node().focusRedirects(panel, visited);
      for (var row : loadingRows) row.node().focusRedirects(panel, visited);
      if (spec instanceof ViewSpec.FocusRegion region) {
        var descendants = new java.util.HashSet<String>();
        identities(descendants);
        var live =
            rows.stream()
                .map(row -> row.node().id)
                .filter(descendants::contains)
                .collect(java.util.stream.Collectors.toSet());
        String fallback =
            children.stream()
                .filter(child -> child.spec.key().equals(region.fallback()))
                .findFirst()
                .orElseThrow()
                .id;
        // A still-present control can have become disabled. The panel prefers an exact active
        // target, then tries these declared nearest-to-outer fallback candidates after layout.
        for (var previous : attachedFocusIds) panel.redirectFocus(previous, fallback);
        attachedFocusIds = java.util.Set.copyOf(live);
      }
    }

    void disclosureFailures(List<UiDisclosureFailure> into) {
      if (disclosureFailure != null && disclosureFailure.disclosure().allowed())
        into.add(disclosureFailure);
      if (spec instanceof ViewSpec.Disclosure && !expanded) return;
      for (var child : children) child.disclosureFailures(into);
      if (branch != null) branch.disclosureFailures(into);
    }

    private void selectBranch(String key, ViewSpec.Branch factory) {
      selectBranch(
          key,
          factory,
          UiDisclosure.all(
              List.of(propDisclosure, root.captureDisclosure(reads), flowDisclosure),
              root.disclosureLimit()));
    }

    private void selectBranch(String key, ViewSpec.Branch factory, UiDisclosure props) {
      requireDisclosure(props);
      if (Objects.equals(selectedBranch, key)
          && branch != null
          && branch.lifetimeDisclosure.allowed()) return;
      if (branch != null && !branch.lifetimeDisclosure.allowed()) {
        // Revoked props cannot authorize retention of the old branch. Retire its exclusive
        // attachments before the replacement borrows them; failed release stops readmission.
        var revoked = branchScope;
        branch = null;
        branchScope = null;
        selectedBranch = null;
        retire(revoked);
      }
      var nextScope = scope.child();
      final Node next;
      try {
        next = new Node(factory.build(nextScope), nextScope, props, themePath);
        next.reconcile();
      } catch (RuntimeException | Error failed) {
        if (failed instanceof RuntimeException problem) {
          var admission = takeProjectionDisclosure(problem, props);
          try {
            admission = scope.retireForFailure(nextScope, admission);
          } catch (RuntimeException | Error releaseFailed) {
            if (releaseFailed != problem) problem.addSuppressed(releaseFailed);
            if (retirementFailure == null) retirementFailure = problem;
            projectedFailure = new ProjectionFailure(problem, admission);
            throw new DisclosureRetirementFailure(problem);
          }
          projectedFailure = new ProjectionFailure(problem, admission);
        } else cleanup(nextScope, failed);
        if (nextScope.releaseFailure().isPresent()) throw new DisclosureRetirementFailure(failed);
        throw failed;
      }
      var previous = branchScope;
      branchScope = nextScope;
      branch = next;
      selectedBranch = key;
      if (previous != null) retire(previous);
    }

    void failures(List<UiRowFailure> into) {
      if (repeated != null) repeated.failures(into);
      for (var child : children) child.failures(into);
      if (branch != null) branch.failures(into);
    }

    Optional<RuntimeException> collectionFailure() {
      if (repeated != null && repeated.problem != null) return Optional.of(repeated.problem);
      for (var child : children) {
        var failed = child.collectionFailure();
        if (failed.isPresent()) return failed;
      }
      return branch == null ? Optional.empty() : branch.collectionFailure();
    }

    Optional<UiDisclosure> collectionFailureDisclosure() {
      if (repeated != null && repeated.problem != null)
        return Optional.of(repeated.problemDisclosure);
      for (var child : children) {
        var result = child.collectionFailureDisclosure();
        if (result.isPresent()) return result;
      }
      return branch == null ? Optional.empty() : branch.collectionFailureDisclosure();
    }

    private void captureFlowDisclosure(List<? extends UiRead<?>> inputs) {
      flowDisclosure =
          UiDisclosure.all(
              List.of(propDisclosure, root.captureDisclosure(inputs)), root.disclosureLimit());
      requireDisclosure(flowDisclosure);
    }

    void inputs(List<UiRead<?>> into) {
      add(into, reads);
      add(into, querySubmitReads);
      if (textMount != null) add(into, textMount.inputs());
      if (spec instanceof ViewSpec.Loading<?>) return;
      for (var child : children) child.inputs(into);
      if (branch != null
          && !(spec instanceof ViewSpec.Disclosure)
          && !(spec instanceof ViewSpec.Errored)) branch.inputs(into);
    }

    void clearProjectedRows() {
      cachedRow = null;
      observed = null;
      disclosureRows = List.of();
      boundaryRows = List.of();
      loadingRows = List.of();
      listData = null;
      listActive = Optional.empty();
      listAccepted = java.util.Set.of();
      if (listWidget != null) listWidget.clear();
      if (sliderWidget != null) sliderWidget.suspend();
      if (laneWidget != null) laneWidget.suspend();
      if (transportWidget != null) transportWidget.suspend();
      laneFrame = null;
      transportFrame = null;
      lanePointValue = null;
      sliderValue = null;
      if (textMount != null) textMount.clear();
      if (queryWidget != null) {
        queryWidget.setValue("");
        queryValue = null;
      }
      for (var child : children) child.clearProjectedRows();
      if (branch != null) branch.clearProjectedRows();
    }

    void rows(List<Row> into) {
      rows(into, UiAvailability.READY);
    }

    void rows(List<Row> into, UiAvailability inherited) {
      rows(into, inherited, null);
    }

    void rows(List<Row> into, UiAvailability inherited, Node flow) {
      rows(into, inherited, flow, UiDisclosure.OPEN);
    }

    private UiDisclosure publicationDisclosure() {
      var current = new ArrayList<>(reads.stream().map(UiRead::disclosure).toList());
      current.add(flowDisclosure);
      if (!current.equals(disclosureInputs)) {
        var all = new ArrayList<UiDisclosure>();
        all.add(lifetimeDisclosure);
        all.addAll(current);
        committedDisclosure = UiDisclosure.all(all, scope.disclosureLimit());
        disclosureInputs = List.copyOf(current);
      }
      return committedDisclosure;
    }

    private void rows(List<Row> into, UiAvailability inherited, Node flow, UiDisclosure ancestor) {
      if (readUnavailable != null) return;
      int start = into.size();
      try {
        requireDisclosure(lifetimeDisclosure);
        requireDisclosure(ancestor);
        if (repeated == null) for (var input : reads) requireAvailable(List.of(input));
        var admission =
            UiDisclosure.all(List.of(ancestor, publicationDisclosure()), scope.disclosureLimit());
        requireDisclosure(admission);
        rowsAvailable(into, inherited, flow, admission);
      } catch (ReadUnavailable missing) {
        if (missing.evaluationFailure != null) throw missing;
        while (into.size() > start) into.removeLast();
        missing.disclosure =
            joinFailureAdmissions(missing.disclosure, ancestor, lifetimeDisclosure);
        readUnavailable = missing;
        readWithdrawalPending = true;
      }
    }

    private void withdrawRead(ReadUnavailable missing) {
      readUnavailable = missing;
      readWithdrawalPending = false;
      var cleanup = new CleanupAttempts(committedDisclosure);
      cleanup.run(this::suspend);
      // Even a failed release must withdraw cached native content. Local state remains owned;
      // neither the callback attempt nor cache withdrawal proves a resource was released.
      cleanup.run(this::clearProjectedRows);
      cleanup.finish();
    }

    private void drainReadWithdrawals() {
      if (readUnavailable == null && !readWithdrawalPending) {
        try {
          // An earlier sibling may have failed before reconciliation reached this contribution.
          // Inspect only its committed cached admission; never poll an observation here.
          requireDisclosure(committedDisclosure);
        } catch (ReadUnavailable missing) {
          withdrawRead(missing);
          return;
        }
      }
      if (readWithdrawalPending) {
        withdrawRead(readUnavailable);
        return;
      }
      var cleanup = new CleanupAttempts(committedDisclosure);
      for (var child : children) cleanup.run(child::drainReadWithdrawals);
      if (branch != null) cleanup.run(branch::drainReadWithdrawals);
      cleanup.finish();
    }

    private void rowsAvailable(
        List<Row> into, UiAvailability inherited, Node flow, UiDisclosure admission) {
      var childrenAvailability = inherited;
      if (spec instanceof ViewSpec.Enabled enabled
          && inherited.available()
          && !enabled.condition().snapshot().value())
        childrenAvailability =
            UiAvailability.blocked(
                "ui.presentation_disabled",
                "This control is disabled by the current presentation condition.");
      if (repeated != null && repeated.problem != null) {
        var diagnosis = diagnostic(repeated.problem);
        childrenAvailability = new UiAvailability(false, diagnosis);
        into.add(
            new Row(
                    this,
                    Kind.TEXT,
                    Component.translatableWithFallback(
                        "reform.ui.list_unavailable", "This list could not update."),
                    report(diagnosis),
                    UiAvailability.READY)
                .disclosed(admission));
      }
      var current = projectedRow();
      if (current != null) {
        if ((current.kind() == Kind.ACTION
                || current.kind() == Kind.DISCLOSURE
                || current.kind() == Kind.FIELD
                || current.kind() == Kind.CHOICE_LIST
                || current.kind() == Kind.SEGMENTED_CHOICE
                || current.kind() == Kind.PREVIEW
                || current.kind() == Kind.SCALAR_SLIDER
                || current.kind() == Kind.TIME_LANE
                || current.kind() == Kind.TIME_TRANSPORT
                || current.kind() == Kind.TOGGLE
                || current.kind() == Kind.QUERY_INPUT
                || current.kind() == Kind.TEXT_INPUT
                || current.kind() == Kind.COMPLETION)
            && !inherited.available())
          current =
              new Row(this, current.kind(), current.label(), current.body(), inherited)
                  .withNarration(current.narration());
        into.add(current.withFlow(flow).disclosed(admission));
      }
      if (spec instanceof ViewSpec.Loading<?>) {
        for (var row : loadingRows)
          into.add((inherited.available() ? row : row.blocked(inherited)).disclosed(admission));
        return;
      }
      for (var child : children) {
        if (spec instanceof ViewSpec.Row
            || spec instanceof ViewSpec.Browser
            || spec instanceof ViewSpec.Grid) into.add(child.decoration(Kind.LAYOUT_CELL));
        child.rows(
            into,
            childrenAvailability,
            spec instanceof ViewSpec.Actions
                ? this
                : (spec instanceof ViewSpec.Theme || spec instanceof ViewSpec.Enabled)
                    ? flow
                    : null,
            admission);
        if (spec instanceof ViewSpec.Row
            || spec instanceof ViewSpec.Browser
            || spec instanceof ViewSpec.Grid) into.add(child.decoration(Kind.LAYOUT_END));
      }
      if (spec instanceof ViewSpec.Disclosure) {
        if (expanded) {
          if (disclosureFailure != null) {
            boolean disclosed = disclosureFailure.disclosure().allowed();
            var report = disclosed ? disclosureFailure.report() : disclosureFailure.summary();
            var guard =
                disclosed
                    ? UiDisclosure.all(
                        List.of(admission, disclosureFailure.disclosure()), scope.disclosureLimit())
                    : admission;
            into.add(
                new Row(
                        this,
                        Kind.TEXT,
                        Component.translatableWithFallback(
                            "reform.ui.disclosure_unavailable", "This content is unavailable."),
                        report(report),
                        UiAvailability.READY)
                    .disclosed(guard));
          }
          for (var row : disclosureRows) {
            if (!childrenAvailability.available()
                && (row.kind() == Kind.ACTION
                    || row.kind() == Kind.DISCLOSURE
                    || row.kind() == Kind.FIELD
                    || row.kind() == Kind.CHOICE_LIST
                    || row.kind() == Kind.SEGMENTED_CHOICE
                    || row.kind() == Kind.PREVIEW
                    || row.kind() == Kind.SCALAR_SLIDER
                    || row.kind() == Kind.TIME_LANE
                    || row.kind() == Kind.TIME_TRANSPORT
                    || row.kind() == Kind.TOGGLE
                    || row.kind() == Kind.QUERY_INPUT
                    || row.kind() == Kind.TEXT_INPUT
                    || row.kind() == Kind.COMPLETION)) row = row.blocked(childrenAvailability);
            into.add(row.disclosed(admission));
          }
          if (!disclosureRows.isEmpty()) {
            int last = into.size() - 1;
            into.set(last, into.get(last).endDisclosure());
          }
        }
      } else if (spec instanceof ViewSpec.Errored) {
        for (var row : boundaryRows) {
          if (!childrenAvailability.available()) row = row.blocked(childrenAvailability);
          into.add(row.disclosed(admission));
        }
      } else if (branch != null) branch.rows(into, childrenAvailability, null, admission);
      if (spec instanceof ViewSpec.Row
          || spec instanceof ViewSpec.Browser
          || spec instanceof ViewSpec.Grid
          || spec instanceof ViewSpec.Frame
          || spec instanceof ViewSpec.Padding
          || spec instanceof ViewSpec.Background
          || spec instanceof ViewSpec.Clip
          || spec instanceof ViewSpec.Anchor
          || spec instanceof ViewSpec.HeightFrame) into.add(decoration(Kind.LAYOUT_END));
      if (spec instanceof ViewSpec.Section) into.add(decoration(Kind.CLOSE));
    }

    private Row decoration(Kind kind) {
      // These boundaries describe this immutable node, not a newly evaluated read projection.
      // Retain their identity just as projectedRow retains unchanged declared content.
      if (decorationRows == null) decorationRows = new java.util.EnumMap<>(Kind.class);
      return decorationRows.computeIfAbsent(
          kind,
          value ->
              new Row(this, value, Component.empty(), Component.empty(), UiAvailability.READY));
    }

    private ReadUnavailable missingRead() {
      if (readUnavailable != null) return readUnavailable;
      if (spec instanceof ViewSpec.Disclosure)
        return null; // Its trigger owns the content diagnostic.
      for (var child : children) {
        var missing = child.missingRead();
        if (missing != null) return missing;
      }
      return branch == null ? null : branch.missingRead();
    }

    private Component nativeFieldError() {
      if (expanded || surfaceLink == null || !surfaceLink.ownsDisclosure(spec))
        return Component.empty();
      var report = surfaceLink.field().state().snapshot().value().validation();
      return report.issues().isEmpty()
          ? Component.empty()
          : Component.literal(report.issues().getFirst().fallback());
    }

    private Row projectedRow() {
      var revisions = new long[reads.size()];
      for (int i = 0; i < reads.size(); i++) revisions[i] = reads.get(i).snapshot().revision();
      if (observed != null && java.util.Arrays.equals(observed, revisions)) return cachedRow;
      var next =
          projectFor(
              this,
              reads,
              () ->
                  switch (spec) {
                    case ViewSpec.Text text -> {
                      statusStamp =
                          text.announcement().map(read -> read.snapshot().value()).orElse(null);
                      yield new Row(
                          this,
                          Kind.TEXT,
                          text.title().resolve(),
                          text.body().resolve(),
                          UiAvailability.READY);
                    }
                    case ViewSpec.SegmentedChoice<?> choice -> {
                      var parts = choice.parts();
                      segmentedRevision = parts.binding().value().snapshot().revision();
                      listData = parts.data();
                      listActive = parts.selected();
                      listAccepted = listActive.map(java.util.Set::of).orElse(java.util.Set.of());
                      yield new Row(
                          this,
                          Kind.SEGMENTED_CHOICE,
                          parts.label().resolve(),
                          parts.help().resolve(),
                          parts.changes().availability());
                    }
                    case ViewSpec.ChoiceList list -> {
                      var parts = list.parts();
                      listData = parts.data().snapshot().value();
                      listActive = parts.active().value().snapshot().value();
                      listAccepted = java.util.Set.copyOf(parts.accepted().snapshot().value());
                      listAnchor =
                          parts
                              .viewport()
                              .map(binding -> binding.value().snapshot().value())
                              .orElse(Optional.empty());
                      yield new Row(
                          this,
                          Kind.CHOICE_LIST,
                          parts.label().resolve(),
                          parts.help().resolve(),
                          parts.active().changes().availability());
                    }
                    case ViewSpec.QueryInput query -> {
                      var parts = query.parts();
                      queryValue = parts.value().snapshot().value();
                      if (queryValue.text().length() > parts.maximumCharacters())
                        throw new PolicyRefusal(
                            "ui.query_limit",
                            "The query exceeds this control's declared text allowance.");
                      yield new Row(
                          this,
                          Kind.QUERY_INPUT,
                          parts.label().resolve(),
                          parts.help().resolve(),
                          parts.changes().availability());
                    }
                    case ViewSpec.TextInput<?> input -> {
                      textMount.project();
                      yield new Row(
                          this,
                          Kind.TEXT_INPUT,
                          input.parts().label().resolve(),
                          input.parts().help().resolve(),
                          UiAvailability.READY);
                    }
                    case ViewSpec.Toggle toggle -> {
                      var parts = toggle.parts();
                      toggleValue = parts.binding().value().snapshot().value();
                      yield new Row(
                          this,
                          Kind.TOGGLE,
                          parts.label().resolve(),
                          parts.help().resolve(),
                          parts.binding().changes().availability());
                    }
                    case ViewSpec.ScalarSlider<?> slider -> {
                      var parts = slider.parts();
                      sliderValue = sliderControl.presentation();
                      sliderTuning = parts.tuning().snapshot().value();
                      yield new Row(
                          this,
                          Kind.SCALAR_SLIDER,
                          parts.label().resolve(),
                          parts.help().resolve(),
                          sliderValue.availability());
                    }
                    case ViewSpec.TimeLane<?> lane -> laneRow(lane.parts());
                    case ViewSpec.TimeTransport<?> transport -> transportRow(transport.parts());
                    case ViewSpec.EditableTimeLane<?, ?> lane -> laneRow(lane.parts());
                    case ViewSpec.PointLane<?, ?> lane -> laneRow(lane.editor().parts());
                    case ViewSpec.WindowedTimeLane<?> lane -> laneRow(lane.parts());
                    case ViewSpec.WindowedPointLane<?, ?> lane -> laneRow(lane.editor().parts());
                    case ViewSpec.Preview preview ->
                        new Row(
                            this,
                            Kind.PREVIEW,
                            preview.controller().title(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Disclosure disclosure -> {
                      var label = disclosure.parts().label().resolve();
                      var body = disclosure.parts().description().resolve().copy();
                      if (!expanded) join(body, disclosure.parts().collapsedSummary().resolve());
                      yield new Row(
                              this,
                              Kind.DISCLOSURE,
                              Component.translatableWithFallback(
                                  expanded
                                      ? "reform.ui.disclosure_hide"
                                      : "reform.ui.disclosure_show",
                                  expanded ? "Hide %s" : "Show %s",
                                  label),
                              body,
                              disclosureCommand.availability())
                          .withNarration(nativeFieldError());
                    }
                    case ViewSpec.Action action ->
                        new Row(
                            this,
                            Kind.ACTION,
                            action.label().resolve(),
                            action.help().resolve(),
                            Objects.requireNonNull(action.command().availability()));
                    case ViewSpec.FieldPart part -> {
                      var field = part.field();
                      var state = field.state().snapshot().value();
                      yield switch (part.role()) {
                        case LABEL ->
                            new Row(
                                this,
                                Kind.TEXT,
                                field.labelText().resolve(),
                                Component.empty(),
                                UiAvailability.READY);
                        case DESCRIPTION ->
                            new Row(
                                this,
                                Kind.TEXT,
                                Component.empty(),
                                field.descriptionText().resolve(),
                                UiAvailability.READY);
                        case FEEDBACK ->
                            new Row(
                                this,
                                Kind.TEXT,
                                Component.empty(),
                                report(state.validation()),
                                UiAvailability.READY);
                        case CONTROL ->
                            new Row(
                                this,
                                Kind.FIELD,
                                field.labelText().resolve(),
                                Component.empty(),
                                UiAvailability.READY);
                      };
                    }
                    case ViewSpec.Browser ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_ROW,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.HeightFrame ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_FRAME,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Row ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_ROW,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Grid ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_GRID,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Frame ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_FRAME,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Padding ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_PADDING,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Background ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_BACKGROUND,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Clip ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_CLIP,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Anchor ignored ->
                        new Row(
                            this,
                            Kind.LAYOUT_ANCHOR,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.Section section ->
                        new Row(
                            this,
                            Kind.OPEN,
                            section.title().resolve(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.FieldSurface surface ->
                        new Row(
                            this,
                            Kind.SURFACE,
                            Component.empty(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.FieldCompletion input ->
                        new Row(
                            this,
                            Kind.COMPLETION,
                            input.parts().label().resolve(),
                            Component.empty(),
                            UiAvailability.READY);
                    case ViewSpec.NativeFieldInput input ->
                        new Row(
                            this,
                            Kind.FIELD,
                            input.surface().field().labelText().resolve(),
                            Component.empty(),
                            UiAvailability.READY);
                    default -> null;
                  });
      cachedRow = next;
      observed = revisions;
      return next;
    }
  }

  private final String nativePrefix = "ui:" + java.util.UUID.randomUUID() + ":";
  private final UiScope root;
  private Node tree;
  private long sequence, revision = -1, inspectionAttachment;
  private Object attachment;
  private FormPanel nativeAttachmentPanel;
  private boolean attached;
  private List<Row> rows = List.of();
  private UiReadingContent reading = UiReadingContent.EMPTY;
  private UiReadingContent exposedReading = UiReadingContent.EMPTY;
  private java.util.function.UnaryOperator<UiReadingContent> layoutReading =
      java.util.function.UnaryOperator.identity();
  private java.util.Map<String, UiDisclosure> readingDisclosures = java.util.Map.of();
  private RuntimeException failure;
  private UiDisclosure failureDisclosure = UiDisclosure.OPEN;
  private UiDisclosure retirementDisclosure;
  private UiDisclosure diagnosticOverflow;
  private UiDisclosure diagnosticUnavailable;

  private record ProjectionFailure(Throwable cause, UiDisclosure disclosure) {}

  private ProjectionFailure projectedFailure;
  private Throwable retirementFailure;
  private Optional<design.inherent.reform.presentation.UiHostEnvironment> hostEnvironment =
      Optional.empty();
  private java.util.Set<ClientFieldParts<?>> requiredFields = java.util.Set.of();
  private UiActionResult lastAction;
  private UiDisclosure lastActionDisclosure = UiDisclosure.OPEN;
  private FormPanel environmentPanel;
  private ClientTheme environmentTheme;
  private NativeHostEnvironment environmentCapture;

  private MountedUiTree(ClientViewContext context, UiLimits limits) {
    this(context.openScope(limits));
  }

  private MountedUiTree(UiScope admitted) {
    root = admitted;
    root.onRetire(
        () -> {
          clearEnvironmentCache();
          layoutReading = java.util.function.UnaryOperator.identity();
          attachment = null;
          nativeAttachmentPanel = null;
          tree = null;
          rows = List.of();
          reading = UiReadingContent.EMPTY;
          requiredFields = java.util.Set.of();
        });
  }

  static <P> MountedUiTree open(
      ClientViewContext context, UiLimits limits, UiComponent<P> component, P props) {
    var mounted = new MountedUiTree(context, limits);
    try {
      mounted.tree =
          mounted
          .new Node(
              Objects.requireNonNull(component).build(mounted.root, Objects.requireNonNull(props)),
              mounted.root);
      mounted.refresh(true);
      return mounted;
    } catch (RuntimeException | Error failed) {
      mounted.cleanup(mounted.root, failed);
      throw failed;
    }
  }

  /** The layer borrows its original root kernel; closing it retires only this admitted child. */
  static MountedUiTree child(
      UiScope admitted,
      design.inherent.reform.minecraft.client.ui.UiBody body,
      UiDisclosure admission,
      java.util.Set<ClientFieldParts<?>> fields) {
    var mounted = new MountedUiTree(admitted);
    try {
      mounted.requiredFields = java.util.Set.copyOf(fields);
      for (var field : mounted.requiredFields)
        if (!field.belongsTo(admitted))
          throw new PolicyRefusal(
              "ui.foreign_field_part", "Create popup fields in their actual layer scope.");
      mounted.tree =
          mounted
          .new Node(
              Objects.requireNonNull(body).build(admitted),
              admitted,
              Objects.requireNonNull(admission),
              null);
      mounted.refreshCached(true);
      return mounted;
    } catch (RuntimeException | Error failed) {
      mounted.cleanup(admitted, failed);
      throw failed;
    }
  }

  void bindAnchors(ClientUiMount mount, FormPanel panel) {
    var anchors = new java.util.IdentityHashMap<PopupAnchor, Node>();
    int hooks = 0;
    for (var row : rows) {
      if (!(row.node().spec instanceof ViewSpec.Anchor spec)
          || row.kind() != Kind.LAYOUT_ANCHOR
          || !row.disclosure().allowed()) continue;
      if (anchors.put(spec.anchor(), row.node()) != null)
        throw new PolicyRefusal(
            "popup.anchor_reused", "Create a new anchor for each node lifetime.");
      spec.anchor().validateBinding(row.node().id, row.node().scope, mount);
      if (spec.anchor().needsBindingHook()) hooks++;
    }
    if ((long) root.usage().closeHooks() + hooks > root.limits().maximumCloseHooks())
      throw new PolicyRefusal("ui.budget_exceeded", "Popup anchor lifetime admission is full.");
    for (var row : rows) {
      if (!(row.node().spec instanceof ViewSpec.Anchor spec)) continue;
      if (row.kind() != Kind.LAYOUT_ANCHOR || !row.disclosure().allowed()) continue;
      var node = row.node();
      String id = node.id;
      spec.anchor().bind(id, node.scope, mount, () -> panel.anchorGeometry(id), row.disclosure());
    }
  }

  static MountedUiTree field(
      UiScope parent,
      ClientFieldComponent component,
      Function<UiScope, ClientFieldParts<?>> parts) {
    var mounted = new MountedUiTree(parent.child());
    try {
      var field = Objects.requireNonNull(parts.apply(mounted.root));
      mounted.requiredFields = java.util.Set.of(field);
      mounted.tree = mounted.new Node(component.build(mounted.root, field), mounted.root);
      mounted.refreshCached(true);
      return mounted;
    } catch (RuntimeException | Error failed) {
      mounted.cleanup(mounted.root, failed);
      throw failed;
    }
  }

  static <T> MountedUiTree section(
      UiScope parent,
      ClientSectionComponent<T> component,
      Function<UiScope, ClientSectionParts<T>> parts) {
    var mounted = new MountedUiTree(parent.child());
    try {
      var section = Objects.requireNonNull(parts.apply(mounted.root));
      mounted.requiredFields = java.util.Set.copyOf(section.requiredFields());
      mounted.tree = mounted.new Node(component.build(mounted.root, section), mounted.root);
      mounted.refreshCached(true);
      return mounted;
    } catch (RuntimeException | Error failed) {
      mounted.cleanup(mounted.root, failed);
      throw failed;
    }
  }

  private void fieldParts(List<Row> rows) {
    var families =
        new java.util.IdentityHashMap<
            ClientFieldParts<?>, java.util.EnumSet<ClientFieldParts.Role>>();
    var surfaces =
        new java.util.IdentityHashMap<ClientFieldParts<?>, ClientFieldParts.Surface<?>>();
    var nativeSlots = new java.util.IdentityHashMap<ClientFieldParts.Surface<?>, Boolean>();
    var completionSlots = new java.util.IdentityHashMap<ClientFieldParts.Surface<?>, Boolean>();
    for (var row : rows) {
      ClientFieldParts<?> field;
      ClientFieldParts.Role role;
      if (row.node().spec instanceof ViewSpec.FieldPart part) {
        field = part.field();
        role = part.role();
      } else if (row.node().spec instanceof ViewSpec.FieldSurface surface) {
        field = surface.surface().field();
        role = ClientFieldParts.Role.CONTROL;
        surfaces.put(field, surface.surface());
      } else if (row.node().spec instanceof ViewSpec.FieldCompletion input) {
        field = input.surface().field();
        if (!requiredFields.contains(field) || !field.belongsTo(root))
          throw new PolicyRefusal(
              "ui.foreign_field_part", "Suggestions need their original field surface.");
        if (completionSlots.put(input.surface(), true) != null)
          throw new PolicyRefusal("ui.duplicate_field_part", "Use field suggestions only once.");
        continue;
      } else if (row.node().spec instanceof ViewSpec.NativeFieldInput input) {
        field = input.surface().field();
        if (!requiredFields.contains(field) || !field.belongsTo(root))
          throw new PolicyRefusal(
              "ui.foreign_field_part", "Field parts must belong to this mounted field.");
        if (nativeSlots.put(input.surface(), true) != null)
          throw new PolicyRefusal(
              "ui.duplicate_field_part", "Use the original native input only once.");
        continue;
      } else continue;
      if (!requiredFields.contains(field) || !field.belongsTo(root))
        throw new PolicyRefusal(
            "ui.foreign_field_part", "Field parts must belong to this mounted field.");
      var roles =
          families.computeIfAbsent(
              field, ignored -> java.util.EnumSet.noneOf(ClientFieldParts.Role.class));
      if (!roles.add(role))
        throw new PolicyRefusal("ui.duplicate_field_part", "Use each field part only once.");
    }
    for (var surface : nativeSlots.keySet())
      if (surfaces.get(surface.field()) != surface)
        throw new PolicyRefusal(
            "ui.foreign_field_part", "The native input needs its original field surface.");
    for (var surface : completionSlots.keySet())
      if (!nativeSlots.containsKey(surface) || surfaces.get(surface.field()) != surface)
        throw new PolicyRefusal(
            "ui.foreign_field_part",
            "Suggestions need their visible original input and field surface.");
    var readableFields =
        requiredFields.stream()
            .filter(
                field ->
                    !(field.state().snapshot()
                            instanceof
                            design.inherent.reform.presentation.ui.UiObservation.Unavailable<?>)
                        || field.state().evaluationFailure().isPresent())
            .toList();
    if (!families.keySet().containsAll(readableFields))
      throw new PolicyRefusal(
          "ui.missing_field_part", "A field needs its label, control, and feedback parts.");
    for (var roles : families.values())
      if (!roles.containsAll(
          java.util.EnumSet.of(
              ClientFieldParts.Role.LABEL,
              ClientFieldParts.Role.CONTROL,
              ClientFieldParts.Role.FEEDBACK)))
        throw new PolicyRefusal(
            "ui.missing_field_part", "A field needs its label, control, and feedback parts.");
  }

  private void add(List<UiRead<?>> target, List<UiRead<?>> inputs) {
    if (inputs.size() > root.limits().maximumDependencies() - target.size())
      throw new PolicyRefusal(
          "ui.budget_exceeded", "The component's declared input allowance is full");
    target.addAll(inputs);
  }

  /** Returns whether the committed presentation needs to be mounted again. */
  boolean refresh(boolean force) {
    return refresh(force, true);
  }

  boolean refreshCached(boolean force) {
    return refresh(force, false);
  }

  private boolean refresh(boolean force, boolean observe) {
    root.requireCurrent();
    projectedFailure = null;
    var previousRows = rows;
    var previousReading = reading;
    var previousFailure = failure;
    var previousAttachment = attachment;
    var previousPanel = nativeAttachmentPanel;
    boolean previouslyAttached = attached;
    long previousSequence = sequence;
    long previousInspectionAttachment = inspectionAttachment;
    try {
      requireHealthyRetirement();
      if (observe) {
        prepareRefresh();
        root.refreshObservations();
      }
      if (!force && root.revision() == revision) return false;
      attachment = null;
      Throwable updateFailure = null;
      UiDisclosure updateFailureDisclosure = UiDisclosure.OPEN;
      try {
        tree.reconcile();
        var inputs = new ArrayList<UiRead<?>>();
        tree.inputs(inputs);
        for (var field : requiredFields)
          if (!inputs.contains(field.state())) add(inputs, List.of(field.state()));
        rows =
            root.project(
                inputs,
                () -> {
                  var current = new ArrayList<Row>();
                  tree.rows(current);
                  fieldParts(current);
                  // Geometry decoration must not retire an unchanged action/read projection.
                  // The projection token still changes when its actual declared reads change.
                  var prior = new java.util.IdentityHashMap<Object, Row>();
                  for (var row : rows) prior.put(row.projection(), row);
                  current.replaceAll(
                      row -> {
                        var old = prior.get(row.projection());
                        if (old == null || !row.disclosure().sameAdmission(old.disclosure()))
                          return row;
                        return row.withDisclosure(old.disclosure()).equals(old) ? old : row;
                      });
                  return List.copyOf(current);
                });
      } catch (RuntimeException | Error failed) {
        updateFailure = failed;
        updateFailureDisclosure =
            takeProjectionDisclosure(
                failed,
                failed instanceof RuntimeException
                    ? tree.lifetimeDisclosure
                    : unavailableFailureAdmission());
        projectedFailure = new ProjectionFailure(failed, updateFailureDisclosure);
        throw failed;
      } finally {
        try {
          tree.drainReadWithdrawals();
        } catch (RuntimeException | Error failed) {
          var primary = retirementFailure == null ? failed : retirementFailure;
          retainSecondaryFailure(primary, failed);
          retainSecondaryFailure(primary, updateFailure);
          var cleanupDisclosure = takeProjectionDisclosure(failed, tree.lifetimeDisclosure);
          var combined = joinFailureAdmissions(updateFailureDisclosure, cleanupDisclosure);
          projectedFailure = new ProjectionFailure(primary, combined);
          if (retirementFailure != null) rememberRetirementFailure(primary, combined);
          if (primary instanceof RuntimeException problem) throw problem;
          throw (Error) primary;
        }
      }
      failure = retirementFailure instanceof RuntimeException failed ? failed : tree.missingRead();
      if (retirementFailure != null) {
        failureDisclosure =
            retirementDisclosure == null ? unavailableFailureAdmission() : retirementDisclosure;
        rows = List.of();
      } else if (failure instanceof ReadUnavailable missing) {
        failureDisclosure = missing.disclosure;
      }
    } catch (RuntimeException failed) {
      if (retirementFailure != null) {
        var admission =
            takeProjectionDisclosure(
                retirementFailure,
                retirementDisclosure == null ? tree.lifetimeDisclosure : retirementDisclosure);
        rememberRetirementFailure(retirementFailure, admission);
        failureDisclosure = retirementDisclosure;
      } else {
        failureDisclosure = takeProjectionDisclosure(failed, tree.lifetimeDisclosure);
      }
      // Initial admission failures must not cache a partially constructed destination.
      if (revision < 0 && !(failed instanceof ReadUnavailable)) throw failed;
      failure = failed;
      // A poisoned lifetime cannot safely keep polling READ guards. Withdraw its old content.
      if (retirementFailure != null) rows = List.of();
      if (failed instanceof ReadUnavailable) {
        // Permission/context loss is not a stale-content offer. Remove previously disclosed values
        // and controls without recreating the actual owner or source.
        rows = List.of();
        tree.suspend();
        tree.clearProjectedRows();
        updateReadingContent();
        revision = root.revision();
        attachment = null;
        return true;
      }
      var blocked =
          new UiAvailability(
              false,
              failed instanceof PolicyRefusal refused
                  ? refused.report()
                  : new PolicyRefusal(
                          "ui.projection_failed", "This view could not update. Try again.")
                      .report());
      rows =
          rows.stream()
              .map(
                  row ->
                      (row.kind() == Kind.ACTION
                              || row.kind() == Kind.DISCLOSURE
                              || row.kind() == Kind.FIELD
                              || row.kind() == Kind.CHOICE_LIST
                              || row.kind() == Kind.SEGMENTED_CHOICE
                              || row.kind() == Kind.PREVIEW
                              || row.kind() == Kind.SCALAR_SLIDER
                              || row.kind() == Kind.TIME_LANE
                              || row.kind() == Kind.TIME_TRANSPORT
                              || row.kind() == Kind.TOGGLE
                              || row.kind() == Kind.QUERY_INPUT
                              || row.kind() == Kind.TEXT_INPUT
                              || row.kind() == Kind.COMPLETION)
                          ? row.blocked(blocked)
                          : row)
              .toList();
    }
    updateReadingContent();
    revision = root.revision();
    if (!force
        && previousFailure == null
        && failure == null
        && retirementFailure == null
        && sequence == previousSequence
        && rows.equals(previousRows)
        && reading.equals(previousReading)
        && nativeAttachmentPanel == previousPanel
        && attached == previouslyAttached
        && inspectionAttachment == previousInspectionAttachment) {
      // A sibling can advance the shared kernel without changing this committed presentation.
      // Keep its actual attachment and row identity; no host rebuild or stale packet is needed.
      rows = previousRows;
      attachment = previousAttachment;
      return false;
    }
    attachment = null;
    return true;
  }

  Optional<UiViewFailure> viewFailure() {
    root.requireCurrent();
    Throwable cause = retirementFailure != null ? retirementFailure : failure().orElse(null);
    if (cause == null || retirementFailure == null && cause instanceof ReadUnavailable)
      return Optional.empty();
    var report =
        retirementFailure != null
            ? new PolicyRefusal(
                    "ui.cleanup_failed",
                    "This view could not release its resources. Close the workspace or screen before trying again.")
                .report()
            : cause instanceof PolicyRefusal refused
                ? refused.report()
                : new PolicyRefusal(
                        "ui.projection_failed", "This view could not update. Try again.")
                    .report();
    return Optional.of(
        new UiViewFailure(
            report,
            cause,
            diagnosticAdmission(cause, currentFailureAdmission()),
            retirementFailure != null
                ? UiViewFailure.Kind.CLEANUP
                : UiViewFailure.Kind.PROJECTION));
  }

  private UiDisclosure diagnosticAdmission(Throwable cause, UiDisclosure captured) {
    // Original READ remains authoritative. Only this same mutable primary can gain another
    // cleanup contribution; an unrelated current error or different aggregate cannot gate it.
    // Compare cached aggregate fields and flat admission identity, never walk current view data.
    return joinFailureAdmissions(
        captured,
        UiDisclosure.capture(
            () -> {
              if (retirementFailure == cause
                  && (retirementDisclosure == null
                      || !captured.sameAdmission(retirementDisclosure)))
                throw new PolicyRefusal(
                    "ui.diagnostic_changed",
                    "Failure details changed. Inspect the current result.");
            }));
  }

  private boolean blocksIndependentControls() {
    return retirementFailure != null || failure != null && !(failure instanceof ReadUnavailable);
  }

  UiReadingContent readingContent() {
    root.requireCurrent();
    boolean denied = false;
    for (var entry : exposedReading.entries())
      if (!readingDisclosures.getOrDefault(entry.id(), UiDisclosure.OPEN).allowed()) {
        denied = true;
        break;
      }
    if (denied)
      exposedReading =
          new UiReadingContent(
              exposedReading.entries().stream()
                  .filter(
                      entry ->
                          readingDisclosures.getOrDefault(entry.id(), UiDisclosure.OPEN).allowed())
                  .toList());
    return layoutReading.apply(exposedReading);
  }

  List<StatusAnnouncements.Offer> announcementOffers() {
    return readingContent().entries().stream()
        .filter(entry -> entry.available() && entry.announcement().isPresent())
        .map(
            entry ->
                new StatusAnnouncements.Offer(
                    entry, readingDisclosures.getOrDefault(entry.id(), UiDisclosure.OPEN)))
        .toList();
  }

  private void updateReadingContent() {
    var entries = new ArrayList<UiReadingContent.Entry>();
    var guards = new java.util.HashMap<String, UiDisclosure>();
    if (failure != null) {
      var admission = currentFailureAdmission();
      boolean admittedDiagnostic = admission.allowed();
      var feedback = failureFeedback();
      guards.put(nativePrefix + "failure", admittedDiagnostic ? admission : UiDisclosure.OPEN);
      entries.add(
          new UiReadingContent.Entry(
              nativePrefix + "failure",
              UiReadingContent.Role.ALERT,
              feedback.getString(),
              "",
              false));
    }
    for (var row : rows) {
      // Native fields keep their own privacy/value/validation narration. Do not scrape buffers,
      // action labels, tooltips, layout wrappers, or arbitrary native widgets into this projection.
      if (row.kind() != Kind.OPEN && row.kind() != Kind.TEXT) continue;
      if (row.node().spec instanceof ViewSpec.FieldPart) continue;
      if (row.label().getString().isBlank() && row.body().getString().isBlank()) continue;
      var role =
          row.kind() == Kind.OPEN
              ? UiReadingContent.Role.HEADING
              : row.node().spec instanceof ViewSpec.Text text
                  ? text.role()
                  : UiReadingContent.Role.STATUS;
      entries.add(
          new UiReadingContent.Entry(
              row.node().id,
              role,
              row.label().getString(),
              row.body().getString(),
              row.availability().available(),
              Optional.ofNullable(row.node().statusStamp)));
      guards.put(row.node().id, row.disclosure());
    }
    var next = new UiReadingContent(entries);
    if (!next.equals(reading)) reading = next;
    exposedReading = reading;
    readingDisclosures = java.util.Map.copyOf(guards);
  }

  private Component failureFeedback() {
    if (retirementFailure == null && failure instanceof ReadUnavailable missing) {
      var message =
          Component.translatableWithFallback(
              "reform.ui.content_unavailable", "This content is unavailable.");
      if (currentFailureAdmission().allowed()) join(message, report(missing.observation.report()));
      return message;
    }
    var diagnostic = viewFailure().orElseThrow();
    var feedback = diagnostic.disclosure().allowed() ? diagnostic.report() : diagnostic.summary();
    if (retirementFailure != null)
      return Component.translatableWithFallback(
          "reform.ui.cleanup_failed", feedback.issues().getFirst().fallback());
    if (failure instanceof PolicyRefusal) return report(feedback);
    return Component.translatableWithFallback(
        "reform.ui.refresh_failed", feedback.issues().getFirst().fallback());
  }

  void prepareRefresh() {
    prepareRefresh(true);
  }

  boolean needsLoadingPrepass() {
    return attached && tree != null && tree.hasLoading();
  }

  void prepareSharedRefresh() {
    prepareRefresh(false);
  }

  private void prepareRefresh(boolean loadingPrepass) {
    root.requireCurrent();
    if (attached && tree != null) {
      captureEnvironment();
      // Existing managed updates precede the ordinary observation sweep. A loading subtree must
      // first withdraw stale input/work interests against the current cached service observation.
      if (loadingPrepass && tree.hasLoading()) root.refreshObservations();
      tree.beforeObserve();
    }
  }

  private void publishEnvironment(
      Optional<design.inherent.reform.presentation.UiHostEnvironment> value) {
    root.requireCurrent();
    hostEnvironment = Objects.requireNonNull(value);
    root.update(() -> tree.environment(hostEnvironment));
  }

  void environment(Optional<design.inherent.reform.presentation.UiHostEnvironment> value) {
    long before = root.revision();
    publishEnvironment(value);
    if (before != root.revision()) refreshCached(false);
  }

  private void captureEnvironment() {
    if (environmentPanel == null || !tree.hasHostEnvironment()) return;
    if (environmentCapture == null) environmentCapture = new NativeHostEnvironment();
    publishEnvironment(Optional.of(environmentCapture.capture(environmentPanel, environmentTheme)));
  }

  private void clearEnvironmentCache() {
    hostEnvironment = Optional.empty();
    environmentPanel = null;
    environmentTheme = null;
    if (environmentCapture != null) environmentCapture.clear();
  }

  void hide() {
    layoutReading = java.util.function.UnaryOperator.identity();
    clearEnvironmentCache();
    if (root.isOpen() && tree != null) environment(Optional.empty());
    attached = false;
    attachment = null;
    nativeAttachmentPanel = null;
    if (tree != null) {
      tree.retainInputs();
      tree.suspend();
    }
  }

  boolean isOpen() {
    return root.isOpen();
  }

  boolean hasCapturedInteraction() {
    return isOpen()
        && rows.stream()
            .anyMatch(
                row ->
                    (row.node().sliderWidget != null
                            && row.node().sliderWidget.hasCapturedInteraction())
                        || (row.node().laneWidget != null
                            && row.node().laneWidget.hasCapturedInteraction())
                        || (row.node().transportWidget != null
                            && row.node().transportWidget.hasCapturedInteraction()));
  }

  UiScope scope() {
    return root;
  }

  /**
   * Inspect committed offers only. No snapshot(), command availability(), refresh, or row factory.
   */
  ClientUiInspectionSnapshot inspect(
      design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits limits) {
    return inspect(limits, UiDisclosure.OPEN);
  }

  ClientUiInspectionSnapshot inspect(
      design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits limits,
      UiDisclosure contextAdmission) {
    root.project(
        List.of(),
        () -> {
          contextAdmission
              .refusal()
              .ifPresent(
                  failed -> {
                    throw failed;
                  });
          return null;
        });
    var graph = root.inspect(limits);
    var capturedRows = rows;
    var token = attachment;
    var capturedPanel = nativeAttachmentPanel;
    boolean capturedAttached = attached;
    boolean locallyAttached = capturedAttached && token != null && capturedPanel != null;
    var admissions = new ArrayList<UiDisclosure>();
    admissions.add(contextAdmission);
    var parts = new ArrayList<ClientUiInspectionSnapshot.Part>();
    var scopes = new LinkedHashMap<String, Long>();
    boolean[] truncated = {false};
    var controls =
        root.project(
            List.of(),
            () -> {
              int visited = 0;
              for (var row : capturedRows) {
                if (visited++ == limits.maximumNodes()) {
                  truncated[0] = true;
                  break;
                }
                if (!row.disclosure().allowed()) continue;
                root.requireCurrent();
                admissions.add(row.disclosure());
                long identity = row.node().scope.inspectionIdentity();
                scopes.put(row.node().id, identity);
                scopes.put(row.node().id + "/0", identity);
                var codes =
                    row.availability().report().issues().stream()
                        .limit(4)
                        .map(issue -> issue.code())
                        .filter(code -> code.length() <= 96 && code.matches("[a-z0-9_.:-]+"))
                        .toList();
                parts.add(
                    new ClientUiInspectionSnapshot.Part(
                        identity, row.kind().name(), row.availability().available(), codes));
              }
              return !locallyAttached
                  ? new FormPanel.Inspection(List.of(), List.of(), 0, false)
                  : capturedPanel.inspectControls(scopes, limits.maximumNodes());
            });
    admissions.addAll(controls.admissions());
    var disclosure = UiDisclosure.all(admissions, root.disclosureLimit());
    var guard =
        root.captureDisclosure(
            () -> {
              if (attachment != token
                  || rows != capturedRows
                  || nativeAttachmentPanel != capturedPanel
                  || attached != capturedAttached)
                throw new PolicyRefusal(
                    "ui.inspection_stale", "Capture the current mounted metadata again.");
              disclosure
                  .refusal()
                  .ifPresent(
                      failed -> {
                        throw failed;
                      });
            });
    return new ClientUiInspectionSnapshot(
        graph,
        new ClientUiInspectionSnapshot.Metadata(
            graph.metadata(),
            inspectionAttachment,
            locallyAttached,
            parts,
            controls.controls(),
            controls.unobservedControls(),
            truncated[0] || controls.truncated() || graph.metadata().truncated(),
            ClientUiInspectionSnapshot.Observation.UNOBSERVED,
            ClientUiInspectionSnapshot.Observation.UNOBSERVED,
            ClientUiInspectionSnapshot.Observation.UNOBSERVED),
        guard);
  }

  List<Row> snapshot() {
    root.requireCurrent();
    return rows.stream().filter(row -> row.disclosure().allowed()).toList();
  }

  boolean nativeInputVisible() {
    return nativeInputVisible(null);
  }

  boolean nativeInputVisible(design.inherent.reform.definition.FieldPath path) {
    root.requireCurrent();
    return attached
        && rows.stream()
            .anyMatch(
                row -> {
                  if (row.kind() != Kind.FIELD
                      || !row.availability().available()
                      || !row.disclosure().allowed()) return false;
                  ClientFieldParts<?> field =
                      row.node().spec instanceof ViewSpec.FieldPart part
                          ? part.field()
                          : row.node().spec instanceof ViewSpec.NativeFieldInput input
                              ? input.surface().field()
                              : null;
                  return field != null
                      && (path == null || field.binding().identity().path().equals(path));
                });
  }

  String nativeDisclosureFocus(FormPanel panel, design.inherent.reform.definition.FieldPath path) {
    root.requireCurrent();
    if (!attached) return null;
    for (var row : rows) {
      var node = row.node();
      if (row.kind() != Kind.DISCLOSURE
          || node.surfaceLink == null
          || !node.surfaceLink.ownsDisclosure(node.spec)
          || !node.surfaceLink.field().binding().identity().path().equals(path)
          || !row.availability().available()
          || !row.disclosure().allowed()) continue;
      // Resolve only this field's original disclosure, never an unrelated visible action.
      var focus = panel.fieldFocus(node.id, null);
      if (focus != null) return focus;
    }
    return null;
  }

  Optional<RuntimeException> failure() {
    if (retirementFailure instanceof RuntimeException failed) return Optional.of(failed);
    if (failure != null) return Optional.of(failure);
    return tree == null ? Optional.empty() : tree.collectionFailure();
  }

  Optional<UiActionResult> lastAction() {
    return lastActionDisclosure.allowed() ? Optional.ofNullable(lastAction) : Optional.empty();
  }

  List<UiRowFailure> rowFailures() {
    root.requireCurrent();
    var failures = new ArrayList<UiRowFailure>();
    tree.failures(failures);
    return List.copyOf(failures);
  }

  void append(
      FormPanel panel,
      ClientTheme theme,
      Function<Runnable, Runnable> hostGuard,
      Runnable changed,
      Runnable focusForAction) {
    root.requireCurrent();
    if (tree.hasHostEnvironment()) {
      environmentPanel = panel;
      environmentTheme = theme;
      long before = root.revision();
      captureEnvironment();
      if (before != root.revision()) refreshCached(false);
    } else clearEnvironmentCache();
    // Locale/font reflow can change native translated text without changing a data read.
    // Reformat only committed Components; no source, text factory, or command is evaluated here.
    updateReadingContent();
    Object token = new Object();
    inspectionAttachment = Math.incrementExact(inspectionAttachment);
    attachment = token;
    nativeAttachmentPanel = panel;
    attached = true;
    layoutReading = content -> panel.layoutReading(content, nativePrefix);
    panel.readingContent(this::readingContent);
    for (var row : rows)
      if (row.kind() != Kind.CLOSE
          && row.kind() != Kind.LAYOUT_END
          && row.kind() != Kind.LAYOUT_CELL)
        panel.disclosure(row.node().id, row.disclosure(), root.disclosureLimit());
    if (failure != null) panel.row(nativePrefix + "failure", failureFeedback(), Component.empty());
    tree.focusRedirects(panel);
    final class ActionFlow {
      Node node;
      final ArrayList<FormPanel.ActionPart> parts = new ArrayList<>();

      void flush() {
        if (parts.isEmpty()) return;
        panel.scoped(node.theme(theme), () -> panel.actionFlow(node.id, parts));
        parts.clear();
      }
    }
    var actions = new ActionFlow();
    for (var row : rows) {
      if (!row.disclosure().allowed()
          && row.kind() != Kind.OPEN
          && row.kind() != Kind.CLOSE
          && row.kind() != Kind.LAYOUT_ROW
          && row.kind() != Kind.LAYOUT_GRID
          && row.kind() != Kind.LAYOUT_FRAME
          && row.kind() != Kind.LAYOUT_PADDING
          && row.kind() != Kind.LAYOUT_BACKGROUND
          && row.kind() != Kind.LAYOUT_CLIP
          && row.kind() != Kind.LAYOUT_ANCHOR
          && row.kind() != Kind.LAYOUT_CELL
          && row.kind() != Kind.LAYOUT_END) continue;
      if (row.flow() != actions.node
          || (row.kind() != Kind.ACTION && row.kind() != Kind.DISCLOSURE)) {
        actions.flush();
        actions.node = row.flow();
      }
      var scopedTheme = row.node().theme(theme);
      panel.scoped(
          scopedTheme,
          () -> {
            switch (row.kind()) {
              case SURFACE -> {} // Ownership/semantics marker; its children supply the actual
              // surface.
              case COMPLETION -> {
                var node = row.node();
                if (blocksIndependentControls() || !row.availability().available()) {
                  if (node.completion != null) node.completion.suspend();
                  break;
                }
                var spec = (ViewSpec.FieldCompletion) node.spec;
                if (node.completion == null)
                  node.completion =
                      new ClientIdCompletion(
                          node.scope, spec.surface().field().input().orElseThrow(), spec.parts());
                node.completion.attach(row.label(), scopedTheme);
                var feedback = node.completion.feedback();
                if (!feedback.getString().isBlank())
                  panel.anchorRow(node.id + ":completion-feedback", Component.empty(), feedback);
              }
              case TEXT -> {
                if (row.node().spec instanceof ViewSpec.FieldPart part
                    && part.role() == ClientFieldParts.Role.LABEL
                    && part.field().anchor() != null) panel.anchor(part.field().anchor());
                if (!(row.node().spec instanceof ViewSpec.FieldPart)
                    || !row.label().getString().isBlank()
                    || !row.body().getString().isBlank())
                  panel.anchorRow(row.node().id, row.label(), row.body());
              }
              case FIELD -> {
                var widgets =
                    row.node().spec instanceof ViewSpec.NativeFieldInput input
                        ? input.surface().field().nativeWidgets()
                        : ((ViewSpec.FieldPart) row.node().spec).field().widgets();
                if (blocksIndependentControls() || !row.availability().available()) {
                  for (var widget : widgets) {
                    widget.active = false;
                    if (widget instanceof FormEditBox input) input.setEditable(false);
                  }
                }
                panel.field(
                    row.node().id,
                    Component.empty(),
                    row.availability().available()
                        ? Component.empty()
                        : report(row.availability().report()),
                    widgets.toArray(net.minecraft.client.gui.components.AbstractWidget[]::new));
              }
              case SEGMENTED_CHOICE -> {
                var node = row.node();
                var parts = ((ViewSpec.SegmentedChoice<?>) node.spec).parts();
                if (node.listWidget == null) node.listWidget = new ChoiceListWidget(row.label());
                var widget = node.listWidget;
                widget.setMessage(row.label());
                widget.active = !blocksIndependentControls() && row.availability().available();
                var data = node.listData;
                widget.prepareSegments(
                    data,
                    node.listActive,
                    scopedTheme,
                    key -> {
                      var expected = widget.observedActive();
                      long expectedRevision = widget.acceptedRevision();
                      dispatch(
                          token,
                          node,
                          row.disclosure(),
                          hostGuard,
                          changed,
                          () -> execute(node, parts.changes(), key),
                          () ->
                              retainedChoice(node, data, key)
                                  && node.listActive.equals(expected)
                                  && node.segmentedRevision == expectedRevision);
                    });
                widget.acceptedRevision(node.segmentedRevision);
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                // Full labels remain available through the original native tooltip and narration.
                var titles = Component.empty();
                for (var item : data.items()) {
                  if (!titles.getString().isEmpty()) titles.append(" | ");
                  titles.append(item.title());
                }
                widget.setTooltip(Tooltip.create(titles));
                ControlSizing.offer(
                    widget, Math.max(widget.segmentPreferredWidth(), 80), widget.getHeight());
                panel.blockField(node.id, row.label(), help, widget);
              }
              case CHOICE_LIST -> {
                var node = row.node();
                var parts = ((ViewSpec.ChoiceList) node.spec).parts();
                if (node.listWidget == null) node.listWidget = new ChoiceListWidget(row.label());
                var widget = node.listWidget;
                widget.setMessage(row.label());
                widget.active = !blocksIndependentControls() && row.availability().available();
                var data = node.listData;
                widget.prepare(
                    data,
                    node.listActive,
                    node.listAccepted,
                    parts.visibleRows(),
                    parts.overscan(),
                    scopedTheme,
                    key -> {
                      var expectedActive = widget.observedActive();
                      dispatch(
                          token,
                          node,
                          row.disclosure(),
                          hostGuard,
                          changed,
                          () -> {
                            execute(node, parts.active().changes(), Optional.of(key));
                            if (node.lastResult instanceof UiActionResult.Applied)
                              parts
                                  .viewport()
                                  .ifPresent(
                                      binding ->
                                          execute(
                                              node, binding.changes(), widget.observedAnchor()));
                          },
                          () ->
                              retainedChoice(node, data, key)
                                  && node.listActive.equals(expectedActive));
                    },
                    (key, keyboard) -> {
                      var expectedActive = widget.observedActive();
                      dispatch(
                          token,
                          node,
                          row.disclosure(),
                          hostGuard,
                          changed,
                          () -> {
                            if (!retainedChoice(node, data, key)) return;
                            execute(node, parts.active().changes(), Optional.of(key));
                            if (root.isOpen()
                                && node.scope.isOpen()
                                && node.lastResult instanceof UiActionResult.Applied)
                              execute(node, parts.accept(), key);
                          },
                          () ->
                              retainedChoice(node, data, key)
                                  && (!keyboard || node.listActive.equals(expectedActive)));
                    });
                widget.viewport(
                    node.listAnchor,
                    () ->
                        parts
                            .viewport()
                            .ifPresent(
                                binding -> {
                                  var anchor = widget.observedAnchor();
                                  dispatch(
                                      token,
                                      node,
                                      row.disclosure(),
                                      hostGuard,
                                      changed,
                                      () -> execute(node, binding.changes(), anchor),
                                      () ->
                                          anchor
                                              .map(key -> retainedChoice(node, data, key))
                                              .orElse(false));
                                }));
                ControlSizing.offer(
                    widget,
                    scopedTheme
                        .values()
                        .value(
                            design.inherent.reform.presentation.ThemeValues.Role
                                .CONTROL_TEXT_INPUT),
                    widget.getHeight());
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                panel.blockField(node.id, row.label(), help, widget);
                if (node.viewportHeight != null) panel.viewportHeight(widget, node.viewportHeight);
              }
              case TOGGLE -> {
                var node = row.node();
                var parts = ((ViewSpec.Toggle) node.spec).parts();
                var widget =
                    net.minecraft.client.gui.components.Checkbox.builder(
                            scopedTheme.text(ClientTheme.TextRole.VALUE, row.label()),
                            Minecraft.getInstance().font)
                        .selected(node.toggleValue)
                        .maxWidth(Math.max(1, panel.contentWidth()))
                        .onValueChange(
                            (button, selected) ->
                                dispatch(
                                    token,
                                    node,
                                    row.disclosure(),
                                    hostGuard,
                                    changed,
                                    () -> execute(node, parts.binding().changes(), selected),
                                    () ->
                                        node.cachedRow != null
                                            && node.cachedRow.projection() == row.projection()))
                        .build();
                ClientControls.theme(widget, scopedTheme);
                widget.active = !blocksIndependentControls() && row.availability().available();
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                panel.blockField(node.id, Component.empty(), help, widget);
              }
              case SCALAR_SLIDER -> {
                var node = row.node();
                if (node.sliderWidget == null)
                  node.sliderWidget = new ScalarSliderWidget<>(row.label(), node.sliderControl);
                var widget = node.sliderWidget;
                widget.bind(
                    row.label(),
                    node.sliderValue,
                    node.sliderTuning,
                    () ->
                        root.isOpen()
                            && node.scope.isOpen()
                            && attached
                            && row.disclosure().allowed()
                            && nativeAttachmentPanel != null
                            && nativeAttachmentPanel.nativeCallbackAllowed(node.id)
                            && rows.stream()
                                .anyMatch(
                                    current ->
                                        current.node() == node
                                            && current.availability().available()),
                    work ->
                        dispatch(
                            token,
                            node,
                            row.disclosure(),
                            hostGuard,
                            changed,
                            work,
                            () ->
                                rows.stream()
                                    .anyMatch(
                                        current ->
                                            current.node() == node
                                                && current.availability().available())),
                    result -> {
                      node.lastResult = result;
                      lastAction = result;
                      lastActionDisclosure = row.disclosure();
                    });
                ClientControls.theme(widget, scopedTheme);
                widget.active = !blocksIndependentControls() && row.availability().available();
                ControlSizing.offer(
                    widget, FormTokens.Control.SLIDER_PREFERRED, FormTokens.Control.HEIGHT);
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                panel.blockField(node.id, row.label(), help, widget);
              }
              case TIME_TRANSPORT -> {
                var node = row.node();
                if (node.transportWidget == null)
                  node.transportWidget = new TimeTransportWidget(row.label());
                var widget = node.transportWidget;
                widget.bind(
                    row.label(),
                    node.transportFrame,
                    ((ViewSpec.TimeTransport<?>) node.spec).parts(),
                    node.transportWindow,
                    value ->
                        node.scope.project(
                            List.of(),
                            () ->
                                ((ViewSpec.TimeTransport<?>) node.spec)
                                    .parts()
                                    .mapping()
                                    .target(value)),
                    scopedTheme,
                    () ->
                        root.isOpen()
                            && node.scope.isOpen()
                            && attached
                            && row.disclosure().allowed()
                            && nativeAttachmentPanel != null
                            && nativeAttachmentPanel.nativeCallbackAllowed(node.id)
                            && rows.stream()
                                .anyMatch(
                                    current ->
                                        current.node() == node
                                            && current.availability().available()),
                    work ->
                        dispatch(
                            token,
                            node,
                            row.disclosure(),
                            hostGuard,
                            changed,
                            work,
                            () ->
                                rows.stream()
                                    .anyMatch(
                                        current ->
                                            current.node() == node
                                                && current.availability().available())),
                    result -> {
                      node.lastResult = result;
                      lastAction = result;
                      lastActionDisclosure = row.disclosure();
                    });
                widget.active = !blocksIndependentControls() && row.availability().available();
                ControlSizing.offer(
                    widget, FormTokens.Measure.GRAPHIC_PREFERRED, node.transportWindow.height());
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                panel.blockField(node.id, row.label(), help, widget);
              }
              case TIME_LANE -> {
                var node = row.node();
                if (node.laneWidget == null) node.laneWidget = new TimeLaneWidget(row.label());
                var widget = node.laneWidget;
                widget.bind(
                    row.label(),
                    node.laneFrame,
                    node.laneWindow,
                    node.lanePointControl,
                    node.lanePointValue,
                    node.lanePointSteps,
                    node.laneNavigation,
                    node.laneNavigationTuning,
                    scopedTheme,
                    () ->
                        root.isOpen()
                            && node.scope.isOpen()
                            && attached
                            && row.disclosure().allowed()
                            && nativeAttachmentPanel != null
                            && nativeAttachmentPanel.nativeCallbackAllowed(node.id)
                            && rows.stream()
                                .anyMatch(
                                    current ->
                                        current.node() == node
                                            && current.availability().available()),
                    work ->
                        dispatch(
                            token,
                            node,
                            row.disclosure(),
                            hostGuard,
                            changed,
                            work,
                            () ->
                                rows.stream()
                                    .anyMatch(
                                        current ->
                                            current.node() == node
                                                && current.availability().available())),
                    result -> {
                      node.lastResult = result;
                      lastAction = result;
                      lastActionDisclosure = row.disclosure();
                    });
                widget.active = !blocksIndependentControls() && row.availability().available();
                ControlSizing.offer(
                    widget, FormTokens.Measure.GRAPHIC_PREFERRED, node.laneWindow.height());
                var help = row.body().copy();
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused)
                  join(help, report(refused.report()));
                panel.blockField(node.id, row.label(), help, widget);
              }
              case PREVIEW -> {
                var slot = row.node().previewSlot;
                if (blocksIndependentControls() || !row.availability().available()) {
                  slot.suspend();
                  break;
                }
                slot.widget()
                    .ifPresent(
                        widget -> {
                          int size =
                              scopedTheme
                                  .values()
                                  .value(
                                      design.inherent.reform.presentation.ThemeValues.Role
                                          .MEASURE_GRAPHIC_PREFERRED);
                          ControlSizing.offer(
                              widget, size, Math.max(1, Math.min(size, panel.visibleRowHeight())));
                          panel.anchorRow(
                              row.node().id, Component.empty(), Component.empty(), widget);
                          if (row.node().viewportHeight != null)
                            panel.viewportHeight(widget, row.node().viewportHeight);
                        });
              }
              case TEXT_INPUT ->
                  row.node().textMount.append(panel, row, scopedTheme, token, hostGuard, changed);
              case QUERY_INPUT -> {
                var node = row.node();
                var query = (ViewSpec.QueryInput) node.spec;
                var parts = query.parts();
                if (node.queryWidget == null)
                  node.queryWidget =
                      new NativeQueryInput(Minecraft.getInstance().font, row.label());
                var widget = node.queryWidget;
                ClientControls.theme(widget, scopedTheme);
                widget.setMessage(row.label());
                widget.setMaxLength(parts.maximumCharacters());
                if (!widget.getValue().equals(node.queryValue.text()))
                  widget.setValue(node.queryValue.text());
                widget.setCursorPosition(node.queryValue.caret());
                widget.setHighlightPos(node.queryValue.anchor());
                widget.active = !blocksIndependentControls() && row.availability().available();
                widget.setEditable(widget.active);
                widget.changed =
                    () ->
                        dispatch(
                            token,
                            node,
                            row.disclosure(),
                            hostGuard,
                            changed,
                            () -> node.pollQuery(query));
                widget.submit =
                    () ->
                        dispatch(
                            token,
                            node,
                            row.disclosure(),
                            hostGuard,
                            changed,
                            () -> {
                              node.pollQuery(query);
                              execute(node, parts.submit(), null);
                            });
                var help = row.body().copy();
                var helpAdmissions = new ArrayList<UiDisclosure>();
                helpAdmissions.add(row.disclosure());
                if (!row.availability().available())
                  join(help, report(row.availability().report()));
                if (node.lastResult instanceof UiActionResult.Refused refused
                    && node.lastResultDisclosure.allowed()) {
                  join(
                      help,
                      Component.translatableWithFallback(
                          "reform.ui.query_refused", "Search was refused."));
                  join(help, report(refused.report()));
                  helpAdmissions.add(node.lastResultDisclosure);
                } else if (node.querySubmission != null
                    && !node.querySubmission.availability().available()) {
                  join(help, report(node.querySubmission.availability().report()));
                  helpAdmissions.add(node.querySubmission.disclosure());
                }
                panel.summaryDisclosure(
                    node.id, UiDisclosure.all(helpAdmissions, root.disclosureLimit()));
                panel.blockField(node.id, row.label(), help, widget);
              }
              case LAYOUT_ROW ->
                  panel.beginMeasured(
                      row.node().id,
                      row.node().spec instanceof ViewSpec.Row ordinary
                          ? ordinary.layout()
                          : ((ViewSpec.Browser) row.node().spec).layout());
              case LAYOUT_GRID -> {
                var grid = (ViewSpec.Grid) row.node().spec;
                panel.beginGrid(
                    row.node().id,
                    grid.layout(),
                    grid.children().stream().map(ViewSpec.GridChild::position).toList());
              }
              case LAYOUT_FRAME ->
                  panel.beginMeasured(
                      row.node().id,
                      row.node().spec instanceof ViewSpec.Frame ordinary
                          ? ordinary.layout()
                          : ((ViewSpec.HeightFrame) row.node().spec).layout());
              case LAYOUT_PADDING ->
                  panel.beginMeasured(row.node().id, ((ViewSpec.Padding) row.node().spec).edges());
              case LAYOUT_BACKGROUND ->
                  panel.beginBackground(
                      row.node().id, ((ViewSpec.Background) row.node().spec).color());
              case LAYOUT_CLIP ->
                  panel.beginClip(row.node().id, ((ViewSpec.Clip) row.node().spec).insets());
              case LAYOUT_ANCHOR -> panel.beginPopupAnchor(row.node().id);
              case LAYOUT_CELL -> panel.beginCell(row.node().id + ":layout-cell");
              case LAYOUT_END -> panel.endMeasured();
              case OPEN ->
                  panel.beginGroup(
                      row.node().id, row.disclosure().allowed() ? row.label() : Component.empty());
              case CLOSE -> panel.endGroup();
              case ACTION, DISCLOSURE -> {
                var reason = Component.empty();
                if (!row.availability().available())
                  join(reason, report(row.availability().report()));
                if (row.node().lastResult instanceof UiActionResult.Refused refused)
                  join(reason, report(refused.report()));
                var body = row.body().copy();
                join(body, reason);
                var button =
                    ClientControls.action(
                            Minecraft.getInstance().font,
                            row.label(),
                            hostGuard.apply(
                                () -> {
                                  if (!root.isOpen()
                                      || !row.node().scope.isOpen()
                                      || !row.disclosure().allowed()
                                      || !panel.nativeCallbackAllowed(row.node().id)) return;
                                  // A sibling input can refresh the model before the native panel
                                  // remounts. Keep only this exact unchanged action offer in that
                                  // same still-mounted panel; never retarget a replacement row or
                                  // allow callbacks retained from an older native panel.
                                  if (attachment != token
                                      && (!attached
                                          || nativeAttachmentPanel != panel
                                          || blocksIndependentControls()
                                          || rows.stream().noneMatch(current -> current == row)))
                                    return;
                                  // Unrelated kernel updates do not change this control's meaning.
                                  // A cached row survives only while its declared inputs are
                                  // unchanged
                                  // and it remains in the active tree. Changed/withdrawn offers
                                  // refuse.
                                  if (refresh(false)
                                      && rows.stream().noneMatch(current -> current == row)) {
                                    if (root.isOpen()) changed.run();
                                    return;
                                  }
                                  if (!row.availability().available()
                                      || !row.disclosure().allowed()
                                      || !panel.nativeCallbackAllowed(row.node().id)) return;
                                  panel.restoreFocus(row.node().id + "/0");
                                  focusForAction.run();
                                  invoke(row.node());
                                  if (root.isOpen()) changed.run();
                                }),
                            scopedTheme)
                        .createNarration(
                            supplier -> {
                              var narration = supplier.get().copy();
                              if (row.kind() == Kind.DISCLOSURE) {
                                join(
                                    narration,
                                    Component.translatableWithFallback(
                                        row.node().expanded
                                            ? "reform.ui.expanded"
                                            : "reform.ui.collapsed",
                                        row.node().expanded ? "Expanded" : "Collapsed"));
                                if (root.isOpen()
                                    && row.node().scope.isOpen()
                                    && attachment == token
                                    && row.disclosure().allowed()
                                    && rows.stream()
                                        .anyMatch(
                                            current ->
                                                current.node() == row.node()
                                                    && current.projection() == row.projection()))
                                  join(narration, row.narration());
                              }
                              return narration;
                            })
                        .build();
                button.active =
                    !blocksIndependentControls()
                        && row.node().scope.isOpen()
                        && row.availability().available();
                if (!row.availability().available())
                  button.setTooltip(Tooltip.create(report(row.availability().report())));
                if (actions.node != null)
                  actions.parts.add(
                      new FormPanel.ActionPart(
                          row.node().id, button, row.body(), reason, scopedTheme));
                else panel.row(row.node().id, Component.empty(), body, button);
              }
            }
            if (row.sectionAfter() && row.kind() != Kind.CLOSE) {
              actions.flush();
              panel.sectionGap();
            }
          });
    }
    actions.flush();
  }

  private boolean retainedChoice(
      Node node, design.inherent.reform.minecraft.client.ui.ChoiceListData presented, String key) {
    return node.scope.isOpen()
        && node.listData != null
        && node.listData.retains(presented, key)
        && rows.stream().anyMatch(row -> row.node() == node && row.availability().available());
  }

  private void dispatch(
      Object token,
      Node node,
      UiDisclosure admission,
      Function<Runnable, Runnable> guard,
      Runnable changed,
      Runnable action) {
    dispatch(
        token,
        node,
        admission,
        guard,
        changed,
        action,
        () ->
            (node.spec instanceof ViewSpec.QueryInput || node.spec instanceof ViewSpec.TextInput<?>)
                && rows.stream()
                    .anyMatch(row -> row.node() == node && row.availability().available()));
  }

  private void dispatch(
      Object token,
      Node node,
      UiDisclosure admission,
      Function<Runnable, Runnable> guard,
      Runnable changed,
      Runnable action,
      java.util.function.BooleanSupplier retained) {
    guard
        .apply(
            () -> {
              if (!root.isOpen()
                  || !node.scope.isOpen()
                  || !admission.allowed()
                  || nativeAttachmentPanel != null
                      && !nativeAttachmentPanel.nativeCallbackAllowed(node.id)) return;
              // Inline field hosts rebuild on the next frame. Their same live list may receive
              // several native events first. Only a still-attached, semantically retained choice
              // may cross that projection refresh; other controls retain their attachment fence.
              if (attachment != token
                  && (!(node.spec instanceof ViewSpec.ChoiceList
                          || node.spec instanceof ViewSpec.SegmentedChoice<?>
                          || node.spec instanceof ViewSpec.TextInput<?>
                          || node.spec instanceof ViewSpec.ScalarSlider<?>
                          || node.spec instanceof ViewSpec.TimeLane<?>
                          || node.spec instanceof ViewSpec.EditableTimeLane<?, ?>
                          || node.spec instanceof ViewSpec.PointLane<?, ?>
                          || node.spec instanceof ViewSpec.TimeTransport<?>
                          || node.spec instanceof ViewSpec.WindowedTimeLane<?>
                          || node.spec instanceof ViewSpec.WindowedPointLane<?, ?>)
                      || !attached
                      || !retained.getAsBoolean())) return;
              if (refresh(false)) {
                // A query event includes the native buffer just polled by prepareRefresh.
                // Keep Enter on that same live input; source/list events still reject stale data.
                if (!retained.getAsBoolean()) {
                  observeChoice(node);
                  if (root.isOpen()) changed.run();
                  return;
                }
              }
              if (!admission.allowed()
                  || nativeAttachmentPanel != null
                      && !nativeAttachmentPanel.nativeCallbackAllowed(node.id)) return;
              if (rows.stream()
                  .noneMatch(row -> row.node() == node && row.availability().available())) return;
              action.run();
              if (root.isOpen()) {
                refresh(true);
                observeChoice(node);
                changed.run();
              }
            })
        .run();
  }

  private void observeChoice(Node node) {
    if (node.listWidget == null) return;
    if (rows.stream().noneMatch(row -> row.node() == node && row.availability().available())) {
      node.listWidget.clear();
      return;
    }
    node.listWidget.observe(node.listData, node.listActive, node.listAccepted);
    if (node.spec instanceof ViewSpec.SegmentedChoice<?>)
      node.listWidget.acceptedRevision(node.segmentedRevision);
  }

  private void requireDisclosure(UiDisclosure admission) {
    var denied = admission.refusal();
    if (denied.isPresent())
      throw new ReadUnavailable(
          new design.inherent.reform.presentation.ui.UiObservation.Unavailable<>(
              denied.get().report(), Optional.of(denied.get()), root.revision()),
          null,
          UiDisclosure.OPEN); // A captured policy denial is nonprivate, not a source diagnostic.
  }

  private <T> T projectFor(
      Node node, List<? extends UiRead<?>> inputs, java.util.function.Supplier<T> work) {
    requireDisclosure(node.lifetimeDisclosure);
    var attempted = root.attemptProjection(inputs, work);
    var admission =
        UiDisclosure.all(
            List.of(node.lifetimeDisclosure, attempted.disclosure()), root.disclosureLimit());
    requireDisclosure(admission);
    if (attempted instanceof UiProjectionAttempt.Value<T> value) return value.value();
    var failed = ((UiProjectionAttempt.Failed<T>) attempted).cause();
    if (failed instanceof ReadUnavailable missing)
      missing.disclosure = joinFailureAdmissions(missing.disclosure, admission);
    if (projectedFailure == null || projectedFailure.cause() != failed)
      projectedFailure = new ProjectionFailure(failed, admission);
    throw failed;
  }

  private UiDisclosure takeProjectionDisclosure(Throwable failed, UiDisclosure fallback) {
    if (projectedFailure != null && projectedFailure.cause() == failed) {
      var admission = projectedFailure.disclosure();
      projectedFailure = null;
      // A successful owned retirement may already have transferred this admission. Do not
      // reintroduce consumed child lifetimes from the original unavailable carrier.
      if (failed instanceof ReadUnavailable missing) missing.disclosure = admission;
      return admission;
    }
    return failed instanceof ReadUnavailable missing
        ? joinFailureAdmissions(fallback, missing.disclosure)
        : fallback;
  }

  /** Typed local-buffer bridge; wildcard nodes never cast a stamp or an owner value. */
  private final class TextMount<S> {
    private final Node node;
    private final TextInputParts<S> parts;
    private UiTextBuffer.State<S> projected, displayed;
    private NativeControlledTextInput widget;
    private boolean mounted, notifying, dispatchingBuffer, awaiting;

    TextMount(Node node, TextInputParts<S> parts) {
      this.node = node;
      this.parts = parts;
    }

    List<UiRead<?>> inputs() {
      var reads = new ArrayList<UiRead<?>>();
      add(reads, List.of(parts.editing()));
      add(reads, parts.changes().dependencies());
      add(reads, parts.submit().dependencies());
      parts.discard().ifPresent(command -> add(reads, command.dependencies()));
      parts.step().ifPresent(command -> add(reads, command.dependencies()));
      return List.copyOf(reads);
    }

    void project() {
      projected = parts.value().snapshot().value();
      if (projected.buffer().text().length() > parts.maximumCharacters())
        throw new PolicyRefusal(
            "ui.text_limit", "The exact text exceeds this control's declared allowance.");
    }

    void poll() {
      if (!mounted
          || widget == null
          || !widget.active
          || notifying
          || dispatchingBuffer
          || awaiting) return;
      var next = widget.buffer();
      if (!next.equals(displayed.buffer()))
        accept(new UiTextBuffer.Change<>(displayed.stamp(), next));
    }

    private void accept(UiTextBuffer.Change<S> change) {
      if (notifying || awaiting) return;
      notifying = true;
      try {
        execute(node, parts.changes(), change);
        if (node.lastResult instanceof UiActionResult.Pending) {
          // A buffer binding promises synchronous UI-local acceptance. An entered request is
          // preserved, never retried or described as rolled back; keep it paused for inspection.
          awaiting = true;
          widget.setEditable(false);
          return;
        }
        displayed =
            projectFor(node, List.of(parts.value()), () -> parts.value().snapshot().value());
        widget.synchronize(displayed.buffer());
      } finally {
        notifying = false;
      }
    }

    void append(
        FormPanel panel,
        Row row,
        ClientTheme theme,
        Object token,
        Function<Runnable, Runnable> hostGuard,
        Runnable changed) {
      if (widget == null)
        widget = new NativeControlledTextInput(Minecraft.getInstance().font, row.label());
      widget.setMaxLength(parts.maximumCharacters());
      if (!awaiting) {
        displayed = projected;
        widget.synchronize(displayed.buffer());
      }
      ClientControls.theme(widget, theme);
      widget.setMessage(row.label());
      widget.active = !blocksIndependentControls() && row.availability().available();
      var editing =
          root.attemptProjection(
              List.of(parts.editing()), () -> parts.editing().snapshot().value());
      UiAvailability ready;
      UiDisclosure editingDisclosure;
      if (editing instanceof UiProjectionAttempt.Value<UiAvailability> value
          && value.disclosure().allowed()) {
        ready = value.value();
        editingDisclosure = value.disclosure();
      } else {
        ready =
            UiAvailability.blocked(
                "ui.text_editing_unavailable",
                "Editing is unavailable. You can still select and copy the readable text.");
        editingDisclosure = row.disclosure();
      }
      widget.setEditable(widget.active && ready.available() && !awaiting);
      mounted = true;
      widget.changed =
          next -> {
            if (notifying || dispatchingBuffer || awaiting || next.equals(displayed.buffer()))
              return;
            // Carry the actual displayed basis through refresh; never retarget an old event to the
            // current selection just because its text happens to be equal.
            var event = new UiTextBuffer.Change<>(displayed.stamp(), next);
            // Dispatch refreshes the tree before invoking the captured event. Polling this same
            // native buffer during that refresh would publish it once, then reject the original
            // event against its own newly advanced stamp. Other inputs still poll normally.
            dispatchingBuffer = true;
            try {
              dispatch(token, node, row.disclosure(), hostGuard, changed, () -> accept(event));
            } finally {
              dispatchingBuffer = false;
            }
          };
      widget.refused =
          refusal ->
              dispatch(
                  token,
                  node,
                  row.disclosure(),
                  hostGuard,
                  changed,
                  () -> {
                    node.lastResult =
                        new UiActionResult.Refused(refusal.report(), Optional.of(refusal));
                    node.lastResultDisclosure = row.disclosure();
                    lastAction = node.lastResult;
                    lastActionDisclosure = row.disclosure();
                  });
      widget.submit =
          () ->
              dispatch(
                  token,
                  node,
                  row.disclosure(),
                  hostGuard,
                  changed,
                  () -> {
                    poll();
                    if (!awaiting) execute(node, parts.submit(), null);
                  });
      widget.step =
          direction -> {
            if (parts.step().isEmpty() || awaiting) return false;
            var request = new TextInputParts.Step<>(displayed.stamp(), direction);
            dispatch(
                token,
                node,
                row.disclosure(),
                hostGuard,
                changed,
                () -> {
                  if (!awaiting) execute(node, parts.step().orElseThrow(), request);
                });
            return true;
          };
      widget.interrupted = parts.interrupted();
      widget.discard =
          () -> {
            if (parts.discard().isEmpty() || awaiting) return false;
            boolean[] handled = {false};
            dispatch(
                token,
                node,
                row.disclosure(),
                hostGuard,
                changed,
                () -> {
                  if (!readiness(node, parts.discard().orElseThrow()).availability().available())
                    return;
                  execute(node, parts.discard().orElseThrow(), null);
                  handled[0] = true;
                });
            return handled[0];
          };
      var help = row.body().copy();
      var admissions = new ArrayList<UiDisclosure>();
      admissions.add(row.disclosure());
      if (!ready.available()) {
        join(help, report(ready.report()));
        admissions.add(editingDisclosure);
      }
      if (awaiting)
        join(
            help,
            Component.translatableWithFallback(
                "reform.ui.text_update_pending",
                "A buffer update was requested. Check its outcome before entering more text."));
      if (node.lastResult instanceof UiActionResult.Refused refused
          && node.lastResultDisclosure.allowed()) {
        join(help, report(refused.report()));
        admissions.add(node.lastResultDisclosure);
      }
      var admission = UiDisclosure.all(admissions, root.disclosureLimit());
      widget.completionNarration(help, admission);
      panel.summaryDisclosure(node.id, admission);
      panel.blockField(node.id, row.label(), help, widget);
    }

    void suspend() {
      if (mounted && widget != null) {
        mounted = false;
        widget.suspend();
      }
    }

    void clear() {
      try {
        suspend();
      } finally {
        projected = null;
        displayed = null;
        if (widget != null) widget.synchronize(UiTextBuffer.atEnd(""));
      }
    }
  }

  private record CommandReadiness(UiAvailability availability, UiDisclosure disclosure) {}

  private CommandReadiness readiness(Node node, UiCommand<?> command) {
    var admission =
        UiDisclosure.all(
            List.of(node.lifetimeDisclosure, root.captureDisclosure(command.dependencies())),
            root.disclosureLimit());
    var denied = admission.refusal();
    if (denied.isPresent())
      // A captured authority denial is public policy feedback, not the command's private data.
      // Its original unexpected cause stays inside that captured admission.
      return new CommandReadiness(
          new UiAvailability(false, denied.orElseThrow().report()),
          UiDisclosure.all(
              List.of(node.lifetimeDisclosure, root.captureDisclosure(node.reads)),
              root.disclosureLimit()));
    return new CommandReadiness(
        root.project(command.dependencies(), command::availability), admission);
  }

  private <T> void execute(Node node, UiCommand<T> command, T input) {
    var ready = readiness(node, command);
    if (node.spec instanceof ViewSpec.QueryInput) node.querySubmission = ready;
    node.lastResultDisclosure = ready.disclosure();
    node.lastResult =
        ready.availability().available()
            ? Objects.requireNonNull(command.invoke(input))
            : new UiActionResult.Refused(ready.availability().report(), Optional.empty());
    lastAction = node.lastResult;
    lastActionDisclosure = node.lastResultDisclosure;
  }

  private void invoke(Node node) {
    var command =
        node.spec instanceof ViewSpec.Action action ? action.command() : node.disclosureCommand;
    execute(node, command, null);
    // Navigation and explicit retirement may close this exact root inside the command.
    if (root.isOpen()) refresh(true);
  }

  List<UiDisclosureFailure> disclosureFailures() {
    root.requireCurrent();
    var failures = new ArrayList<UiDisclosureFailure>();
    tree.disclosureFailures(failures);
    return List.copyOf(failures);
  }

  private static void requireAvailable(List<UiRead<?>> inputs) {
    for (var input : inputs)
      if (input.snapshot()
          instanceof design.inherent.reform.presentation.ui.UiObservation.Unavailable<?> missing)
        throw new ReadUnavailable(
            missing, input.evaluationFailure().orElse(null), input.disclosure());
  }

  private static final class DisclosureRetirementFailure extends RuntimeException {
    private static final long serialVersionUID = 1L;

    DisclosureRetirementFailure(Throwable cause) {
      super("Content retirement failed", cause);
    }
  }

  private static void join(net.minecraft.network.chat.MutableComponent target, Component added) {
    if (added.getString().isBlank()) return;
    if (!target.getString().isBlank()) target.append("\n");
    target.append(added);
  }

  private static Component report(ValidationReport report) {
    return report.issues().isEmpty()
        ? Component.empty()
        : Component.literal(report.issues().getFirst().fallback());
  }

  private static ValidationReport diagnostic(RuntimeException failed) {
    if (failed instanceof ReadUnavailable missing) return missing.observation.report();
    if (failed instanceof PolicyRefusal refused) return refused.report();
    return new PolicyRefusal("ui.collection_failed", "This list could not update. Try again.")
        .report();
  }

  private UiDisclosure joinFailureAdmissions(UiDisclosure... admissions) {
    try {
      return UiDisclosure.all(java.util.Arrays.asList(admissions), root.disclosureLimit());
    } catch (PolicyRefusal full) {
      if (diagnosticOverflow == null)
        diagnosticOverflow =
            UiDisclosure.capture(
                () -> {
                  throw full;
                });
      return diagnosticOverflow;
    }
  }

  private UiDisclosure unavailableFailureAdmission() {
    if (diagnosticUnavailable == null)
      diagnosticUnavailable =
          UiDisclosure.capture(
              () -> {
                throw new PolicyRefusal(
                    "ui.diagnostic_unavailable", "These failure details are unavailable.");
              });
    return diagnosticUnavailable;
  }

  private void rememberRetirementFailure(Throwable failed, UiDisclosure admission) {
    if (retirementFailure == null) retirementFailure = failed;
    else retainSecondaryFailure(retirementFailure, failed);
    retirementDisclosure =
        retirementDisclosure == null
            ? admission
            : joinFailureAdmissions(retirementDisclosure, admission);
  }

  private void retainSecondaryFailure(Throwable primary, Throwable additional) {
    if (additional == null
        || additional == primary
        || additional instanceof DisclosureRetirementFailure && additional.getCause() == primary)
      return;
    if (java.util.Arrays.stream(primary.getSuppressed()).noneMatch(prior -> prior == additional))
      primary.addSuppressed(additional);
  }

  private UiDisclosure currentFailureAdmission() {
    if (retirementFailure != null && retirementDisclosure != null) return retirementDisclosure;
    if (failure == null && tree != null)
      return tree.collectionFailureDisclosure().orElse(failureDisclosure);
    return failureDisclosure;
  }

  private void requireHealthyRetirement() {
    if (retirementFailure instanceof RuntimeException failed) throw failed;
    if (retirementFailure instanceof Error failed) throw failed;
  }

  private void retire(UiScope scope) {
    try {
      scope.close();
    } catch (RuntimeException | Error failed) {
      if (retirementFailure == null) retirementFailure = failed;
      throw failed;
    }
  }

  private void cleanup(UiScope scope, Throwable cause) {
    cleanup(scope, cause, null);
  }

  private void cleanup(UiScope scope, Throwable cause, UiDisclosure admission) {
    try {
      scope.close();
    } catch (RuntimeException | Error failed) {
      if (failed != cause) cause.addSuppressed(failed);
      if (admission != null) rememberRetirementFailure(cause, admission);
      else if (retirementFailure == null) retirementFailure = cause;
    }
  }

  @Override
  public void close() {
    root.close();
  }
}
