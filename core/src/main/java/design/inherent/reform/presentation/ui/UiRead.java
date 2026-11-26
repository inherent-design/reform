package design.inherent.reform.presentation.ui;

import java.util.Optional;

/** An owner-thread read of a cached presentation observation, never a source or effect callback. */
public interface UiRead<T> {
  UiObservation<T> snapshot();

  /**
   * Cached failure of presentation evaluation, distinct from an unavailable service or a failed
   * operation represented by the value. Reading this metadata has the same lifetime and declared
   * dependency requirements as reading the snapshot. It never evaluates or retries work.
   */
  default Optional<UiEvaluationFailure> evaluationFailure() {
    return Optional.empty();
  }
}
