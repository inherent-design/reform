package design.inherent.reform.presentation.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.Objects;

/** Identity and semantic state of a cached status, never authority or an operation handle. */
public record UiStatusStamp(String identity, long revision, String state) {
  public UiStatusStamp {
    Objects.requireNonNull(identity);
    Objects.requireNonNull(state);
    if (identity.isBlank()
        || identity.length() > 256
        || state.isBlank()
        || state.length() > 128
        || revision < 0)
      throw new IllegalArgumentException(
          "A status needs a bounded identity/state and nonnegative revision");
  }

  public static UiReadKey<UiStatusStamp> key(DocumentId id) {
    return new UiReadKey<>(
        id,
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        1024,
        value -> 64L + 2L * (value.identity().length() + value.state().length()));
  }
}
