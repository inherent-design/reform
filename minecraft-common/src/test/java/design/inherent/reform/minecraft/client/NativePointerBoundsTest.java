package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import org.junit.jupiter.api.Test;

class NativePointerBoundsTest {
  private abstract static class Handler extends NativeViewport {
    public void render(FormCanvas canvas, int x, int y, float delta) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}

    public boolean isMouseOver(double x, double y) {
      return x >= 0 && x < 20 && y >= 0 && y < 20;
    }
  }

  private static final class Target extends Handler {
    int calls, button;
    boolean accepted = true;
    Runnable clicked = () -> {};

    public List<? extends GuiEventListener> children() {
      return List.of();
    }

    public boolean mouseClicked(double x, double y, int button) {
      calls++;
      this.button = button;
      clicked.run();
      return accepted;
    }

    public boolean shouldTakeFocusAfterInteraction() {
      return true;
    }
  }

  private static final class Panel extends Handler {
    final List<Target> targets;
    final List<Target> offered;
    final boolean bounded;

    Panel(List<Target> targets, List<Target> offered, boolean bounded) {
      this.targets = List.copyOf(targets);
      this.offered = List.copyOf(offered);
      this.bounded = bounded;
    }

    public List<? extends GuiEventListener> children() {
      return targets;
    }

    protected boolean hasPointerBounds() {
      return bounded;
    }

    protected List<? extends GuiEventListener> pointerTargets(double x, double y) {
      return offered;
    }

    public void setFocused(GuiEventListener target) {
      if (target != null && !children().contains(target)) return;
      super.setFocused(target);
    }
  }

  @Test
  void filteredOfferPreservesTheCurrentNativeClickFocusAndDragAlgorithm() {
    for (boolean accepted : List.of(false, true)) {
      for (int button : List.of(0, 1)) {
        var originalTarget = new Target();
        originalTarget.accepted = accepted;
        var original = new Panel(List.of(originalTarget), List.of(), false);
        boolean result = original.mouseClicked(5, 5, button);

        var outside = new Target();
        var target = new Target();
        target.accepted = accepted;
        var bounded = new Panel(List.of(outside, target), List.of(target), true);
        assertEquals(result, bounded.mouseClicked(5, 5, button));
        assertEquals(0, outside.calls);
        assertEquals(1, target.calls);
        assertEquals(button, target.button);
        assertEquals(original.isDragging(), bounded.isDragging());
        assertEquals(original.getFocused() == originalTarget, bounded.getFocused() == target);
      }
    }
  }

  @Test
  void pointerFilteringDoesNotRemoveOtherArrangedProgrammaticFocusTargets() {
    var elsewhere = new Target();
    var clicked = new Target();
    var panel = new Panel(List.of(elsewhere, clicked), List.of(clicked), true);
    clicked.clicked =
        () -> {
          panel.setFocused(elsewhere);
          assertSame(elsewhere, panel.getFocused());
          assertEquals(List.of(elsewhere, clicked), panel.children());
        };
    assertTrue(panel.mouseClicked(5, 5, 0));
    assertEquals(1, clicked.calls);
    assertEquals(0, elsewhere.calls);
    assertSame(clicked, panel.getFocused(), "The native handler still applies its own final focus");
  }

  @Test
  void emptyPointerOfferInvokesNothingWithoutRemovingLogicalChildren() {
    var target = new Target();
    var panel = new Panel(List.of(target), List.of(), true);
    assertFalse(panel.mouseClicked(5, 5, 0));
    assertEquals(0, target.calls);
    assertNull(panel.getFocused());
    assertFalse(panel.isDragging());
    assertEquals(List.of(target), panel.children());
  }
}
