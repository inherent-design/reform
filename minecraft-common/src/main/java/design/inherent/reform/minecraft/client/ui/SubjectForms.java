package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Independent typed preview controls over one complete local subject, never a settings draft. */
public final class SubjectForms {
  public sealed interface Control<S> permits Toggle, Select, Text, NumberControl {
    String key();

    ViewSpec build(UiScope scope, SubjectContext<S> context);
  }

  public record Toggle<S>(String key, UiText label, UiText help, UiLens<S, Boolean> lens)
      implements Control<S> {
    public Toggle {
      identity(key);
      Objects.requireNonNull(label);
      Objects.requireNonNull(help);
      Objects.requireNonNull(lens);
    }

    public ViewSpec build(UiScope scope, SubjectContext<S> context) {
      scope.project(List.of(context.value()), () -> null);
      var binding = context.binding(key, ValueTypes.bool(), lens);
      return Views.toggle(key, new ToggleParts(label, help, binding));
    }
  }

  public record Select<S, V>(
      String key,
      UiText label,
      UiText help,
      ValueType<V> type,
      UiLens<S, V> lens,
      List<ControlChoice<V>> choices,
      int visibleRows)
      implements Control<S> {
    public Select {
      identity(key);
      Objects.requireNonNull(label);
      Objects.requireNonNull(help);
      Objects.requireNonNull(type);
      Objects.requireNonNull(lens);
      var ids = new HashSet<String>();
      if (choices.isEmpty() || choices.size() > 128 || visibleRows < 1 || visibleRows > 12)
        throw new IllegalArgumentException("Subject choices require bounded list admission");
      var admission = new ViewStateKey<>(DocumentId.parse("reform:subject_choice"), type);
      choices =
          choices.stream()
              .map(
                  choice -> {
                    if (!ids.add(choice.key()))
                      throw new IllegalArgumentException("Duplicate subject choice");
                    return new ControlChoice<>(
                        choice.key(), choice.label(), admission.capture(choice.value()).value());
                  })
              .toList();
    }

    @Override
    public List<ControlChoice<V>> choices() {
      return choices.stream()
          .map(c -> new ControlChoice<>(c.key(), c.label(), type.freeze(c.value())))
          .toList();
    }

    public ViewSpec build(UiScope scope, SubjectContext<S> context) {
      scope.project(List.of(context.value()), () -> null);
      var value = context.binding(key, type, lens);
      var active =
          scope.local(
              new ViewStateKey<>(
                  DocumentId.parse("reform:subject_active_key"), ValueTypes.text(128)),
              "");
      UiRead<Optional<String>> activeRead =
          scope.derive(
              SubjectForms.key("active"),
              List.of(active),
              in -> Optional.of(in.value(active)).filter(text -> !text.isEmpty()));
      UiRead<Set<String>> selected =
          scope.derive(
              SubjectForms.key("selected"),
              List.of(value.value()),
              in -> {
                var current = in.value(value.value());
                var result = new HashSet<String>();
                for (var choice : choices)
                  if (type.equivalent(current, choice.value())) result.add(choice.key());
                return Set.copyOf(result);
              });
      var labels =
          choices.stream()
              .flatMap(choice -> choice.label().dependencies().stream())
              .distinct()
              .toList();
      UiRead<ChoiceListData> options =
          scope.derive(
              SubjectForms.key("options"),
              labels,
              in ->
                  new ChoiceListData(
                      "subject:" + key,
                      choices.stream()
                          .map(
                              choice ->
                                  new ChoiceListData.Item(
                                      choice.key(), choice.label().resolve().getString(), "", true))
                          .toList(),
                      OptionalLong.of(choices.size()),
                      false,
                      false));
      var activeBinding =
          new UiBinding<Optional<String>>() {
            public UiRead<Optional<String>> value() {
              return activeRead;
            }

            public UiCommand<Optional<String>> changes() {
              return new UiCommand<>() {
                public List<UiRead<?>> dependencies() {
                  return List.of(active);
                }

                public UiAvailability availability() {
                  scope.requireCurrent();
                  return UiAvailability.READY;
                }

                public UiActionResult invoke(Optional<String> id) {
                  if (id.isPresent() && choices.stream().noneMatch(c -> c.key().equals(id.get())))
                    return refused("This subject choice is unavailable.");
                  active.replace(id.orElse(""));
                  return new UiActionResult.Applied();
                }
              };
            }
          };
      var accept =
          new UiCommand<String>() {
            public List<UiRead<?>> dependencies() {
              return List.of(value.value(), context.value());
            }

            public UiAvailability availability() {
              return value.changes().availability();
            }

            public UiActionResult invoke(String id) {
              var choice = choices.stream().filter(c -> c.key().equals(id)).findFirst();
              return choice.isEmpty()
                  ? refused("This subject choice is unavailable.")
                  : value.changes().invoke(type.freeze(choice.get().value()));
            }
          };
      var detailInputs = new ArrayList<UiRead<?>>(help.dependencies());
      detailInputs.add(value.value());
      var details =
          scope.derive(
              new UiReadKey<Component>(
                  DocumentId.parse("reform:subject_choice_details"),
                  new SnapshotPolicy<>() {
                    public Component freeze(Component value, SnapshotContext context) {
                      return value.copy();
                    }

                    public boolean equivalent(Component a, Component b) {
                      return a.equals(b);
                    }
                  },
                  SnapshotContext.Limits.CONFIGURATION,
                  16384,
                  text -> 128L + text.getString().length() * 2L),
              detailInputs,
              in -> {
                var current = in.value(value.value());
                var body = help.resolve().copy();
                if (choices.stream()
                    .noneMatch(choice -> type.equivalent(current, choice.value()))) {
                  var encoded =
                      type.codec()
                          .encodeStart(
                              com.mojang.serialization.JsonOps.INSTANCE, type.freeze(current))
                          .getOrThrow()
                          .toString();
                  var missing =
                      Component.translatableWithFallback(
                          "reform.subject.choice_missing",
                          "Current value is not in the available choices: %s",
                          encoded);
                  if (!body.getString().isEmpty()) body.append("\n");
                  body.append(missing);
                }
                if (body.getString().length() > 4096)
                  throw new PolicyRefusal(
                      "subject.choice_detail_budget",
                      "These choice details exceed the inline text allowance. Use a custom presentation to inspect the complete value.");
                return body;
              });
      // An unsupported initial presentation refuses before a partially usable form can escape.
      scope.project(List.of(details), () -> details.snapshot().value());
      return Views.choiceList(
          key,
          new ChoiceListParts(
              label,
              UiText.from(details, text -> text),
              options,
              activeBinding,
              selected,
              accept,
              visibleRows,
              1));
    }
  }

  public record Text<S>(
      String key, UiText label, UiText help, ValueType<String> type, UiLens<S, String> lens)
      implements Control<S> {
    public Text {
      identity(key);
      Objects.requireNonNull(label);
      Objects.requireNonNull(help);
      Objects.requireNonNull(type);
      Objects.requireNonNull(lens);
      if (!(type.shape() instanceof ValueShape.Scalar scalar)
          || scalar.kind() != ValueShape.ScalarKind.TEXT)
        throw new IllegalArgumentException("A subject text input needs its original text type");
    }

    public ViewSpec build(UiScope scope, SubjectContext<S> context) {
      scope.project(List.of(context.value()), () -> null);
      return context.input(key, label, help, type, lens, NumberControlMode.INPUT);
    }
  }

  public record NumberControl<S, N extends Number>(
      String key,
      UiText label,
      UiText help,
      ValueType<N> type,
      UiLens<S, N> lens,
      NumberControlMode presentation,
      Optional<N> step)
      implements Control<S> {
    public NumberControl(
        String key,
        UiText label,
        UiText help,
        ValueType<N> type,
        UiLens<S, N> lens,
        NumberControlMode presentation) {
      this(key, label, help, type, lens, presentation, Optional.empty());
    }

    public NumberControl {
      identity(key);
      Objects.requireNonNull(label);
      Objects.requireNonNull(help);
      Objects.requireNonNull(type);
      Objects.requireNonNull(lens);
      Objects.requireNonNull(presentation);
      if (!(type.shape() instanceof ValueShape.Scalar scalar)
          || scalar.kind() == ValueShape.ScalarKind.TEXT
          || scalar.kind() == ValueShape.ScalarKind.BOOLEAN
          || scalar.kind() == ValueShape.ScalarKind.CHOICE)
        throw new IllegalArgumentException(
            "A subject numeric input needs its original numeric scalar");
      if (presentation == NumberControlMode.SLIDER_WITH_INPUT
          && scalar.numericDisplay().flatMap(display -> display.slider()).isEmpty())
        throw new IllegalArgumentException("A subject slider needs its original numeric mapping");
      step = Objects.requireNonNull(step).map(type::freeze);
      step.ifPresent(
          value -> {
            try {
              if (new java.math.BigDecimal(value.toString()).signum() <= 0)
                throw new IllegalArgumentException("A numeric interaction step must be positive");
            } catch (NumberFormatException invalid) {
              throw new IllegalArgumentException(
                  "A numeric interaction step must be finite", invalid);
            }
          });
    }

    @Override
    public Optional<N> step() {
      return step.map(type::freeze);
    }

    public ViewSpec build(UiScope scope, SubjectContext<S> context) {
      scope.project(List.of(context.value()), () -> null);
      return context.input(
          key,
          label,
          help,
          type,
          lens,
          presentation,
          step.map(value -> new java.math.BigDecimal(value.toString())));
    }
  }

  public static final class Form<S> {
    private final UiRead<S> value, display;
    private final UiRead<SubjectPresentation> presentation;
    private final ViewSpec content;
    private final ValueType<S> type;

    private Form(
        UiRead<S> value,
        UiRead<S> display,
        UiRead<SubjectPresentation> presentation,
        ViewSpec content,
        ValueType<S> type) {
      this.value = value;
      this.display = display;
      this.presentation = presentation;
      this.content = content;
      this.type = type;
    }

    public UiRead<S> value() {
      return value;
    }

    public UiRead<S> displayValue() {
      return display;
    }

    /** Read-only gesture provenance; it grants no subject mutation or persistence authority. */
    public UiRead<SubjectPresentation> presentation() {
      return presentation;
    }

    public ValueType<S> type() {
      return type;
    }

    public ViewSpec content() {
      return content;
    }
  }

  public static <S> Form<S> of(
      UiScope parent, DocumentId id, ValueType<S> type, S initial, List<Control<S>> controls) {
    if (controls.isEmpty() || controls.size() > 16)
      throw new IllegalArgumentException("A subject needs one to sixteen declared controls");
    var keys = new HashSet<String>();
    for (var control : controls)
      if (!keys.add(control.key())) throw new IllegalArgumentException("Duplicate subject control");
    return compose(
        parent,
        id,
        type,
        initial,
        context ->
            Views.column(
                "subject-controls",
                controls.stream()
                    .map(control -> control.build(context.scope().child(), context))
                    .toList()));
  }

  public static <S> Form<S> of(
      UiScope parent,
      DocumentId id,
      ValueType<S> type,
      S initial,
      java.util.function.Consumer<SubjectBuilder<S>> author) {
    Objects.requireNonNull(author);
    return compose(
        parent,
        id,
        type,
        initial,
        context -> {
          var builder = new SubjectBuilder<>(context);
          author.accept(builder);
          return builder.finish();
        });
  }

  /** Author one custom composition under the same controlled complete subject and lifetime. */
  public static <S> Form<S> compose(
      UiScope parent,
      DocumentId id,
      ValueType<S> type,
      S initial,
      java.util.function.Function<SubjectContext<S>, ViewSpec> author) {
    Objects.requireNonNull(author);
    var scope = parent.child();
    try {
      var context = new SubjectContext<>(scope, id, type, initial);
      var content = Objects.requireNonNull(author.apply(context));
      context.seal();
      return new Form<>(
          context.value(), context.displayValue(), context.presentation(), content, type);
    } catch (RuntimeException | Error failed) {
      try {
        scope.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failed) failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  private static <V> UiReadKey<V> key(String name) {
    return new UiReadKey<>(
        DocumentId.parse("reform:subject_" + name),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        65536,
        value -> {
          if (value instanceof ChoiceListData list)
            return 128L
                + list.items().stream()
                    .mapToLong(item -> 64L + 2L * (item.key().length() + item.title().length()))
                    .sum();
          if (value instanceof Set<?> set)
            return 64L + set.stream().mapToLong(item -> 32L + 2L * item.toString().length()).sum();
          return 512L;
        });
  }

  private static UiActionResult refused(String message) {
    return new UiActionResult.Refused(
        new PolicyRefusal("preview.subject_unavailable", message).report(), Optional.empty());
  }

  private static void identity(String key) {
    if (!Objects.requireNonNull(key).matches("[a-z][a-z0-9._/-]{0,127}"))
      throw new IllegalArgumentException("Subject controls need stable bounded keys");
  }

  private SubjectForms() {}
}
