package design.inherent.reform.presentation.ui;

import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A bounded local proposal and one guarded commit; no save, application, or native capture grant.
 * Hosts retain/check the state's disclosure when exposing cached packets. An owned data copy is not
 * revocable authority. Native hosts own capture and cancel on actual attachment/focus loss.
 */
public interface UiValueGesture<V> extends AutoCloseable {
  enum Phase {
    IDLE,
    ACTIVE,
    SUBMITTING,
    SUBMITTED,
    COMMITTED,
    CANCELLED,
    REFUSED
  }

  /** Gesture identity only; it grants no owner authority and must be captured at Begin. */
  record Capture(UUID id) {
    public Capture {
      Objects.requireNonNull(id);
    }
  }

  /**
   * Begin is local and returns either a new capture or a refusal; it starts no service operation.
   */
  record Start(UiActionResult result, Optional<Capture> capture) {
    public Start {
      Objects.requireNonNull(result);
      Objects.requireNonNull(capture);
      if (result instanceof UiActionResult.Pending
          || (result instanceof UiActionResult.Applied) != capture.isPresent())
        throw new IllegalArgumentException("Only an admitted local Begin returns a capture");
    }
  }

  /**
   * An original owner's cached target stamp and accepted value. The observation's capture key must
   * freeze and bound both parts. The stamp carries data, not read or edit authority.
   */
  record OwnedValue<S, V>(S stamp, V value) {
    public OwnedValue {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(value);
    }
  }

  /**
   * One proposed edit against the exact original owner stamp captured at Begin. The actual command
   * must recheck this stamp, authority and complete domain validation before entering its edit.
   */
  record OwnerEdit<S, V>(S stamp, V value) {
    public OwnerEdit {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(value);
    }
  }

  /**
   * SUBMITTED identifies a real operation request, not its success or rollback. COMMITTED confirms
   * that the bound command returned Applied; it does not establish saving or runtime application.
   * SUBMITTING can remain unresolved after an exception; inspect the actual value/outcome rather
   * than automatically retrying.
   */
  record State<V>(
      Phase phase,
      Optional<Capture> capture,
      Optional<V> proposal,
      Optional<UUID> operation,
      ValidationReport report) {
    public State {
      Objects.requireNonNull(phase);
      Objects.requireNonNull(capture);
      Objects.requireNonNull(proposal);
      Objects.requireNonNull(operation);
      Objects.requireNonNull(report);
      if (proposal.isPresent() != (phase == Phase.ACTIVE))
        throw new IllegalArgumentException("Only an active gesture exposes a proposal");
      if (phase == Phase.ACTIVE && capture.isEmpty())
        throw new IllegalArgumentException("An active gesture needs its captured identity");
    }
  }

  UiRead<State<V>> state();

  Start begin(V initial);

  UiActionResult update(Capture capture, V value);

  UiActionResult commit(Capture capture);

  UiActionResult cancel(Capture capture);

  @Override
  void close();
}
