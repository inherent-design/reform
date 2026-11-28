package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Actual native host/container dispatch and rebuild; no client initialization or drawing. */
@EnabledIfSystemProperty(named = "reform.model.minecraftVersion", matches = "1\\.21\\.1")
class FormHostInputRebuildTest {
  private static final int PRIMARY = InputConstants.MOUSE_BUTTON_LEFT;

  private static final class Control extends NativeViewport {
    final int left;
    boolean focused, held;
    int presses, drags, releases;
    Runnable pressed = () -> {}, dragged = () -> {};

    Control(int left) {
      this.left = left;
    }

    public List<? extends GuiEventListener> children() {
      return List.of();
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}

    public boolean isMouseOver(double x, double y) {
      return x >= left && x < left + 20 && y >= 0 && y < 20;
    }

    public boolean shouldTakeFocusAfterInteraction() {
      return true;
    }

    public void setFocused(boolean value) {
      focused = value;
    }

    public boolean isFocused() {
      return focused;
    }

    public boolean mouseClicked(double x, double y, int button) {
      if (button != PRIMARY || !isMouseOver(x, y)) return false;
      presses++;
      held = true;
      setFocused(true);
      pressed.run();
      return true;
    }

    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
      if (!held || button != PRIMARY) return false;
      drags++;
      dragged.run();
      return true;
    }

    public boolean mouseReleased(double x, double y, int button) {
      if (!held || button != PRIMARY) return false;
      held = false;
      releases++;
      return true;
    }
  }

  private static final class Panel extends ScrollFrame {
    final List<Control> controls;

    Panel(List<Control> controls) {
      super(100, 100, 0, 0, 0);
      this.controls = controls;
    }

    public List<? extends GuiEventListener> children() {
      return controls;
    }

    public boolean shouldTakeFocusAfterInteraction() {
      return true;
    }

    protected int getContentHeight() {
      return 200;
    }

    protected void drawBackground(FormCanvas canvas, float delta) {}

    protected void drawPanel(FormCanvas canvas, int relativeY, int x, int y) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}
  }

  private static final class Host extends FormHostScreen {
    final Control control = new Control(0), other = new Control(40);
    Panel panel;
    GuiEventListener bookmark;
    boolean admitted = true, redirect;
    int builds, buildsInsideCallback;

    Host() {
      super(Component.literal("Input rebuild test"));
      init();
      control.pressed = control.dragged = this::requestFromCallback;
    }

    private void requestFromCallback() {
      int before = builds;
      rebuildWidgets();
      buildsInsideCallback = builds - before;
    }

    protected void init() {
      builds++;
      clearWidgets();
      panel = new Panel(admitted ? List.of(control, other) : List.of(other));
      addRenderableWidget(panel);
      if (bookmark != null && panel.children().contains(bookmark)) panel.setFocused(bookmark);
      setFocused(panel);
    }

    protected void beforeRebuild() {
      bookmark = redirect ? other : panel.getFocused();
    }

    // No OS keyboard/initial-focus policy is needed for this native dispatch model.
    protected void setInitialFocus() {}

    void refresh() {
      rebuildWidgets();
    }
  }

  @Test
  void latestNativePointerNavigationWaitsForItsCallbackAndPendingRebuild() {
    var host = new Host();
    var original = host.panel;
    var insideCallback = new boolean[1];
    var selections = new int[1];
    host.control.pressed =
        () -> {
          insideCallback[0] = true;
          host.refresh();
          Runnable obsolete = () -> selections[0] += 100;
          Runnable selected =
              () -> {
                assertFalse(insideCallback[0]);
                assertNotSame(original, host.panel);
                selections[0]++;
                host.redirect = true;
                host.refresh();
              };
          if (!host.deferNavigation(obsolete)) obsolete.run();
          if (!host.deferNavigation(selected)) selected.run();
          insideCallback[0] = false;
        };
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertEquals(1, selections[0]);
    assertSame(host.other, host.panel.getFocused());
    assertFalse(host.isDragging());
    assertFalse(host.panel.isDragging());
    assertFalse(host.mouseDragged(45, 5, PRIMARY, 40, 0));
    assertEquals(0, host.other.drags);
  }

  @Test
  void failedNativePointerInputDoesNotPublishItsQueuedSelectionLater() {
    var host = new Host();
    var selections = new int[1];
    host.control.pressed =
        () -> {
          Runnable selected = () -> selections[0]++;
          if (!host.deferNavigation(selected)) selected.run();
          throw new IllegalStateException("Native callback refused");
        };
    assertThrows(IllegalStateException.class, () -> host.mouseClicked(5, 5, PRIMARY));
    host.tick();
    assertEquals(0, selections[0]);
  }

  @Test
  void reentrantTickCannotRevealSelectionBeforeNativePointerDispatchCompletes() {
    var host = new Host();
    var selections = new int[1];
    host.control.pressed =
        () -> {
          assertTrue(host.deferNavigation(() -> selections[0]++));
          host.tick();
          assertEquals(0, selections[0]);
        };
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertEquals(1, selections[0]);
  }

  @Test
  void nativePressFinishesBeforeRebuildAndSameControlKeepsCapture() {
    var host = new Host();
    var original = host.panel;
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertEquals(0, host.buildsInsideCallback);
    assertNotSame(original, host.panel);
    assertSame(host.control, host.panel.getFocused());
    assertTrue(host.control.isFocused());
    assertTrue(host.isDragging());
    assertTrue(host.panel.isDragging());
  }

  @Test
  void nativeDragMayRebuildAndReleaseOutsideStillReachesTheCapturedControlOnce() {
    var host = new Host();
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertTrue(host.mouseDragged(200, 200, PRIMARY, 195, 195));
    assertEquals(0, host.buildsInsideCallback);
    assertEquals(1, host.control.drags);
    assertTrue(host.panel.isDragging());
    assertTrue(host.mouseReleased(200, 200, PRIMARY));
    assertEquals(1, host.control.releases);
    assertFalse(host.control.held);
    assertFalse(host.isDragging());
    assertFalse(host.panel.isDragging());
  }

  @Test
  void removedNativeTargetCannotLendItsCaptureToAnotherCurrentControl() {
    var host = new Host();
    host.control.pressed =
        () -> {
          host.admitted = false;
          host.refresh();
        };
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertFalse(host.isDragging());
    assertFalse(host.panel.isDragging());
    assertFalse(host.mouseDragged(45, 5, PRIMARY, 40, 0));
    assertEquals(0, host.other.drags);
  }

  @Test
  void deliberatelyRedirectedFocusDoesNotInheritTheOldPointerCapture() {
    var host = new Host();
    host.control.pressed =
        () -> {
          host.redirect = true;
          host.refresh();
        };
    assertTrue(host.mouseClicked(5, 5, PRIMARY));
    assertSame(host.other, host.panel.getFocused());
    assertFalse(host.isDragging());
    assertFalse(host.panel.isDragging());
    assertFalse(host.mouseDragged(45, 5, PRIMARY, 40, 0));
  }

  @Test
  void retiredParentScrollbarMustNotBecomeItsRememberedChildsDrag() {
    var host = new Host();
    host.panel.setFocused(host.control);
    assertTrue(host.mouseClicked(96, 10, PRIMARY));
    assertTrue(host.isDragging());
    host.refresh();
    assertFalse(host.isDragging());
    assertFalse(host.panel.isDragging());
    assertFalse(host.mouseDragged(5, 5, PRIMARY, -91, -5));
    assertEquals(0, host.control.drags);
  }
}
