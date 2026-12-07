package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Default-language help; actual pointer admission and native layout have separate checks. */
class GraphicViewportHelpTest {
  @Test
  void helpUsesSeparateListEntriesInsteadOfSemicolonProse() {
    var text = ClientGraphicHost.navigationHelp().getString();
    var lines = text.lines().toList();
    assertTrue(lines.size() >= 4);
    assertTrue(lines.stream().allMatch(line -> line.startsWith("• ")));
    assertFalse(text.contains(";"));
  }

  @Test
  void sharedHelpNamesTheModifiedWheelAndRetainsKeyboardAlternatives() {
    var text = ClientGraphicHost.navigationHelp().getString();
    assertTrue(text.contains("Shift-scroll"));
    assertFalse(text.contains("or the wheel"));
    for (var action :
        new String[] {
          "Arrow keys", "Shift-arrow keys", "Plus/Minus", "Frame subject", "Reset view", "Escape"
        }) {
      assertTrue(text.contains(action), action);
    }
  }
}
