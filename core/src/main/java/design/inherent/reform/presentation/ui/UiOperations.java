package design.inherent.reform.presentation.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.OperationSnapshot;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Cached operation reads. No request, cancellation, worker, retry, or domain writer is owned here.
 */
public final class UiOperations {
  /**
   * Borrow cached service snapshots on the host update turn. Both suppliers must only read existing
   * observations. READ/context admission is rechecked before every cache hit. The service/caller
   * explicitly chooses any previous result; this adapter never retains an operation history.
   */
  public static <T> UiRead<UiAsyncState<T>> observe(
      UiScope parent,
      DocumentId id,
      UiReadKey<T> valueKey,
      Supplier<OperationSnapshot<T>> current,
      Supplier<Optional<OperationSnapshot<T>>> previous,
      Runnable requireRead) {
    Objects.requireNonNull(valueKey);
    Objects.requireNonNull(current);
    Objects.requireNonNull(previous);
    Objects.requireNonNull(requireRead);
    var scope = parent.child();
    try {
      var source =
          new Source<>(
              UiAsyncState.<T>key(id, parent.limits().maximumStateBytes()),
              valueKey,
              current,
              previous,
              requireRead);
      scope.onRetire(source::close);
      return scope.observe(source.key, source);
    } catch (RuntimeException | Error failed) {
      try {
        scope.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failed) failed.addSuppressed(cleanup);
      }
      throw failed;
    }
  }

  private record OperationStamp(
      UUID id,
      DocumentId operation,
      UUID context,
      Optional<DocumentId> target,
      long revision,
      OperationSnapshot.State state,
      boolean started,
      boolean cancellationRequested) {
    static OperationStamp of(OperationSnapshot<?> value) {
      return new OperationStamp(
          value.id(),
          value.operation(),
          value.context(),
          value.target(),
          value.revision(),
          value.state(),
          value.started(),
          value.cancellationRequested());
    }

    UiInspectionSnapshot.OperationState inspection() {
      return new UiInspectionSnapshot.OperationState(
          revision, state, started, cancellationRequested);
    }
  }

  private record Stamp(OperationStamp current, Optional<OperationStamp> previous) {}

  private static final class Source<T> implements UiRead<UiAsyncState<T>>, UiOperationInspection {
    final UiReadKey<UiAsyncState<T>> key;
    final UiReadKey<T> valueKey;
    Supplier<OperationSnapshot<T>> current;
    Supplier<Optional<OperationSnapshot<T>>> previous;
    Runnable requireRead;
    UiDisclosure disclosure;
    Stamp stamp;
    WeakReference<UiSnapshot<UiAsyncState<T>>> cached;
    long revision;

    Source(
        UiReadKey<UiAsyncState<T>> key,
        UiReadKey<T> valueKey,
        Supplier<OperationSnapshot<T>> current,
        Supplier<Optional<OperationSnapshot<T>>> previous,
        Runnable requireRead) {
      this.key = key;
      this.valueKey = valueKey;
      this.current = current;
      this.previous = previous;
      this.requireRead = requireRead;
      disclosure = UiDisclosure.capture(requireRead);
    }

    @Override
    public UiObservation<UiAsyncState<T>> snapshot() {
      requireRead.run();
      // Actual READ readmission happens on this update, never by reviving an old drawn lease.
      if (!disclosure.allowed()) disclosure = UiDisclosure.capture(requireRead);
      var observed = Objects.requireNonNull(current.get());
      var prior =
          observed.state() == OperationSnapshot.State.COMPLETED
              ? Optional.<OperationSnapshot<T>>empty()
              : Objects.requireNonNull(previous.get());
      var next = new Stamp(OperationStamp.of(observed), prior.map(OperationStamp::of));
      var value = cached == null ? null : cached.get();
      if (value == null || !next.equals(stamp)) {
        value = key.capture(UiAsyncState.capture(valueKey, observed, prior));
        cached = new WeakReference<>(value);
        stamp = next;
        revision = Math.incrementExact(revision);
      }
      return new UiObservation.Available<>(value, revision);
    }

    @Override
    public UiDisclosure disclosure() {
      return disclosure;
    }

    @Override
    public Optional<UiOperationInspection.Cached> operationInspection() {
      if (requireRead == null) return Optional.empty();
      requireRead.run();
      disclosure
          .refusal()
          .ifPresent(
              failed -> {
                throw failed;
              });
      return stamp == null
          ? Optional.empty()
          : Optional.of(
              new UiOperationInspection.Cached(
                  stamp.current().inspection(), stamp.previous().map(OperationStamp::inspection)));
    }

    void close() {
      current = null;
      previous = null;
      requireRead = null;
      cached = null;
      stamp = null;
    }
  }

  private UiOperations() {}
}
