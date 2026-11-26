package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.ui.*;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class FocusRegionTest {
  @Test
  void fallbackIsAnExplicitDirectControlRatherThanAnArbitraryDescendantOrDecoration() {
    var label = UiText.of(Component.literal("Return"));
    var action =
        Views.action(
            "return",
            label,
            UiText.of(Component.empty()),
            new UiCommand<Void>() {
              public UiAvailability availability() {
                return UiAvailability.READY;
              }

              public UiActionResult invoke(Void ignored) {
                return new UiActionResult.Applied();
              }
            });
    assertDoesNotThrow(() -> Views.focusRegion("region", "return", List.of(action)));
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.focusRegion("region", "missing", List.of(action)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.focusRegion(
                "region",
                "text",
                List.of(Views.text("text", Component.literal("Read"), Component.empty()))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.focusRegion(
                "region", "return", List.of(Views.column("nested", List.of(action)))));
  }
}
