package design.inherent.reform.minecraft.client.ui;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.NumericInput;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** A finite numeric alternative over the original scalar domain, not another document draft. */
public final class ScalarSliderParts<V> {
  /** Bounded, reportable interaction choices; none changes the declared numeric step or domain. */
  public record Tuning(double dragGain, double fineGain, int dragThreshold, int wheelQuietMillis) {
    public static final Tuning DEFAULT = new Tuning(1, .1, 3, 250);

    public Tuning {
      if (!Double.isFinite(dragGain)
          || dragGain < .1
          || dragGain > 4
          || !Double.isFinite(fineGain)
          || fineGain < .01
          || fineGain > 1
          || dragThreshold < 0
          || dragThreshold > 12
          || wheelQuietMillis < 100
          || wheelQuietMillis > 750)
        throw new IllegalArgumentException("Slider interaction choices exceed their finite bounds");
    }
  }

  public record Presentation(
      double position,
      String value,
      String canonical,
      String unitId,
      Optional<design.inherent.reform.presentation.NumericDisplay.Unit> unit,
      Optional<design.inherent.reform.presentation.NumericDisplay.Caption> caption,
      UiAvailability availability,
      UiValueGesture.Phase phase) {}

  private record Source<V>(DraftNode draft, Optional<V> value, UiAvailability availability) {}

  private final UiText label, help;
  private final UiRead<Tuning> tuning;
  private final Function<UiScope, Control<V>> attach;

  private ScalarSliderParts(
      UiText label,
      UiText help,
      ValueType<V> type,
      UiRead<Tuning> tuning,
      Function<UiScope, Control<V>> attach) {
    this.label = Objects.requireNonNull(label);
    this.help = Objects.requireNonNull(help);
    Objects.requireNonNull(type);
    this.tuning = Objects.requireNonNull(tuning);
    this.attach = attach;
    if (!(type.shape() instanceof ValueShape.Scalar scalar)
        || scalar.numericDisplay().flatMap(display -> display.slider()).isEmpty())
      throw new IllegalArgumentException(
          "A numeric slider needs the original declared slider policy");
  }

  public static <V> ScalarSliderParts<V> field(
      UiText label, UiText help, FieldBinding<?, V> field, UiRead<Tuning> tuning) {
    return field(
        label,
        help,
        field,
        tuning,
        ((ValueShape.Scalar) field.identity().type().shape()).numericDisplay().orElseThrow());
  }

  /** Interaction-only mapping over the same exact field domain and original gesture owner. */
  public static <V> ScalarSliderParts<V> field(
      UiText label,
      UiText help,
      FieldBinding<?, V> field,
      UiRead<Tuning> tuning,
      design.inherent.reform.presentation.NumericDisplay display) {
    Objects.requireNonNull(field);
    var type = field.identity().type();
    var scalar = (ValueShape.Scalar) type.shape();
    var original = scalar.numericDisplay().orElseThrow();
    if (!original.canonicalUnit().equals(display.canonicalUnit())
        || !original.units().equals(display.units())
        || !original.referenceTicksPerSecond().equals(display.referenceTicksPerSecond())
        || !original.captions().equals(display.captions())
        || !original.limits().equals(display.limits())
        || !original.slider().equals(display.slider()))
      throw new IllegalArgumentException(
          "Change interaction step without replacing the original numeric meaning");
    var presentation =
        new ValueShape.Scalar(
            scalar.kind(),
            scalar.domain(),
            scalar.maximumLength(),
            scalar.choices(),
            Optional.of(display),
            scalar.choiceDisplay());
    if (display.slider().isEmpty())
      throw new IllegalArgumentException("A slider mapping is required");
    return new ScalarSliderParts<>(
        label,
        help,
        type,
        tuning,
        scope ->
            new Control<>(
                scope,
                type,
                List.of(field.state()),
                () -> {
                  var state = field.state().snapshot().value();
                  var available = state.editing();
                  if (state
                      .input()
                      .filter(input -> !input.accepted() || input.pending())
                      .isPresent())
                    available =
                        UiAvailability.blocked(
                            "gesture.input_pending", "Wait for the current input.");
                  return new Source<>(state.draft(), state.value(), available);
                },
                field.gesture(scope),
                presentation));
  }

  /**
   * Independently usable caller-local control; requires no document, owner registration, or file.
   */
  public static <V> ScalarSliderParts<V> local(
      UiText label, UiText help, ValueType<V> type, UiLocal<V> value, UiRead<Tuning> tuning) {
    Objects.requireNonNull(value);
    return new ScalarSliderParts<>(
        label,
        help,
        type,
        tuning,
        scope ->
            new Control<>(
                scope,
                type,
                value,
                () -> {
                  var current = value.snapshot().value();
                  return new Source<>(
                      scalar(type, current), Optional.of(current), UiAvailability.READY);
                },
                UiGestures.local(scope, value, type)));
  }

  /** Native numeric interaction through the original non-settings owner and its guarded command. */
  public static <S, V> ScalarSliderParts<V> owner(
      UiText label,
      UiText help,
      ValueType<V> type,
      UiRead<UiValueGesture.OwnedValue<S, V>> source,
      UiCommand<UiValueGesture.OwnerEdit<S, V>> command,
      UiRead<Tuning> tuning) {
    return owner(label, help, type, source, command, tuning, (scope, gesture) -> gesture);
  }

  static <S, V> ScalarSliderParts<V> owner(
      UiText label,
      UiText help,
      ValueType<V> type,
      UiRead<UiValueGesture.OwnedValue<S, V>> source,
      UiCommand<UiValueGesture.OwnerEdit<S, V>> command,
      UiRead<Tuning> tuning,
      java.util.function.BiFunction<UiScope, UiValueGesture<V>, UiValueGesture<V>> decorate) {
    return owner(
        label, help, type, source, command, tuning, decorate, (ValueShape.Scalar) type.shape());
  }

  static <S, V> ScalarSliderParts<V> owner(
      UiText label,
      UiText help,
      ValueType<V> type,
      UiRead<UiValueGesture.OwnedValue<S, V>> source,
      UiCommand<UiValueGesture.OwnerEdit<S, V>> command,
      UiRead<Tuning> tuning,
      java.util.function.BiFunction<UiScope, UiValueGesture<V>, UiValueGesture<V>> decorate,
      ValueShape.Scalar presentation) {
    Objects.requireNonNull(source);
    Objects.requireNonNull(command);
    Objects.requireNonNull(decorate);
    return new ScalarSliderParts<>(
        label,
        help,
        type,
        tuning,
        scope -> {
          var declared = command.dependencies();
          if (declared.size() >= scope.limits().maximumDependencies())
            throw new PolicyRefusal(
                "gesture.dependency_budget",
                "This control exceeds its declared presentation dependency allowance.");
          var dependencies = List.copyOf(declared);
          // Freeze one declaration for both adapters, while invoking the actual original service.
          var bound =
              new UiCommand<UiValueGesture.OwnerEdit<S, V>>() {
                public List<UiRead<?>> dependencies() {
                  return dependencies;
                }

                public UiAvailability availability() {
                  return command.availability();
                }

                public UiActionResult invoke(UiValueGesture.OwnerEdit<S, V> input) {
                  return command.invoke(input);
                }
              };
          var inputs =
              java.util.stream.Stream.concat(
                      java.util.stream.Stream.<UiRead<?>>of(source),
                      dependencies.stream().filter(read -> read != source))
                  .toList();
          return new Control<>(
              scope,
              type,
              inputs,
              () -> {
                var current = source.snapshot().value().value();
                return new Source<>(
                    scalar(type, current), Optional.of(current), bound.availability());
              },
              decorate.apply(scope, UiGestures.owner(scope, source, type, bound)),
              presentation);
        });
  }

  public UiText label() {
    return label;
  }

  public UiText help() {
    return help;
  }

  public UiRead<Tuning> tuning() {
    return tuning;
  }

  /** Native hosts attach under the actual live leaf scope, never the retained document root. */
  public Control<V> attach(UiScope attachment) {
    return attach.apply(attachment);
  }

  private static <V> DraftNode.Scalar scalar(ValueType<V> type, V value) {
    var encoded = type.codec().encodeStart(JsonOps.INSTANCE, type.freeze(value)).getOrThrow();
    if (!encoded.isJsonPrimitive() || !encoded.getAsJsonPrimitive().isNumber())
      throw new PolicyRefusal("gesture.numeric_required", "Use the original numeric scalar type.");
    return new DraftNode.Scalar(encoded.getAsString());
  }

  /** Scoped interaction model. Every deferred callback retains the Capture returned by Begin. */
  public static final class Control<V> {
    private final UiScope scope;
    private final ValueType<V> type;
    private final ValueShape.Scalar shape;
    private final List<UiRead<?>> sources;
    private final java.util.function.Supplier<Source<V>> current;
    private final UiValueGesture<V> gesture;
    private final UiRead<Presentation> presented;

    private Control(
        UiScope scope,
        ValueType<V> type,
        UiRead<?> source,
        java.util.function.Supplier<Source<V>> current,
        UiValueGesture<V> gesture) {
      this(scope, type, List.of(source), current, gesture);
    }

    private Control(
        UiScope scope,
        ValueType<V> type,
        List<UiRead<?>> sources,
        java.util.function.Supplier<Source<V>> current,
        UiValueGesture<V> gesture) {
      this(scope, type, sources, current, gesture, (ValueShape.Scalar) type.shape());
    }

    private Control(
        UiScope scope,
        ValueType<V> type,
        List<UiRead<?>> sources,
        java.util.function.Supplier<Source<V>> current,
        UiValueGesture<V> gesture,
        ValueShape.Scalar shape) {
      this.shape = shape;
      this.scope = scope;
      this.type = type;
      this.sources = List.copyOf(sources);
      this.current = current;
      this.gesture = gesture;
      try {
        presented =
            scope.derive(
                new UiReadKey<>(
                    design.inherent.reform.definition.DocumentId.parse(
                        "reform:numeric_slider_presentation"),
                    design.inherent.reform.value.SnapshotPolicy.immutable(),
                    design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                    Math.min(16384, scope.limits().maximumStateBytes()),
                    Control::weight),
                java.util.stream.Stream.concat(
                        this.sources.stream(), java.util.stream.Stream.of(gesture.state()))
                    .toList(),
                ignored -> projectPresentation());
      } catch (RuntimeException | Error failed) {
        try {
          gesture.close();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
        throw failed;
      }
    }

    public List<UiRead<?>> dependencies() {
      return java.util.stream.Stream.concat(
              sources.stream(), java.util.stream.Stream.of(gesture.state(), presented))
          .toList();
    }

    public Presentation presentation() {
      return presented.snapshot().value();
    }

    /** Display-only selection through this same type's exact mapping; no proposal or owner edit. */
    public Presentation presentation(String displayUnit) {
      var current = presentation();
      if (current.unitId().equals(displayUnit) || !current.availability().available())
        return current;
      try {
        var selected =
            NumericInput.open(shape, new DraftNode.Scalar(current.canonical())).select(displayUnit);
        if (!selected.accepted())
          return unavailable(
              current, UiAvailability.blocked("gesture.unit_unavailable", selected.reason()));
        return view(selected.input(), current.availability(), current.phase());
      } catch (IllegalArgumentException missing) {
        return unavailable(
            current,
            UiAvailability.blocked(
                "gesture.unit_unavailable",
                "The display unit is unavailable. Choose an original declared unit."));
      }
    }

    private static Presentation unavailable(Presentation current, UiAvailability unavailable) {
      return new Presentation(
          current.position(),
          current.value(),
          current.canonical(),
          current.unitId(),
          current.unit(),
          current.caption(),
          unavailable,
          current.phase());
    }

    private static Presentation view(
        NumericInput input, UiAvailability available, UiValueGesture.Phase phase) {
      var unit =
          input.display().units().stream()
              .filter(value -> value.id().equals(input.unit()))
              .findFirst();
      return new Presentation(
          input.position().orElse(0),
          input.text(),
          input.expected().raw(),
          input.unit(),
          unit,
          input.caption(),
          available,
          phase);
    }

    private Presentation projectPresentation() {
      var state = current.get();
      var interaction = gesture.state().snapshot().value();
      var draft =
          interaction.proposal().<DraftNode>map(value -> scalar(type, value)).orElse(state.draft());
      // The original field owns invalid raw text. Do not duplicate it into this bounded,
      // alternative numeric presentation or invent a usable numeric position for it.
      if ((interaction.proposal().isEmpty() && state.value().isEmpty())
          || !(draft instanceof DraftNode.Scalar scalar))
        return new Presentation(
            0,
            "",
            "",
            "",
            Optional.empty(),
            Optional.empty(),
            UiAvailability.blocked(
                "gesture.value_invalid", "Repair the exact numeric input first."),
            interaction.phase());
      var input = NumericInput.open(shape, scalar);
      var available = state.availability();
      if (state.value().isEmpty() || input.position().isEmpty())
        available =
            UiAvailability.blocked(
                "gesture.value_invalid", "Repair the exact numeric input first.");
      if (interaction.phase() == UiValueGesture.Phase.SUBMITTING)
        available =
            UiAvailability.blocked(
                "gesture.commit_requested",
                "Check the current edit outcome before starting another gesture.");

      return view(input, available, interaction.phase());
    }

    private static long weight(Presentation presentation) {
      long bytes =
          256L
              + 2L * presentation.value().length()
              + 2L * presentation.canonical().length()
              + 2L * presentation.unitId().length();
      if (presentation.unit().isPresent()) {
        var unit = presentation.unit().orElseThrow();
        bytes +=
            64L
                + 2L * unit.id().length()
                + 2L * unit.translationKey().length()
                + 2L * unit.fallback().length()
                + 2L * unit.canonicalPerUnit().toString().length();
      }
      if (presentation.caption().isPresent()) {
        var caption = presentation.caption().orElseThrow();
        bytes +=
            64L
                + 2L * caption.translationKey().length()
                + 2L * caption.fallback().length()
                + 2L * caption.value().toString().length();
      }
      for (var issue : presentation.availability().report().issues()) {
        bytes +=
            128L
                + 2L * issue.code().length()
                + 2L * issue.fallback().length()
                + 2L * issue.path().toString().length();
        for (var path : issue.related()) bytes += 2L * path.toString().length();
        for (var entry : issue.arguments().entrySet())
          bytes += 2L * entry.getKey().length() + 2L * entry.getValue().length();
      }
      return bytes;
    }

    public UiValueGesture.Start begin() {
      var initial =
          scope.project(
              sources,
              () -> {
                var state = current.get();
                if (!state.availability().available())
                  throw new PolicyRefusal(state.availability().report());
                return state
                    .value()
                    .orElseThrow(
                        () ->
                            new PolicyRefusal(
                                "gesture.value_invalid", "Repair the exact numeric input first."));
              });
      return gesture.begin(initial);
    }

    public UiActionResult slide(UiValueGesture.Capture capture, double position) {
      return propose(capture, input -> input.slide(position));
    }

    public UiActionResult step(UiValueGesture.Capture capture, int direction) {
      return propose(capture, input -> input.step(direction));
    }

    private UiActionResult propose(
        UiValueGesture.Capture capture, Function<NumericInput, NumericInput.Change> mapping) {
      var proposed =
          scope.project(
              dependencies(),
              () -> {
                var state = gesture.state().snapshot().value();
                if (state.phase() != UiValueGesture.Phase.ACTIVE
                    || !state.capture().equals(Optional.of(capture)))
                  throw new PolicyRefusal(
                      "gesture.stale_capture", "This gesture is no longer current.");
                var input = NumericInput.open(shape, scalar(type, state.proposal().orElseThrow()));
                var change = mapping.apply(input);
                if (!change.accepted())
                  throw new PolicyRefusal("gesture.numeric_mapping", change.reason());
                var raw = change.input().expected().raw();
                return type.codec()
                    .parse(JsonOps.INSTANCE, new JsonPrimitive(new BigDecimal(raw)))
                    .getOrThrow();
              });
      return gesture.update(capture, proposed);
    }

    public UiActionResult commit(UiValueGesture.Capture capture) {
      return gesture.commit(capture);
    }

    public UiActionResult cancel(UiValueGesture.Capture capture) {
      return gesture.cancel(capture);
    }
  }
}
