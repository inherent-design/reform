package design.inherent.reform.presentation.ui;

import java.util.Optional;

/** Internal adapter metadata; implementations read only their already published cache. */
interface UiOperationInspection {
  record Cached(
      UiInspectionSnapshot.OperationState current,
      Optional<UiInspectionSnapshot.OperationState> previous) {}

  Optional<Cached> operationInspection();
}
