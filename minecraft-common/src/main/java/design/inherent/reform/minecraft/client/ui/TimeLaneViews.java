package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.UiLayout;
import design.inherent.reform.presentation.ui.UiTimeLanePoint;
import design.inherent.reform.presentation.ui.UiTimeLanePointEntry;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * Shared composition over original authoring controls, not a settings document or another owner.
 */
public final class TimeLaneViews {
  private record Definition<S, P>(
      TimeLaneParts<S> parts,
      UiTimeLanePoint.Binding<S, P> binding,
      TimeLaneParts.PointSteps steps,
      UiTimeLanePoint.TextAdapter<P> adapter,
      TimeLaneParts.EntryLabels labels,
      Optional<design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>>>
          navigation,
      TimeLaneParts.NavigationTuning tuning) {}

  public static <S, P> ViewSpec pointEditor(
      String key,
      TimeLaneParts<S> parts,
      UiTimeLanePoint.Binding<S, P> binding,
      TimeLaneParts.PointSteps steps,
      UiTimeLanePoint.TextAdapter<P> adapter,
      TimeLaneParts.EntryLabels labels) {
    return pointEditor(
        key,
        parts,
        binding,
        steps,
        adapter,
        labels,
        Optional.empty(),
        TimeLaneParts.NavigationTuning.DEFAULT);
  }

  public static <S, P> ViewSpec pointEditor(
      String key,
      TimeLaneParts<S> parts,
      UiTimeLanePoint.Binding<S, P> binding,
      TimeLaneParts.PointSteps steps,
      UiTimeLanePoint.TextAdapter<P> adapter,
      TimeLaneParts.EntryLabels labels,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation) {
    return pointEditor(
        key,
        parts,
        binding,
        steps,
        adapter,
        labels,
        navigation,
        TimeLaneParts.NavigationTuning.DEFAULT);
  }

  public static <S, P> ViewSpec pointEditor(
      String key,
      TimeLaneParts<S> parts,
      UiTimeLanePoint.Binding<S, P> binding,
      TimeLaneParts.PointSteps steps,
      UiTimeLanePoint.TextAdapter<P> adapter,
      TimeLaneParts.EntryLabels labels,
      design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>> navigation,
      TimeLaneParts.NavigationTuning tuning) {
    return pointEditor(
        key, parts, binding, steps, adapter, labels, Optional.of(navigation), tuning);
  }

  private static <S, P> ViewSpec pointEditor(
      String key,
      TimeLaneParts<S> parts,
      UiTimeLanePoint.Binding<S, P> binding,
      TimeLaneParts.PointSteps steps,
      UiTimeLanePoint.TextAdapter<P> adapter,
      TimeLaneParts.EntryLabels labels,
      Optional<design.inherent.reform.presentation.ui.UiCommand<TimeLaneParts.WindowChange<S>>>
          navigation,
      TimeLaneParts.NavigationTuning tuning) {
    Objects.requireNonNull(parts);
    Objects.requireNonNull(binding);
    Objects.requireNonNull(steps);
    Objects.requireNonNull(adapter);
    Objects.requireNonNull(labels);
    Objects.requireNonNull(tuning);
    return Views.component(
        key,
        (scope, definition) -> {
          var editor = definition.parts().editor(scope, definition.binding(), definition.steps());
          var entry = editor.point().textEntry(definition.adapter());
          var discard = entry.discard();
          var time =
              new TextInputParts<>(
                  definition.labels().time(),
                  definition.labels().timeHelp(),
                  entry.buffer(UiTimeLanePointEntry.Field.TIME),
                  entry.changes(UiTimeLanePointEntry.Field.TIME),
                  entry.editing(),
                  entry.submit(),
                  Optional.of(discard),
                  entry::interrupt,
                  4096);
          var value =
              new TextInputParts<>(
                  definition.labels().value(),
                  definition.labels().valueHelp(),
                  entry.buffer(UiTimeLanePointEntry.Field.VALUE),
                  entry.changes(UiTimeLanePointEntry.Field.VALUE),
                  entry.editing(),
                  entry.submit(),
                  Optional.of(discard),
                  entry::interrupt,
                  4096);
          var content =
              Views.column(
                  "point-editor",
                  List.of(
                      definition
                          .navigation()
                          .<ViewSpec>map(
                              command ->
                                  Views.editableTimeLane(
                                      "lane", editor, command, definition.tuning()))
                          .orElseGet(() -> Views.editableTimeLane("lane", editor)),
                      Views.row(
                          "point-text",
                          new UiLayout.Row(8, 16),
                          List.of(Views.textInput("time", time), Views.textInput("value", value))),
                      Views.status(
                          "point-status",
                          text("entry", "Point entry"),
                          UiText.from(entry.presentation(), TimeLaneViews::status)),
                      Views.actions(
                          "point-actions",
                          List.of(
                              Views.action(
                                  "edit-point",
                                  text("edit_point", "Edit point"),
                                  text(
                                      "edit_point_help",
                                      "Check both exact values and request one original point edit. This does not save."),
                                  entry.submit()),
                              Views.action(
                                  "discard-text",
                                  text("discard_point_text", "Discard text"),
                                  text(
                                      "discard_point_text_help",
                                      "Discard local text and its proposal. This does not undo an edit or cancel a requested operation."),
                                  discard)))));
          return Views.managed(
              "point-entry-lifetime",
              new UiMountLifecycle() {
                public void update() {}

                public void suspend() {
                  entry.interrupt();
                }
              },
              content);
        },
        new Definition<>(parts, binding, steps, adapter, labels, navigation, tuning));
  }

  private static UiText text(String key, String fallback) {
    return UiText.of(Component.translatableWithFallback("reform.ui." + key, fallback));
  }

  private static Component status(UiTimeLanePointEntry.Presentation<?, ?> value) {
    var text =
        switch (value.stage()) {
          case READY ->
              Component.translatableWithFallback(
                  "reform.ui.point_text_ready",
                  "Text previews the selected point. Edit point requests one change without saving.");
          case EDITING ->
              Component.translatableWithFallback(
                  "reform.ui.point_text_editing",
                  "Text is a local preview. Edit point checks both values before requesting a change; it does not save.");
          case APPLIED ->
              Component.translatableWithFallback(
                  "reform.ui.point_text_applied", "Edit accepted. Waiting for the current point.");
          case PENDING ->
              Component.translatableWithFallback(
                  "reform.ui.point_text_pending",
                  "Edit requested. Check its result; discarding this text does not cancel it.");
          case UNKNOWN ->
              Component.translatableWithFallback(
                  "reform.ui.point_text_unknown",
                  "The edit outcome is unconfirmed. Check the original point before trying again.");
        };
    for (var issue : value.report().issues()) text.append("\n").append(issue.fallback());
    return text;
  }

  private TimeLaneViews() {}
}
