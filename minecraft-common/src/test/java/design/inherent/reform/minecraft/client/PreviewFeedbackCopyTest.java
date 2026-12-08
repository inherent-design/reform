package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.presentation.graphics.GraphicSourceStamp;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Exercises the actual shared status formatter, without opening a source or native host. */
class PreviewFeedbackCopyTest {
  private Component message(PreviewController.Phase phase, boolean pending, ValidationReport report)
      throws Exception {
    var value =
        new PreviewController.State(
            phase,
            ClientGraphicHost.State.IDLE,
            pending,
            pending,
            report,
            "Draft",
            GraphicSourceStamp.Kind.DRAFT,
            PreviewController.SubjectOutput.NONE,
            false);
    var method =
        PreviewController.class.getDeclaredMethod("message", PreviewController.State.class);
    method.setAccessible(true);
    return (Component) method.invoke(null, value);
  }

  @Test
  void routinePhasesAreQuietWithoutLosingTheirTypedState() throws Exception {
    for (var phase :
        List.of(
            PreviewController.Phase.IDLE,
            PreviewController.Phase.READY,
            PreviewController.Phase.DEBOUNCING,
            PreviewController.Phase.WAITING_INSPECTION,
            PreviewController.Phase.QUEUED,
            PreviewController.Phase.PREPARING)) {
      assertEquals("", message(phase, true, ValidationReport.VALID).getString(), phase.toString());
    }
    assertEquals(
        "", message(PreviewController.Phase.STALE, true, ValidationReport.VALID).getString());
    assertFalse(
        message(PreviewController.Phase.STALE, false, ValidationReport.VALID)
            .getString()
            .isBlank());
  }

  @Test
  void everyActualIssueSurvivesEvenWhenItsPhaseIsNormallyQuiet() throws Exception {
    var report =
        new ValidationReport(
            List.of(
                Issue.error(
                    "fixture.read_refused",
                    FieldPath.ROOT,
                    "Source access was withdrawn; reopen after access is restored.")),
            true);
    for (var phase : PreviewController.Phase.values()) {
      assertTrue(
          message(phase, true, report).getString().contains(report.issues().getFirst().fallback()),
          phase.toString());
    }
  }

  @Test
  void meaningfulTerminalAndDrainingStatesRemainImmediate() throws Exception {
    for (var phase :
        List.of(
            PreviewController.Phase.CANCELLING,
            PreviewController.Phase.CANCELLED,
            PreviewController.Phase.UNAVAILABLE,
            PreviewController.Phase.REFUSED,
            PreviewController.Phase.FAILED,
            PreviewController.Phase.CLOSED)) {
      assertFalse(
          message(phase, false, ValidationReport.VALID).getString().isBlank(), phase.toString());
    }
  }
}
