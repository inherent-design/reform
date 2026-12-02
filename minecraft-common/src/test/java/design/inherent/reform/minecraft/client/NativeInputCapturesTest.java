package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.components.events.*;
import org.junit.jupiter.api.Test;

/** Focus-path/routing policy only. Actual Screen Escape dispatch has a separate native fixture. */
class NativeInputCapturesTest {
  private static final class Leaf implements GuiEventListener, NativeCapturedInput {
    boolean focused, captured = true;
    int attempts;
    int drags, releases, button = InputConstants.MOUSE_BUTTON_RIGHT;
    double x, y, dx, dy;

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

    public boolean hasPointerCapture() {
      return captured;
    }

    public boolean dragCapturedPointer(double x, double y, int requested, double dx, double dy) {
      if (!focused || !captured || requested != button) return false;
      drags++;
      this.x = x;
      this.y = y;
      this.dx = dx;
      this.dy = dy;
      return true;
    }

    public boolean releaseCapturedPointer(int requested) {
      if (!focused || !captured || requested != button) return false;
      releases++;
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
  void explicitEscapeAndFocusInterruptionHaveDistinctTextEffectsOnTheSameFocusPath() {
    var root = new Host();
    class TextLeaf implements GuiEventListener, NativeCapturedInput {
      boolean focused;
      int interruptions, discards;

      public void setFocused(boolean value) {
        focused = value;
      }

      public boolean isFocused() {
        return focused;
      }

      public boolean cancelCapturedInteraction() {
        interruptions++;
        return false;
      }

      public boolean escapeCapturedInteraction() {
        discards++;
        return true;
      }
    }
    var text = new TextLeaf();
    root.children = List.of(text);
    root.setFocused(text);
    assertFalse(NativeInputCaptures.cancelFocused(root));
    assertEquals(1, text.interruptions);
    assertEquals(0, text.discards);
    assertTrue(NativeInputCaptures.escapeFocused(root));
    assertEquals(1, text.discards);
    root.children = List.of();
    assertFalse(NativeInputCaptures.escapeFocused(root));
    assertEquals(1, text.discards);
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

  @Test
  void rightButtonDragUsesOnlyTheAdmittedFocusPathWithoutNativeLeftDragging() {
    var root = new Host();
    var panel = new Host();
    var leaf = new Leaf();
    var sibling = new Leaf();
    root.children = List.of(panel);
    panel.children = List.of(leaf, sibling);
    root.setFocused(panel);
    panel.setFocused(leaf);
    assertFalse(root.isDragging());
    assertFalse(panel.isDragging());
    assertTrue(NativeInputCaptures.hasPointerCapture(root));
    assertTrue(NativeInputCaptures.focused(root, leaf));
    assertFalse(NativeInputCaptures.focused(root, sibling));
    assertTrue(
        NativeInputCaptures.drag(root, -500, 2000, InputConstants.MOUSE_BUTTON_RIGHT, -2.25, .125));
    assertEquals(-500, leaf.x);
    assertEquals(2000, leaf.y);
    assertEquals(-2.25, leaf.dx);
    assertEquals(.125, leaf.dy);
    assertEquals(1, leaf.drags);
    assertEquals(0, sibling.drags);
    assertFalse(root.isDragging());
  }

  @Test
  void onlyTheCapturedButtonCanReleaseAndItClearsParentDraggingExactlyOnce() {
    var root = new Host();
    var leaf = new Leaf();
    root.children = List.of(leaf);
    root.setFocused(leaf);
    root.setDragging(true);
    assertFalse(NativeInputCaptures.drag(root, 10, 10, InputConstants.MOUSE_BUTTON_LEFT, 1, 1));
    assertFalse(NativeInputCaptures.release(root, InputConstants.MOUSE_BUTTON_LEFT));
    assertTrue(root.isDragging());
    assertTrue(NativeInputCaptures.release(root, InputConstants.MOUSE_BUTTON_RIGHT));
    assertEquals(1, leaf.releases);
    assertFalse(root.isDragging());
    assertFalse(NativeInputCaptures.release(root, InputConstants.MOUSE_BUTTON_RIGHT));
    assertFalse(NativeInputCaptures.hasPointerCapture(root));
  }

  @Test
  void removedOrReplacedFocusCannotReceiveOldCapturedPointerEvents() {
    var root = new Host();
    var old = new Leaf();
    root.children = List.of(old);
    root.setFocused(old);
    root.children = List.of(new Leaf());
    assertFalse(NativeInputCaptures.hasPointerCapture(root));
    assertFalse(NativeInputCaptures.focused(root, old));
    assertFalse(NativeInputCaptures.drag(root, 10, 10, InputConstants.MOUSE_BUTTON_RIGHT, 1, 1));
    assertFalse(NativeInputCaptures.release(root, InputConstants.MOUSE_BUTTON_RIGHT));
    assertEquals(0, old.drags);
    assertEquals(0, old.releases);
  }

  @Test
  void departingPointerOwnerClearsItsNativeAncestorFlagsWithoutRequiringCaptureRelease() {
    var root = new Host();
    var panel = new Host();
    var leaf = new Leaf();
    root.children = List.of(panel);
    panel.children = List.of(leaf);
    root.setFocused(panel);
    panel.setFocused(leaf);
    root.setDragging(true);
    panel.setDragging(true);
    NativeInputCaptures.clearDragging(root, leaf);
    assertFalse(root.isDragging());
    assertFalse(panel.isDragging());
    assertTrue(leaf.captured, "Synchronous reflow still decides whether the proposal survives");
  }

  @Test
  void oldPointerCleanupCannotClearAnotherFocusedOwnersNativeDrag() {
    var root = new Host();
    var old = new Leaf();
    var replacement = new Leaf();
    root.children = List.of(old, replacement);
    root.setFocused(replacement);
    root.setDragging(true);
    NativeInputCaptures.clearDragging(root, old);
    assertTrue(root.isDragging());
    assertTrue(replacement.captured);
  }

  @Test
  void pointerQueriesAndRoutingRemainBoundedForCyclicFocus() {
    var root = new Host();
    root.children = List.of(root);
    root.setFocused(root);
    assertFalse(NativeInputCaptures.hasPointerCapture(root));
    assertFalse(NativeInputCaptures.focused(root, new Leaf()));
    assertFalse(NativeInputCaptures.drag(root, 0, 0, InputConstants.MOUSE_BUTTON_RIGHT, 0, 0));
    assertFalse(NativeInputCaptures.release(root, InputConstants.MOUSE_BUTTON_RIGHT));
  }
}
