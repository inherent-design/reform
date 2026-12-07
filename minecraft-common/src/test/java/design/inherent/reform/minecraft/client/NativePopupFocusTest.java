package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;

class NativePopupFocusTest {
  private static class Target extends NativeViewport {
    List<Target> children;
    boolean focused;

    Target(Target... children) {
      this.children = List.of(children);
    }

    public List<? extends GuiEventListener> children() {
      return children;
    }

    public ScreenRectangle getRectangle() {
      return new ScreenRectangle(0, 0, 20, 20);
    }

    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
      return children.isEmpty()
          ? (focused ? null : ComponentPath.leaf(this))
          : super.nextFocusPath(event);
    }

    public ComponentPath getCurrentFocusPath() {
      return children.isEmpty()
          ? (focused ? ComponentPath.leaf(this) : null)
          : super.getCurrentFocusPath();
    }

    public void setFocused(boolean value) {
      if (children.isEmpty()) focused = value;
      else super.setFocused(value);
    }

    public boolean isFocused() {
      return children.isEmpty() ? focused : super.isFocused();
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}
  }

  @Test
  void traversalWrapsBothDirectionsWithinTheOriginalNestedTree() {
    var first = new Target();
    var second = new Target();
    var group = new Target(first, second);
    var modal = new Target(group);
    assertTrue(NativePopupFocus.tab(modal, true));
    assertSame(first, group.getFocused());
    assertTrue(NativePopupFocus.tab(modal, true));
    assertSame(second, group.getFocused());
    assertTrue(NativePopupFocus.tab(modal, true));
    assertSame(first, group.getFocused());
    assertTrue(NativePopupFocus.tab(modal, false));
    assertSame(second, group.getFocused());
    assertSame(group, modal.getFocused());
  }

  @Test
  void traversalSkipsAnIneligibleTargetAndDoesNotLeaveTheModalTree() {
    var disabled =
        new Target() {
          public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            return null;
          }
        };
    var actual = new Target();
    var modal = new Target(disabled, actual);
    assertTrue(NativePopupFocus.tab(modal, true));
    assertSame(actual, modal.getFocused());
    assertTrue(NativePopupFocus.tab(modal, false));
    assertSame(actual, modal.getFocused());
    assertFalse(disabled.isFocused());
  }

  @Test
  void aCustomPathCannotInstallAnUnattachedOrRecreatedEqualRole() {
    var detached = new Target();
    var actual = new Target();
    var modal =
        new Target(actual) {
          public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            return ComponentPath.path(this, ComponentPath.leaf(detached));
          }
        };
    assertFalse(NativePopupFocus.tab(modal, true));
    assertNull(modal.getFocused());
    assertFalse(detached.isFocused());
  }

  @Test
  void removalDuringPathSearchCannotReviveTheRemovedControl() {
    var target = new Target();
    var modal =
        new Target(target) {
          public ComponentPath nextFocusPath(FocusNavigationEvent event) {
            children = List.of();
            return ComponentPath.path(this, ComponentPath.leaf(target));
          }
        };
    assertFalse(NativePopupFocus.tab(modal, true));
    assertNull(modal.getFocused());
    assertFalse(target.isFocused());
  }
}
