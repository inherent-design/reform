package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.ui.*;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ViewConveniencesTest {
  @Test
  void varargsColumnCapturesOrderAndPreservesOriginalSiblingAdmission() {
    var first = Views.text("first", Component.literal("First"), Component.empty());
    var second = Views.text("second", Component.literal("Second"), Component.empty());
    var children = new ViewSpec[] {first, second};
    var column = (ViewSpec.Column) Views.column("root", children);
    children[0] = second;
    assertEquals(List.of(first, second), column.children());
    assertThrows(IllegalArgumentException.class, () -> Views.column("duplicate", first, first));
    assertThrows(NullPointerException.class, () -> Views.column("null", first, null));
  }

  @Test
  void shortActionCapturesTextAndRetainsOriginalGuardedCommand() {
    var blocked = UiAvailability.blocked("test.unavailable", "The source is unavailable.");
    var command =
        new UiCommand<Void>() {
          public List<UiRead<?>> dependencies() {
            return List.of();
          }

          public UiAvailability availability() {
            return blocked;
          }

          public UiActionResult invoke(Void ignored) {
            return new UiActionResult.Refused(blocked.report(), java.util.Optional.empty());
          }
        };
    var label = Component.literal("Inspect source");
    var action = (ViewSpec.Action) Views.action("inspect", label, command);
    label.append(" changed");
    assertEquals("Inspect source", action.label().resolve().getString());
    assertTrue(action.help().resolve().getString().isEmpty());
    assertSame(command, action.command());
    assertSame(blocked, action.command().availability());
    assertInstanceOf(UiActionResult.Refused.class, action.command().invoke(null));
  }
}
