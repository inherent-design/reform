package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiBinding;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.value.ValueType;
import java.util.List;
import java.util.function.Function;
import net.minecraft.network.chat.Component;

/** Standard descriptions; the native host supplies scope, layout, input, and retirement. */
public final class Views {
  public static ViewSpec anchor(
      String key, design.inherent.reform.minecraft.client.PopupAnchor anchor, ViewSpec content) {
    return new ViewSpec.Anchor(key, anchor, content);
  }

  public static <S> ViewSpec timeTransport(String key, TimeTransportParts<S> parts) {
    return new ViewSpec.TimeTransport<>(key, parts);
  }

  public static <S> ViewSpec timeLane(String key, TimeLaneParts<S> parts) {
    return new ViewSpec.TimeLane<>(key, parts);
  }

  public static <S> ViewSpec timeLane(
      String key,
      TimeLaneParts<S> parts,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation) {
    return timeLane(key, parts, navigation, TimeLaneParts.NavigationTuning.DEFAULT);
  }

  public static <S> ViewSpec timeLane(
      String key,
      TimeLaneParts<S> parts,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation,
      TimeLaneParts.NavigationTuning tuning) {
    return new ViewSpec.WindowedTimeLane<>(key, parts, navigation, tuning);
  }

  public static <S, P> ViewSpec editableTimeLane(
      String key,
      TimeLaneParts.Editor<S, P> editor,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation) {
    return editableTimeLane(key, editor, navigation, TimeLaneParts.NavigationTuning.DEFAULT);
  }

  public static <S, P> ViewSpec editableTimeLane(
      String key,
      TimeLaneParts.Editor<S, P> editor,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation,
      TimeLaneParts.NavigationTuning tuning) {
    return new ViewSpec.WindowedPointLane<>(key, editor, navigation, tuning);
  }

  public static <S, P> ViewSpec editableTimeLane(
      String key,
      TimeLaneParts<S> parts,
      design.inherent.reform.presentation.ui.UiTimeLanePoint.Binding<S, P> point,
      TimeLaneParts.PointSteps steps) {
    return new ViewSpec.EditableTimeLane<>(key, parts, point, steps);
  }

  public static <S, P> ViewSpec editableTimeLane(String key, TimeLaneParts.Editor<S, P> editor) {
    return new ViewSpec.PointLane<>(key, editor);
  }

  public static <V> ViewSpec scalarSlider(String key, ScalarSliderParts<V> parts) {
    return new ViewSpec.ScalarSlider<>(key, parts);
  }

  /** Intersect drawing and native target bounds with the immediate measured child border. */
  public static ViewSpec clip(String key, ViewSpec content) {
    return new ViewSpec.Clip(key, content);
  }

  /** Crop inside the measured border without adding padding, moving content, or unmounting it. */
  public static ViewSpec clip(
      String key, design.inherent.reform.presentation.UiLayout.Insets insets, ViewSpec content) {
    return new ViewSpec.Clip(key, insets, content);
  }

  /** Paint a scoped semantic color behind the original content; add no input or reading target. */
  public static ViewSpec background(
      String key, design.inherent.reform.presentation.ThemeValues.Role color, ViewSpec content) {
    return new ViewSpec.Background(key, color, content);
  }

  /** Add each physical GUI-unit edge once; order relative to frames is observable. */
  public static ViewSpec padding(
      String key, design.inherent.reform.presentation.UiLayout.Insets edges, ViewSpec content) {
    return new ViewSpec.Padding(key, edges, content);
  }

  /** Apply explicit semantic roles to one subtree, without changing its parent or siblings. */
  public static ViewSpec theme(
      String key, design.inherent.reform.presentation.ThemePatch patch, ViewSpec content) {
    return new ViewSpec.Theme(key, patch, ViewSpec.ThemeMode.OVERRIDE, content);
  }

  /** Fill otherwise unauthored roles; inherited explicit choices continue to win. */
  public static ViewSpec themeDefaults(
      String key, design.inherent.reform.presentation.ThemePatch patch, ViewSpec content) {
    return new ViewSpec.Theme(key, patch, ViewSpec.ThemeMode.COMPONENT_DEFAULTS, content);
  }

  /** Allocate remaining column height after required text/actions; overflow remains scrollable. */
  public static ViewSpec viewport(
      String key, design.inherent.reform.presentation.UiLayout.Offer height, ViewSpec content) {
    return new ViewSpec.Viewport(key, height, content);
  }

  public static ViewSpec hostEnvironment(String key, ViewSpec.HostFactory factory) {
    return new ViewSpec.HostEnvironment(key, factory);
  }

  public static <T> ViewSpec loading(
      String key,
      UiRead<design.inherent.reform.presentation.ui.UiAsyncState<T>> state,
      design.inherent.reform.presentation.ui.UiReadKey<T> valueKey,
      LoadingParts<T> parts,
      design.inherent.reform.presentation.ui.UiAsyncState.PreviousPolicy previous) {
    return new ViewSpec.Loading<>(key, state, valueKey, parts, previous);
  }

  public static ViewSpec errored(
      String key, ViewSpec.Branch content, ViewSpec.ErrorFallback fallback) {
    return new ViewSpec.Errored(key, content, fallback);
  }

  /** Declare cached private inputs consumed while constructing the content factory. */
  public static ViewSpec errored(
      String key,
      List<UiRead<?>> inputs,
      ViewSpec.Branch content,
      ViewSpec.ErrorFallback fallback) {
    return new ViewSpec.Errored(key, inputs, content, fallback);
  }

  public static ViewSpec text(String key, UiText title, UiText body) {
    return new ViewSpec.Text(key, title, body);
  }

  public static ViewSpec text(String key, Component title, Component body) {
    return text(key, UiText.of(title), UiText.of(body));
  }

  /** Persistent status text, without starting work or creating an automatic live announcement. */
  public static ViewSpec status(String key, UiText title, UiText body) {
    return new ViewSpec.Text(key, title, body, UiReadingContent.Role.STATUS);
  }

  /** Persistent actionable failure text; it grants no retry or dismissal action. */
  public static ViewSpec alert(String key, UiText title, UiText body) {
    return new ViewSpec.Text(key, title, body, UiReadingContent.Role.ALERT);
  }

  /** Polite state-change announcement from an existing cached observation; no new service work. */
  public static ViewSpec liveStatus(
      String key,
      UiRead<design.inherent.reform.presentation.ui.UiStatusStamp> stamp,
      UiText title,
      UiText body) {
    return new ViewSpec.Text(
        key, title, body, UiReadingContent.Role.STATUS, java.util.Optional.of(stamp));
  }

  public static ViewSpec focusRegion(String key, String fallback, List<ViewSpec> children) {
    return new ViewSpec.FocusRegion(key, fallback, children);
  }

  public static ViewSpec enabled(String key, UiRead<Boolean> condition, ViewSpec content) {
    return new ViewSpec.Enabled(key, condition, content);
  }

  public static ViewSpec action(String key, UiText label, UiText help, UiCommand<Void> command) {
    return new ViewSpec.Action(key, label, help, command);
  }

  public static ViewSpec action(String key, Component label, UiCommand<Void> command) {
    return action(key, UiText.of(label), UiText.of(Component.empty()), command);
  }

  public static ViewSpec column(String key, List<ViewSpec> children) {
    return new ViewSpec.Column(key, children);
  }

  public static ViewSpec column(String key, ViewSpec... children) {
    return column(key, List.copyOf(java.util.Arrays.asList(children.clone())));
  }

  public static ViewSpec row(
      String key,
      design.inherent.reform.presentation.UiLayout.Row layout,
      List<ViewSpec> children) {
    return new ViewSpec.Row(key, layout, children);
  }

  /** One retained tree: adjacent only when its measured contents fit both usable body axes. */
  public static ViewSpec browser(
      String key, int minimumGap, int maximumGap, List<ViewSpec> children) {
    return new ViewSpec.Browser(
        key,
        new design.inherent.reform.presentation.UiLayout.Browser(
            new design.inherent.reform.presentation.UiLayout.Row(minimumGap, maximumGap)),
        children);
  }

  public static ViewSpec grid(
      String key,
      design.inherent.reform.presentation.UiGrid.Grid layout,
      List<ViewSpec.GridChild> children) {
    return new ViewSpec.Grid(key, layout, children);
  }

  public static ViewSpec.GridChild cell(
      int row, int column, int rowSpan, int columnSpan, ViewSpec content) {
    return new ViewSpec.GridChild(
        new design.inherent.reform.presentation.UiGrid.Cell(row, column, rowSpan, columnSpan),
        content);
  }

  public static ViewSpec frame(
      String key, design.inherent.reform.presentation.UiLayout.Frame layout, ViewSpec content) {
    return new ViewSpec.Frame(key, layout, content);
  }

  public static ViewSpec frame(
      String key,
      design.inherent.reform.presentation.UiLayout.HeightFrame layout,
      ViewSpec content) {
    return new ViewSpec.HeightFrame(key, layout, content);
  }

  public static ViewSpec actions(String key, List<ViewSpec> children) {
    return new ViewSpec.Actions(key, children);
  }

  public static ViewSpec section(String key, UiText title, List<ViewSpec> children) {
    return new ViewSpec.Section(key, title, children);
  }

  public static ViewSpec disclosure(
      String key, UiBinding<Boolean> expanded, DisclosureParts parts) {
    return new ViewSpec.Disclosure(key, expanded, parts);
  }

  public static ViewSpec show(
      String key, UiRead<Boolean> test, ViewSpec.Branch yes, ViewSpec.Branch no) {
    return new ViewSpec.Show(key, test, yes, no);
  }

  public static <P> ViewSpec component(String key, UiComponent<P> factory, P props) {
    return new ViewSpec.Component<>(key, factory, props);
  }

  public static <I> ViewSpec forEach(
      String key,
      UiRead<List<I>> items,
      ValueType<I> itemType,
      int maximumRows,
      Function<I, String> itemKey,
      ViewSpec.RowFactory<I> row) {
    return new ViewSpec.ForEach<>(key, items, itemType, maximumRows, itemKey, row);
  }

  public static ViewSpec repeat(
      String key, UiRead<Integer> count, int from, int maximumSlots, ViewSpec.SlotFactory row) {
    return new ViewSpec.Repeat(key, count, from, maximumSlots, row);
  }

  public static ViewSpec switchOn(
      String key, List<ViewSpec.Case> cases, ViewSpec.Branch fallback, boolean exclusive) {
    return new ViewSpec.Switch(key, cases, fallback, exclusive);
  }

  /** One native focus target; arrows request values through the original binding. */
  public static <V> ViewSpec segmentedChoice(String key, SegmentedChoiceParts<V> parts) {
    return new ViewSpec.SegmentedChoice<>(key, parts);
  }

  public static ViewSpec choiceList(String key, ChoiceListParts parts) {
    return new ViewSpec.ChoiceList(key, parts);
  }

  public static ViewSpec queryInput(String key, QueryInputParts parts) {
    return new ViewSpec.QueryInput(key, parts);
  }

  public static <S> ViewSpec textInput(String key, TextInputParts<S> parts) {
    return new ViewSpec.TextInput<>(key, parts);
  }

  public static ViewSpec toggle(String key, ToggleParts parts) {
    return new ViewSpec.Toggle(key, parts);
  }

  public static ViewSpec preview(
      String key,
      design.inherent.reform.minecraft.client.PreviewController.Composition<?> composition,
      design.inherent.reform.minecraft.client.PreviewPresentation presentation) {
    return java.util.Objects.requireNonNull(composition).panes(key, presentation);
  }

  public static ViewSpec preview(
      String key,
      design.inherent.reform.minecraft.client.PreviewController<?, ?> controller,
      design.inherent.reform.minecraft.client.PreviewPresentation presentation) {
    return new ViewSpec.Preview(key, controller, presentation);
  }

  public static ViewSpec managed(String key, UiMountLifecycle lifecycle, ViewSpec content) {
    return new ViewSpec.Managed(key, lifecycle, content);
  }

  private Views() {}
}
