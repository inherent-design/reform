package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UiTextBufferTest {
  @Test
  void exactSpellingAndUtf16SelectionRemainUnparsed() {
    var value = new UiTextBuffer(" 00042.000😀 ", 10, 3);
    assertEquals(" 00042.000😀 ", value.text());
    assertEquals(10, value.caret());
    assertEquals(3, value.anchor());
    assertEquals(2, UiTextBuffer.atEnd("😀").caret());
    assertThrows(IllegalArgumentException.class, () -> new UiTextBuffer("42", -1, 0));
    assertThrows(IllegalArgumentException.class, () -> new UiTextBuffer("42", 0, 3));
    assertThrows(IllegalArgumentException.class, () -> UiTextBuffer.atEnd("x".repeat(4097)));
    assertDoesNotThrow(() -> UiTextBuffer.atEnd("x".repeat(4096)));
  }

  @Test
  void equalTextDoesNotMakeDifferentDisplayedStampsTheSameInput() {
    var text = UiTextBuffer.atEnd("42");
    var first = new UiTextBuffer.State<>("original:1", text);
    var second = new UiTextBuffer.State<>("original:2", text);
    assertNotEquals(first, second);
    var event = new UiTextBuffer.Change<>(first.stamp(), new UiTextBuffer("42", 0, 2));
    assertEquals("original:1", event.stamp());
    assertNotEquals(second.stamp(), event.stamp());
    assertThrows(NullPointerException.class, () -> new UiTextBuffer.Change<>(null, text));
  }
}
