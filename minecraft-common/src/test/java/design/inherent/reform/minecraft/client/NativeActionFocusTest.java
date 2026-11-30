package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class NativeActionFocusTest {
  private record Key(String destination, String owner, String action) {}

  private NativeNavigationButton button(AtomicInteger calls) {
    return new NativeNavigationButton(
        Component.literal("Repeated caption"), 20, calls::incrementAndGet) {
      protected void renderNavigation(FormCanvas canvas, int x, int y, float delta) {}
    };
  }

  @Test
  void replacementRestoresOnlyTheExplicitScopedActionWithoutInvokingIt() {
    var calls = new AtomicInteger();
    var focus = new NativeActionFocus<Key>(4);
    var old = button(calls);
    var key = new Key("appearance", "owner-a", "save");
    focus.register(key, old);
    focus.preserve(old);
    focus.begin();
    var replacement = button(calls);
    focus.register(new Key("appearance", "owner-b", "save"), button(calls));
    focus.register(new Key("other-page", "owner-a", "save"), button(calls));
    focus.register(key, replacement);
    assertSame(replacement, focus.restore(List.of(replacement)::contains).orElseThrow());
    assertTrue(focus.restore(widget -> true).isEmpty());
    assertEquals(0, calls.get());
  }

  @Test
  void unavailableOrDetachedTargetsCannotReceiveFocusAndDoNotReplayLater() {
    for (int refusal = 0; refusal < 4; refusal++) {
      var calls = new AtomicInteger();
      var focus = new NativeActionFocus<String>(1);
      var old = button(calls);
      focus.register("back", old);
      focus.preserve(old);
      focus.begin();
      var replacement = button(calls);
      if (refusal != 0) focus.register("back", replacement);
      replacement.active = refusal != 1;
      replacement.visible = refusal != 2;
      boolean attached = refusal != 3;
      assertTrue(focus.restore(widget -> attached).isEmpty());
      replacement.active = true;
      replacement.visible = true;
      assertTrue(focus.restore(widget -> true).isEmpty());
      assertEquals(0, calls.get());
    }
  }

  @Test
  void duplicateKeysWidgetsAndExhaustionRefuseWithoutReplacingAnAdmittedTarget() {
    var calls = new AtomicInteger();
    var focus = new NativeActionFocus<String>(1);
    var admitted = button(calls);
    focus.register("back", admitted);
    assertThrows(IllegalArgumentException.class, () -> focus.register("back", button(calls)));
    assertThrows(IllegalArgumentException.class, () -> focus.register("forward", admitted));
    assertThrows(IllegalStateException.class, () -> focus.register("forward", button(calls)));
    focus.preserve(admitted);
    assertSame(admitted, focus.restore(widget -> widget == admitted).orElseThrow());
    assertEquals(0, calls.get());
  }

  @Test
  void unrelatedFocusAndRetirementClearTheBookmark() {
    var focus = new NativeActionFocus<String>(1);
    var control = button(new AtomicInteger());
    focus.register("back", control);
    focus.preserve(control);
    focus.preserve(button(new AtomicInteger()));
    assertTrue(focus.restore(widget -> true).isEmpty());
    focus.preserve(control);
    focus.clear();
    focus.register("back", control);
    assertTrue(focus.restore(widget -> true).isEmpty());
  }
}
