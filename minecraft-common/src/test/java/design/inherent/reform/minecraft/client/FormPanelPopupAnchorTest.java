package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class FormPanelPopupAnchorTest {
  @Test
  void thePublicAnchorWrapperEntersTheMeasuredLayoutPath() {
    var panel = new FormPanel(null, 0, 0, 220, 180, false);
    assertDoesNotThrow(() -> panel.beginPopupAnchor("actual-anchor"));
    assertTrue(
        panel.anchorGeometry("actual-anchor").isEmpty(),
        "An admitted declaration has no invented geometry before measurement");
    assertThrows(
        IllegalArgumentException.class, () -> panel.beginMeasured("unknown", new Object()));
  }
}
