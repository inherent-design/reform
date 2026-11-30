package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ActionHelpTest {
  private static ActionHelp.Part part(String label, String help) {
    return new ActionHelp.Part(Component.literal(label), Component.literal(help));
  }

  @Test
  void adjacentEqualReasonsAppearOnceWithEveryAffectedAction() {
    var parts =
        List.of(part("Rotate left", "Prepare first."), part("Rotate right", "Prepare first."));
    assertEquals(
        "Rotate left, Rotate right: Prepare first.", ActionHelp.summarize(parts).getString());
    assertEquals("Prepare first.", parts.getFirst().help().getString());
    assertEquals("Prepare first.", parts.getLast().help().getString());
  }

  @Test
  void differentReasonsAndInterveningActionsKeepAuthoredOrder() {
    assertEquals(
        "First: Wait.\nSecond: Review this failure.\nThird: Wait.",
        ActionHelp.summarize(
                List.of(
                    part("First", "Wait."),
                    part("Second", "Review this failure."),
                    part("Third", "Wait.")))
            .getString());
    assertEquals(
        "First: Wait.\nThird: Wait.",
        ActionHelp.summarize(
                List.of(part("First", "Wait."), part("Second", ""), part("Third", "Wait.")))
            .getString());
  }

  @Test
  void equalRenderedTextDoesNotCollapseDifferentComponentMeaningOrStyle() {
    var literal = Component.literal("Wait.");
    var translated = Component.translatableWithFallback("test.wait", "Wait.");
    var styled = Component.literal("Wait.").withStyle(style -> style.withColor(0xff0000));
    assertEquals(
        "First: Wait.\nSecond: Wait.\nThird: Wait.",
        ActionHelp.summarize(
                List.of(
                    new ActionHelp.Part(Component.literal("First"), literal),
                    new ActionHelp.Part(Component.literal("Second"), translated),
                    new ActionHelp.Part(Component.literal("Third"), styled)))
            .getString());
  }

  @Test
  void resultCannotMutateBorrowedHelpAndEmptyInputHasNoSupportRow() {
    var help = Component.literal("Review before retrying.");
    var before = help.copy();
    var result =
        ActionHelp.summarize(List.of(new ActionHelp.Part(Component.literal("Retry"), help)));
    result.getSiblings().clear();
    assertEquals(before, help);
    assertEquals("", ActionHelp.summarize(List.of(part("Ready", ""))).getString());
  }
}
