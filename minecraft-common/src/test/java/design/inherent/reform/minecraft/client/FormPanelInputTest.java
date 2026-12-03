package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual form dispatch with committed layout, without client initialization or rendering. */
class FormPanelInputTest {
  private static final int PRIMARY = InputConstants.MOUSE_BUTTON_LEFT;

  private static final class Child extends NativeChoiceWidget {
    int drags;

    Child() {
      super(Component.literal("Focused control"));
      setWidth(20);
      setHeight(20);
    }

    protected void drawList(FormCanvas canvas) {}

    protected boolean listKey(int key) {
      return false;
    }

    protected boolean listClick(double x, double y, int button) {
      return button == PRIMARY;
    }

    protected boolean listDrag(double x, double y, int button) {
      if (button != PRIMARY) return false;
      drags++;
      return true;
    }

    protected boolean listRelease() {
      return true;
    }

    protected Component listNarration() {
      return getMessage();
    }
  }

  private static FormPanel panel(Child child) throws ReflectiveOperationException {
    var panel = new FormPanel(null, 0, 0, 100, 100, false);
    // Install layout only; all click, focus, capture, and drag routing below is production code.
    var positioned = Class.forName(FormPanel.class.getName() + "$Positioned");
    var constructor =
        positioned.getDeclaredConstructor(
            AbstractWidget.class, int.class, int.class, String.class, int.class, int.class);
    constructor.setAccessible(true);
    var positions = FormPanel.class.getDeclaredField("positions");
    positions.setAccessible(true);
    @SuppressWarnings("unchecked")
    var layout = (List<Object>) positions.get(panel);
    layout.add(constructor.newInstance(child, 4, 4, "test:child", 20, 20));
    var extent = FormPanel.class.getDeclaredField("extent");
    extent.setAccessible(true);
    extent.setInt(panel, 300);
    panel.setFocused(child);
    return panel;
  }

  @Test
  void scrollbarDragKeepsCaptureAheadOfTheRememberedFocusedChild() throws Exception {
    var child = new Child();
    var panel = panel(child);
    assertSame(child, panel.getFocused());
    assertTrue(panel.mouseClicked(98, 8, PRIMARY));
    assertTrue(panel.scrollbarDragging());
    assertSame(child, panel.getFocused());
    assertTrue(panel.mouseDragged(98, 28, PRIMARY, 0, 20));
    assertTrue(panel.scroll() > 0, "The held thumb must move the form viewport");
    assertEquals(0, child.drags, "The remembered child did not receive the scrollbar press");
    assertTrue(panel.mouseReleased(150, 150, PRIMARY));
    assertFalse(panel.scrollbarDragging());
    assertFalse(panel.isDragging());
    float released = panel.scroll();
    assertFalse(panel.mouseDragged(98, 48, PRIMARY, 0, 20));
    assertEquals(released, panel.scroll());
    assertEquals(0, child.drags);
  }

  @Test
  void ordinaryCapturedChildStillReceivesDragOutsideTheViewport() throws Exception {
    var child = new Child();
    var panel = panel(child);
    panel.setDragging(true);
    assertFalse(panel.scrollbarDragging());
    assertTrue(panel.mouseDragged(150, 150, PRIMARY, 20, 20));
    assertEquals(1, child.drags);
    assertEquals(0, panel.scroll());
    assertTrue(panel.mouseReleased(150, 150, PRIMARY));
    assertFalse(panel.isDragging());
  }

  @Test
  void cancelledScrollbarCaptureCannotMoveThePanelOrDragItsRememberedChild() throws Exception {
    var child = new Child();
    var panel = panel(child);
    assertTrue(panel.mouseClicked(98, 8, PRIMARY));
    panel.cancelPointerCapture();
    assertFalse(panel.mouseDragged(98, 28, PRIMARY, 0, 20));
    assertEquals(0, panel.scroll());
    assertEquals(0, child.drags);
  }
}
