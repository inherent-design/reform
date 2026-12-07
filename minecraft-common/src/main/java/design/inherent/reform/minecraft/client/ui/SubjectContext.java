package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.*;

/**
 * Library-minted bindings into one complete subject, without a settings source or another draft.
 */
public final class SubjectContext<S> {
  private final UiScope scope;
  private final ValueType<S> type;
  private final ViewStateKey<S> capture;
  private final UiLocal<S> accepted;
  // A transient display projection has no accepted-value or persistence authority.
  private final UiLocal<Optional<S>> projection;
  private final UiRead<S> displayedAccepted, display;
  private final UiRead<Stamp> acceptedStamp;
  private final UiLocal<Long> presentationEpoch;
  private final UiRead<SubjectPresentation> presentation;
  private SubjectPresentation.Promotion promotion;
  private final Set<String> keys = new HashSet<>();
  private final Map<String, Part<?>> bindings = new HashMap<>();
  private int controls;
  private boolean sealed;
  private final UUID incarnation = UUID.randomUUID();
  private Projected<?> activeGesture;

  private record Stamp(UUID incarnation, long revision) {}

  SubjectContext(UiScope scope, DocumentId id, ValueType<S> type, S initial) {
    this.scope = Objects.requireNonNull(scope);
    this.type = Objects.requireNonNull(type);
    capture = new ViewStateKey<>(Objects.requireNonNull(id), type);
    accepted = scope.child().local(capture, initial);
    projection =
        scope
            .child()
            .local(
                new ViewStateKey<>(
                    DocumentId.parse("reform:subject_projection"),
                    ValueTypes.optional(
                        type,
                        design.inherent.reform.value.ValueShape.OptionalEncoding.SINGLETON_LIST)),
                Optional.empty());
    displayedAccepted =
        scope.derive(
            new ViewStateKey<>(DocumentId.parse("reform:subject_value"), type),
            List.of(accepted),
            in -> in.value(accepted));
    acceptedStamp =
        scope.derive(
            new UiReadKey<>(
                DocumentId.parse("reform:subject_stamp"),
                design.inherent.reform.value.SnapshotPolicy.immutable(),
                design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                128,
                ignored -> 64),
            List.of(accepted),
            ignored -> stamp());
    presentationEpoch =
        scope
            .child()
            .local(
                new ViewStateKey<>(
                    DocumentId.parse("reform:subject_epoch"),
                    ValueTypes.longInteger(0, Long.MAX_VALUE)),
                0L);
    presentation =
        scope.derive(
            new UiReadKey<>(
                DocumentId.parse("reform:subject_presentation"),
                design.inherent.reform.value.SnapshotPolicy.immutable(),
                design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                512,
                ignored -> 256),
            List.of(accepted, presentationEpoch),
            ignored -> currentPresentation());
    display =
        scope.derive(
            new ViewStateKey<>(DocumentId.parse("reform:subject_display"), type),
            List.of(accepted, projection),
            in -> in.value(projection).orElseGet(() -> in.value(accepted)));
  }

  public UiScope scope() {
    scope.requireCurrent();
    return scope;
  }

  public UiRead<S> value() {
    scope.requireCurrent();
    return displayedAccepted;
  }

  public UiRead<S> displayValue() {
    scope.requireCurrent();
    return display;
  }

  public UiRead<SubjectPresentation> presentation() {
    scope.requireCurrent();
    return presentation;
  }

  private SubjectPresentation currentPresentation() {
    return new SubjectPresentation(
        incarnation,
        accepted.snapshot().revision(),
        presentationEpoch.snapshot().value(),
        activeGesture == null ? Optional.empty() : Optional.of(activeGesture.control),
        Optional.ofNullable(promotion));
  }

  private void advancePresentation() {
    presentationEpoch.replace(Math.incrementExact(presentationEpoch.snapshot().value()));
  }

  ValueType<S> type() {
    return type;
  }

  void seal() {
    scope.requireCurrent();
    sealed = true;
  }

  public <V> UiBinding<V> binding(String key, ValueType<V> part, UiLens<S, V> lens) {
    scope.requireCurrent();
    var previous = bindings.get(key);
    if (previous != null) {
      if (previous.part != part || previous.lens != lens)
        throw new PolicyRefusal(
            "subject.binding_changed",
            "This subject key already identifies a different type or lens declaration.");
      return sameBinding(previous);
    }
    return part(key, part, lens).binding;
  }

  @SuppressWarnings("unchecked")
  private <V> UiBinding<V> sameBinding(Part<?> previous) {
    // Callers first verify the exact original type and lens identities of this private slot.
    return (UiBinding<V>) previous.binding;
  }

  private <V> Part<V> part(String key, ValueType<V> part, UiLens<S, V> lens) {
    authorKey(key);
    if (controls >= 16) {
      keys.remove(key);
      throw new IllegalArgumentException("A subject admits at most sixteen value controls");
    }
    UiScope child = null;
    try {
      child = scope.child();
      var target = new Part<>(child, part, lens);
      controls++;
      bindings.put(key, target);
      return target;
    } catch (RuntimeException | Error failed) {
      keys.remove(key);
      if (child != null) cleanup(child, failed);
      throw failed;
    }
  }

  /** One stamped gesture edits its selected part of the original complete local subject. */
  public <V> ScalarSliderParts<V> slider(
      String key,
      UiText label,
      UiText help,
      ValueType<V> type,
      UiLens<S, V> lens,
      UiRead<ScalarSliderParts.Tuning> tuning) {
    if (!(type.shape() instanceof design.inherent.reform.value.ValueShape.Scalar scalar)
        || scalar.numericDisplay().flatMap(display -> display.slider()).isEmpty())
      throw new IllegalArgumentException(
          "A subject slider needs the original declared numeric mapping");
    var target = part(key, type, lens);
    try {
      return slider(
          target,
          label,
          help,
          type,
          tuning,
          Optional.empty(),
          (design.inherent.reform.value.ValueShape.Scalar) type.shape());
    } catch (RuntimeException | Error failed) {
      keys.remove(key);
      bindings.remove(key);
      controls--;
      cleanup(target.lifetime, failed);
      throw failed;
    }
  }

  private <V> ScalarSliderParts<V> slider(
      Part<V> target,
      UiText label,
      UiText help,
      ValueType<V> type,
      UiRead<ScalarSliderParts.Tuning> tuning,
      Optional<UiRead<Boolean>> inputClean,
      design.inherent.reform.value.ValueShape.Scalar presentation) {
    var sourceKey =
        new UiReadKey<UiValueGesture.OwnedValue<Stamp, V>>(
            DocumentId.parse("reform:subject_owned_value"),
            new design.inherent.reform.value.SnapshotPolicy<>() {
              public UiValueGesture.OwnedValue<Stamp, V> freeze(
                  UiValueGesture.OwnedValue<Stamp, V> value,
                  design.inherent.reform.value.SnapshotContext context) {
                return new UiValueGesture.OwnedValue<>(
                    value.stamp(), type.freeze(value.value(), context));
              }

              public boolean equivalent(
                  UiValueGesture.OwnedValue<Stamp, V> a, UiValueGesture.OwnedValue<Stamp, V> b) {
                return a.stamp().equals(b.stamp()) && type.equivalent(a.value(), b.value());
              }
            },
            design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
            scope.limits().maximumStateBytes(),
            value -> 64L + target.partCapture.capture(value.value()).retainedBytes());
    var source =
        target.lifetime.derive(
            sourceKey,
            List.of(accepted),
            in ->
                new UiValueGesture.OwnedValue<>(
                    stamp(), target.lens.get().apply(in.value(accepted))));
    var command =
        new UiCommand<UiValueGesture.OwnerEdit<Stamp, V>>() {
          public List<UiRead<?>> dependencies() {
            return inputClean
                .<List<UiRead<?>>>map(clean -> List.of(displayedAccepted, target.read, clean))
                .orElseGet(() -> List.of(displayedAccepted, target.read));
          }

          public UiAvailability availability() {
            var ready = target.binding.changes().availability();
            if (!ready.available() || inputClean.isEmpty()) return ready;
            return inputClean.orElseThrow().snapshot().value()
                ? ready
                : UiAvailability.blocked(
                    "subject.input_pending",
                    "Accept or discard the exact input before using its slider.");
          }

          public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, V> edit) {
            target.lifetime.requireCurrent();
            var ready = availability();
            if (!ready.available())
              return new UiActionResult.Refused(ready.report(), Optional.empty());
            if (!stamp().equals(edit.stamp()))
              return refused(
                  "subject.stale", "The complete subject changed; start a new edit.", null);
            return target.binding.changes().invoke(edit.value());
          }
        };
    return ScalarSliderParts.owner(
        label,
        help,
        type,
        source,
        command,
        tuning,
        (attachment, gesture) -> new Projected<>(attachment, target, source, gesture),
        presentation);
  }

  <V> ViewSpec input(
      String key,
      UiText label,
      UiText help,
      ValueType<V> valueType,
      UiLens<S, V> lens,
      NumberControlMode mode) {
    return input(key, label, help, valueType, lens, mode, Optional.empty());
  }

  <V> ViewSpec input(
      String key,
      UiText label,
      UiText help,
      ValueType<V> valueType,
      UiLens<S, V> lens,
      NumberControlMode mode,
      Optional<java.math.BigDecimal> step) {
    if (!(valueType.shape() instanceof design.inherent.reform.value.ValueShape.Scalar shape)
        || shape.kind() == design.inherent.reform.value.ValueShape.ScalarKind.BOOLEAN
        || shape.kind() == design.inherent.reform.value.ValueShape.ScalarKind.CHOICE)
      throw new IllegalArgumentException("Use an original text or numeric scalar for exact input");
    if (mode == NumberControlMode.SLIDER_WITH_INPUT
        && shape.numericDisplay().flatMap(display -> display.slider()).isEmpty())
      throw new IllegalArgumentException("A subject slider needs the original declared mapping");
    var presentation = shape;
    if (step.isPresent()) {
      var mapping =
          shape
              .numericDisplay()
              .orElseGet(
                  () ->
                      new design.inherent.reform.presentation.NumericDisplay(
                          "value",
                          List.of(
                              new design.inherent.reform.presentation.NumericDisplay.Unit(
                                  "value", "value", java.math.BigDecimal.ONE)),
                          java.math.BigDecimal.ONE,
                          Optional.empty(),
                          design.inherent.reform.serialization.DecimalText.Limits.CONFIGURATION));
      var changed =
          new design.inherent.reform.presentation.NumericDisplay(
              mapping.canonicalUnit(),
              mapping.units(),
              step.orElseThrow(),
              mapping.referenceTicksPerSecond(),
              mapping.limits(),
              mapping.slider(),
              mapping.captions());
      presentation =
          new design.inherent.reform.value.ValueShape.Scalar(
              shape.kind(),
              shape.domain(),
              shape.maximumLength(),
              shape.choices(),
              Optional.of(changed),
              shape.choiceDisplay());
    }
    var target = part(key, valueType, lens);
    try {
      var raw =
          new SubjectInputs<>(
              target.lifetime,
              target.binding,
              valueType,
              presentation,
              () -> acceptedStamp.snapshot().value().toString(),
              acceptedStamp);
      var exact = Views.textInput("exact", raw.parts(label, help));
      var feedback =
          Views.text(
              "feedback", UiText.of(net.minecraft.network.chat.Component.empty()), raw.feedback());
      if (mode == NumberControlMode.INPUT) return Views.column(key, List.of(exact, feedback));
      var tuning =
          target.lifetime.derive(
              new UiReadKey<>(
                  DocumentId.parse("reform:subject_slider_tuning"),
                  design.inherent.reform.value.SnapshotPolicy.immutable(),
                  design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                  128,
                  ignored -> 64),
              List.of(),
              ignored -> ScalarSliderParts.Tuning.DEFAULT);
      var slider =
          Views.scalarSlider(
              "slider",
              slider(
                  target, label, help, valueType, tuning, Optional.of(raw.clean()), presentation));
      return Views.column(key, List.of(slider, exact, feedback));
    } catch (RuntimeException | Error failed) {
      keys.remove(key);
      bindings.remove(key);
      controls--;
      cleanup(target.lifetime, failed);
      throw failed;
    }
  }

  private Stamp stamp() {
    return new Stamp(incarnation, accepted.snapshot().revision());
  }

  private void clearProjection(Object expected) {
    if (expected != null && activeGesture != expected) return;
    boolean changed = activeGesture != null || promotion != null;
    activeGesture = null;
    promotion = null;
    if (scope.isOpen()) {
      projection.replace(Optional.empty());
      if (changed) advancePresentation();
    }
  }

  private final class Projected<V> implements UiValueGesture<V> {
    final Part<V> target;
    final UiRead<OwnedValue<Stamp, V>> source;
    final UiValueGesture<V> original;
    Stamp basis;
    final UUID control = UUID.randomUUID();

    Projected(
        UiScope attachment,
        Part<V> target,
        UiRead<OwnedValue<Stamp, V>> source,
        UiValueGesture<V> original) {
      this.target = target;
      this.source = source;
      this.original = original;
      attachment.onRetire(() -> clearProjection(this));
    }

    public UiRead<State<V>> state() {
      return original.state();
    }

    public Start begin(V initial) {
      if (activeGesture != null)
        return new Start(
            refused(
                "subject.gesture_busy",
                "Finish or cancel the current subject gesture first.",
                null),
            Optional.empty());
      final Stamp expected;
      try {
        expected =
            target.lifetime.project(List.of(source), () -> source.snapshot().value().stamp());
      } catch (PolicyRefusal unavailable) {
        return new Start(
            new UiActionResult.Refused(unavailable.report(), Optional.of(unavailable)),
            Optional.empty());
      }
      var started = original.begin(initial);
      if (started.capture().isEmpty()) return started;
      activeGesture = this;
      basis = expected;
      var result = project();
      if (result instanceof UiActionResult.Refused) {
        original.cancel(started.capture().orElseThrow());
        clearProjection(this);
        return new Start(result, Optional.empty());
      }
      return started;
    }

    public UiActionResult update(Capture capture, V value) {
      if (activeGesture != this)
        return refused("subject.stale", "This subject gesture is no longer current.", null);
      var result = original.update(capture, value);
      if (!(result instanceof UiActionResult.Applied)) {
        clearProjection(this);
        return result;
      }
      var projected = project();
      if (projected instanceof UiActionResult.Refused) {
        original.cancel(capture);
        clearProjection(this);
      }
      return projected;
    }

    private UiActionResult project() {
      try {
        var state = original.state();
        var next =
            target.lifetime.project(
                List.of(accepted, state),
                () -> {
                  if (!stamp().equals(basis))
                    throw new PolicyRefusal(
                        "subject.stale", "The complete subject changed; start a new edit.");
                  var value = state.snapshot().value();
                  if (value.phase() != Phase.ACTIVE || value.proposal().isEmpty())
                    throw new PolicyRefusal(
                        "subject.gesture_inactive", "This subject gesture has no active proposal.");
                  return target.replace(
                      accepted.snapshot().value(), value.proposal().orElseThrow());
                });
        var previous = projection.snapshot().value();
        if (previous.isEmpty() || !type.equivalent(previous.orElseThrow(), next)) {
          projection.replace(Optional.of(next));
          advancePresentation();
        }
        return new UiActionResult.Applied();
      } catch (PolicyRefusal refused) {
        return new UiActionResult.Refused(refused.report(), Optional.of(refused));
      } catch (RuntimeException failed) {
        return refused(
            "subject.projection_refused",
            "The complete subject proposal could not be retained.",
            failed);
      }
    }

    public UiActionResult commit(Capture capture) {
      if (activeGesture != this)
        return refused("subject.stale", "This subject gesture is no longer current.", null);
      var before = currentPresentation();
      var proposed = projection.snapshot().value();
      try {
        var result = original.commit(capture);
        if (result instanceof UiActionResult.Applied
            && proposed.isPresent()
            && type.equivalent(accepted.snapshot().value(), proposed.orElseThrow())) {
          // The original synchronous owner command has confirmed this exact submission.
          // A later unrelated accepted edit clears this bounded receipt.
          clearProjection(this);
          promotion =
              new SubjectPresentation.Promotion(
                  before.acceptedRevision(),
                  before.epoch(),
                  control,
                  accepted.snapshot().revision());
          advancePresentation();
        }
        return result;
      } finally {
        clearProjection(this);
      }
    }

    public UiActionResult cancel(Capture capture) {
      try {
        return original.cancel(capture);
      } finally {
        clearProjection(this);
      }
    }

    public void close() {
      try {
        original.close();
      } finally {
        clearProjection(this);
      }
    }
  }

  private static UiActionResult.Refused refused(String code, String message, Throwable cause) {
    return new UiActionResult.Refused(
        new PolicyRefusal(code, message).report(), Optional.ofNullable(cause));
  }

  public <V> UiRead<Boolean> equalTo(String key, ValueType<V> part, UiLens<S, V> lens, V expected) {
    authorKey(key);
    UiScope child = null;
    try {
      child = scope.child();
      Objects.requireNonNull(lens);
      var partCapture = new ViewStateKey<>(DocumentId.parse("reform:subject_expected"), part);
      var frozen = partCapture.capture(expected).value();
      return child.derive(
          new ViewStateKey<>(DocumentId.parse("reform:subject_condition"), ValueTypes.bool()),
          List.of(accepted),
          in ->
              part.equivalent(
                  partCapture.capture(lens.get().apply(in.value(accepted))).value(), frozen));
    } catch (RuntimeException | Error failed) {
      keys.remove(key);
      if (child != null) cleanup(child, failed);
      throw failed;
    }
  }

  private void authorKey(String key) {
    scope.requireCurrent();
    if (sealed)
      throw new PolicyRefusal(
          "subject.sealed", "This subject declaration has already been sealed.");
    if (!Objects.requireNonNull(key).matches("[a-z][a-z0-9._/-]{0,127}") || !keys.add(key))
      throw new IllegalArgumentException("Subject slots need unique bounded identities");
  }

  private final class Part<V> {
    final UiScope lifetime;
    final ValueType<V> part;
    final UiLens<S, V> lens;
    final ViewStateKey<V> partCapture;
    final UiRead<V> read;
    final UiBinding<V> binding;

    Part(UiScope lifetime, ValueType<V> part, UiLens<S, V> lens) {
      this.lifetime = lifetime;
      this.part = Objects.requireNonNull(part);
      this.lens = Objects.requireNonNull(lens);
      partCapture = new ViewStateKey<>(DocumentId.parse("reform:subject_part"), part);
      read =
          lifetime.derive(
              partCapture, List.of(accepted), in -> lens.get().apply(in.value(accepted)));
      // Fail construction on an unavailable/incompatible initial lens, not during native paint.
      lifetime.project(List.of(read), () -> read.snapshot().value());
      var changes =
          new UiCommand<V>() {
            public List<UiRead<?>> dependencies() {
              return List.of(displayedAccepted, read);
            }

            public UiAvailability availability() {
              try {
                lifetime.requireCurrent();
                return UiAvailability.READY;
              } catch (PolicyRefusal refused) {
                return new UiAvailability(false, refused.report());
              }
            }

            public UiActionResult invoke(V value) {
              try {
                lifetime.requireCurrent();
                var replacement =
                    lifetime.project(
                        List.of(accepted), () -> replace(accepted.snapshot().value(), value));
                long previous = accepted.snapshot().revision();
                accepted.replace(replacement);
                if (accepted.snapshot().revision() != previous) clearProjection(null);
                return new UiActionResult.Applied();
              } catch (PolicyRefusal refused) {
                return new UiActionResult.Refused(refused.report(), Optional.of(refused));
              } catch (RuntimeException invalid) {
                return new UiActionResult.Refused(
                    new PolicyRefusal(
                            "subject.edit_refused",
                            "This subject edit could not be admitted; inspect its lens and value.")
                        .report(),
                    Optional.of(invalid));
              }
            }
          };
      binding =
          new UiBinding<>() {
            public UiRead<V> value() {
              return read;
            }

            public UiCommand<V> changes() {
              return changes;
            }
          };
    }

    S replace(S before, V input) {
      var previous = partCapture.capture(lens.get().apply(type.freeze(before))).value();
      var value = partCapture.capture(input).value();
      var next = capture.capture(lens.replace().apply(type.freeze(before), value)).value();
      if (!part.equivalent(partCapture.capture(lens.get().apply(type.freeze(next))).value(), value))
        throw new PolicyRefusal(
            "subject.lens_roundtrip", "The subject lens did not retain the requested value.");
      var restored = capture.capture(lens.replace().apply(type.freeze(next), previous)).value();
      if (!type.equivalent(before, restored))
        throw new PolicyRefusal(
            "subject.lens_roundtrip",
            "The subject lens did not preserve the original complete subject.");
      return next;
    }
  }

  private static void cleanup(UiScope scope, Throwable original) {
    try {
      scope.close();
    } catch (RuntimeException | Error failed) {
      if (failed != original) original.addSuppressed(failed);
    }
  }
}
