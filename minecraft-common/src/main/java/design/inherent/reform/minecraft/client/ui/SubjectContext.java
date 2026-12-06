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
  private final Set<String> keys = new HashSet<>();
  private int controls;
  private boolean sealed;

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

  ValueType<S> type() {
    return type;
  }

  void seal() {
    scope.requireCurrent();
    sealed = true;
  }

  public <V> UiBinding<V> binding(String key, ValueType<V> part, UiLens<S, V> lens) {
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
      return target.binding;
    } catch (RuntimeException | Error failed) {
      keys.remove(key);
      if (child != null) cleanup(child, failed);
      throw failed;
    }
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
              return List.of(accepted, read);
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
                accepted.replace(replacement);
                projection.replace(Optional.empty());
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
