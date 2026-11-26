package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiAsyncState;
import design.inherent.reform.presentation.ui.UiRead;
import java.util.Objects;
import net.minecraft.network.chat.Component;

/** Presentations borrow observations; none of these factories starts, retries, or cancels work. */
public record LoadingParts<T>(
    UiComponent<UiRead<UiAsyncState<T>>> pending,
    UiComponent<UiRead<T>> ready,
    UiComponent<UiRead<UiAsyncState<T>>> failed,
    UiComponent<UiRead<UiAsyncState<T>>> cancelled,
    java.util.Optional<UiComponent<UiRead<UiAsyncState<T>>>> readyStatus) {
  public LoadingParts(
      UiComponent<UiRead<UiAsyncState<T>>> pending,
      UiComponent<UiRead<T>> ready,
      UiComponent<UiRead<UiAsyncState<T>>> failed,
      UiComponent<UiRead<UiAsyncState<T>>> cancelled) {
    this(pending, ready, failed, cancelled, java.util.Optional.empty());
  }

  public LoadingParts {
    Objects.requireNonNull(pending);
    Objects.requireNonNull(ready);
    Objects.requireNonNull(failed);
    Objects.requireNonNull(cancelled);
    Objects.requireNonNull(readyStatus);
  }

  public static <T> LoadingParts<T> standard(UiComponent<UiRead<T>> ready) {
    return new LoadingParts<>(
        LoadingParts::status,
        ready,
        LoadingParts::status,
        LoadingParts::status,
        java.util.Optional.of(LoadingParts::status));
  }

  private static <T> ViewSpec status(
      design.inherent.reform.presentation.ui.UiScope scope, UiRead<UiAsyncState<T>> state) {
    var stamp =
        scope.derive(
            design.inherent.reform.presentation.ui.UiStatusStamp.key(
                design.inherent.reform.definition.DocumentId.parse("reform:loading_status")),
            java.util.List.of(state),
            inputs -> {
              var current = inputs.value(state).current();
              return new design.inherent.reform.presentation.ui.UiStatusStamp(
                  current.id().toString(), current.revision(), current.state().name());
            });
    return Views.liveStatus(
        "operation-status",
        stamp,
        UiText.from(
            state,
            observed -> {
              var raw = observed.current().state();
              String label =
                  switch (raw) {
                    case QUEUED -> "Waiting to start";
                    case RUNNING -> "Working…";
                    case CANCELLATION_REQUESTED -> "Cancellation requested";
                    case COMPLETED -> "Result available";
                    case REFUSED -> "Request refused";
                    case FAILED -> "Request failed";
                    case CANCELLED -> "Request cancelled";
                  };
              return Component.translatableWithFallback(
                  "reform.ui.loading." + raw.name().toLowerCase(java.util.Locale.ROOT), label);
            }),
        UiText.from(
            state,
            observed ->
                observed.current().report().issues().isEmpty()
                    ? Component.empty()
                    : Component.literal(
                        observed.current().report().issues().getFirst().fallback())));
  }
}
