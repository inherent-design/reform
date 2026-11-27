package design.inherent.reform.presentation.ui;

import java.util.Objects;

/** One declared, read-only projection and the exact admission of its value or original failure. */
public sealed interface UiProjectionAttempt<T> {
  UiDisclosure disclosure();

  record Value<T>(T value, UiDisclosure disclosure) implements UiProjectionAttempt<T> {
    public Value {
      Objects.requireNonNull(disclosure);
    }

    @Override
    public T value() {
      disclosure
          .refusal()
          .ifPresent(
              failed -> {
                throw failed;
              });
      return value;
    }

    @Override
    public String toString() {
      return "UiProjectionAttempt.Value[admitted=" + disclosure.allowed() + "]";
    }
  }

  record Failed<T>(RuntimeException cause, UiDisclosure disclosure)
      implements UiProjectionAttempt<T> {
    public Failed {
      Objects.requireNonNull(cause);
      Objects.requireNonNull(disclosure);
    }

    @Override
    public RuntimeException cause() {
      disclosure
          .refusal()
          .ifPresent(
              failed -> {
                throw failed;
              });
      return cause;
    }

    @Override
    public String toString() {
      return "UiProjectionAttempt.Failed[admitted=" + disclosure.allowed() + "]";
    }
  }
}
