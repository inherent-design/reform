package design.inherent.reform.presentation;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.presentation.ui.UiReadKey;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.*;

/** Cached native host observations, never a service locator, input writer, or OS configuration. */
public record UiHostEnvironment(
    FormGeometry.Size body,
    int defaultFontLineHeight,
    String selectedLanguage,
    Direction direction,
    Optional<UUID> textResourceEpoch,
    Map<ThemeValues.Role, Integer> theme,
    Optional<Motion> motion,
    Set<Capability> capabilities) {
  public enum Direction {
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT
  }

  public enum Motion {
    NORMAL,
    REDUCED
  }

  public enum Capability {
    NATIVE_TEXT_INPUT,
    SYSTEM_NARRATION_REQUEST
  }

  public UiHostEnvironment {
    Objects.requireNonNull(body);
    if (body.width() > UiLayout.LIMIT
        || body.height() > UiLayout.LIMIT
        || defaultFontLineHeight < 1
        || defaultFontLineHeight > UiLayout.LIMIT)
      throw new IllegalArgumentException("Use finite logical host geometry and font metrics");
    if (Objects.requireNonNull(selectedLanguage).isBlank() || selectedLanguage.length() > 256)
      throw new IllegalArgumentException("Use a bounded selected language identifier");
    Objects.requireNonNull(direction);
    Objects.requireNonNull(textResourceEpoch);
    Objects.requireNonNull(motion);
    if (Objects.requireNonNull(theme).size() != ThemeValues.Role.values().length)
      throw new IllegalArgumentException("The host theme needs every resolved semantic role");
    theme = Map.copyOf(theme);
    for (var role : ThemeValues.Role.values())
      role.require(Objects.requireNonNull(theme.get(role)));
    capabilities = Set.copyOf(capabilities);
  }

  /** An absent value means no current native attachment, not a fabricated viewport. */
  public static UiReadKey<Optional<UiHostEnvironment>> key(DocumentId id) {
    return new UiReadKey<>(
        id,
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        4096,
        value -> value.map(env -> 1024L + 2L * env.selectedLanguage().length()).orElse(32L));
  }
}
