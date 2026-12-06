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
        if (fields.putIfAbsent(field.field().path(), field) != null)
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
    var capturedGroups = List.copyOf(this.groups);
    var capturedRows = List.copyOf(rows);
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
      if (!extra.isEmpty() || !sectionGroups.isEmpty() || !sectionRows.isEmpty())
        compiled =
            compiled.withSection(
                new FormTarget.Section("group:" + section.key()),
                (scope, parts) ->
                    compose(section, sectionGroups, sectionRows, extra, scope, parts));
    }
    return new FormSpec<>(schema, title, compiled);
  }

  private static <T> ViewSpec compose(
      Section<T> section,
      List<FormLayout.Group> groups,
      List<FormLayout.Row> rows,
      List<Companion<T>> extras,
      UiScope scope,
      ClientSectionParts<T> parts) {
    var fields = new LinkedHashMap<FieldPath, ViewSpec>();
    int index = 0;
    for (var field : section.fields()) {
      if (parts.fields().contains(field.field().path()))
        fields.put(field.field().path(), standard(parts, field.field(), "field-" + index));
      index++;
    }
    for (var row : rows) {
      var active = row.fields().stream().filter(fields::containsKey).toList();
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
      var active = group.fields().stream().filter(fields::containsKey).toList();
      if (active.isEmpty()) continue;
      replace(
          fields,
          active,
          Views.section(
              "group-" + group.id(),
              UiText.of(Component.translatableWithFallback(group.translationKey(), group.label())),
              contents));
    }
    var children = new ArrayList<>(fields.values());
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
