package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.FieldRef;
import java.util.*;
import net.minecraft.network.chat.Component;

/**
 * Immutable presentation for one exact schema field; construction allocates no editor or widget.
 */
public sealed class FieldView<T, V> permits NumberFieldView {
  public enum Kind {
    TOGGLE,
    CHOICE,
    TEXT,
    NUMBER
  }

  private final FieldRef<T, V> field;
  private final Kind kind;
  private final Optional<Component> label, help;
  private final List<ControlChoice<V>> choices;
  private final List<FieldCondition<T>> visibility, enablement;

  FieldView(
      FieldRef<T, V> field,
      Kind kind,
      Optional<Component> label,
      Optional<Component> help,
      List<ControlChoice<V>> choices) {
    this(field, kind, label, help, choices, List.of(), List.of());
  }

  FieldView(
      FieldRef<T, V> field,
      Kind kind,
      Optional<Component> label,
      Optional<Component> help,
      List<ControlChoice<V>> choices,
      List<FieldCondition<T>> visibility,
      List<FieldCondition<T>> enablement) {
    this.field = Objects.requireNonNull(field);
    this.kind = Objects.requireNonNull(kind);
    this.visibility = conditions(visibility);
    this.enablement = conditions(enablement);
    this.label = label.map(FieldView::text);
    this.help = help.map(FieldView::text);
    this.choices =
        choices.stream()
            .map(c -> new ControlChoice<>(c.key(), c.label(), field.type().freeze(c.value())))
            .toList();
  }

  public final FieldRef<T, V> field() {
    return field;
  }

  public final Kind kind() {
    return kind;
  }

  public final Optional<Component> label() {
    return label.map(Component::copy);
  }

  public final Optional<Component> help() {
    return help.map(Component::copy);
  }

  public final List<ControlChoice<V>> choices() {
    return choices.stream()
        .map(c -> new ControlChoice<>(c.key(), c.label(), field.type().freeze(c.value())))
        .toList();
  }

  /** Original scalar raw-input representations; captions never become stored identities. */
  public final java.util.Map<String, UiText> scalarChoices() {
    var values = new java.util.LinkedHashMap<String, UiText>();
    for (var choice : choices) {
      var encoded =
          field
              .type()
              .codec()
              .encodeStart(com.mojang.serialization.JsonOps.INSTANCE, choice.value())
              .result()
              .orElseThrow(
                  () -> new IllegalArgumentException("A declared choice could not be encoded"));
      if (!encoded.isJsonPrimitive())
        throw new IllegalArgumentException(
            "A standard choice needs an original scalar representation");
      String raw = encoded.getAsJsonPrimitive().getAsString();
      if (values.putIfAbsent(raw, choice.label()) != null)
        throw new IllegalArgumentException("Static choice values must be distinct");
    }
    return java.util.Collections.unmodifiableMap(values);
  }

  public FieldView<T, V> label(Component value) {
    return new FieldView<>(
        field, kind, Optional.of(text(value)), help, choices, visibility, enablement);
  }

  public FieldView<T, V> help(Component value) {
    return new FieldView<>(
        field, kind, label, Optional.of(text(value)), choices, visibility, enablement);
  }

  public final List<FieldCondition<T>> visibility() {
    return visibility;
  }

  public final List<FieldCondition<T>> enablement() {
    return enablement;
  }

  public FieldView<T, V> when(FieldCondition<T> condition) {
    return new FieldView<>(
        field, kind, label, help, choices, adding(visibility, condition), enablement);
  }

  public FieldView<T, V> enabledWhen(FieldCondition<T> condition) {
    return new FieldView<>(
        field, kind, label, help, choices, visibility, adding(enablement, condition));
  }

  final List<FieldCondition<T>> adding(List<FieldCondition<T>> current, FieldCondition<T> value) {
    var next = new ArrayList<>(current);
    next.add(Objects.requireNonNull(value));
    return conditions(next);
  }

  private List<FieldCondition<T>> conditions(List<FieldCondition<T>> values) {
    if (values.size() > 16)
      throw new IllegalArgumentException("Too many intersected field conditions");
    for (var condition : values)
      if (Objects.requireNonNull(condition).schema() != field.schema())
        throw new IllegalArgumentException("Use conditions from the exact field schema");
    return List.copyOf(values);
  }

  private static Component text(Component value) {
    if (Objects.requireNonNull(value).getString().length() > 4096)
      throw new IllegalArgumentException("Field presentation text exceeds its allowance");
    return value.copy();
  }
}
