package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import org.junit.jupiter.api.Test;

/** Actual native container dispatch without a renderer or consumer replacement. */
class ScrollFrameInputTest {
  private static final class Child extends NativeViewport {
    int wheels, releases, width = 20;
    boolean accepts = true;

    public List<? extends GuiEventListener> children() {
      return List.of();
    }

    public void render(FormCanvas canvas, int x, int y, float delta) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}

    public boolean isMouseOver(double x, double y) {
      return x >= 0 && x < width && y >= 0 && y < 20;
    }

    public boolean shouldTakeFocusAfterInteraction() {
      return true;
    }

    public boolean mouseClicked(double x, double y, int button) {
      return accepts;
    }

    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
      wheels++;
      return accepts;
    }

    public boolean mouseReleased(double x, double y, int button) {
      releases++;
      return true;
    }
  }

  private static final class Frame extends ScrollFrame {
    final Child child = new Child();
    final int content;

    Frame(int content) {
      super(100, 100, 0, 0, 0);
      this.content = content;
    }

    public List<? extends GuiEventListener> children() {
      return List.of(child);
    }

    protected int getContentHeight() {
      return content;
    }

    protected void drawBackground(FormCanvas canvas, float delta) {}

    protected void drawPanel(FormCanvas canvas, int relativeY, int x, int y) {}

    public NarrationPriority narrationPriority() {
      return NarrationPriority.NONE;
    }

    public void updateNarration(NarrationElementOutput output) {}

    float offset() {
      return scrollDistance;
    }
  }

  @Test
  void childConsumesWheelWhenParentFits() {
    childConsumesWheel(100);
  }

  @Test
  void childConsumesWheelBeforeOverflowingParent() {
    childConsumesWheel(200);
  }

  private void childConsumesWheel(int content) {
    var frame = new Frame(content);
    assertTrue(frame.mouseScrolled(5, 5, 0, -1));
    assertEquals(1, frame.child.wheels);
    assertEquals(0, frame.offset());
    assertNull(frame.getFocused());
    assertFalse(frame.isDragging());
  }

  @Test
  void declinedChildFallsBackToParentWithoutInventingFocusOrMotion() {
    for (int content : List.of(100, 200)) {
      var frame = new Frame(content);
      frame.child.accepts = false;
      assertEquals(content > 100, frame.mouseScrolled(5, 5, 0, -1));
      assertEquals(1, frame.child.wheels);
      assertEquals(content > 100 ? 20 : 0, frame.offset());
      assertNull(frame.getFocused());
    }
  }

  @Test
  void horizontalChildWheelAndInvalidOrOutsideOffersKeepTheirActualBounds() {
    var frame = new Frame(200);
    assertTrue(frame.mouseScrolled(5, 5, 1, 0));
    assertEquals(1, frame.child.wheels);
    assertEquals(0, frame.offset());
    for (double[] delta :
        List.of(
            new double[] {0, 0},
            new double[] {Double.NaN, -1},
            new double[] {0, Double.POSITIVE_INFINITY}))
      assertFalse(frame.mouseScrolled(5, 5, delta[0], delta[1]));
    assertFalse(frame.mouseScrolled(-1, 5, 0, -1));
    assertEquals(1, frame.child.wheels);
    assertEquals(0, frame.offset());
  }

  @Test
  void viewportScrollbarGutterDoesNotOfferClippedChildInput() {
    var frame = new Frame(200);
    frame.child.width = 100;
    assertTrue(frame.mouseScrolled(98, 5, 0, -1));
    assertEquals(0, frame.child.wheels);
    assertEquals(20, frame.offset());
  }

  @Test
  void capturedChildReleaseOutsideIsDeliveredOnceAndEndsParentDrag() {
    var frame = new Frame(200);
    assertTrue(frame.mouseClicked(5, 5, InputConstants.MOUSE_BUTTON_LEFT));
    assertTrue(frame.isDragging());
    assertSame(frame.child, frame.getFocused());
    assertTrue(frame.mouseReleased(150, 150, InputConstants.MOUSE_BUTTON_LEFT));
    assertEquals(1, frame.child.releases);
    assertFalse(frame.isDragging());
  }
}
