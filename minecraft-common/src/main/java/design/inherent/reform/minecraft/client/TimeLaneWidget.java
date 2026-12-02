package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.minecraft.client.ui.TimeLaneParts;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ThemeValues.Role;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiProjectionAttempt;
import design.inherent.reform.presentation.ui.UiTimeLane;
import design.inherent.reform.presentation.ui.UiTimeLanePoint;
import design.inherent.reform.presentation.ui.UiValueGesture;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Cached native lane: explicit owner selection and optional original-point gesture commands. */
final class TimeLaneWidget extends NativeChoiceWidget implements NativeCapturedInput {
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
  private UiTimeLanePoint<?, ?> pointControl;
  private UiTimeLanePoint.Presentation pointValue;
  private TimeLaneParts.PointSteps pointSteps;
  private UiValueGesture.Capture capture;
  private TimeLane.Position proposed, anchorPosition;
  private TimeLane.Coordinates proposedPixel;
  private boolean pointer, rebase, pointerBlocked;
  private double anchorX, anchorY, capturedGain = 1;
  private int captureX, captureY, captureWidth, captureHeight;
  private TimeLaneParts.Window captureWindow;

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
      UiTimeLanePoint<?, ?> pointControl,
      UiTimeLanePoint.Presentation pointValue,
      TimeLaneParts.PointSteps pointSteps,
      ClientTheme theme,
      BooleanSupplier attached,
      Consumer<Runnable> dispatch,
      Consumer<UiActionResult> outcome) {
    setMessage(label);
    if (this.basis != null
        && (!this.basis.disclosure().allowed()
            || this.basis.source().parameter() != basis.source().parameter()
            || !this.basis.source().stamp().equals(basis.source().stamp()))) {
      cancelPoint();
      inspected = Optional.empty();
      overlapCount = 0;
    }
    this.basis = basis;
    this.window = window;
    this.pointControl = pointControl;
    this.pointValue = pointValue;
    this.pointSteps = pointSteps;
    if (capture != null
        && (pointValue == null || pointValue.phase() != UiValueGesture.Phase.ACTIVE)) cancelPoint();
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
    if (capture != null) {
      if (!active
          || !visible
          || !isFocused()
          || !attached.getAsBoolean()
          || !Minecraft.getInstance().isWindowActive()
          || pointValue == null
          || !pointValue.editing().available()
          || !sameAxes(window, captureWindow)) cancelPoint();
      else if (captureX != getX()
          || captureY != getY()
          || captureWidth != getWidth()
          || captureHeight != getHeight()) {
        captureX = getX();
        captureY = getY();
        captureWidth = getWidth();
        captureHeight = getHeight();
        rebase = true;
      }
    }
    if (!attached.getAsBoolean() || !basis.disclosure().allowed()) {
      suspend();
      return;
    }
    if (frame != null && measuredWidth == getWidth() && measuredHeight == getHeight()) {
      prepareStatus();
      projectProposal();
      return;
    }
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
    projectProposal();
  }

  private static boolean sameAxes(TimeLaneParts.Window current, TimeLaneParts.Window captured) {
    // Preferred height is measured geometry, not a new authored coordinate transform.
    return current.domain().equals(captured.domain())
        && current.first() == captured.first()
        && current.last() == captured.last()
        && current.minimumValue() == captured.minimumValue()
        && current.maximumValue() == captured.maximumValue();
  }

  void suspend() {
    cancelPoint();
    pointValue = null;
    proposedPixel = null;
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
    if (externalProposal())
      status =
          acceptedText
              .copy()
              .append(
                  Component.translatableWithFallback(
                      "reform.ui.time_lane_text_proposal",
                      "Last valid text proposal: time %s, value %s.",
                      Double.toString(pointValue.position().sample().time()),
                      Double.toString(pointValue.position().value())));
    if (capture != null && proposed != null)
      status =
          acceptedText
              .copy()
              .append(
                  Component.translatableWithFallback(
                      "reform.ui.time_lane_point_preview",
                      "Preview time %s, value %s. %s",
                      Double.toString(proposed.sample().time()),
                      Double.toString(proposed.value()),
                      pointer
                          ? "Release to edit; Escape cancels."
                          : "Enter edits; Escape cancels."));
  }

  static Component pointUsage() {
    return Component.translatableWithFallback(
        "reform.ui.time_lane_point_usage",
        "Select a point, then drag it to preview time and value; release to edit. Hold Shift when pressing to move more slowly. Space starts keyboard editing; arrows preview declared steps, Shift uses fine steps, Enter edits, and Escape cancels. These actions do not save.");
  }

  private boolean externalProposal() {
    return capture == null
        && pointValue != null
        && pointValue.phase() == UiValueGesture.Phase.ACTIVE;
  }

  private void projectProposal() {
    proposedPixel = null;
    var position = capture != null ? proposed : externalProposal() ? pointValue.position() : null;
    if (position == null || frame == null) return;
    try {
      proposedPixel = window.plane(plotWidth, plotHeight).coordinates(position);
    } catch (IllegalArgumentException unrepresentable) {
      /* No finite display marker is available. */
    }
  }

  private boolean beginPoint(boolean pointer, boolean fine) {
    if (capture != null
        || pointControl == null
        || pointValue == null
        || !pointValue.editing().available()
        || !isFocused()
        || !interact()) return false;
    try {
      var started = pointControl.begin();
      outcome.accept(started.result());
      if (started.capture().isEmpty()) return false;
      capture = started.capture().orElseThrow();
      this.pointer = pointer;
      this.capturedGain = fine ? pointSteps.fineGain() : 1;
      proposed = anchorPosition = pointValue.position();
      captureX = getX();
      captureY = getY();
      captureWidth = getWidth();
      captureHeight = getHeight();
      captureWindow = window;
      rebase = false;
      return true;
    } catch (PolicyRefusal refused) {
      outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
      return false;
    }
  }

  private void movePoint(UiValueGesture.Capture expected, TimeLane.Position next) {
    if (!Objects.equals(capture, expected)) return;
    var result = pointControl.move(expected, next);
    outcome.accept(result);
    // The complete original adapter may explicitly snap; display its admitted proposal, not the
    // request.
    var presentation = pointControl.capture();
    if (presentation instanceof UiProjectionAttempt.Value<?> ready
        && ready.value() instanceof UiTimeLanePoint.Presentation value) {
      pointValue = value;
      proposed = value.position();
      if (value.phase() != UiValueGesture.Phase.ACTIVE) cancelPoint();
    } else cancelPoint();
    projectProposal();
    if (frame != null) prepareStatus();
  }

  private boolean cancelPoint() {
    var old = capture;
    if (old == null) return false;
    pointerBlocked |= pointer;
    capture = null;
    proposed = null;
    anchorPosition = null;
    proposedPixel = null;
    try {
      outcome.accept(pointControl.cancel(old));
    } catch (PolicyRefusal retired) {
      /* The original scope has already retired the local proposal. */
    }
    if (frame != null) prepareStatus();
    return true;
  }

  private void invalidPosition() {
    cancelPoint();
    var refused =
        new PolicyRefusal(
            "lane.point_coordinate",
            "Point preview cancelled: this movement cannot be represented. Use a smaller movement.");
    outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
  }

  private void finishPoint(UiValueGesture.Capture expected) {
    if (!Objects.equals(capture, expected)) return;
    if (!interact() || !isFocused()) {
      cancelPoint();
      return;
    }
    capture = null;
    proposed = null;
    anchorPosition = null;
    proposedPixel = null;
    // Clear native ownership before entry: an unknown entered outcome cannot be replayed.
    outcome.accept(pointControl.commit(expected));
  }

  @Override
  public boolean hasPointerCapture() {
    return pointer && capture != null;
  }

  @Override
  public boolean cancelCapturedInteraction() {
    return isFocused() && cancelPoint();
  }

  @Override
  public boolean dragCapturedPointer(double x, double y, int button, double dx, double dy) {
    return listDrag(x, y, button);
  }

  @Override
  public boolean releaseCapturedPointer(int button) {
    return button == InputConstants.MOUSE_BUTTON_LEFT && listRelease();
  }

  boolean hasCapturedInteraction() {
    return capture != null;
  }

  private void select(String keyId) {
    if (capture != null) cancelPoint();
    var expected = frame;
    // Dispatch may refresh observations. Always submit the frame that admitted this input.
    dispatch.accept(() -> outcome.accept(expected.select(keyId)));
  }

  @Override
  protected boolean listClick(double x, double y, int button) {
    return listClick(x, y, button, false);
  }

  @Override
  protected boolean listClick(double x, double y, int button, boolean fine) {
    if (button != InputConstants.MOUSE_BUTTON_LEFT || !isMouseOver(x, y) || !interact())
      return false;
    pointerBlocked = false;
    if (capture != null) return true;
    var hits = frame.hit(x - getX() - 6, y - getY() - 6, 5, TimeLane.MAXIMUM_HIT_CANDIDATES);
    overlapCount = hits.total();
    if (hits.total() == 1) {
      String key = hits.candidates().getFirst().entry().id();
      inspected = Optional.of(key);
      prepareStatus();
      if (pointValue != null && accepted.filter(key::equals).isPresent() && isFocused())
        dispatch.accept(
            () -> {
              if (beginPoint(true, fine)) {
                anchorX = x;
                anchorY = y;
              }
            });
      else select(key);
    } else prepareStatus();
    return true;
  }

  @Override
  protected boolean listKey(int key) {
    return listKey(key, false, false);
  }

  @Override
  protected boolean listKey(int key, boolean fine, boolean shortcut) {
    if (!isFocused() || !interact() || shortcut) return false;
    if (key == InputConstants.KEY_ESCAPE && capture != null) return cancelPoint();
    if (pointControl != null && key == InputConstants.KEY_SPACE) {
      dispatch.accept(() -> beginPoint(false, false));
      return true;
    }
    if (capture != null) {
      if (pointer) return false;
      var expected = capture;
      if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
        dispatch.accept(() -> finishPoint(expected));
        return true;
      }
      double dt =
          key == InputConstants.KEY_LEFT
              ? -pointSteps.time()
              : key == InputConstants.KEY_RIGHT ? pointSteps.time() : 0;
      double dv =
          key == InputConstants.KEY_DOWN
              ? -pointSteps.value()
              : key == InputConstants.KEY_UP ? pointSteps.value() : 0;
      if (dt == 0 && dv == 0) return false;
      dispatch.accept(
          () -> {
            if (!Objects.equals(expected, capture)) return;
            double gain = fine ? pointSteps.fineGain() : 1;
            try {
              movePoint(
                  expected,
                  new TimeLane.Position(
                      new TimeCurve.Sample(
                          proposed.sample().domain(), proposed.sample().time() + dt * gain),
                      proposed.value() + dv * gain));
            } catch (IllegalArgumentException invalid) {
              invalidPosition();
            }
          });
      return true;
    }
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
    if (button != InputConstants.MOUSE_BUTTON_LEFT || capture == null || !pointer || pointerBlocked)
      return false;
    var expected = capture;
    dispatch.accept(
        () -> {
          if (!Objects.equals(expected, capture)) return;
          if (!interact() || !isFocused()) {
            cancelPoint();
            return;
          }
          if (rebase) {
            anchorX = x;
            anchorY = y;
            anchorPosition = proposed;
            rebase = false;
            return;
          }
          try {
            var plane = window.plane(plotWidth, plotHeight);
            var start = plane.coordinates(anchorPosition);
            movePoint(
                expected,
                plane.positionAt(
                    start.x() + (x - anchorX) * capturedGain,
                    start.y() + (y - anchorY) * capturedGain));
          } catch (IllegalArgumentException invalid) {
            invalidPosition();
          }
        });
    return true;
  }

  @Override
  protected boolean listRelease(int button) {
    return button == InputConstants.MOUSE_BUTTON_LEFT && listRelease();
  }

  @Override
  protected boolean listRelease() {
    if (pointerBlocked) {
      pointerBlocked = false;
      return true;
    }
    if (capture == null || !pointer) return false;
    var expected = capture;
    dispatch.accept(() -> finishPoint(expected));
    return true;
  }

  @Override
  protected Component listNarration() {
    return basis != null && basis.disclosure().allowed() && attached.getAsBoolean()
        ? getMessage().copy().append(". ").append(status)
        : Component.empty();
  }

  @Override
  protected Component listUsage() {
    return pointControl == null ? usage() : usage().copy().append(" ").append(pointUsage());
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
      if (proposedPixel != null) {
        double px = proposedPixel.x(), py = proposedPixel.y();
        if (px >= 0 && px <= plotWidth && py >= 0 && py <= plotHeight) {
          int x = left + (int) Math.round(px), y = top + (int) Math.round(py);
          canvas.hLine(x - 4, x + 4, y - 4, values.value(Role.FOCUS));
          canvas.hLine(x - 4, x + 4, y + 4, values.value(Role.FOCUS));
          canvas.vLine(x - 4, y - 4, y + 4, values.value(Role.FOCUS));
          canvas.vLine(x + 4, y - 4, y + 4, values.value(Role.FOCUS));
        }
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
