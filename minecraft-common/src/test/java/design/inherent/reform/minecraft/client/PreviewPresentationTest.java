package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.UiHostEnvironment;
import design.inherent.reform.presentation.UiLayout;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PreviewPresentationTest {
  @Test
  void standardDoesNotInventAViewportHeightOrAHostMotionObservation() {
    var presentation = PreviewPresentation.standard();
    assertEquals(PreviewPresentation.PaneLayout.AUTOMATIC, presentation.layout());
    assertTrue(presentation.viewportHeight().isEmpty());
    assertEquals(UiHostEnvironment.Motion.NORMAL, presentation.motion());
    assertEquals(Set.of(PreviewPresentation.Section.values()), presentation.sections());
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
        () ->
            new PreviewPresentation(
                null, Optional.empty(), UiHostEnvironment.Motion.NORMAL, Set.of()));
    assertThrows(
        NullPointerException.class,
        () ->
            new PreviewPresentation(
                PreviewPresentation.PaneLayout.AUTOMATIC,
                null,
                UiHostEnvironment.Motion.NORMAL,
                Set.of()));
    assertThrows(
        NullPointerException.class,
        () ->
            new PreviewPresentation(
                PreviewPresentation.PaneLayout.AUTOMATIC, Optional.empty(), null, Set.of()));
    assertThrows(
        NullPointerException.class, () -> PreviewPresentation.standard().withViewportHeight(null));
    assertThrows(
        NullPointerException.class, () -> PreviewPresentation.standard().withSections(null));
    assertThrows(
        NullPointerException.class,
        () -> PreviewPresentation.standard().withSections(java.util.Collections.singleton(null)));
  }

  @Test
  void selectionIsDefensiveImmutableAndIndependentOfGeometryAndMotion() {
    var selected = EnumSet.of(PreviewPresentation.Section.TITLE);
    var original = PreviewPresentation.standard();
    var custom = original.withSections(selected);
    selected.clear();
    assertEquals(Set.of(PreviewPresentation.Section.TITLE), custom.sections());
    assertThrows(UnsupportedOperationException.class, () -> custom.sections().clear());
    assertEquals(Set.of(PreviewPresentation.Section.values()), original.sections());
    assertEquals(
        custom.sections(),
        custom
            .withLayout(PreviewPresentation.PaneLayout.STACKED)
            .withViewportHeight(UiLayout.Offer.fixed(120))
            .withMotion(UiHostEnvironment.Motion.REDUCED)
            .sections());
    assertTrue(custom.withSections(Set.of()).sections().isEmpty());
  }
}
