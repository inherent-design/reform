package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.UiHostEnvironment;
import design.inherent.reform.presentation.UiLayout;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PreviewPresentationTest {
  @Test
  void standardDoesNotInventAViewportHeightOrAHostMotionObservation() {
    var presentation = PreviewPresentation.standard();
    assertEquals(PreviewPresentation.PaneLayout.AUTOMATIC, presentation.layout());
    assertTrue(presentation.viewportHeight().isEmpty());
    assertEquals(UiHostEnvironment.Motion.NORMAL, presentation.motion());
  }

  @Test
  void geometryAndMotionChoicesPreserveOtherDeclaredValuesAndTheStartingDeclaration() {
    var original = PreviewPresentation.standard();
    var height = new UiLayout.Offer(100, 140, 220, 1, 1);
    var chosen =
        original
            .withViewportHeight(height)
            .withLayout(PreviewPresentation.PaneLayout.STACKED)
            .withMotion(UiHostEnvironment.Motion.REDUCED);
    assertEquals(PreviewPresentation.PaneLayout.AUTOMATIC, original.layout());
    assertTrue(original.viewportHeight().isEmpty());
    assertEquals(UiHostEnvironment.Motion.NORMAL, original.motion());
    assertEquals(Optional.of(height), chosen.viewportHeight());
    assertEquals(PreviewPresentation.PaneLayout.STACKED, chosen.layout());
    assertEquals(UiHostEnvironment.Motion.REDUCED, chosen.motion());
  }

  @Test
  void missingDeclarationPartsRefuseInsteadOfSilentlyChoosingAnotherPolicy() {
    assertThrows(
        NullPointerException.class,
        () -> new PreviewPresentation(null, Optional.empty(), UiHostEnvironment.Motion.NORMAL));
    assertThrows(
        NullPointerException.class,
        () ->
            new PreviewPresentation(
                PreviewPresentation.PaneLayout.AUTOMATIC, null, UiHostEnvironment.Motion.NORMAL));
    assertThrows(
        NullPointerException.class,
        () ->
            new PreviewPresentation(
                PreviewPresentation.PaneLayout.AUTOMATIC, Optional.empty(), null));
    assertThrows(
        NullPointerException.class, () -> PreviewPresentation.standard().withViewportHeight(null));
  }
}
