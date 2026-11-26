package design.inherent.reform.presentation.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.OperationSnapshot;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.Objects;
import java.util.Optional;

/**
 * Owned presentation of existing operation observations. READY means a result was delivered, not
 * that its domain outcome succeeded. Previous results are explicitly supplied, never requested
 * here.
 */
public final class UiAsyncState<T> {
  public enum Phase {
    PENDING,
    READY,
    FAILED,
    CANCELLED
  }

  public enum PreviousPolicy {
    HIDE,
    SHOW_STALE
  }

  private final UiReadKey<T> valueKey;
  private final OperationSnapshot<UiSnapshot<T>> current;
  private final Optional<OperationSnapshot<UiSnapshot<T>>> previous;

  private UiAsyncState(
      UiReadKey<T> valueKey,
      OperationSnapshot<UiSnapshot<T>> current,
      Optional<OperationSnapshot<UiSnapshot<T>>> previous) {
    this.valueKey = valueKey;
    this.current = current;
    this.previous = previous;
  }

  public UiReadKey<T> valueKey() {
    return valueKey;
  }

  public OperationSnapshot<UiSnapshot<T>> current() {
    return current;
  }

  public Optional<OperationSnapshot<UiSnapshot<T>>> previous() {
    return previous;
  }

  public Phase phase() {
    return switch (current.state()) {
      case QUEUED, RUNNING, CANCELLATION_REQUESTED -> Phase.PENDING;
      case COMPLETED -> Phase.READY;
      case REFUSED, FAILED -> Phase.FAILED;
      case CANCELLED -> Phase.CANCELLED;
    };
  }

  public Optional<OperationSnapshot<UiSnapshot<T>>> displayed(PreviousPolicy policy) {
    Objects.requireNonNull(policy);
    return phase() == Phase.READY
        ? Optional.of(current)
        : policy == PreviousPolicy.SHOW_STALE ? previous : Optional.empty();
  }

  /**
   * Freezes result payloads through their actual bounded copy contract; issues remain typed data.
   */
  public static <T> UiAsyncState<T> capture(
      UiReadKey<T> valueKey,
      OperationSnapshot<T> current,
      Optional<OperationSnapshot<T>> previous) {
    Objects.requireNonNull(valueKey);
    Objects.requireNonNull(current);
    Objects.requireNonNull(previous);
    if (current.state() == OperationSnapshot.State.COMPLETED)
      return new UiAsyncState<>(valueKey, capture(valueKey, current), Optional.empty());
    previous.ifPresent(
        prior -> {
          if (prior.state() != OperationSnapshot.State.COMPLETED
              || prior.id().equals(current.id())
              || !prior.context().equals(current.context())
              || !prior.operation().equals(current.operation())
              || !prior.target().equals(current.target()))
            throw new PolicyRefusal(
                "ui.loading_previous_mismatch",
                "A previous result must be completed and belong to this operation role and context.");
        });
    return new UiAsyncState<>(
        valueKey, capture(valueKey, current), previous.map(prior -> capture(valueKey, prior)));
  }

  private static <T> OperationSnapshot<UiSnapshot<T>> capture(
      UiReadKey<T> key, OperationSnapshot<T> source) {
    return new OperationSnapshot<>(
        source.id(),
        source.operation(),
        source.context(),
        source.target(),
        source.revision(),
        source.state(),
        source.started(),
        source.cancellationRequested(),
        source.progress(),
        source.result().map(key::capture),
        source.report());
  }

  /** An aggregate finite payload contract, including the explicitly retained previous result. */
  public static <T> UiReadKey<UiAsyncState<T>> key(DocumentId id, long maximumBytes) {
    return new UiReadKey<>(
        id,
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        maximumBytes,
        state -> state.weight(maximumBytes));
  }

  private long weight(long limit) {
    long bytes = weight(current, limit);
    if (previous.isPresent()) bytes = add(bytes, weight(previous.orElseThrow(), limit), limit);
    return bytes;
  }

  private static long weight(OperationSnapshot<?> state, long limit) {
    long bytes = 160;
    bytes =
        add(
            bytes,
            text(state.operation().toString())
                + text(state.progress().phase())
                + text(state.progress().unit()),
            limit);
    if (state.target().isPresent())
      bytes = add(bytes, text(state.target().orElseThrow().toString()), limit);
    if (state.result().isPresent())
      bytes = add(bytes, ((UiSnapshot<?>) state.result().orElseThrow()).retainedBytes(), limit);
    for (var issue : state.report().issues()) {
      bytes =
          add(
              bytes,
              48 + text(issue.code()) + text(issue.fallback()) + text(issue.path().toString()),
              limit);
      for (var related : issue.related()) bytes = add(bytes, 16 + text(related.toString()), limit);
      for (var entry : issue.arguments().entrySet())
        bytes = add(bytes, 16 + text(entry.getKey()) + text(entry.getValue()), limit);
    }
    return bytes;
  }

  private static long text(String text) {
    return 2L * text.length();
  }

  private static long add(long first, long second, long limit) {
    if (second < 0 || first > limit || second > limit - first)
      throw new IllegalArgumentException(
          "Operation presentation exceeds its declared payload allowance");
    return first + second;
  }
}
