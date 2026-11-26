package design.inherent.reform.presentation.ui;

import java.util.Optional;

/** An owner-thread read of a cached presentation observation, never a source or effect callback. */
public interface UiRead<T> {
  UiObservation<T> snapshot();

  /**
   * Authority captured for the current cached publication, including failure reports/causes. Hosts
   * retain this exact lease with projected content; they never call an observation getter again
   * from drawing or narration. Local, nonprivate data needs no additional authority.
   * Capture/replacement belongs to update.
   */
  default UiDisclosure disclosure() {
    return UiDisclosure.OPEN;
  }

  /**
   * Cached failure of presentation evaluation, distinct from an unavailable service or a failed
   * operation represented by the value. Reading this metadata has the same lifetime and declared
   * dependency requirements as reading the snapshot. A denied disclosure withholds this metadata.
   * It never evaluates or retries work.
   */
  default Optional<UiEvaluationFailure> evaluationFailure() {
    return Optional.empty();
  }
}
