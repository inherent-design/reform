package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.minecraft.client.ClientFieldParts;
import design.inherent.reform.presentation.ui.UiBinding;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.value.ValueType;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Immutable component declarations. These carry no widget, active draft, or native resource. */
public sealed interface ViewSpec {
  String key();

  /** A measured logical anchor; it neither draws decoration nor creates an input target. */
  record Anchor(
      String key, design.inherent.reform.minecraft.client.PopupAnchor anchor, ViewSpec content)
      implements ViewSpec {
    public Anchor {
      key = identity(key);
      Objects.requireNonNull(anchor);
      Objects.requireNonNull(content);
    }
  }

  enum ThemeMode {
    OVERRIDE,
    COMPONENT_DEFAULTS
  }

  /** An ordered, immutable subtree role layer; never a service or document binding. */
  record Theme(
      String key,
      design.inherent.reform.presentation.ThemePatch patch,
      ThemeMode mode,
      ViewSpec content)
      implements ViewSpec {
    public Theme {
      key = identity(key);
      Objects.requireNonNull(patch);
      Objects.requireNonNull(mode);
      Objects.requireNonNull(content);
    }
  }

  /** A presentation restriction only; original READ and effect authority remain mandatory. */
  record Enabled(String key, UiRead<Boolean> condition, ViewSpec content) implements ViewSpec {
    public Enabled {
      key = identity(key);
      Objects.requireNonNull(condition);
      Objects.requireNonNull(content);
    }
  }

  @FunctionalInterface
  interface HostFactory {
    ViewSpec build(
        UiScope scope,
        UiRead<java.util.Optional<design.inherent.reform.presentation.UiHostEnvironment>>
            environment);
  }

  /** One retained subtree borrowing read-only facts from its actual native body host. */
  record HostEnvironment(String key, HostFactory factory) implements ViewSpec {
    public HostEnvironment {
      key = identity(key);
      Objects.requireNonNull(factory);
    }
  }

  record Loading<T>(
      String key,
      UiRead<design.inherent.reform.presentation.ui.UiAsyncState<T>> state,
      design.inherent.reform.presentation.ui.UiReadKey<T> valueKey,
      LoadingParts<T> parts,
      design.inherent.reform.presentation.ui.UiAsyncState.PreviousPolicy previous)
      implements ViewSpec {
    public Loading {
      key = identity(key);
      Objects.requireNonNull(state);
      Objects.requireNonNull(valueKey);
      Objects.requireNonNull(parts);
      Objects.requireNonNull(previous);
    }
  }

  /** Rebuilds only its child declaration after an explicit, lifetime-guarded reset. */
  record Errored(String key, List<UiRead<?>> inputs, Branch content, ErrorFallback fallback)
      implements ViewSpec {
    public Errored(String key, Branch content, ErrorFallback fallback) {
      this(key, List.of(), content, fallback);
    }

    public Errored {
      key = identity(key);
      inputs = List.copyOf(inputs);
      Objects.requireNonNull(content);
      Objects.requireNonNull(fallback);
    }
  }

  @FunctionalInterface
  interface ErrorFallback {
    ViewSpec build(UiScope scope, UiViewFailure failure, UiCommand<Void> reset);
  }

  record Text(
      String key,
      UiText title,
      UiText body,
      UiReadingContent.Role role,
      java.util.Optional<UiRead<design.inherent.reform.presentation.ui.UiStatusStamp>> announcement)
      implements ViewSpec {
    public Text(String key, UiText title, UiText body) {
      this(key, title, body, UiReadingContent.Role.TEXT);
    }

    public Text(String key, UiText title, UiText body, UiReadingContent.Role role) {
      this(key, title, body, role, java.util.Optional.empty());
    }

    public Text {
      key = identity(key);
      Objects.requireNonNull(title);
      Objects.requireNonNull(body);
      Objects.requireNonNull(role);
      Objects.requireNonNull(announcement);
    }
  }

  /** Lost descendant focus returns to one declared direct control, never to an arbitrary action. */
  record FocusRegion(String key, String fallback, List<ViewSpec> children) implements ViewSpec {
    public FocusRegion {
      key = identity(key);
      fallback = identity(fallback);
      children = ordered(children);
      String target = fallback;
      var control =
          children.stream()
              .filter(child -> child.key().equals(target))
              .findFirst()
              .orElseThrow(
                  () -> new IllegalArgumentException("Focus fallback must name a direct child"));
      if (!(control instanceof Action
          || control instanceof Disclosure
          || control instanceof QueryInput
          || control instanceof TextInput<?>
          || control instanceof SegmentedChoice<?>
          || control instanceof ChoiceList
          || control instanceof Toggle
          || control instanceof ScalarSlider<?>
          || control instanceof TimeLane<?>
          || control instanceof PointLane<?, ?>
          || control instanceof EditableTimeLane<?, ?>
          || control instanceof WindowedTimeLane<?>
          || control instanceof WindowedPointLane<?, ?>
          || control instanceof TimeTransport<?>
          || control instanceof NativeFieldInput
          || control instanceof FieldPart part && part.role() == ClientFieldParts.Role.CONTROL))
        throw new IllegalArgumentException("Focus fallback must be an actual control");
    }
  }

  record Action(String key, UiText label, UiText help, UiCommand<Void> command)
      implements ViewSpec {
    public Action {
      key = identity(key);
      Objects.requireNonNull(label);
      Objects.requireNonNull(help);
      Objects.requireNonNull(command);
    }
  }

  /** A capability-bound part of one actual field, not an arbitrary native widget. */
  record FieldPart(String key, ClientFieldParts<?> field, ClientFieldParts.Role role)
      implements ViewSpec {
    public FieldPart {
      key = identity(key);
      Objects.requireNonNull(field);
      Objects.requireNonNull(role);
    }
  }

  /** A control capability minted by the actual field; visual content cannot mint a new writer. */
  record FieldSurface(String key, ClientFieldParts.Surface<?> surface) implements ViewSpec {
    public FieldSurface {
      key = identity(key);
      Objects.requireNonNull(surface);
    }
  }

  /** The original input slot owned by a surface, never a caller-supplied widget. */
  record NativeFieldInput(String key, ClientFieldParts.Surface<?> surface) implements ViewSpec {
    public NativeFieldInput {
      key = identity(key);
      Objects.requireNonNull(surface);
    }
  }

  /** Field-owned overlay marker, accepted only alongside its exact active native-input slot. */
  record FieldCompletion(String key, ClientFieldParts.Surface<?> surface, CompletionParts parts)
      implements ViewSpec {
    public FieldCompletion {
      key = identity(key);
      Objects.requireNonNull(surface);
      Objects.requireNonNull(parts);
      parts.suggestions().requireField(surface.field().binding());
    }
  }

  record SegmentedChoice<V>(String key, SegmentedChoiceParts<V> parts) implements ViewSpec {
    public SegmentedChoice {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  record ChoiceList(String key, ChoiceListParts parts) implements ViewSpec {
    public ChoiceList {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  record QueryInput(String key, QueryInputParts parts) implements ViewSpec {
    public QueryInput {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  record TextInput<S>(String key, TextInputParts<S> parts) implements ViewSpec {
    public TextInput {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  /** Borrows one component-owned original controller; unmounting this leaf cannot close it. */
  record PointLane<S, P>(String key, TimeLaneParts.Editor<S, P> editor) implements ViewSpec {
    public PointLane {
      key = identity(key);
      Objects.requireNonNull(editor);
    }
  }

  record Toggle(String key, ToggleParts parts) implements ViewSpec {
    public Toggle {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  /** An opt-in exact-domain numeric alternative with scoped local gesture proposals. */
  record ScalarSlider<V>(String key, ScalarSliderParts<V> parts) implements ViewSpec {
    public ScalarSlider {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  /** One measured native lane over its original cached owner and guarded selection command. */
  record TimeLane<S>(String key, TimeLaneParts<S> parts) implements ViewSpec {
    public TimeLane {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  /**
   * Separate interactive transport; never a key editor, local clock, or required export service.
   */
  record TimeTransport<S>(String key, TimeTransportParts<S> parts) implements ViewSpec {
    public TimeTransport {
      key = identity(key);
      Objects.requireNonNull(parts);
    }
  }

  /** Opt-in view navigation through the original window command. */
  record WindowedTimeLane<S>(
      String key,
      TimeLaneParts<S> parts,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation,
      TimeLaneParts.NavigationTuning tuning)
      implements ViewSpec {
    public WindowedTimeLane {
      key = identity(key);
      Objects.requireNonNull(parts);
      Objects.requireNonNull(navigation);
      Objects.requireNonNull(tuning);
    }
  }

  /** Borrows the same point editor while adding an independent original window command. */
  record WindowedPointLane<S, P>(
      String key,
      TimeLaneParts.Editor<S, P> editor,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation,
      TimeLaneParts.NavigationTuning tuning)
      implements ViewSpec {
    public WindowedPointLane {
      key = identity(key);
      Objects.requireNonNull(editor);
      Objects.requireNonNull(navigation);
      Objects.requireNonNull(tuning);
    }
  }

  /**
   * Opt-in point edits through the same original lane, key, complete value type, and history
   * command.
   */
  record EditableTimeLane<S, P>(
      String key,
      TimeLaneParts<S> parts,
      design.inherent.reform.presentation.ui.UiTimeLanePoint.Binding<S, P> point,
      TimeLaneParts.PointSteps steps)
      implements ViewSpec {
    public EditableTimeLane {
      key = identity(key);
      Objects.requireNonNull(parts);
      Objects.requireNonNull(point);
      Objects.requireNonNull(steps);
    }
  }

  /** Exact host-backed viewport capability, never an arbitrary caller widget or renderer. */
  record Preview(
      String key,
      design.inherent.reform.minecraft.client.PreviewController<?, ?> controller,
      design.inherent.reform.minecraft.client.PreviewPresentation presentation)
      implements ViewSpec {
    public Preview {
      key = identity(key);
      Objects.requireNonNull(controller);
      Objects.requireNonNull(presentation);
    }
  }

  /** A height offer for one existing list/preview leaf, never an arbitrary widget factory. */
  record Viewport(
      String key, design.inherent.reform.presentation.UiLayout.Offer height, ViewSpec content)
      implements ViewSpec {
    public Viewport {
      key = identity(key);
      Objects.requireNonNull(height);
      var leaf = transparent(content);
      if (!(leaf instanceof ChoiceList || leaf instanceof Preview))
        throw new IllegalArgumentException(
            "A viewport offer needs one choice-list or preview leaf, optionally inside theme layers");
    }
  }

  record Managed(String key, UiMountLifecycle lifecycle, ViewSpec content) implements ViewSpec {
    public Managed {
      key = identity(key);
      Objects.requireNonNull(lifecycle);
      Objects.requireNonNull(content);
    }
  }

  record Column(String key, List<ViewSpec> children) implements ViewSpec {
    public Column {
      key = identity(key);
      children = ordered(children);
    }
  }

  /** Measured horizontal children stack in the same authored order when offers do not fit. */
  record Row(
      String key, design.inherent.reform.presentation.UiLayout.Row layout, List<ViewSpec> children)
      implements ViewSpec {
    public Row {
      key = identity(key);
      Objects.requireNonNull(layout);
      Objects.requireNonNull(children);
      if (children.isEmpty() || children.size() > 64)
        throw new IllegalArgumentException("A measured row needs one to 64 children");
      children = ordered(children);
    }
  }

  record Browser(
      String key,
      design.inherent.reform.presentation.UiLayout.Browser layout,
      List<ViewSpec> children)
      implements ViewSpec {
    public Browser {
      key = identity(key);
      Objects.requireNonNull(layout);
      Objects.requireNonNull(children);
      if (children.isEmpty() || children.size() > 64)
        throw new IllegalArgumentException("A browser needs one to 64 children");
      children = ordered(children);
    }
  }

  record GridChild(design.inherent.reform.presentation.UiGrid.Cell position, ViewSpec content) {
    public GridChild {
      Objects.requireNonNull(position);
      Objects.requireNonNull(content);
    }
  }

  record Grid(
      String key, design.inherent.reform.presentation.UiGrid.Grid layout, List<GridChild> children)
      implements ViewSpec {
    public Grid {
      key = identity(key);
      Objects.requireNonNull(layout);
      Objects.requireNonNull(children);
      if (children.isEmpty() || children.size() > 64)
        throw new IllegalArgumentException("A measured grid needs one to 64 cells");
      children = List.copyOf(children);
      design.inherent.reform.presentation.UiGrid.validate(
          layout, children.stream().map(GridChild::position).toList());
      ordered(children.stream().map(GridChild::content).toList());
    }
  }

  /** Ordered physical-edge padding. It owns no control, source, or document. */
  record Padding(
      String key, design.inherent.reform.presentation.UiLayout.Insets edges, ViewSpec content)
      implements ViewSpec {
    public Padding {
      key = identity(key);
      Objects.requireNonNull(edges);
      Objects.requireNonNull(content);
    }
  }

  /** Rectangular clipping of the measured child border; never a logical mount or hide boundary. */
  record Clip(
      String key, design.inherent.reform.presentation.UiLayout.Insets insets, ViewSpec content)
      implements ViewSpec {
    public Clip(String key, ViewSpec content) {
      this(key, new design.inherent.reform.presentation.UiLayout.Insets(0, 0, 0, 0), content);
    }

    public Clip {
      key = identity(key);
      Objects.requireNonNull(insets);
      Objects.requireNonNull(content);
    }
  }

  /** A decorative color role over this wrapper's arranged bounds, below its original children. */
  record Background(
      String key, design.inherent.reform.presentation.ThemeValues.Role color, ViewSpec content)
      implements ViewSpec {
    public Background {
      key = identity(key);
      Objects.requireNonNull(color);
      if (!color.color()) throw new IllegalArgumentException("A background needs a color role");
      Objects.requireNonNull(content);
    }
  }

  record Frame(
      String key, design.inherent.reform.presentation.UiLayout.Frame layout, ViewSpec content)
      implements ViewSpec {
    public Frame {
      key = identity(key);
      Objects.requireNonNull(layout);
      Objects.requireNonNull(content);
    }
  }

  record HeightFrame(
      String key, design.inherent.reform.presentation.UiLayout.HeightFrame layout, ViewSpec content)
      implements ViewSpec {
    public HeightFrame {
      key = identity(key);
      Objects.requireNonNull(layout);
      Objects.requireNonNull(content);
    }
  }

  /** Authored command/disclosure triggers flow together without merging their effects. */
  record Actions(String key, List<ViewSpec> children) implements ViewSpec {
    public Actions {
      key = identity(key);
      children = ordered(children);
      if (children.isEmpty()
          || children.size() > 32
          || children.stream().anyMatch(child -> !actionPart(child)))
        throw new IllegalArgumentException(
            "An action row needs one to 32 action or disclosure parts");
    }
  }

  private static boolean actionPart(ViewSpec child) {
    var leaf = transparent(child);
    return leaf instanceof Action || leaf instanceof Disclosure;
  }

  private static ViewSpec transparent(ViewSpec content) {
    Objects.requireNonNull(content);
    while (content instanceof Theme theme) content = theme.content();
    return content;
  }

  record Section(String key, UiText title, List<ViewSpec> children) implements ViewSpec {
    public Section {
      key = identity(key);
      Objects.requireNonNull(title);
      children = ordered(children);
    }
  }

  @FunctionalInterface
  interface Branch {
    ViewSpec build(UiScope scope);
  }

  record Disclosure(String key, UiBinding<Boolean> expanded, DisclosureParts parts)
      implements ViewSpec {
    public Disclosure {
      key = identity(key);
      Objects.requireNonNull(expanded);
      Objects.requireNonNull(parts);
    }
  }

  record Show(String key, UiRead<Boolean> test, Branch yes, Branch no) implements ViewSpec {
    public Show {
      key = identity(key);
      Objects.requireNonNull(test);
      Objects.requireNonNull(yes);
      Objects.requireNonNull(no);
    }
  }

  @FunctionalInterface
  interface RowFactory<I> {
    ViewSpec build(UiScope scope, String key, UiRead<I> item, UiRead<Integer> index);
  }

  /** Keyed values, not positional widget recycling. Row reads always describe the current item. */
  record ForEach<I>(
      String key,
      UiRead<List<I>> items,
      ValueType<I> itemType,
      int maximumRows,
      Function<I, String> itemKey,
      RowFactory<I> row)
      implements ViewSpec {
    public ForEach {
      key = identity(key);
      Objects.requireNonNull(items);
      Objects.requireNonNull(itemType);
      Objects.requireNonNull(itemKey);
      Objects.requireNonNull(row);
      if (maximumRows < 1)
        throw new IllegalArgumentException("A finite positive row allowance is required");
    }
  }

  @FunctionalInterface
  interface SlotFactory {
    ViewSpec build(UiScope scope, int slot);
  }

  /** Fixed positional decoration, not identity for editable domain rows. */
  record Repeat(String key, UiRead<Integer> count, int from, int maximumSlots, SlotFactory row)
      implements ViewSpec {
    public Repeat {
      key = identity(key);
      Objects.requireNonNull(count);
      Objects.requireNonNull(row);
      if (maximumSlots < 1)
        throw new IllegalArgumentException("A positive slot allowance is required");
      Math.addExact(from, maximumSlots - 1);
    }
  }

  record Case(String key, UiRead<Boolean> test, Branch content) {
    public Case {
      key = identity(key);
      Objects.requireNonNull(test);
      Objects.requireNonNull(content);
    }
  }

  record Switch(String key, List<Case> cases, Branch fallback, boolean exclusive)
      implements ViewSpec {
    public Switch {
      key = identity(key);
      cases = List.copyOf(cases);
      Objects.requireNonNull(fallback);
      var keys = new HashSet<String>();
      for (var entry : cases)
        if (!keys.add(entry.key())) throw new IllegalArgumentException("Duplicate switch case key");
    }
  }

  record Component<P>(String key, UiComponent<P> factory, P props) implements ViewSpec {
    public Component {
      key = identity(key);
      Objects.requireNonNull(factory);
      Objects.requireNonNull(props);
    }
  }

  private static String identity(String key) {
    Objects.requireNonNull(key);
    if (key.isBlank() || key.length() > 256)
      throw new IllegalArgumentException("A bounded stable component key is required");
    return key;
  }

  private static List<ViewSpec> ordered(List<ViewSpec> children) {
    var result = List.copyOf(children);
    var keys = new HashSet<String>();
    for (var child : result)
      if (!keys.add(child.key()))
        throw new IllegalArgumentException("Duplicate sibling component key: " + child.key());
    return result;
  }
}
