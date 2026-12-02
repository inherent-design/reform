package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiTextBuffer;
import org.junit.jupiter.api.Test;

/** Actual game character filter and pre-insertion admission, not native selection/paint proof. */
class NativeTextAdmissionTest {
  @Test
  void replacingSelectedTextUsesTheWholeInsertionAllowanceInEitherDirection() {
    for (var prior :
        new UiTextBuffer[] {new UiTextBuffer("00042", 5, 0), new UiTextBuffer("00042", 0, 5)}) {
      assertDoesNotThrow(() -> NativeTextAdmission.insert(prior, "-12.5", 5));
      assertThrows(PolicyRefusal.class, () -> NativeTextAdmission.insert(prior, "-12.50", 5));
      assertEquals("00042", prior.text());
    }
    var full = UiTextBuffer.atEnd("42");
    assertThrows(PolicyRefusal.class, () -> NativeTextAdmission.insert(full, "1", 2));
  }

  @Test
  void filteringCannotTurnRejectedClipboardTextIntoAValidPartialNumber() {
    var prior = new UiTextBuffer("7", 0, 1);
    for (var input : new String[] {"42\n", "4§2", "4\u00002", "4\r2", "4\t2"}) {
      var refused =
          assertThrows(PolicyRefusal.class, () -> NativeTextAdmission.insert(prior, input, 32));
      assertEquals("ui.text_characters", refused.report().issues().getFirst().code());
      assertEquals(new UiTextBuffer("7", 0, 1), prior);
    }
    assertDoesNotThrow(() -> NativeTextAdmission.insert(prior, "00042.000", 32));
  }

  @Test
  void oversizedClipboardIsRefusedBeforeCharacterFilteringAndDisplayNeverTruncates() {
    var current = UiTextBuffer.atEnd("42");
    var refused =
        assertThrows(
            PolicyRefusal.class, () -> NativeTextAdmission.insert(current, "§".repeat(4097), 4096));
    assertEquals("ui.text_limit", refused.report().issues().getFirst().code());
    assertThrows(PolicyRefusal.class, () -> NativeTextAdmission.display(current, 1));
    assertThrows(
        PolicyRefusal.class, () -> NativeTextAdmission.display(UiTextBuffer.atEnd("4\n2"), 32));
    assertDoesNotThrow(() -> NativeTextAdmission.display(UiTextBuffer.atEnd("😀"), 2));
    assertThrows(
        IllegalArgumentException.class, () -> NativeTextAdmission.insert(current, "", 4097));
  }
}
