package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.ui.UiLimits;
import java.util.Objects;

/** Immutable host allowances and theme, independent of any settings document. */
public record ManagedScreenOptions(UiLimits limits, ClientTheme theme) {
  public ManagedScreenOptions {
    Objects.requireNonNull(limits);
    Objects.requireNonNull(theme);
  }

  public static ManagedScreenOptions standard() {
    return new ManagedScreenOptions(UiLimits.STANDARD, ClientTheme.standard());
  }

  public ManagedScreenOptions withLimits(UiLimits limits) {
    return new ManagedScreenOptions(limits, theme);
  }

  public ManagedScreenOptions withTheme(ClientTheme theme) {
    return new ManagedScreenOptions(limits, theme);
  }
}
