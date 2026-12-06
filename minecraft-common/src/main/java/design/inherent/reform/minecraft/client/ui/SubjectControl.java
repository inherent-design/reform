package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiRead;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.network.chat.Component;

/** One library-minted staged slot. Its fluent methods configure that slot until authoring ends. */
public sealed class SubjectControl<S, V> permits SubjectNumber {
  final SubjectBuilder.Authoring<S> authoring;
  private final BiFunction<UiText, UiText, SubjectForms.Control<S>> factory;
  private UiText label, help = UiText.of(Component.empty());
  private final List<UiRead<Boolean>> enabled = new ArrayList<>();

  SubjectControl(
      SubjectBuilder.Authoring<S> authoring,
      String key,
      BiFunction<UiText, UiText, SubjectForms.Control<S>> factory) {
    this.authoring = authoring;
    this.label = UiText.of(Component.literal(key));
    this.factory = Objects.requireNonNull(factory);
  }

  public SubjectControl<S, V> label(UiText value) {
    authoring.requireOpen();
    label = Objects.requireNonNull(value);
    return this;
  }

  public SubjectControl<S, V> help(UiText value) {
    authoring.requireOpen();
    help = Objects.requireNonNull(value);
    return this;
  }

  public SubjectControl<S, V> enabledWhen(UiRead<Boolean> condition) {
    authoring.requireOpen();
    authoring.read(condition);
    if (enabled.size() >= 16)
      throw new IllegalArgumentException("A control admits at most sixteen enabled conditions");
    enabled.add(condition);
    return this;
  }

  final UiText label() {
    return label;
  }

  final UiText help() {
    return help;
  }

  SubjectForms.Control<S> control() {
    return factory.apply(label, help);
  }

  final ViewSpec snapshot() {
    var content = control().build(authoring.context.scope().child(), authoring.context);
    for (int i = enabled.size() - 1; i >= 0; i--)
      content = Views.enabled("enabled-" + i, enabled.get(i), content);
    return content;
  }
}
