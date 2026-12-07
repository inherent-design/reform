package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;

/** Finite declaration builder. Building a layout opens no source or editing session. */
public final class FormBuilder<T> {
  private record Section<T>(String key, Component title, List<FieldView<T, ?>> fields) {}

  private final Schema<T> schema;
  private Component title;
  private ClientFormOptions<T> options = new ClientFormOptions<>(FormPresentation.EMPTY, Map.of());
  private final List<Section<T>> sections = new ArrayList<>();

  private record Companion<T>(
      String section, String key, BiFunction<UiScope, ClientEditor<T>, ViewSpec> factory) {}

  private final List<FormLayout.Group> groups = new ArrayList<>();
  private final List<FormLayout.Row> rows = new ArrayList<>();
  private final List<Companion<T>> companions = new ArrayList<>();

  private record Restrictions<T>(List<FieldCondition<T>> visible, List<FieldCondition<T>> enabled) {
    Restrictions {
      visible = List.copyOf(visible);
      enabled = List.copyOf(enabled);
    }

    boolean empty() {
      return visible.isEmpty() && enabled.isEmpty();
    }
  }

  private final Map<String, List<FieldCondition<T>>> visibility = new LinkedHashMap<>(),
      enablement = new LinkedHashMap<>();

  public FormBuilder<T> visibleWhen(String groupOrSection, FieldCondition<T> condition) {
    restrict(visibility, groupOrSection, condition);
    return this;
  }

  public FormBuilder<T> enabledWhen(String groupOrSection, FieldCondition<T> condition) {
    restrict(enablement, groupOrSection, condition);
    return this;
  }

  private void restrict(
      Map<String, List<FieldCondition<T>>> declarations,
      String target,
      FieldCondition<T> condition) {
    if (sections.stream().noneMatch(section -> section.key().equals(target))
        && groups.stream().noneMatch(group -> group.id().equals(target)))
      throw new IllegalArgumentException("A condition needs one existing section or group key");
    if (Objects.requireNonNull(condition).schema() != schema)
      throw new IllegalArgumentException("A condition belongs to a different schema");
    var previous = declarations.getOrDefault(target, List.of());
    if (previous.size() >= 16)
      throw new IllegalArgumentException(
          "A form target admits at most sixteen conditions of each kind");
    var updated = new ArrayList<>(previous);
    updated.add(condition);
    declarations.put(target, List.copyOf(updated));
  }

  private Restrictions<T> restrictions(String key) {
    return new Restrictions<>(
        visibility.getOrDefault(key, List.of()), enablement.getOrDefault(key, List.of()));
  }

  private <V> FieldView<T, V> restricted(String section, FieldView<T, V> field) {
    var value = field;
    var targets = new ArrayList<String>();
    targets.add(section);
    for (var group : groups)
      if (group.fields().contains(field.field().path())) targets.add(group.id());
    for (var target : targets) {
      for (var condition : visibility.getOrDefault(target, List.of()))
        value = value.when(condition);
      for (var condition : enablement.getOrDefault(target, List.of()))
        value = value.enabledWhen(condition);
    }
    return value;
  }

  @SafeVarargs
  public final FormBuilder<T> group(String key, Component title, FieldRef<T, ?>... fields) {
    var paths = paths(fields);
    var group = new FormLayout.Group(key, "reform.form." + key, text(title).getString(), "", paths);
    uniqueKey(key);
    requireSection(paths);
    groups.add(group);
    return this;
  }

  @SafeVarargs
  public final FormBuilder<T> row(String key, FieldRef<T, ?>... fields) {
    var row = new FormLayout.Row(key, paths(fields));
    uniqueKey(key);
    requireSection(row.fields());
    rows.add(row);
    return this;
  }

  public FormBuilder<T> information(
      String section,
      String key,
      Component title,
      BiFunction<UiScope, ClientEditor<T>, UiRead<Component>> body) {
    var captured = text(title);
    Objects.requireNonNull(body);
    return custom(
        section,
        key,
        (scope, editor) ->
            Views.text(
                key,
                UiText.of(captured),
                UiText.from(Objects.requireNonNull(body.apply(scope, editor)), value -> value)));
  }

  public FormBuilder<T> action(
      String section,
      String key,
      Component label,
      BiFunction<UiScope, ClientEditor<T>, UiCommand<Void>> command) {
    var captured = text(label);
    Objects.requireNonNull(command);
    return custom(
        section,
        key,
        (scope, editor) ->
            Views.action(
                key,
                UiText.of(captured),
                UiText.of(Component.empty()),
                Objects.requireNonNull(command.apply(scope, editor))));
  }

  public FormBuilder<T> custom(
      String section, String key, BiFunction<UiScope, ClientEditor<T>, ViewSpec> body) {
    if (sections.stream().noneMatch(s -> s.key().equals(section)))
      throw new IllegalArgumentException("A companion needs an existing section key");
    uniqueKey(key);
    if (companions.size() >= 128) throw new IllegalArgumentException("Too many form companions");
    companions.add(new Companion<>(section, key, Objects.requireNonNull(body)));
    return this;
  }

  @SafeVarargs
  private final List<FieldPath> paths(FieldRef<T, ?>... fields) {
    var paths = new ArrayList<FieldPath>();
    for (var field : fields) {
      if (Objects.requireNonNull(field).schema() != schema)
        throw new IllegalArgumentException("A layout field belongs to a different schema");
      paths.add(field.path());
    }
    return List.copyOf(paths);
  }

  private void uniqueKey(String key) {
    new FormTarget.Section("group:" + key);
    if (sections.stream().anyMatch(s -> s.key().equals(key))
        || groups.stream().anyMatch(g -> g.id().equals(key))
        || rows.stream().anyMatch(r -> r.id().equals(key))
        || companions.stream().anyMatch(c -> c.key().equals(key)))
      throw new IllegalArgumentException("Use unique form contribution keys");
  }

  private Section<T> requireSection(List<FieldPath> paths) {
    var matches =
        sections.stream()
            .filter(
                section ->
                    section.fields().stream()
                        .map(f -> f.field().path())
                        .toList()
                        .containsAll(paths))
            .toList();
    if (matches.size() != 1)
      throw new IllegalArgumentException("Related fields must share one declared section");
    var section = matches.getFirst();
    var order = section.fields().stream().map(f -> f.field().path()).toList();
    int first = order.indexOf(paths.getFirst());
    if (first < 0
        || first + paths.size() > order.size()
        || !order.subList(first, first + paths.size()).equals(paths))
      throw new IllegalArgumentException(
          "Grouped fields must be contiguous and retain their authored order");
    return section;
  }

  FormBuilder(Schema<T> schema) {
    this.schema = Objects.requireNonNull(schema);
  }

  public FormBuilder<T> title(Component value) {
    title = text(value);
    return this;
  }

  public FormBuilder<T> options(ClientFormOptions<T> value) {
    options = Objects.requireNonNull(value);
    return this;
  }

  @SafeVarargs
  public final FormBuilder<T> section(String key, Component title, FieldView<T, ?>... fields) {
    if (!Objects.requireNonNull(key).matches("[a-z][a-z0-9._/-]{0,127}")
        || sections.size() >= 64
        || sections.stream().anyMatch(s -> s.key().equals(key)))
      throw new IllegalArgumentException("Use unique bounded section keys");
    uniqueKey(key);
    var captured = new ArrayList<FieldView<T, ?>>();
    for (var field : fields) {
      if (Objects.requireNonNull(field).field().schema() != schema)
        throw new IllegalArgumentException("A form field belongs to a different schema");
      captured.add(field);
    }
    if (captured.isEmpty() || captured.size() > 64)
      throw new IllegalArgumentException("A section needs one to 64 declared fields");
    sections.add(new Section<>(key, text(title), List.copyOf(captured)));
    return this;
  }

  public FormSpec<T> build() {
    if (title == null) throw new IllegalArgumentException("Declare the form title before building");
    var fields = new LinkedHashMap<FieldPath, FieldView<T, ?>>();
    var related = new FormLayout(rows, this.groups);
    related.requireCompatible(schema.type());
    var groups = new ArrayList<>(options.presentation().layout().groups());
    for (var section : sections) {
      var paths = new ArrayList<FieldPath>();
      for (var field : section.fields()) {
        if (fields.putIfAbsent(field.field().path(), restricted(section.key(), field)) != null)
          throw new IllegalArgumentException("A field may be declared only once in a form");
        paths.add(field.field().path());
      }
      groups.add(
          new FormLayout.Group(
              section.key(),
              "reform.form." + section.key(),
              section.title().getString(),
              "",
              paths));
    }
    var layout = new FormLayout(options.presentation().layout().rows(), groups);
    layout.requireCompatible(schema.type());
    var presentation = options.presentation().withLayout(layout);
    presentation.requireCompatible(schema.type());
    var compiled = options.declared(presentation, fields);
    for (var section : sections)
      compiled =
          compiled.withSectionTitle(
              new FormTarget.Section("group:" + section.key()), section.title());
    var capturedGroups = List.copyOf(this.groups);
    var capturedRows = List.copyOf(rows);
    var capturedRestrictions = new LinkedHashMap<String, Restrictions<T>>();
    for (var section : sections)
      capturedRestrictions.put(section.key(), restrictions(section.key()));
    for (var group : this.groups) capturedRestrictions.put(group.id(), restrictions(group.id()));
    var allRestrictions = Map.copyOf(capturedRestrictions);
    for (var section : sections) {
      var extra = companions.stream().filter(c -> c.section().equals(section.key())).toList();
      var sectionPaths = section.fields().stream().map(f -> f.field().path()).toList();
      var sectionGroups =
          capturedGroups.stream().filter(g -> sectionPaths.containsAll(g.fields())).toList();
      var sectionRows =
          capturedRows.stream().filter(r -> sectionPaths.containsAll(r.fields())).toList();
      var generatedKeys = new HashSet<String>();
      for (int i = 0; i < section.fields().size(); i++) generatedKeys.add("field-" + i);
      for (var group : sectionGroups) generatedKeys.add("group-" + group.id());
      for (var row : sectionRows) generatedKeys.add("row-" + row.id());
      for (var companion : extra)
        if (!generatedKeys.add(companion.key()))
          throw new IllegalArgumentException(
              "A companion key conflicts with a generated field or layout key");
      if (!extra.isEmpty()
          || !sectionGroups.isEmpty()
          || !sectionRows.isEmpty()
          || !allRestrictions.get(section.key()).empty())
        compiled =
            compiled.withSection(
                new FormTarget.Section("group:" + section.key()),
                (scope, parts) ->
                    compose(
                        section, sectionGroups, sectionRows, extra, allRestrictions, scope, parts));
    }
    return new FormSpec<>(schema, title, compiled);
  }

  private static <T> ViewSpec compose(
      Section<T> section,
      List<FormLayout.Group> groups,
      List<FormLayout.Row> rows,
      List<Companion<T>> extras,
      Map<String, Restrictions<T>> restrictions,
      UiScope scope,
      ClientSectionParts<T> parts) {
    var evaluations = new java.util.IdentityHashMap<FieldCondition<T>, FieldCondition.Evaluation>();
    var selected = restrictions.get(section.key());
    return restrict(
        scope,
        parts,
        selected,
        evaluations,
        () ->
            sectionContent(section, groups, rows, extras, restrictions, evaluations, scope, parts));
  }

  private static <T> ViewSpec sectionContent(
      Section<T> section,
      List<FormLayout.Group> groups,
      List<FormLayout.Row> rows,
      List<Companion<T>> extras,
      Map<String, Restrictions<T>> restrictions,
      Map<FieldCondition<T>, FieldCondition.Evaluation> evaluations,
      UiScope scope,
      ClientSectionParts<T> parts) {
    var fields = new LinkedHashMap<FieldPath, ViewSpec>();
    int index = 0;
    for (var field : section.fields()) {
      fields.put(
          field.field().path(),
          parts.fields().contains(field.field().path())
              ? standard(parts, field.field(), "field-" + index)
              : null);
      index++;
    }
    for (var row : rows) {
      var active = row.fields().stream().filter(path -> fields.get(path) != null).toList();
      if (active.isEmpty()) continue;
      replace(
          fields,
          active,
          Views.row(
              "row-" + row.id(),
              new UiLayout.Row(FormTokens.Space.RELATED, FormTokens.Space.RELATED),
              active.stream().map(fields::get).toList()));
    }
    for (var group : groups) {
      var contents = group.fields().stream().map(fields::get).filter(Objects::nonNull).toList();
      var selected = restrictions.get(group.id());
      if (contents.isEmpty() && selected.empty()) continue;
      var body =
          restrict(
              scope,
              parts,
              selected,
              evaluations,
              () ->
                  Views.section(
                      "group-" + group.id(),
                      UiText.of(
                          Component.translatableWithFallback(
                              group.translationKey(), group.label())),
                      contents));
      replace(fields, group.fields(), body);
    }
    var children = new ArrayList<>(fields.values().stream().filter(Objects::nonNull).toList());
    for (var companion : extras) {
      var editor =
          parts
              .editor()
              .orElseThrow(() -> new IllegalStateException("This form has no retained editor"));
      var content = Objects.requireNonNull(companion.factory().apply(scope, editor));
      children.add(Views.column(companion.key(), List.of(content)));
    }
    return Views.column("form-section", children);
  }

  private static <T> ViewSpec restrict(
      UiScope scope,
      ClientSectionParts<T> parts,
      Restrictions<T> restrictions,
      Map<FieldCondition<T>, FieldCondition.Evaluation> evaluations,
      java.util.function.Supplier<ViewSpec> content) {
    java.util.function.Supplier<ViewSpec> nested = content;
    var editor = parts.editor();
    for (int i = restrictions.enabled().size() - 1; i >= 0; i--) {
      var condition = restrictions.enabled().get(i);
      var observed =
          evaluations.computeIfAbsent(
              condition,
              key ->
                  key.observe(
                      scope,
                      editor.orElseThrow(
                          () ->
                              new IllegalStateException(
                                  "A conditioned form needs its original retained editor"))));
      var previous = nested;
      int index = i;
      nested =
          () ->
              Views.show(
                  "enabled-available-" + index,
                  observed.available(),
                  branch -> Views.enabled("enabled-" + index, observed.matches(), previous.get()),
                  branch -> conditionFeedback(observed));
    }
    for (int i = restrictions.visible().size() - 1; i >= 0; i--) {
      var condition = restrictions.visible().get(i);
      var observed =
          evaluations.computeIfAbsent(
              condition,
              key ->
                  key.observe(
                      scope,
                      editor.orElseThrow(
                          () ->
                              new IllegalStateException(
                                  "A conditioned form needs its original retained editor"))));
      var previous = nested;
      int index = i;
      nested =
          () ->
              Views.show(
                  "visible-available-" + index,
                  observed.available(),
                  branch ->
                      Views.show(
                          "visible-" + index,
                          observed.matches(),
                          present -> previous.get(),
                          absent -> Views.column("hidden", List.of())),
                  branch -> conditionFeedback(observed));
    }
    return nested.get();
  }

  private static ViewSpec conditionFeedback(FieldCondition.Evaluation observed) {
    return Views.text(
        "condition-unavailable",
        UiText.of(Component.empty()),
        UiText.from(observed.feedback(), value -> value));
  }

  private static void replace(
      LinkedHashMap<FieldPath, ViewSpec> fields, List<FieldPath> selected, ViewSpec content) {
    fields.put(selected.getFirst(), content);
    for (var path : selected.subList(1, selected.size())) fields.remove(path);
  }

  private static <T, V> ViewSpec standard(
      ClientSectionParts<T> parts, FieldRef<T, V> field, String key) {
    return parts.field(field.path(), field.type()).standard(key);
  }

  private static Component text(Component value) {
    if (Objects.requireNonNull(value).getString().isBlank() || value.getString().length() > 1024)
      throw new IllegalArgumentException("A form caption must be nonempty and bounded");
    return value.copy();
  }
}
