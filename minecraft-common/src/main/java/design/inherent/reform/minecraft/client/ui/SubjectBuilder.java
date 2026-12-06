package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import java.util.*;
import java.util.function.*;
import net.minecraft.network.chat.Component;

/** Bounded catalogue authoring over the same subject as custom composition. */
public final class SubjectBuilder<S> {
  static final class Authoring<S> {
    final SubjectContext<S> context;
    final Set<String> keys = new HashSet<>();
    int values;
    boolean open = true;

    Authoring(SubjectContext<S> context) {
      this.context = context;
    }

    void requireOpen() {
      context.scope().requireCurrent();
      if (!open)
        throw new PolicyRefusal(
            "subject.sealed", "This subject declaration has already been sealed.");
    }

    void key(String key) {
      requireOpen();
      if (!Objects.requireNonNull(key).matches("[a-z][a-z0-9._/-]{0,127}") || keys.contains(key))
        throw new IllegalArgumentException("Subject contributions need unique bounded keys");
      if (keys.size() >= context.scope().limits().maximumScopes())
        throw new PolicyRefusal(
            "subject.declaration_budget", "This subject declaration exceeds its node allowance.");
      keys.add(key);
    }

    void value(String key) {
      requireOpen();
      if (values >= 16)
        throw new IllegalArgumentException(
            "A subject admits at most sixteen value controls, including inactive branches");
      key(key);
      values++;
    }

    void read(UiRead<?> read) {
      context.scope().project(List.of(Objects.requireNonNull(read)), () -> null);
    }
  }

  private final Authoring<S> authoring;
  private final int depth;
  private final List<Supplier<ViewSpec>> contents = new ArrayList<>();

  SubjectBuilder(SubjectContext<S> context) {
    this(new Authoring<>(context), 0);
  }

  private SubjectBuilder(Authoring<S> authoring, int depth) {
    if (depth >= authoring.context.scope().limits().maximumDepth())
      throw new PolicyRefusal(
          "subject.depth_budget", "This subject declaration exceeds its nesting allowance.");
    this.authoring = authoring;
    this.depth = depth;
  }

  public SubjectContext<S> context() {
    authoring.requireOpen();
    return authoring.context;
  }

  public SubjectControl<S, Boolean> toggle(String key, UiLens<S, Boolean> lens) {
    Objects.requireNonNull(lens);
    authoring.value(key);
    var handle =
        new SubjectControl<S, Boolean>(
            authoring, key, (label, help) -> new SubjectForms.Toggle<>(key, label, help, lens));
    contents.add(handle::snapshot);
    return handle;
  }

  public <V> SubjectControl<S, V> choice(
      String key, ValueType<V> type, UiLens<S, V> lens, List<ControlChoice<V>> choices) {
    var declaration =
        new SubjectForms.Select<>(
            key,
            UiText.of(Component.literal(key)),
            UiText.of(Component.empty()),
            type,
            lens,
            choices,
            Math.min(6, choices.size()));
    authoring.value(key);
    var handle =
        new SubjectControl<S, V>(
            authoring,
            key,
            (label, help) ->
                new SubjectForms.Select<>(
                    key,
                    label,
                    help,
                    type,
                    lens,
                    declaration.choices(),
                    declaration.visibleRows()));
    contents.add(handle::snapshot);
    return handle;
  }

  public SubjectControl<S, String> text(
      String key, ValueType<String> type, UiLens<S, String> lens) {
    new SubjectForms.Text<>(
        key, UiText.of(Component.literal(key)), UiText.of(Component.empty()), type, lens);
    authoring.value(key);
    var handle =
        new SubjectControl<S, String>(
            authoring, key, (label, help) -> new SubjectForms.Text<>(key, label, help, type, lens));
    contents.add(handle::snapshot);
    return handle;
  }

  public <N extends Number> SubjectNumber<S, N> number(
      String key, ValueType<N> type, UiLens<S, N> lens) {
    new SubjectForms.NumberControl<>(
        key,
        UiText.of(Component.literal(key)),
        UiText.of(Component.empty()),
        type,
        lens,
        NumberControlMode.INPUT);
    authoring.value(key);
    var handle = new SubjectNumber<>(authoring, key, type, lens);
    contents.add(handle::snapshot);
    return handle;
  }

  public SubjectBuilder<S> group(
      String key, Component title, Consumer<SubjectBuilder<S>> children) {
    var captured = UiText.of(Objects.requireNonNull(title));
    return children(key, children, values -> Views.section(key, captured, values));
  }

  public SubjectBuilder<S> row(String key, Consumer<SubjectBuilder<S>> children) {
    return children(
        key,
        children,
        values ->
            Views.row(
                key, new UiLayout.Row(FormTokens.Space.RELATED, FormTokens.Space.RELATED), values));
  }

  public SubjectBuilder<S> when(
      String key, UiRead<Boolean> condition, Consumer<SubjectBuilder<S>> children) {
    authoring.requireOpen();
    authoring.read(condition);
    return children(
        key,
        children,
        values -> {
          var content = Views.column("contents", values);
          return Views.show(
              key, condition, scope -> content, scope -> Views.column("empty", List.of()));
        });
  }

  private SubjectBuilder<S> children(
      String key,
      Consumer<SubjectBuilder<S>> children,
      Function<List<ViewSpec>, ViewSpec> factory) {
    Objects.requireNonNull(children);
    authoring.key(key);
    var nested = new SubjectBuilder<>(authoring, depth + 1);
    children.accept(nested);
    contents.add(() -> factory.apply(nested.snapshot()));
    return this;
  }

  public SubjectBuilder<S> information(String key, UiText title, UiText body) {
    authoring.requireOpen();
    Objects.requireNonNull(title);
    Objects.requireNonNull(body);
    title.dependencies().forEach(authoring::read);
    body.dependencies().forEach(authoring::read);
    authoring.key(key);
    contents.add(() -> Views.text(key, title, body));
    return this;
  }

  public SubjectBuilder<S> action(String key, UiText label, UiText help, UiCommand<Void> command) {
    authoring.requireOpen();
    Objects.requireNonNull(label);
    Objects.requireNonNull(help);
    Objects.requireNonNull(command);
    label.dependencies().forEach(authoring::read);
    help.dependencies().forEach(authoring::read);
    command.dependencies().forEach(authoring::read);
    authoring.key(key);
    contents.add(() -> Views.action(key, label, help, command));
    return this;
  }

  public SubjectBuilder<S> custom(String key, Function<SubjectContext<S>, ViewSpec> body) {
    authoring.requireOpen();
    Objects.requireNonNull(body);
    authoring.key(key);
    contents.add(
        () -> Views.column(key, List.of(Objects.requireNonNull(body.apply(authoring.context)))));
    return this;
  }

  private List<ViewSpec> snapshot() {
    return contents.stream().map(Supplier::get).toList();
  }

  ViewSpec finish() {
    authoring.requireOpen();
    authoring.open = false;
    return Views.column("subject-controls", snapshot());
  }
}
