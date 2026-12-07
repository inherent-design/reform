package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import java.util.*;

/** A finite horizontal choice over one original accepted read and guarded change command. */
public record SegmentedChoiceParts<V>(
    UiText label,
    UiText help,
    ValueType<V> type,
    UiBinding<V> binding,
    List<ControlChoice<V>> choices) {
  public SegmentedChoiceParts {
    Objects.requireNonNull(label);
    Objects.requireNonNull(help);
    Objects.requireNonNull(type);
    Objects.requireNonNull(binding);
    if (choices.size() < 2 || choices.size() > 8)
      throw new IllegalArgumentException("A segmented choice needs two to eight choices");
    var capture = new ViewStateKey<>(DocumentId.parse("reform:segmented_choice"), type);
    var captured = new ArrayList<ControlChoice<V>>();
    for (var choice : choices) {
      var value = capture.capture(choice.value()).value();
      if (captured.stream()
          .anyMatch(c -> c.key().equals(choice.key()) || type.equivalent(c.value(), value)))
        throw new IllegalArgumentException("Segmented choices need unique keys and values");
      captured.add(new ControlChoice<>(choice.key(), choice.label(), value));
    }
    choices = List.copyOf(captured);
  }

  @Override
  public List<ControlChoice<V>> choices() {
    return choices.stream()
        .map(c -> new ControlChoice<>(c.key(), c.label(), type.freeze(c.value())))
        .toList();
  }

  /** Declared reads for the original mount's pure projection and authority fence. */
  public List<UiRead<?>> dependencies() {
    var result = new ArrayList<UiRead<?>>();
    result.add(binding.value());
    result.addAll(binding.changes().dependencies());
    for (var choice : choices) result.addAll(choice.label().dependencies());
    return result.stream().distinct().toList();
  }

  /** Pure host projection; an unrepresented accepted value remains unselected. */
  public Optional<String> selected() {
    var current = binding.value().snapshot().value();
    return choices.stream()
        .filter(c -> type.equivalent(current, c.value()))
        .map(ControlChoice::key)
        .findFirst();
  }

  /** Pure host projection; choice titles resolve in the current language. */
  public ChoiceListData data() {
    return new ChoiceListData(
        "segmented",
        choices.stream()
            .map(c -> new ChoiceListData.Item(c.key(), c.label().resolve().getString(), "", true))
            .toList(),
        OptionalLong.of(choices.size()));
  }

  /** Map a declared key to the original command; no optimistic accepted value is retained. */
  public UiCommand<String> changes() {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return SegmentedChoiceParts.this.dependencies();
      }

      public UiAvailability availability() {
        return binding.changes().availability();
      }

      public UiActionResult invoke(String key) {
        var choice = choices.stream().filter(c -> c.key().equals(key)).findFirst();
        if (choice.isEmpty())
          return new UiActionResult.Refused(
              new PolicyRefusal("ui.segment_unavailable", "This choice is unavailable.").report(),
              Optional.empty());
        var available = availability();
        if (!available.available())
          return new UiActionResult.Refused(available.report(), Optional.empty());
        return binding.changes().invoke(type.freeze(choice.orElseThrow().value()));
      }
    };
  }
}
