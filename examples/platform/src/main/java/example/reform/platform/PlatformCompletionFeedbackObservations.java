package example.reform.platform;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import design.inherent.reform.minecraft.client.NativeScreens;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;

/** Passive original canvas text/clip observations for the owned completion feedback regression. */
public final class PlatformCompletionFeedbackObservations {
  private record Box(int left, int top, int right, int bottom) {
    Box intersect(Box other) {
      return new Box(
          Math.max(left, other.left),
          Math.max(top, other.top),
          Math.min(right, other.right),
          Math.min(bottom, other.bottom));
    }

    boolean contains(Box other) {
      return other.left >= left
          && other.top >= top
          && other.right <= right
          && other.bottom <= bottom;
    }

    JsonObject json() {
      var value = new JsonObject();
      value.addProperty("left", left);
      value.addProperty("top", top);
      value.addProperty("right", right);
      value.addProperty("bottom", bottom);
      return value;
    }
  }

  private static Screen screen;
  private static String title = "", status = "";
  private static long frame = -1;
  private static final ArrayDeque<Box> clips = new ArrayDeque<>();
  private static final List<String> texts = new ArrayList<>();
  private static JsonArray lines = new JsonArray();
  private static Box popup;
  private static boolean contained;
  private static boolean glyphProbe;
  private static long rootPaintFrame = -1;
  private static int activeRootPaints;
  private static long focusLosses;

  static void begin(Screen owner, String label, String message) {
    screen = owner;
    title = label;
    status = message;
    frame = -1;
    rootPaintFrame = -1;
    activeRootPaints = 0;
    focusLosses = 0;
    glyphProbe = true;
  }

  static void end() {
    screen = null;
    title = status = "";
    clips.clear();
    texts.clear();
    lines = new JsonArray();
    popup = null;
    glyphProbe = false;
  }

  private static boolean current() {
    if (!glyphProbe || screen == null || NativeScreens.current(Minecraft.getInstance()) != screen)
      return false;
    long next = PlatformFrameObservations.sequence();
    if (next != frame) {
      frame = next;
      clips.clear();
      texts.clear();
      lines = new JsonArray();
      popup = null;
      contained = true;
    }
    return true;
  }

  public static void clip(int left, int top, int right, int bottom) {
    if (!current()) return;
    var next = new Box(left, top, right, bottom);
    clips.push(clips.isEmpty() ? next : clips.peek().intersect(next));
  }

  public static void unclip() {
    if (current() && !clips.isEmpty()) clips.pop();
  }

  public static void text(Font font, FormattedCharSequence text, int x, int y, int color) {
    if (!current()) return;
    var literal = new StringBuilder();
    text.accept(
        (index, style, cp) -> {
          if (literal.length() > 1024) return false;
          literal.appendCodePoint(cp);
          return true;
        });
    text(literal.toString(), font.width(text), font.lineHeight, x, y, color);
  }

  public static void text(Font font, String text, int x, int y, int color) {
    if (current()) text(text, font.width(text), font.lineHeight, x, y, color);
  }

  private static void text(String text, int width, int height, int x, int y, int color) {
    if (text.equals(title)) popup = clips.peek();
    if (popup == null
        || !popup.equals(clips.peek())
        || color != 0xffcccccc
        || text.isBlank()
        || !status.contains(text.strip())
        || texts.size() >= 32) return;
    var bounds = new Box(x, y, x + width, y + height);
    contained &= popup.contains(bounds);
    texts.add(text.strip());
    var line = new JsonObject();
    line.addProperty("text", text);
    line.add("bounds", bounds.json());
    line.add("clip", popup.json());
    line.addProperty("contained", popup.contains(bounds));
    lines.add(line);
  }

  static JsonObject snapshot() {
    var value = new JsonObject();
    value.addProperty("frame", frame);
    value.addProperty("title", title);
    value.addProperty("status", status);
    value.addProperty("completeStatus", String.join(" ", texts).equals(status));
    value.addProperty("lineCount", texts.size());
    value.addProperty("allTextWithinClip", !texts.isEmpty() && contained);
    value.add("lines", lines.deepCopy());
    return value;
  }

  static boolean paintedAtCompletedFrame() {
    return frame == PlatformFrameObservations.sequence() - 1
        && !texts.isEmpty()
        && contained
        && String.join(" ", texts).equals(status);
  }

  static void suspendGlyphProbe() {
    glyphProbe = false;
  }

  public static void completedRootPaint() {
    var client = Minecraft.getInstance();
    if (screen == null || NativeScreens.current(client) != screen) return;
    long current = PlatformFrameObservations.sequence();
    if (rootPaintFrame == current) return;
    rootPaintFrame = current;
    if (client.isWindowActive()) activeRootPaints++;
    else {
      activeRootPaints = 0;
      focusLosses++;
    }
  }

  static boolean rootPaintedAtCompletedFrame() {
    return rootPaintFrame == PlatformFrameObservations.sequence() - 1
        && activeRootPaints >= 4
        && Minecraft.getInstance().isWindowActive();
  }

  static long rootPaintFrame() {
    return rootPaintFrame;
  }

  static long focusLosses() {
    return focusLosses;
  }

  private PlatformCompletionFeedbackObservations() {}
}
