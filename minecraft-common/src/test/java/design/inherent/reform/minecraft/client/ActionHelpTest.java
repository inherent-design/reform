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

  @Test
  void sharedBlockedCauseDoesNotRepeatForDistinctActionPurposes() {
    var cause = Component.literal("Prepare a preview first.");
    var frame = Component.literal("Center and fit the subject, keeping the current viewing angle.");
    var reset = Component.literal("Restore the camera supplied with this preview.");
    var parts =
        List.of(
            new ActionHelp.Part(Component.literal("Rotate left"), Component.empty(), cause),
            new ActionHelp.Part(Component.literal("Rotate right"), Component.empty(), cause),
            new ActionHelp.Part(Component.literal("Zoom in"), Component.empty(), cause),
            new ActionHelp.Part(Component.literal("Zoom out"), Component.empty(), cause),
            new ActionHelp.Part(Component.literal("Frame subject"), frame, cause),
            new ActionHelp.Part(Component.literal("Reset view"), reset, cause));
    assertEquals(
        "Rotate left, Rotate right, Zoom in, Zoom out, Frame subject, Reset view: "
            + "Prepare a preview first.\n"
            + "Frame subject: Center and fit the subject, keeping the current viewing angle.\n"
            + "Reset view: Restore the camera supplied with this preview.",
        ActionHelp.summarize(parts).getString());
    assertEquals("Prepare a preview first.", parts.getFirst().combinedHelp().getString());
    assertEquals(
        frame.getString() + "\nPrepare a preview first.", parts.get(4).combinedHelp().getString());
    assertEquals(
        reset.getString() + "\nPrepare a preview first.",
        parts.getLast().combinedHelp().getString());
    assertEquals("Prepare a preview first.", cause.getString());
  }

  @Test
  void readyActionsKeepTheirPurposeWithoutAStaleCause() {
    assertEquals(
        "Frame subject: Fit the subject.\nReset view: Restore the supplied camera.",
        ActionHelp.summarize(
                List.of(
                    part("Frame subject", "Fit the subject."),
                    part("Reset view", "Restore the supplied camera.")))
            .getString());
  }

  @Test
  void anUnsharedReasonKeepsTheOriginalSingleActionPresentation() {
    assertEquals(
        "Retry: Review the plan.\nWait for the current operation.",
        ActionHelp.summarize(
                List.of(
                    new ActionHelp.Part(
                        Component.literal("Retry"),
                        Component.literal("Review the plan."),
                        Component.literal("Wait for the current operation."))))
            .getString());
  }

  @Test
  void commonReasonsDoNotCrossReadyActionsOrDifferentFailures() {
    var wait = Component.literal("Wait.");
    var failure = Component.literal("Review this failure.");
    assertEquals(
        "First: Wait.\nReady: Available action.\nThird: Wait.\nFourth: Review this failure.\n"
            + "Fifth: Wait.",
        ActionHelp.summarize(
                List.of(
                    new ActionHelp.Part(Component.literal("First"), Component.empty(), wait),
                    part("Ready", "Available action."),
                    new ActionHelp.Part(Component.literal("Third"), Component.empty(), wait),
                    new ActionHelp.Part(Component.literal("Fourth"), Component.empty(), failure),
                    new ActionHelp.Part(Component.literal("Fifth"), Component.empty(), wait)))
            .getString());
  }

  @Test
  void equalRenderedReasonsPreserveTranslationAndStyleIdentity() {
    var literal = Component.literal("Wait.");
    var translated = Component.translatableWithFallback("test.wait", "Wait.");
    var styled = literal.copy().withStyle(style -> style.withColor(0xff0000));
    assertEquals(
        "First: Wait.\nSecond: Wait.\nThird: Wait.",
        ActionHelp.summarize(
                List.of(
                    new ActionHelp.Part(Component.literal("First"), Component.empty(), literal),
                    new ActionHelp.Part(Component.literal("Second"), Component.empty(), translated),
                    new ActionHelp.Part(Component.literal("Third"), Component.empty(), styled)))
            .getString());
  }

  @Test
  void combinedHelpIsAnOwnedCopyOfPurposeAndReason() {
    var purpose = Component.literal("Fit the subject.");
    var cause = Component.literal("Prepare first.");
    var part = new ActionHelp.Part(Component.literal("Frame"), purpose, cause);
    var result = part.combinedHelp();
    result.getSiblings().clear();
    assertEquals("Fit the subject.", purpose.getString());
    assertEquals("Prepare first.", cause.getString());
    assertEquals("Fit the subject.\nPrepare first.", part.combinedHelp().getString());
  }
}
