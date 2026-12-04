package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.presentation.FormGeometry;
import design.inherent.reform.presentation.ui.UiDisclosure;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Production alignment over committed row positions, without font or client initialization. */
class FormPanelFactsAlignmentTest {
  private static final class Control extends NativeChoiceWidget {
    Control() {
      super(Component.literal("Original control"));
    }

    protected void drawList(FormCanvas canvas) {}

    protected boolean listKey(int key) {
      return false;
    }

    protected boolean listClick(double x, double y, int button) {
      return false;
    }

    protected boolean listDrag(double x, double y, int button) {
      return false;
    }

    protected boolean listRelease() {
      return false;
    }

    protected Component listNarration() {
      return getMessage();
    }
  }

  private static Object record(String name, Object... arguments) throws Exception {
    var type = Class.forName(FormPanel.class.getName() + "$" + name);
    Constructor<?> constructor =
        Arrays.stream(type.getDeclaredConstructors())
            .filter(c -> c.getParameterCount() == arguments.length)
            .findFirst()
            .orElseThrow();
    constructor.setAccessible(true);
    return constructor.newInstance(arguments);
  }

  @SuppressWarnings("unchecked")
  private static <T> T field(FormPanel panel, String name) throws Exception {
    var field = FormPanel.class.getDeclaredField(name);
    field.setAccessible(true);
    return (T) field.get(panel);
  }

  private static Object component(Object record, String name) throws Exception {
    var method = record.getClass().getDeclaredMethod(name);
    method.setAccessible(true);
    return method.invoke(record);
  }

  private record Fixture(
      FormPanel panel,
      Object row,
      Control control,
      List<EntryFactWidget> facts,
      AbstractWidget unrelated) {
    void align(int height) throws Exception {
      var method = FormPanel.class.getDeclaredMethod("alignControls", row.getClass(), int.class);
      method.setAccessible(true);
      method.invoke(panel, row, height);
    }

    int y(AbstractWidget widget) throws Exception {
      for (var position : FormPanelFactsAlignmentTest.<List<Object>>field(panel, "positions"))
        if (component(position, "widget") == widget) return (int) component(position, "y");
      throw new AssertionError("Original widget was replaced");
    }
  }

  private static Fixture fixture(boolean stacked, boolean withFacts) throws Exception {
    var panel = new FormPanel(null, 0, 0, 220, 180, false);
    var control = new Control();
    var unrelated = new Control();
    var row =
        record(
            "Row",
            "field",
            Component.literal("Field"),
            Component.empty(),
            List.of(control),
            false,
            null,
            true,
            0,
            null,
            List.of(new FormGeometry.Size(50, 20)),
            ClientTheme.standard(),
            ClientTheme.TextRole.LABEL,
            UiDisclosure.OPEN,
            UiDisclosure.OPEN);
    List<Object> layout = field(panel, "layout");
    layout.add(
        record(
            "Layout",
            row,
            10,
            100,
            90,
            100,
            30,
            0,
            0,
            stacked,
            24,
            withFacts ? Component.literal("Footer") : Component.empty()));
    List<Object> positions = field(panel, "positions");
    positions.add(record("Positioned", control, 10, 100, "field/control", 50, 20));
    positions.add(record("Positioned", unrelated, 130, 320, "other/control", 50, 20));
    var facts = new ArrayList<EntryFactWidget>();
    if (withFacts) {
      panel.entryFacts(
          "field",
          new ClientEntryFacts(
              List.of(
                  ClientEntryFacts.applicability(
                      ClientEntryFacts.Applicability.SERVER, Component.empty()),
                  ClientEntryFacts.application(
                      ClientEntryFacts.Application.VIEW_REOPEN, Component.empty())),
              Optional.of(
                  new ClientEntryFacts.Status(
                      ClientEntryFacts.State.UNAVAILABLE,
                      Component.literal("Wrapped status"),
                      Component.empty()))));
      Map<String, List<EntryFactWidget>> owned = field(panel, "entryFactWidgets");
      facts.addAll(owned.get("field"));
      positions.add(record("Positioned", facts.get(0), 10, 124, "field/facts/0", 80, 10));
      positions.add(record("Positioned", facts.get(1), 10, 136, "field/facts/1", 80, 20));
      positions.add(record("Positioned", facts.get(2), 10, 160, "field/status", 100, 20));
    }
    return new Fixture(panel, row, control, facts, unrelated);
  }

  @Test
  void alignedGroupMovesFactsAndWrappedStatusBelowTheOriginalControl() throws Exception {
    var fixture = fixture(false, true);
    fixture.align(130);
    assertEquals(120, fixture.y(fixture.control));
    assertEquals(
        List.of(164, 176, 200),
        fixture.facts.stream()
            .map(
                widget -> {
                  try {
                    return fixture.y(widget);
                  } catch (Exception e) {
                    throw new AssertionError(e);
                  }
                })
            .toList());
    assertTrue(fixture.y(fixture.facts.getFirst()) >= fixture.y(fixture.control) + 20);
    assertEquals(320, fixture.y(fixture.unrelated));
    List<Object> layout = field(fixture.panel, "layout");
    assertEquals(64, component(layout.getFirst(), "metadataY"));
  }

  @Test
  void stackedAndRepeatedAlignmentUseTheFullFooterDeltaWithoutReplacingWidgets() throws Exception {
    var fixture = fixture(true, true);
    fixture.align(130);
    assertEquals(140, fixture.y(fixture.control));
    assertEquals(164, fixture.y(fixture.facts.getFirst()));
    fixture.align(130);
    assertEquals(164, fixture.y(fixture.facts.getFirst()));
    fixture.align(150);
    assertEquals(160, fixture.y(fixture.control));
    assertEquals(184, fixture.y(fixture.facts.getFirst()));
    assertEquals(220, fixture.y(fixture.facts.getLast()));
    assertEquals(320, fixture.y(fixture.unrelated));
  }

  @Test
  void rowsWithoutFactsRetainExistingControlAlignment() throws Exception {
    var fixture = fixture(false, false);
    fixture.align(130);
    assertEquals(120, fixture.y(fixture.control));
    assertEquals(320, fixture.y(fixture.unrelated));
  }
}
