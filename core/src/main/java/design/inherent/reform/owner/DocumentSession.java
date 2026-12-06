package design.inherent.reform.owner;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.edit.DraftTree;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Editor/operation boundary shared by actual owners; backend execution and effects stay explicit.
 */
public interface DocumentSession<T> extends AutoCloseable {
  enum CommitKind {
    PERSIST,
    CONTEXT
  }

  enum Operation {
    READ,
    COMMIT,
    APPLY_SAVED,
    LOAD_DEFAULTS
  }

  /** Bounded cached editor activity used by owners that can replace a source schema. */
  interface EditorLease extends AutoCloseable {
    void begin();

    void end();

    @Override
    void close();
  }

  /**
   * Retain only a pure cached dirty observation. Backends without schema evolution need no lease.
   * Activity begins before queue admission and ends only when that actual work completes.
   */
  default EditorLease retainEditor(java.util.function.BooleanSupplier dirty) {
    java.util.Objects.requireNonNull(dirty);
    return new EditorLease() {
      public void begin() {}

      public void end() {}

      public void close() {}
    };
  }

  DocumentId document();

  Schema<T> schema();

  UUID context();

  UUID id();

  /**
   * Cached thread-safe liveness, including owner closure; no IO, permissions or native callbacks.
   */
  boolean isOpen();

  Set<Operation> operations();

  /** Source-owner declaration, independent of file names and frontend labels. */
  default CommitKind commitKind() {
    return CommitKind.PERSIST;
  }

  CompletionStage<? extends OwnerObservation<T>> read();

  /** Editing admission may be unavailable while administrative recovery reads remain permitted. */
  default CompletionStage<? extends OwnerObservation<T>> readForEditing() {
    return read();
  }

  /** Read explicit owner defaults for the observed source, to replace a draft only. */
  default CompletionStage<DraftTree> loadDefaults(String sourceRevision, Runnable checkpoint) {
    return CompletableFuture.<DraftTree>failedFuture(
            new PolicyRefusal("owner.unsupported", "This owner has no defaults source"))
        .minimalCompletionStage();
  }

  /** Read-authorized complete validation/preparation; the token never grants WRITE authority. */
  CompletionStage<? extends PreparedEdit<T>> prepare(OwnerObservation<T> observed, DraftTree draft);

  /**
   * Consumes this issued proposal on submission, including queue or permission refusal. A retry
   * requires fresh preparation; consumption alone never implies that an effect was attempted.
   */
  CompletionStage<? extends CommitReceipt<T>> commit(PreparedEdit<T> prepared);

  /** Unsupported means no native application-only path, not permission to repeat persistence. */
  default CompletionStage<? extends CommitReceipt<T>> applySaved(OwnerObservation<T> observed) {
    return CompletableFuture.<CommitReceipt<T>>failedFuture(
            new PolicyRefusal("owner.unsupported", "This owner has no application-only operation"))
        .minimalCompletionStage();
  }

  @Override
  void close();
}
