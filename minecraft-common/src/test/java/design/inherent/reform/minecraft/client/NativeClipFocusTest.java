package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.FormGeometry;
import java.util.List;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;

class NativeClipFocusTest {
  private static final FormGeometry.Placement CLIP = new FormGeometry.Placement(0, 0, 20, 20);

  private static class Target extends NativeViewport {
    final int x;
    final List<Target> children;
    boolean leafFocused;

    Target(int x, Target... children) {
      this.x = x;
      this.children = List.of(children);
    }

    public List<? extends GuiEventListener> children() {
      return children;
    }

    public ScreenRectangle getRectangle() {
      return new ScreenRectangle(x, 0, 10, 10);
    }

    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
      return children.isEmpty()
          ? (isFocused() ? null : ComponentPath.leaf(this))
          : super.nextFocusPath(event);
    }

    public void setFocused(boolean focused) {
      if (children.isEmpty()) leafFocused = focused;
      else super.setFocused(focused);
    }

    public boolean isFocused() {
      return children.isEmpty() ? leafFocused : super.isFocused();
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}
  }

  @Test
  void customNativePathIsPreservedAndAppliedToTheActualNestedTargets() {
    var leaf = new Target(5);
    var group = new Target(0, leaf);
    var owner = new Target(0, group);
    var event = new FocusNavigationEvent.TabNavigation(true);
    var path =
        NativeClipFocus.next(
            owner,
            event,
            target -> NativeClipFocus.within(CLIP, () -> target.nextFocusPath(event)));
    assertNotNull(path);
    path.applyFocus(true);
    assertSame(group, owner.getFocused());
    assertSame(leaf, group.getFocused());
    assertTrue(leaf.isFocused());
  }

  @Test
  void rejectedHiddenCustomPathLeavesOtherNativeFocusCandidatesAvailable() {
    var hidden = new Target(30);
    var group = new Target(0, hidden);
    var visible = new Target(5);
    var owner = new Target(0, group, visible);
    var event = new FocusNavigationEvent.TabNavigation(true);
    var path =
        NativeClipFocus.next(
            owner,
            event,
            target -> NativeClipFocus.within(CLIP, () -> target.nextFocusPath(event)));
    assertNotNull(path);
    path.applyFocus(true);
    assertSame(visible, owner.getFocused());
    assertNull(group.getFocused());
    assertFalse(hidden.isFocused());
    assertEquals(List.of(group, visible), owner.children());
  }

  @Test
  void intermediateNativeContainersNeedNoInventedLeafGeometry() {
    var leaf = new Target(5);
    var intermediate =
        new Target(0, leaf) {
          public ScreenRectangle getRectangle() {
            return ScreenRectangle.empty();
          }
        };
    var path = ComponentPath.path(intermediate, ComponentPath.leaf(leaf));
    assertSame(path, NativeClipFocus.within(CLIP, () -> path));
  }

  @Test
  void nativeTabOrderAndExistingFocusArePreservedWithoutFiltering() {
    var first = new Target(0);
    var middle = new Target(5);
    var last = new Target(10);
    var owner = new Target(0, first, middle, last);
    ComponentPath.path(owner, ComponentPath.leaf(middle)).applyFocus(true);
    for (boolean forward : List.of(false, true)) {
      var event = new FocusNavigationEvent.TabNavigation(forward);
      var original = owner.nextFocusPath(event);
      assertEquals(
          original, NativeClipFocus.next(owner, event, target -> target.nextFocusPath(event)));
      assertSame(middle, owner.getFocused(), "Searching does not install a speculative focus");
    }
  }

  @Test
  void nestedTraversalCannotWidenTheClipAndAlwaysRestoresThePriorContext() {
    var target = new Target(30);
    assertTrue(NativeClipFocus.visible(target));
    assertNull(
        NativeClipFocus.within(
            CLIP,
            () -> {
              assertFalse(NativeClipFocus.visible(target));
              assertNull(
                  NativeClipFocus.within(
                      new FormGeometry.Placement(0, 0, 100, 100),
                      () -> ComponentPath.leaf(target)));
              assertFalse(NativeClipFocus.visible(target));
              return ComponentPath.leaf(target);
            }));
    assertTrue(NativeClipFocus.visible(target));
    var failure = new IllegalStateException("native focus failure");
    assertSame(
        failure,
        assertThrows(
            IllegalStateException.class,
            () ->
                NativeClipFocus.within(
                    CLIP,
                    () -> {
                      throw failure;
                    })));
    assertTrue(NativeClipFocus.visible(target));
  }
}
