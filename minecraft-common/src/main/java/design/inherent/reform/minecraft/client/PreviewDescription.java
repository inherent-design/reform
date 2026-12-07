package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.UiText;
import java.util.Objects;

/**
 * Small localized role/status contribution with the existing declared cached UiText dependencies.
 */
public record PreviewDescription(UiText text) {
  public PreviewDescription {
    Objects.requireNonNull(text);
    if (text.dependencies().size() > 32)
      throw new IllegalArgumentException("Preview descriptions need bounded cached dependencies");
  }
}
