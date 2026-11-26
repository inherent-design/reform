package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import org.junit.jupiter.api.Test;

class UiStatusStampTest {
  @Test
  void statusMetadataIsBoundedImmutableAndCarriesNoOperationAuthority() {
    assertThrows(IllegalArgumentException.class, () -> new UiStatusStamp("", 0, "running"));
    assertThrows(IllegalArgumentException.class, () -> new UiStatusStamp("request", -1, "running"));
    assertThrows(
        IllegalArgumentException.class, () -> new UiStatusStamp("x".repeat(257), 0, "running"));
    assertThrows(
        IllegalArgumentException.class, () -> new UiStatusStamp("request", 0, "x".repeat(129)));
    var value = new UiStatusStamp("request", 42, "running");
    var key = UiStatusStamp.key(DocumentId.parse("test:status"));
    assertEquals(value, key.capture(value).value());
    assertTrue(key.capture(value).retainedBytes() <= 1024);
  }
}
