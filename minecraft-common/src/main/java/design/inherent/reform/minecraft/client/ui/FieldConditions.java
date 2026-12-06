package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.*;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import net.minecraft.network.chat.Component;

/** Conditions never validate a forced-complete document or replace unavailable input with false. */
public final class FieldConditions {
  private FieldConditions() {}

  private record Decision(boolean available, boolean matches, String explanation) {}

  public static <T, V> FieldCondition<T> equalTo(FieldRef<T, V> field, V expected) {
    Objects.requireNonNull(field);
    var captured =
        new ViewStateKey<>(DocumentId.parse("reform:condition_expected"), field.type())
            .capture(expected);
    return new FieldCondition<>(
        field.schema(),
        (scope, actions) ->
            evaluate(
                scope,
                field,
                captured.value(),
                FieldBinding.bind(scope, actions, field.path(), field.type()).state()),
        (scope, editor) ->
            evaluate(scope, field, captured.value(), editor.field(scope, field).state()));
  }

  private static <T, V> FieldCondition.Evaluation evaluate(
      UiScope scope, FieldRef<T, V> field, V expected, UiRead<FieldState<V>> source) {
    var decision =
        scope.derive(
            new UiReadKey<>(
                DocumentId.parse("reform:field_condition"),
                SnapshotPolicy.immutable(),
                SnapshotContext.Limits.CONFIGURATION,
                8192,
                value -> 32L + value.explanation().length() * 2L),
            List.of(source),
            inputs -> {
              var state = inputs.value(source);
              if (!state.active()
                  || state.value().isEmpty()
                  || !state.validation().valid()
                  || state
                      .input()
                      .filter(input -> !input.accepted() || input.pending())
                      .isPresent())
                return new Decision(
                    false, false, "This condition needs a complete, available field value.");
              return new Decision(
                  true, field.type().equivalent(state.value().orElseThrow(), expected), "");
            });
    var available =
        scope.derive(
            new ViewStateKey<>(DocumentId.parse("reform:condition_available"), ValueTypes.bool()),
            List.of(decision),
            in -> in.value(decision).available());
    var matches =
        scope.derive(
            new ViewStateKey<>(DocumentId.parse("reform:condition_matches"), ValueTypes.bool()),
            List.of(decision),
            in -> {
              var current = in.value(decision);
              if (!current.available())
                throw new design.inherent.reform.owner.PolicyRefusal(
                    "condition.unavailable", current.explanation());
              return current.matches();
            });
    var feedback =
        scope.derive(
            new UiReadKey<Component>(
                DocumentId.parse("reform:condition_feedback"),
                new SnapshotPolicy<>() {
                  public Component freeze(Component value, SnapshotContext context) {
                    return value.copy();
                  }

                  public boolean equivalent(Component a, Component b) {
                    return a.equals(b);
                  }
                },
                SnapshotContext.Limits.CONFIGURATION,
                8192,
                value -> value.getString().length() * 2L),
            List.of(decision),
            in ->
                in.value(decision).available()
                    ? Component.empty()
                    : Component.translatableWithFallback(
                        "reform.condition.unavailable", in.value(decision).explanation()));
    return new FieldCondition.Evaluation(available, matches, feedback);
  }
}
