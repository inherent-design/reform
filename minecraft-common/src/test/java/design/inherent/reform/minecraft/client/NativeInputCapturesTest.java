package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.client.gui.components.events.*;
import org.junit.jupiter.api.Test;

/** Focus-path/routing policy only. Actual Screen Escape dispatch has a separate native fixture. */
class NativeInputCapturesTest {
  private static final class Leaf implements GuiEventListener, NativeCapturedInput {
    boolean focused, captured = true;
    int attempts;

    public void setFocused(boolean value) {
      focused = value;
    }

    public boolean isFocused() {
      return focused;
    }

    public boolean cancelCapturedInteraction() {
      attempts++;
      if (!focused || !captured) return false;
      captured = false;
      return true;
    }
  }

  private static final class Host extends AbstractContainerEventHandler {
    List<? extends GuiEventListener> children = List.of();

    public List<? extends GuiEventListener> children() {
      return children;
    }
  }

  @Test
  void cancelsOnlyTheActualFocusedAttachedCaptureAndReleasesNativeParentDragging() {
    var root = new Host();
    var panel = new Host();
    var leaf = new Leaf();
    var sibling = new Leaf();
    root.children = List.of(panel);
    panel.children = List.of(leaf, sibling);
    root.setFocused(panel);
    panel.setFocused(leaf);
    root.setDragging(true);
    panel.setDragging(true);
    assertTrue(NativeInputCaptures.cancelFocused(root));
    assertFalse(leaf.captured);
    assertEquals(1, leaf.attempts);
    assertTrue(sibling.captured);
    assertEquals(0, sibling.attempts);
    assertFalse(root.isDragging());
    assertFalse(panel.isDragging());
    assertSame(leaf, panel.getFocused());
    assertFalse(
        NativeInputCaptures.cancelFocused(root), "The next Escape can reach the enclosing window");
  }

  @Test
  void detachedFocusedChildNeverReceivesCancellationOrIsReadmittedByItsOldFocusFlag() {
    var root = new Host();
    var leaf = new Leaf();
    root.children = List.of(leaf);
    root.setFocused(leaf);
    root.children = List.of();
    assertTrue(leaf.isFocused());
    assertFalse(NativeInputCaptures.cancelFocused(root));
    assertEquals(0, leaf.attempts);
    assertTrue(leaf.captured);
  }

  @Test
  void absentFocusAndOrdinaryNativeChildrenKeepNormalEscapeBehavior() {
    var root = new Host();
    var leaf = new Leaf();
    root.children = List.of(leaf);
    assertFalse(NativeInputCaptures.cancelFocused(root));
    root.setFocused(leaf);
    leaf.captured = false;
    assertFalse(NativeInputCaptures.cancelFocused(root));
    assertEquals(1, leaf.attempts);
  }

  @Test
  void cyclicOrTooDeepForeignFocusTreesCannotCauseUnboundedTraversal() {
    var root = new Host();
    root.children = List.of(root);
    root.setFocused(root);
    assertFalse(NativeInputCaptures.cancelFocused(root));
    root = new Host();
    var next = root;
    for (int i = 0; i < 65; i++) {
      var child = new Host();
      next.children = List.of(child);
      next.setFocused(child);
      next = child;
    }
    var leaf = new Leaf();
    next.children = List.of(leaf);
    next.setFocused(leaf);
    assertFalse(NativeInputCaptures.cancelFocused(root));
    assertEquals(0, leaf.attempts);
    assertTrue(leaf.captured);
  }
}
