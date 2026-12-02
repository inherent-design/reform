package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.junit.jupiter.api.Test;

/** Native container identity/routing policy; the actual mount/resize has a separate game probe. */
class NativeInputReflowTest {
  private static final class Leaf implements GuiEventListener, NativeCapturedInput {
    boolean focused, captured;

    public void setFocused(boolean value) {
      focused = value;
    }

    public boolean isFocused() {
      return focused;
    }

    public boolean hasPointerCapture() {
      return captured;
    }

    public boolean cancelCapturedInteraction() {
      boolean previous = captured;
      captured = false;
      return previous;
    }
  }

  private static final class Host extends AbstractContainerEventHandler {
    List<? extends GuiEventListener> children;

    Host(GuiEventListener child) {
      children = List.of(child);
      setFocused(child);
      setDragging(true);
    }

    public List<? extends GuiEventListener> children() {
      return children;
    }
  }

  @Test
  void sameAdmittedChildRestoresOriginalNativeFocusAndDraggingExactlyOnce() {
    var leaf = new Leaf();
    var host = new Host(leaf);
    var calls = new AtomicInteger();
    var transition =
        new NativeInputReflow(
            host,
            leaf,
            keep -> {
              calls.incrementAndGet();
              assertTrue(keep);
              return true;
            });
    assertTrue(transition.retaining());
    transition.run(
        () -> {
          host.children = List.of();
          host.setFocused(null);
          host.setDragging(false);
          host.children = List.of(leaf);
        });
    assertSame(leaf, host.getFocused());
    assertTrue(leaf.isFocused());
    assertTrue(host.isDragging());
    assertFalse(transition.retaining());
    transition.focusChanged(new Leaf());
    assertEquals(1, calls.get());
  }

  @Test
  void directPointerCaptureSurvivesReflowWithoutBorrowingNativeLeftDragging() {
    var leaf = new Leaf();
    leaf.captured = true;
    var host = new Host(leaf);
    host.setDragging(false);
    var transition = NativeInputReflow.begin(host);
    assertTrue(transition.retaining());
    transition.run(
        () -> {
          host.setFocused(null);
          host.children = List.of();
          host.children = List.of(leaf);
        });
    assertSame(leaf, host.getFocused());
    assertTrue(leaf.isFocused());
    assertTrue(leaf.captured);
    assertFalse(host.isDragging());
  }

  @Test
  void replacedDirectPointerTargetCancelsItsOriginalProposal() {
    var old = new Leaf();
    old.captured = true;
    var host = new Host(old);
    var transition = NativeInputReflow.begin(host);
    transition.run(
        () -> {
          host.setFocused(null);
          host.children = List.of(new Leaf());
        });
    assertFalse(old.captured);
    assertNull(host.getFocused());
    assertFalse(host.isDragging());
  }

  @Test
  void lostHostAdmissionCannotRestoreAnOtherwiseUnchangedChild() {
    var leaf = new Leaf();
    leaf.captured = true;
    var host = new Host(leaf);
    var admitted = new AtomicBoolean(true);
    var transition =
        new NativeInputReflow(
            host,
            leaf,
            keep -> {
              if (!keep) leaf.cancelCapturedInteraction();
              return keep;
            },
            admitted::get);
    transition.run(() -> admitted.set(false));
    assertFalse(leaf.captured);
    assertNull(host.getFocused());
    assertFalse(host.isDragging());
  }

  @Test
  void replacementChildCannotInheritOldFocusOrCapture() {
    var old = new Leaf();
    var replacement = new Leaf();
    var host = new Host(old);
    var kept = new AtomicBoolean(true);
    var transition = new NativeInputReflow(host, old, keep -> kept.getAndSet(keep));
    transition.run(
        () -> {
          host.setFocused(null);
          host.children = List.of(replacement);
        });
    assertFalse(kept.get());
    assertNull(host.getFocused());
    assertFalse(replacement.isFocused());
    assertFalse(host.isDragging());
  }

  @Test
  void explicitOtherFocusCancelsBeforeItsCallbackAndIsNeverOverwritten() {
    var old = new Leaf();
    var other = new Leaf();
    var host = new Host(old);
    host.children = List.of(old, other);
    var cancelled = new AtomicBoolean();
    var calls = new AtomicInteger();
    var transition =
        new NativeInputReflow(
            host,
            old,
            keep -> {
              assertFalse(keep);
              cancelled.set(true);
              calls.incrementAndGet();
              return false;
            });
    transition.run(
        () -> {
          transition.focusChanged(other);
          assertTrue(cancelled.get());
          host.setFocused(other);
        });
    assertSame(other, host.getFocused());
    assertEquals(1, calls.get());
    assertFalse(host.isDragging());
  }

  @Test
  void withdrawnCaptureRefusesRestorationEvenWithSameAttachedChild() {
    var leaf = new Leaf();
    var host = new Host(leaf);
    var transition = new NativeInputReflow(host, leaf, keep -> false);
    transition.run(() -> host.setFocused(null));
    assertNull(host.getFocused());
    assertFalse(host.isDragging());
  }

  @Test
  void failedRebuildCancelsAndPreservesItsOriginalFailure() {
    var leaf = new Leaf();
    var host = new Host(leaf);
    var failure = new IllegalStateException("resize failed");
    var cleanup = new IllegalStateException("retirement failed");
    var transition =
        new NativeInputReflow(
            host,
            leaf,
            keep -> {
              assertFalse(keep);
              throw cleanup;
            });
    var actual =
        assertThrows(
            IllegalStateException.class,
            () ->
                transition.run(
                    () -> {
                      throw failure;
                    }));
    assertSame(failure, actual);
    assertArrayEquals(new Throwable[] {cleanup}, actual.getSuppressed());
    assertNull(host.getFocused());
    assertFalse(host.isDragging());
  }

  @Test
  void foreignFocusProposalCannotCancelTheActualRetainedCapture() {
    var leaf = new Leaf();
    var host = new Host(leaf);
    var calls = new AtomicInteger();
    var transition =
        new NativeInputReflow(
            host,
            leaf,
            keep -> {
              calls.incrementAndGet();
              assertTrue(keep);
              return true;
            });
    transition.focusChanged(new Leaf());
    assertTrue(transition.retaining());
    assertEquals(0, calls.get());
    transition.run(() -> {});
    assertSame(leaf, host.getFocused());
    assertTrue(host.isDragging());
    assertEquals(1, calls.get());
  }

  @Test
  void ordinaryResizeRetainsNativeInitialFocusPolicy() {
    var old = new Leaf();
    var other = new Leaf();
    var host = new Host(old);
    host.children = List.of(old, other);
    var transition =
        new NativeInputReflow(
            host,
            null,
            ignored -> {
              fail("No retained target owns this ordinary native resize");
              return false;
            });
    assertFalse(transition.retaining());
    transition.run(() -> host.setFocused(other));
    assertSame(other, host.getFocused());
  }
}
