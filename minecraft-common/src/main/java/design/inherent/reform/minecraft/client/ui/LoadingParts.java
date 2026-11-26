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
    UiComponent<UiRead<UiAsyncState<T>>> cancelled) {
  public LoadingParts {
    Objects.requireNonNull(pending);
    Objects.requireNonNull(ready);
    Objects.requireNonNull(failed);
    Objects.requireNonNull(cancelled);
  }

  public static <T> LoadingParts<T> standard(UiComponent<UiRead<T>> ready) {
    return new LoadingParts<>(
        LoadingParts::status, ready, LoadingParts::status, LoadingParts::status);
  }

  private static <T> ViewSpec status(
      design.inherent.reform.presentation.ui.UiScope scope, UiRead<UiAsyncState<T>> state) {
    return Views.status(
        "operation-status",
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
