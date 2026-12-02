package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiAvailability;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiTextBuffer;
import java.util.Objects;
import java.util.Optional;

/**
 * Controlled single-line raw text, independent of settings and search. Changes synchronously accept
 * or refuse UI-local text/selection; only submit may request an original domain edit. The command
 * checks the displayed stamp. Read-only text remains selectable; editing is separate from READ.
 */
public record TextInputParts<S>(
    UiText label,
    UiText help,
    UiRead<UiTextBuffer.State<S>> value,
    UiCommand<UiTextBuffer.Change<S>> changes,
    UiRead<UiAvailability> editing,
    UiCommand<Void> submit,
    Optional<UiCommand<Void>> discard,
    Runnable interrupted,
    int maximumCharacters) {
  public TextInputParts {
    Objects.requireNonNull(label);
    Objects.requireNonNull(help);
    Objects.requireNonNull(value);
    Objects.requireNonNull(changes);
    Objects.requireNonNull(editing);
    Objects.requireNonNull(submit);
    Objects.requireNonNull(discard);
    Objects.requireNonNull(interrupted);
    if (maximumCharacters < 1 || maximumCharacters > 4096)
      throw new IllegalArgumentException("Invalid single-line text allowance");
  }
}
