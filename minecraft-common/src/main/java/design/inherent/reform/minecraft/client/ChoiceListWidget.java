package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.minecraft.client.ui.ChoiceListData;
import design.inherent.reform.presentation.ThemeValues.Role;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** One native focus target with a bounded prepared row window. Rendering reads no source. */
final class ChoiceListWidget extends NativeChoiceWidget {
  private record Cell(int index, Component title) {}

  private ChoiceListData data = new ChoiceListData("", List.of(), OptionalLong.empty());
  private List<Cell> cells = List.of();
  private Set<String> accepted = Set.of();
  private Optional<String> selected = Optional.empty();
  private ClientTheme theme = ClientTheme.standard();
  private int first, rowHeight = 20, shown = 4, overscan = 2;
  private boolean dragging, segmented;
  private long acceptedRevision;
  private Runnable viewportChanged = () -> {};
  private design.inherent.reform.minecraft.client.ui.ChoiceListParts.Boundary boundary;

  Optional<design.inherent.reform.minecraft.client.ui.ChoiceListParts.Boundary> takeBoundary() {
    var next = boundary;
    boundary = null;
    return Optional.ofNullable(next);
  }

  private void boundary(int direction) {
    if (direction < 0 && first <= overscan && data.before())
      boundary = design.inherent.reform.minecraft.client.ui.ChoiceListParts.Boundary.BEFORE;
    if (direction > 0 && first + shown + overscan >= data.items().size() && data.after())
      boundary = design.inherent.reform.minecraft.client.ui.ChoiceListParts.Boundary.AFTER;
  }

  private Consumer<String> navigation = ignored -> {};
  private BiConsumer<String, Boolean> acceptance = (key, keyboard) -> {};

  ChoiceListWidget(Component label) {
    super(label);
  }

  void prepare(
      ChoiceListData next,
      Optional<String> activeKey,
      Set<String> acceptedKeys,
      int rows,
      int extra,
      ClientTheme theme,
      Consumer<String> navigate,
      Consumer<String> accept) {
    prepare(
        next,
        activeKey,
        acceptedKeys,
        rows,
        extra,
        theme,
        navigate,
        (key, keyboard) -> accept.accept(key));
  }

  void prepare(
      ChoiceListData next,
      Optional<String> activeKey,
      Set<String> acceptedKeys,
      int rows,
      int extra,
      ClientTheme theme,
      Consumer<String> navigate,
      BiConsumer<String, Boolean> accept) {
    segmented = false;
    shown = rows;
    overscan = extra;
    this.theme = theme;
    rowHeight = Math.max(20, theme.values().value(Role.CONTROL_HEIGHT));
    navigation = navigate;
    acceptance = accept;
    setHeight(shown * rowHeight);
    observe(next, activeKey, acceptedKeys);
  }

  void prepareSegments(
      ChoiceListData next, Optional<String> value, ClientTheme theme, Consumer<String> request) {
    segmented = true;
    first = 0;
    shown = 8;
    overscan = 0;
    this.theme = theme;
    rowHeight = Math.max(20, theme.values().value(Role.CONTROL_HEIGHT));
    navigation = ignored -> {};
    acceptance = (key, keyboard) -> request.accept(key);
    setHeight(rowHeight);
    observe(next, value, value.map(Set::of).orElse(Set.of()));
  }

  void acceptedRevision(long revision) {
    acceptedRevision = revision;
  }

  long acceptedRevision() {
    return acceptedRevision;
  }

  int segmentPreferredWidth() {
    var font = Minecraft.getInstance().font;
    return data.items().size()
        * data.items().stream().mapToInt(i -> font.width(i.title()) + 12).max().orElse(20);
  }

  /** Authoritative readback after a command, even when the parent rebuild waits for a frame. */
  void observe(ChoiceListData next, Optional<String> activeKey, Set<String> acceptedKeys) {
    String anchor = first < data.items().size() ? data.items().get(first).key() : null;
    if (!next.generation().equals(data.generation())) {
      first = 0;
      boundary = null;
    } else if (anchor != null) {
      int index = indexOf(next, anchor);
      if (index >= 0) first = index;
    }
    data = next;
    selected = activeKey;
    accepted = Set.copyOf(acceptedKeys);
    clamp();
    prepareCells();
  }

  /** Applies owned presentation state without invoking a command during placement or paint. */
  void viewport(Optional<String> anchor, Runnable changed) {
    viewportChanged = Objects.requireNonNull(changed);
    anchor.ifPresent(
        key -> {
          int index = indexOf(data, key);
          if (index >= 0) first = index;
        });
    clamp();
    prepareCells();
  }

  Optional<String> observedAnchor() {
    return first < data.items().size()
        ? Optional.of(data.items().get(first).key())
        : Optional.empty();
  }

  Optional<String> observedActive() {
    return selected;
  }

  private static int indexOf(ChoiceListData data, String key) {
    for (int i = 0; i < data.items().size(); i++)
      if (data.items().get(i).key().equals(key)) return i;
    return -1;
  }

  private void clamp() {
    first = Math.clamp(first, 0, Math.max(0, data.items().size() - shown));
  }

  private void prepareCells() {
    var next = new ArrayList<Cell>();
    for (int i = Math.max(0, first - overscan);
        i < Math.min(data.items().size(), first + shown + overscan);
        i++) next.add(new Cell(i, Component.literal(data.items().get(i).title())));
    cells = List.copyOf(next);
  }

  int minimumViewportHeight() {
    return rowHeight;
  }

  int maximumViewportHeight() {
    return 12 * rowHeight;
  }

  /** Commit only the final placed viewport; tentative measurement never moves the row anchor. */
  void assignedViewportHeight() {
    if (segmented) return;
    int next = Math.clamp(getHeight() / rowHeight, 1, 12);
    if (shown == next) return;
    shown = next;
    clamp();
    if (isFocused())
      selected.ifPresent(
          key -> {
            int index = indexOf(data, key);
            if (index >= 0) first = Math.clamp(first, Math.max(0, index - shown + 1), index);
          });
    clamp();
    prepareCells();
  }

  int preparedRowCount() {
    return cells.size();
  }

  int firstVisibleIndex() {
    return first;
  }

  void detach() {
    navigation = ignored -> {};
    acceptance = (key, keyboard) -> {};
    dragging = false;
    boundary = null;
    viewportChanged = () -> {};
  }

  void clear() {
    detach();
    data = new ChoiceListData("", List.of(), OptionalLong.empty());
    cells = List.of();
    accepted = Set.of();
    selected = Optional.empty();
    first = 0;
  }

  @Override
  protected void drawList(FormCanvas canvas) {
    if (segmented) {
      drawSegments(canvas);
      return;
    }
    var values = theme.values();
    canvas.fill(getX(), getY(), getRight(), getBottom(), values.value(Role.SURFACE_FORM));
    canvas.enableScissor(getX(), getY(), Math.max(getX(), getRight() - 7), getBottom());
    try {
      var font = Minecraft.getInstance().font;
      for (var cell : cells) {
        int y = getY() + (cell.index() - first) * rowHeight;
        if (y + rowHeight <= getY() || y >= getBottom()) continue;
        var item = data.items().get(cell.index());
        boolean activeRow = selected.filter(item.key()::equals).isPresent();
        if (activeRow)
          canvas.fill(
              getX(), y, getRight() - 7, y + rowHeight, values.value(Role.SURFACE_SELECTED));
        if (accepted.contains(item.key()))
          canvas.fill(getX(), y, getX() + 2, y + rowHeight, values.value(Role.LINE_SELECTED));
        theme.draw(
            canvas,
            font,
            item.enabled() ? ClientTheme.TextRole.VALUE : ClientTheme.TextRole.SUPPORT,
            cell.title(),
            getX() + 5,
            y + (rowHeight - font.lineHeight) / 2,
            false);
      }
    } finally {
      canvas.disableScissor();
    }
    if (data.items().size() > shown) {
      int thumb = Math.max(8, getHeight() * shown / data.items().size());
      int y = getY() + (getHeight() - thumb) * first / Math.max(1, data.items().size() - shown);
      canvas.fill(getRight() - 5, getY(), getRight(), getBottom(), values.value(Role.LINE));
      canvas.fill(getRight() - 5, y, getRight(), y + thumb, values.value(Role.TEXT_SUPPORTING));
    }
    if (isFocused()) {
      int c = values.value(Role.FOCUS);
      canvas.hLine(getX(), getRight() - 1, getY(), c);
      canvas.hLine(getX(), getRight() - 1, getBottom() - 1, c);
      canvas.vLine(getX(), getY(), getBottom() - 1, c);
      canvas.vLine(getRight() - 1, getY(), getBottom() - 1, c);
    }
  }

  private void drawSegments(FormCanvas canvas) {
    var values = theme.values();
    var font = Minecraft.getInstance().font;
    int count = data.items().size();
    for (int i = 0; i < count; i++) {
      var item = data.items().get(i);
      int left = getX() + getWidth() * i / count;
      int right = getX() + getWidth() * (i + 1) / count;
      boolean chosen = selected.filter(item.key()::equals).isPresent();
      canvas.fill(
          left,
          getY(),
          right,
          getBottom(),
          values.value(chosen ? Role.SURFACE_SELECTED : Role.SURFACE_FORM));
      int border = values.value(isFocused() ? Role.FOCUS : Role.LINE);
      canvas.hLine(left, right - 1, getY(), border);
      canvas.hLine(left, right - 1, getBottom() - 1, border);
      canvas.vLine(left, getY(), getBottom() - 1, border);
      canvas.vLine(right - 1, getY(), getBottom() - 1, border);
      // Keep the complete title available when the assigned cell is narrower than its offer.
      canvas.enableScissor(left + 2, getY() + 1, right - 2, getBottom() - 1);
      try {
        theme.draw(
            canvas,
            font,
            active ? ClientTheme.TextRole.VALUE : ClientTheme.TextRole.SUPPORT,
            Component.literal(item.title()),
            left + Math.max(4, (right - left - font.width(item.title())) / 2),
            getY() + (getHeight() - font.lineHeight) / 2,
            false);
      } finally {
        canvas.disableScissor();
      }
    }
  }

  @Override
  protected boolean listKey(int key, boolean fine, boolean shortcut) {
    return segmented && (fine || shortcut) ? false : listKey(key);
  }

  @Override
  protected Component listUsage() {
    return segmented
        ? Component.translatableWithFallback(
            "reform.ui.segmented_usage",
            "Use Left and Right to select. Home selects the first choice; End selects the last.")
        : super.listUsage();
  }

  private boolean segmentKey(int key) {
    int direction =
        switch (key) {
          case InputConstants.KEY_LEFT, InputConstants.KEY_HOME -> -1;
          case InputConstants.KEY_RIGHT, InputConstants.KEY_END -> 1;
          default -> 0;
        };
    if (direction == 0) return key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE;
    int current = selected.map(k -> indexOf(data, k)).orElse(-1);
    int next =
        key == InputConstants.KEY_HOME
            ? 0
            : key == InputConstants.KEY_END
                ? data.items().size() - 1
                : current < 0 ? (direction > 0 ? 0 : data.items().size() - 1) : current + direction;
    for (; next >= 0 && next < data.items().size(); next += direction) {
      if (data.items().get(next).enabled()) {
        String value = data.items().get(next).key();
        if (!selected.filter(value::equals).isPresent()) accept(value, true);
        break;
      }
    }
    return true;
  }

  @Override
  protected boolean listKey(int key) {
    if (!active || !isFocused()) return false;
    if (segmented) return segmentKey(key);
    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE) {
      selected.ifPresent(keyValue -> accept(keyValue, true));
      return true;
    }
    int direction =
        switch (key) {
          case InputConstants.KEY_UP, InputConstants.KEY_HOME, InputConstants.KEY_PAGEUP -> -1;
          case InputConstants.KEY_DOWN, InputConstants.KEY_END, InputConstants.KEY_PAGEDOWN -> 1;
          default -> 0;
        };
    if (direction == 0) return false;
    int current = selected.map(keyValue -> indexOf(data, keyValue)).orElse(-1);
    int next =
        key == InputConstants.KEY_HOME
            ? 0
            : key == InputConstants.KEY_END
                ? data.items().size() - 1
                : current < 0
                    ? (direction > 0 ? 0 : data.items().size() - 1)
                    : current
                        + direction
                            * ((key == InputConstants.KEY_PAGEUP
                                    || key == InputConstants.KEY_PAGEDOWN)
                                ? shown
                                : 1);
    next = Math.clamp(next, 0, Math.max(0, data.items().size() - 1));
    while (next >= 0 && next < data.items().size()) {
      if (data.items().get(next).enabled()) {
        reveal(next);
        navigation.accept(data.items().get(next).key());
        boundary(direction);
        return true;
      }
      next += direction;
    }
    return true;
  }

  private void reveal(int index) {
    if (index < first) first = index;
    else if (index >= first + shown) first = index - shown + 1;
    clamp();
    prepareCells();
  }

  private void accept(String key, boolean keyboard) {
    int i = indexOf(data, key);
    if (i >= 0 && data.items().get(i).enabled()) acceptance.accept(key, keyboard);
  }

  @Override
  protected boolean listClick(double x, double y, int button) {
    if (!active || button != InputConstants.MOUSE_BUTTON_LEFT || !isMouseOver(x, y)) return false;
    setFocused(true);
    if (segmented) {
      int at = (int) ((x - getX()) * data.items().size() / Math.max(1, getWidth()));
      if (at >= 0
          && at < data.items().size()
          && !selected.filter(data.items().get(at).key()::equals).isPresent())
        accept(data.items().get(at).key(), false);
      return true;
    }
    if (x >= getRight() - 7 && data.items().size() > shown) {
      dragging = true;
      scrollTo(y);
      return true;
    }
    int index = first + (int) (y - getY()) / rowHeight;
    if (index < data.items().size() && data.items().get(index).enabled()) {
      String key = data.items().get(index).key();
      accept(key, false);
    }
    return true;
  }

  private void scrollTo(double y) {
    int previous = first;
    first =
        (int) Math.round((y - getY()) / Math.max(1, getHeight()) * (data.items().size() - shown));
    clamp();
    prepareCells();
    boundary(y >= getY() + getHeight() / 2.0 ? 1 : -1);
    if (first != previous) viewportChanged.run();
  }

  @Override
  protected boolean listDrag(double x, double y, int button) {
    if (!dragging || button != InputConstants.MOUSE_BUTTON_LEFT || !active) return false;
    scrollTo(y);
    return true;
  }

  @Override
  protected boolean listRelease() {
    boolean was = dragging;
    dragging = false;
    return was;
  }

  @Override
  public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
    if (!active || !isMouseOver(x, y) || data.items().size() <= shown || vertical == 0)
      return false;
    int old = first;
    first += vertical > 0 ? -1 : 1;
    clamp();
    prepareCells();
    boundary(vertical > 0 ? -1 : 1);
    if (old != first) viewportChanged.run();
    return old != first || boundary != null;
  }

  @Override
  protected Component listNarration() {
    var text = getMessage().copy();
    if (segmented && selected.isEmpty())
      text.append(
          Component.translatableWithFallback(
              "reform.ui.segmented_unrepresented",
              ". The current value is not among these choices."));
    selected.ifPresent(
        key -> {
          int i = indexOf(data, key);
          if (i >= 0) {
            var item = data.items().get(i);
            text.append(". ").append(item.title());
            if (!item.detail().isBlank()) text.append(". ").append(item.detail());
            if (accepted.contains(key))
              text.append(Component.translatableWithFallback("reform.ui.selected", ". Selected"));
            if (data.total().isPresent())
              text.append(
                  Component.translatableWithFallback(
                      "reform.ui.choice_total",
                      ". Source contains %s choices",
                      data.total().getAsLong()));
          }
        });
    if (data.items().isEmpty())
      text.append(
          Component.translatableWithFallback(
              "reform.ui.window_empty", ". No choices in this window"));
    return text;
  }
}
