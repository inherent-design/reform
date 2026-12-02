package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.minecraft.client.ui.TimeLaneParts;
import design.inherent.reform.presentation.ThemeValues.Role;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiTimeLane;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** First native lane leaf: cached drawing, view-only inspection, and explicit owner selection. */
final class TimeLaneWidget extends NativeChoiceWidget {
  private UiTimeLane<?>.Frame basis, frame;
  private TimeLaneParts.Window window;
  private List<TimeLane.Point> points = List.of();
  private Optional<String> inspected = Optional.empty(), accepted = Optional.empty();
  private ClientTheme theme = ClientTheme.standard();
  private BooleanSupplier attached = () -> false;
  private Consumer<Runnable> dispatch = ignored -> {};
  private Consumer<UiActionResult> outcome = ignored -> {};
  private Component status = Component.empty();
  private int measuredWidth, measuredHeight, plotWidth, plotHeight;
  private int overlapCount;

  TimeLaneWidget(Component label) {
    super(label);
  }

  static Component usage() {
    return Component.translatableWithFallback(
        "reform.ui.time_lane_usage",
        "Click one point to select. Left and Right inspect keys; Home and End inspect endpoints. Enter selects the inspected key. Overlaps require explicit keyboard selection. Escape clears inspection.");
  }

  void bind(
      Component label,
      UiTimeLane<?>.Frame basis,
      TimeLaneParts.Window window,
      ClientTheme theme,
      BooleanSupplier attached,
      Consumer<Runnable> dispatch,
      Consumer<UiActionResult> outcome) {
    setMessage(label);
    if (this.basis != null
        && (!this.basis.disclosure().allowed()
            || this.basis.source().parameter() != basis.source().parameter()
            || !this.basis.source().stamp().equals(basis.source().stamp()))) {
      inspected = Optional.empty();
      overlapCount = 0;
    }
    this.basis = basis;
    this.window = window;
    this.theme = theme;
    this.attached = attached;
    this.dispatch = dispatch;
    this.outcome = outcome;
    if (inspected.filter(id -> basis.source().lane().find(id).isEmpty()).isPresent()) {
      inspected = Optional.empty();
      overlapCount = 0;
    }
    frame = null;
    poll();
  }

  /** Bounded geometry preparation on update/input, never a live getter or query from paint. */
  void poll() {
    if (basis == null) return;
    if (!attached.getAsBoolean() || !basis.disclosure().allowed()) {
      suspend();
      return;
    }
    if (frame != null && measuredWidth == getWidth() && measuredHeight == getHeight()) return;
    measuredWidth = getWidth();
    measuredHeight = getHeight();
    plotWidth = measuredWidth - 12;
    plotHeight = measuredHeight - Minecraft.getInstance().font.lineHeight - 18;
    if (plotWidth < 1 || plotHeight < 1) {
      frame = null;
      points = List.of();
      return;
    }
    frame = basis.reproject(window.plane(plotWidth, plotHeight), TimeCurve.MAXIMUM_KEYS);
    points = frame.points().candidates();
    accepted = frame.selected().map(TimeLane.Entry::id);
    prepareStatus();
  }

  void suspend() {
    basis = null;
    frame = null;
    points = List.of();
    inspected = Optional.empty();
    accepted = Optional.empty();
    status = Component.empty();
    overlapCount = 0;
    attached = () -> false;
    dispatch = ignored -> {};
    outcome = ignored -> {};
  }

  private boolean interact() {
    if (!active || !visible || !Minecraft.getInstance().isWindowActive()) return false;
    poll();
    return frame != null && frame.disclosure().allowed() && attached.getAsBoolean();
  }

  private void prepareStatus() {
    var current = inspected.flatMap(frame.source().lane()::find);
    status =
        current
            .<Component>map(
                key ->
                    Component.translatableWithFallback(
                        "reform.ui.time_lane_inspected",
                        "Inspecting %s: time %s, value %s. Enter selects.",
                        key.id(),
                        Double.toString(key.key().time()),
                        Double.toString(key.key().value())))
            .orElseGet(
                () ->
                    Component.translatableWithFallback(
                        "reform.ui.time_lane_browse",
                        "Left and Right inspect keys; Enter selects."));
    if (overlapCount > 1)
      status =
          Component.translatableWithFallback(
                  "reform.ui.time_lane_overlap",
                  "%s overlapping points. No selection changed. ",
                  overlapCount)
              .append(status);
    var selected = frame.source().selected();
    Component acceptedText =
        selected
            .<Component>map(
                id ->
                    frame.selected().isPresent()
                        ? Component.translatableWithFallback(
                            "reform.ui.time_lane_selected", "Selected %s. ", id)
                        : Component.translatableWithFallback(
                            "reform.ui.time_lane_selected_unavailable",
                            "Selected key %s is unavailable. ",
                            id))
            .orElseGet(
                () ->
                    Component.translatableWithFallback(
                        "reform.ui.time_lane_no_selection", "No key selected. "));
    status = acceptedText.copy().append(status);
  }

  private void select(String keyId) {
    var expected = frame;
    // Dispatch may refresh observations. Always submit the frame that admitted this input.
    dispatch.accept(() -> outcome.accept(expected.select(keyId)));
  }

  @Override
  protected boolean listClick(double x, double y, int button) {
    if (button != InputConstants.MOUSE_BUTTON_LEFT || !isMouseOver(x, y) || !interact())
      return false;
    var hits = frame.hit(x - getX() - 6, y - getY() - 6, 5, TimeLane.MAXIMUM_HIT_CANDIDATES);
    overlapCount = hits.total();
    if (hits.total() == 1) {
      String key = hits.candidates().getFirst().entry().id();
      inspected = Optional.of(key);
      prepareStatus();
      select(key);
    } else {
      // Never accept the first retained overlap candidate, including dense sets beyond 64.
      prepareStatus();
    }
    return true;
  }

  @Override
  protected boolean listKey(int key) {
    if (!isFocused() || !interact()) return false;
    if (key == InputConstants.KEY_ESCAPE) {
      if (inspected.isEmpty() && overlapCount == 0) return false;
      inspected = Optional.empty();
      overlapCount = 0;
      prepareStatus();
      return true;
    }
    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
      inspected.ifPresent(this::select);
      return true;
    }
    var lane = frame.source().lane();
    var keys = lane.entries();
    if (key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
      if (!keys.isEmpty())
        inspected =
            Optional.of((key == InputConstants.KEY_HOME ? keys.getFirst() : keys.getLast()).id());
    } else if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT) {
      var current = inspected.or(() -> accepted).filter(id -> lane.find(id).isPresent());
      if (current.isPresent()) {
        var next =
            lane.neighbor(
                current.get(),
                key == InputConstants.KEY_LEFT
                    ? TimeLane.Direction.PREVIOUS
                    : TimeLane.Direction.NEXT);
        next.ifPresent(entry -> inspected = Optional.of(entry.id()));
      } else if (!keys.isEmpty()) {
        inspected =
            Optional.of((key == InputConstants.KEY_LEFT ? keys.getLast() : keys.getFirst()).id());
      }
    } else return false; // Preserve native text/focus/parent shortcuts.
    overlapCount = 0;
    prepareStatus();
    return true;
  }

  @Override
  protected boolean listDrag(double x, double y, int button) {
    return false; // Point-edit gestures are not implemented by selection-only mounting.
  }

  @Override
  protected boolean listRelease() {
    return false;
  }

  @Override
  protected Component listNarration() {
    return basis != null && basis.disclosure().allowed() && attached.getAsBoolean()
        ? getMessage().copy().append(". ").append(status)
        : Component.empty();
  }

  @Override
  protected Component listUsage() {
    return usage();
  }

  @Override
  protected void drawList(FormCanvas canvas) {
    if (frame == null
        || !frame.disclosure().allowed()
        || !attached.getAsBoolean()
        || measuredWidth != getWidth()
        || measuredHeight != getHeight()) return;
    var values = theme.values();
    canvas.fill(getX(), getY(), getRight(), getBottom(), values.value(Role.SURFACE_FORM));
    canvas.enableScissor(getX(), getY(), getRight(), getBottom());
    try {
      int left = getX() + 6, top = getY() + 6;
      canvas.hLine(left, left + plotWidth, top + plotHeight, values.value(Role.LINE));
      canvas.vLine(left, top, top + plotHeight, values.value(Role.LINE));
      for (var point : points) {
        int x = left + (int) Math.round(point.x()), y = top + (int) Math.round(point.y());
        int color =
            values.value(
                accepted.filter(point.entry().id()::equals).isPresent()
                    ? Role.LINE_SELECTED
                    : Role.TEXT);
        canvas.fill(x - 2, y - 2, x + 3, y + 3, color);
        if (inspected.filter(point.entry().id()::equals).isPresent()) {
          canvas.hLine(x - 4, x + 4, y - 4, values.value(Role.FOCUS));
          canvas.hLine(x - 4, x + 4, y + 4, values.value(Role.FOCUS));
          canvas.vLine(x - 4, y - 4, y + 4, values.value(Role.FOCUS));
          canvas.vLine(x + 4, y - 4, y + 4, values.value(Role.FOCUS));
        }
      }
      // A later overlapping point must not paint over the actual owner's selected marker.
      for (var point : points) {
        if (accepted.filter(point.entry().id()::equals).isEmpty()) continue;
        int x = left + (int) Math.round(point.x()), y = top + (int) Math.round(point.y());
        canvas.fill(x - 2, y - 2, x + 3, y + 3, values.value(Role.LINE_SELECTED));
      }
      theme.draw(
          canvas,
          Minecraft.getInstance().font,
          ClientTheme.TextRole.SUPPORT,
          status,
          left,
          top + plotHeight + 5,
          false);
    } finally {
      canvas.disableScissor();
    }
  }
}
