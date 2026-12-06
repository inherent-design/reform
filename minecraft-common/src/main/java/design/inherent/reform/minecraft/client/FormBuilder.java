package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.ui.FieldView;
import design.inherent.reform.presentation.*;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Finite declaration builder. Building a layout opens no source or editing session. */
public final class FormBuilder<T> {
  private record Section<T>(String key, Component title, List<FieldView<T, ?>> fields) {}

  private final Schema<T> schema;
  private Component title;
  private ClientFormOptions<T> options = new ClientFormOptions<>(FormPresentation.EMPTY, Map.of());
  private final List<Section<T>> sections = new ArrayList<>();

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
    return new FormSpec<>(schema, title, options.declared(presentation, fields));
  }

  private static Component text(Component value) {
    if (Objects.requireNonNull(value).getString().isBlank() || value.getString().length() > 1024)
      throw new IllegalArgumentException("A form caption must be nonempty and bounded");
    return value.copy();
  }
}
