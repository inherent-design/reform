package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual panel focus/scroll behavior over a finite prepared placement; no renderer or font. */
class FormPanelFocusRetentionTest {
  private record Fixture(FormPanel panel, AbstractWidget widget) {}

  private static Field field(Class<?> owner, String name) throws Exception {
    var field = owner.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }

  @SuppressWarnings({"rawtypes", "unchecked"})
  private Fixture fixture(float scroll) throws Exception {
    var panel = new FormPanel(null, 0, 0, 100, 100, false);
    var widget =
        Button.builder(Component.literal("Original control"), ignored -> {})
            .bounds(0, 20, 60, 20)
            .build();
    var placed = Class.forName(FormPanel.class.getName() + "$Positioned");
    var ctor =
        placed.getDeclaredConstructor(
            AbstractWidget.class, int.class, int.class, String.class, int.class, int.class);
    ctor.setAccessible(true);
    ((List) field(FormPanel.class, "positions").get(panel))
        .add(ctor.newInstance(widget, 0, 20, "original", 60, 20));
    field(FormPanel.class, "extent").setInt(panel, 1000);
    field(ScrollFrame.class, "scrollDistance").setFloat(panel, scroll);
    var position = FormPanel.class.getDeclaredMethod("position");
    position.setAccessible(true);
    position.invoke(panel);
    return new Fixture(panel, widget);
  }

  private float scroll(FormPanel panel) throws Exception {
    return field(ScrollFrame.class, "scrollDistance").getFloat(panel);
  }

  @Test
  void restoringRetainedFocusDoesNotUndoAnExplicitScroll() throws Exception {
    var f = fixture(300);
    f.panel.restoreFocus("original");
    assertSame(f.widget, f.panel.getFocused());
    assertTrue(f.widget.isFocused());
    assertEquals(300, scroll(f.panel), "Restoring a retained control is not navigation to it");
  }

  @Test
  void repeatedFocusRestorationDoesNotFightWheelScrolling() throws Exception {
    var f = fixture(0);
    f.panel.restoreFocus("original");
    for (int i = 0; i < 12; i++) {
      assertTrue(f.panel.mouseScrolled(50, 50, 0, -1));
      float requested = scroll(f.panel);
      f.panel.restoreFocus("original");
      assertEquals(requested, scroll(f.panel), "A background reflow must retain the scroll");
      assertSame(f.widget, f.panel.getFocused());
    }
    assertEquals(240, scroll(f.panel));
  }

  @Test
  void deliberateNativeFocusStillRevealsItsTarget() throws Exception {
    var f = fixture(300);
    f.panel.setFocused(f.widget);
    assertSame(f.widget, f.panel.getFocused());
    assertTrue(scroll(f.panel) < 300);
    assertTrue(f.widget.getY() >= 0 && f.widget.getY() + f.widget.getHeight() <= 100);
  }

  @Test
  void explicitKeyNavigationStillRevealsItsTarget() throws Exception {
    var f = fixture(300);
    f.panel.revealFocus("original");
    assertSame(f.widget, f.panel.getFocused());
    assertTrue(scroll(f.panel) < 300);
    assertTrue(f.widget.getY() >= 0 && f.widget.getY() + f.widget.getHeight() <= 100);
  }

  @Test
  void firstControlNavigationStillRevealsItsTarget() throws Exception {
    var f = fixture(300);
    assertTrue(f.panel.focusFirst(List.of(f.widget)));
    assertSame(f.widget, f.panel.getFocused());
    assertTrue(scroll(f.panel) < 300);
  }

  @Test
  void missingOrHiddenRestorationDoesNotMoveOrFocusAnotherControl() throws Exception {
    var f = fixture(300);
    f.panel.restoreFocus("absent");
    assertNull(f.panel.getFocused());
    f.widget.visible = false;
    f.panel.restoreFocus("original");
    assertNull(f.panel.getFocused());
    assertEquals(300, scroll(f.panel));
  }
}
