package design.inherent.reform.owner;

import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.Optional;

/** Read-only presentation of one original completion; never another save or success policy. */
public record SaveResult<T>(EditorActor.Commit<T> commit) {
  public enum Acknowledgement {
    NOT_ATTEMPTED,
    CONFIRMED,
    NEWER_DRAFT_RETAINED,
    UNAVAILABLE
  }

  public SaveResult {
    Objects.requireNonNull(commit);
  }

  public static <T> SaveResult<T> of(EditorActor.Commit<T> commit) {
    return new SaveResult<>(commit);
  }

  public Optional<CommitReceipt<T>> receipt() {
    return commit.receipt();
  }

  public ValidationReport editorReport() {
    return commit.editorReport();
  }

  public Optional<DraftRevision> capturedDraft() {
    return commit.capturedDraft();
  }

  public Optional<DraftRevision> currentDraft() {
    return commit.currentDraft();
  }

  public Acknowledgement acknowledgement() {
    return commit.acknowledgement();
  }
}
