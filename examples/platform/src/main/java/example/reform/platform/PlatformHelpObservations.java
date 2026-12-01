package example.reform.platform;

import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.client.NativeScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

/** Passive scheduling observations for one exact fixture-owned native control. */
public final class PlatformHelpObservations {
  private static Screen screen;
  private static AbstractWidget widget;
  private static Object holder;
  private static long eligibleAt = -1, firstScheduledAt = -1;
  private static int refreshes, schedules;
  private static boolean hovered, focused, keyboard, eligible;
  private static JsonObject first;

  static void watch(AbstractWidget target, Screen owner) {
    screen = owner;
    widget = target;
    holder = null;
    eligibleAt = firstScheduledAt = -1;
    refreshes = schedules = 0;
    eligible = false;
    first = null;
  }

  private static boolean current() {
    return screen != null && NativeScreens.current(Minecraft.getInstance()) == screen;
  }

  public static void rendering(Object target, Object tooltip) {
    if (current() && target == widget) holder = tooltip;
  }

  public static void refresh(Object tooltip, boolean pointer, boolean focus) {
    if (!current() || holder != tooltip) return;
    refreshes++;
    hovered = pointer;
    focused = focus;
    keyboard = Minecraft.getInstance().getLastInputType().isKeyboard();
    boolean next = hovered || focused && keyboard;
    if (next != eligible) eligibleAt = next ? NativeClientProbe.millis() : -1;
    eligible = next;
  }

  public static void scheduled(Object tooltip) {
    if (!current() || holder != tooltip) return;
    schedules++;
    if (firstScheduledAt < 0) {
      firstScheduledAt = NativeClientProbe.millis();
      first = new JsonObject();
      first.addProperty("eligibleAtMillis", eligibleAt);
      first.addProperty("scheduledAtMillis", firstScheduledAt);
      first.addProperty("elapsedMillis", firstScheduledAt - eligibleAt);
      first.addProperty("hovered", hovered);
      first.addProperty("focused", focused);
      first.addProperty("keyboard", keyboard);
    }
  }

  static int count() {
    return schedules;
  }

  static JsonObject snapshot() {
    var result = new JsonObject();
    result.addProperty("clock", "native Util.getMillis");
    result.addProperty("refreshes", refreshes);
    result.addProperty("schedules", schedules);
    result.addProperty("currentScreen", current());
    result.addProperty("holderObserved", holder != null);
    result.addProperty("hovered", hovered);
    result.addProperty("focused", focused);
    result.addProperty("keyboard", keyboard);
    if (first != null) result.add("first", first.deepCopy());
    return result;
  }

  static void clear() {
    screen = null;
    widget = null;
    holder = null;
  }

  private PlatformHelpObservations() {}
}
