package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiViewFailure;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.validation.ValidationReport;
import java.util.Optional;

/** One layer identity. Logical closure and actual resource retirement remain separate facts. */
public interface PopupHandle extends AutoCloseable {
  enum State {
    PENDING,
    ACTIVE,
    COVERED,
    SUSPENDED,
    CLOSED
  }

  State state();

  Optional<PopupCloseReason> closeReason();

  /** Nonprivate lifecycle summary; original private causes retain their captured disclosure. */
  ValidationReport lifecycleReport();

  Optional<UiViewFailure> failure();

  /** A guarded presentation request; it grants no document persistence or application authority. */
  UiActionResult requestClose(PopupCloseReason reason);

  /** Final disposal cannot be vetoed. It does not invoke a domain command or navigate. */
  @Override
  void close();
}
