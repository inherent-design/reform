package design.inherent.reform.minecraft.client;

import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.UiHostEnvironment;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;

/**
 * Capture cached native facts at attachment/reflow and host updates, outside paint and source
 * discovery.
 */
final class NativeHostEnvironment {
  private UiHostEnvironment cached;

  UiHostEnvironment capture(FormPanel panel, ClientTheme theme) {
    var client = Minecraft.getInstance();
    var resources = LoadedGraphicResources.snapshot();
    var direction =
        Language.getInstance().isDefaultRightToLeft()
            ? UiHostEnvironment.Direction.RIGHT_TO_LEFT
            : UiHostEnvironment.Direction.LEFT_TO_RIGHT;
    var epoch = resources.ready() ? resources.stamp().snapshot() : null;
    var tokens = theme.values().snapshot();
    if (cached != null
        && cached.body().width() == panel.contentWidth()
        && cached.body().height() == panel.visibleRowHeight()
        && cached.defaultFontLineHeight() == client.font.lineHeight
        && cached.selectedLanguage().equals(client.options.languageCode)
        && cached.direction() == direction
        && java.util.Objects.equals(cached.textResourceEpoch().orElse(null), epoch)
        && cached.theme().equals(tokens)) return cached;
    cached =
        new UiHostEnvironment(
            new FormGeometry.Size(panel.contentWidth(), panel.visibleRowHeight()),
            client.font.lineHeight,
            client.options.languageCode,
            direction,
            Optional.ofNullable(epoch),
            tokens,
            Optional.empty(),
            Set.of(
                UiHostEnvironment.Capability.NATIVE_TEXT_INPUT,
                UiHostEnvironment.Capability.SYSTEM_NARRATION_REQUEST));
    return cached;
  }

  void clear() {
    cached = null;
  }
}
