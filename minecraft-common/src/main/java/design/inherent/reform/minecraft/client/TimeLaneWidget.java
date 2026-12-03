package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.minecraft.client.ui.TimeLaneNavigation;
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
import net.minecraft.util.FormattedCharSequence;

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
  private TimeLanePicker overlap;
  private List<FormattedCharSequence> overlapLines = List.of();
  private FormattedCharSequence overlapRange = FormattedCharSequence.EMPTY;
  private int overlapRowHeight, overlapHighlight;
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
  private TimeLaneNavigation<?> navigation;
  private TimeLaneNavigation<?>.Frame navigationFrame;
  private TimeLaneParts.NavigationTuning navigationTuning;
  private Object panToken;
  private UiTimeLane.Source<?> panSource;
  private TimeLaneParts.Window panStart, panObserved, panExpected;
  private double panX;
  private int panLeft, panTop, panWidth, panHeight;
  private boolean panRebase;

  TimeLaneWidget(Component label) {
    super(label);
  }

  static Component usage() {
    return Component.translatableWithFallback(
        "reform.ui.time_lane_navigation",
        "Click one point to select. Left and Right inspect keys; Home and End inspect endpoints. Enter selects the inspected key. Overlaps open a point picker: Up/Down inspect, Page Up/Page Down browse pages, Enter selects, and Escape closes it.");
  }

  static Component windowUsage(TimeLaneParts.NavigationTuning tuning) {
    return Component.translatableWithFallback(
        "reform.ui.time_lane_window_usage",
        "Middle-drag pans the view; release keeps it and Escape requests its original window. Wheel zooms at the pointer; horizontal wheel pans. Page Up/Page Down pan earlier/later, +/− zoom at the center, and R reveals the selected point. These actions do not edit keys, seek, or save. Navigation settings: key pan %s of the width, key zoom %s, horizontal wheel %s GUI units, wheel zoom %s per unit.",
        Double.toString(tuning.keyPanFraction()),
        Double.toString(tuning.keyZoomScale()),
        Double.toString(tuning.wheelPanUnits()),
        Double.toString(tuning.wheelZoomScale()));
  }

  void bind(
      Component label,
      UiTimeLane<?>.Frame basis,
      TimeLaneParts.Window window,
      UiTimeLanePoint<?, ?> pointControl,
      UiTimeLanePoint.Presentation pointValue,
      TimeLaneParts.PointSteps pointSteps,
      TimeLaneNavigation<?> navigation,
      TimeLaneParts.NavigationTuning navigationTuning,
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
      endPan();
      closeOverlap();
      inspected = Optional.empty();
      overlapCount = 0;
    }
    if (overlap != null
        && this.basis != null
        && (this.basis.source().lane() != basis.source().lane()
            || !this.basis.source().selected().equals(basis.source().selected())
            || !sameAxes(this.window, window))) closeOverlap();
    this.basis = basis;
    this.window = window;
    this.pointControl = pointControl;
    this.pointValue = pointValue;
    this.pointSteps = pointSteps;
    if (this.navigation != navigation) endPan();
    this.navigation = navigation;
    this.navigationTuning = navigationTuning;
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
    if (overlap != null
        && (!overlap.readable()
            || !active
            || !visible
            || !isFocused()
            || !attached.getAsBoolean()
            || !Minecraft.getInstance().isWindowActive())) closeOverlap();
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
    prepareNavigation();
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

  static boolean retainsPanWindow(
      TimeLaneParts.Window current, TimeLaneParts.Window observed, TimeLaneParts.Window requested) {
    // A request may already be Applied while the retained-input poll still has its prior
    // cached window. This admits only that exact baseline or the requested axes, never a third.
    return sameAxes(current, requested) || sameAxes(current, observed);
  }

  static TimeLaneParts.Window capturePanWindow(
      Object originalStamp, TimeLaneParts.Window presented, TimeLaneNavigation<?>.Frame current) {
    if (!Objects.equals(originalStamp, current.stamp()))
      throw new design.inherent.reform.owner.PolicyRefusal(
          "lane.window_source", "The lane changed. Use its current view before panning.");
    var original = current.window();
    if (!presented.domain().equals(original.domain()))
      throw new design.inherent.reform.owner.PolicyRefusal(
          "lane.window_domain", "The displayed window belongs to a different time domain.");
    return original;
  }

  private void prepareNavigation() {
    navigationFrame = null;
    if (navigation != null && getWidth() > 12) {
      var prepared = navigation.capture(getWidth() - 12);
      if (prepared instanceof UiProjectionAttempt.Value<?> ready)
        navigationFrame = (TimeLaneNavigation<?>.Frame) ready.value();
    }
    if (panToken == null) return;
    if (!active
        || !visible
        || !isFocused()
        || !Minecraft.getInstance().isWindowActive()
        || navigationFrame == null
        || !navigationFrame.disclosure().allowed()
        || !navigationFrame.availability().available()
        || !Objects.equals(panSource, basis.source())
        || !retainsPanWindow(window, panObserved, panExpected)) {
      endPan();
      return;
    }
    // Advance only from an actual cached observation. An older window cannot revive after
    // this acknowledgement, even if a later request is waiting for its own publication.
    if (sameAxes(window, panExpected)) panObserved = window;
    if (panLeft != getX()
        || panTop != getY()
        || panWidth != getWidth()
        || panHeight != getHeight()) {
      panLeft = getX();
      panTop = getY();
      panWidth = getWidth();
      panHeight = getHeight();
      panRebase = true;
    }
  }

  private boolean canNavigate() {
    return capture == null
        && !externalProposal()
        && overlap == null
        && navigationFrame != null
        && navigationFrame.disclosure().allowed()
        && navigationFrame.availability().available();
  }

  private boolean endPan() {
    boolean had = panToken != null;
    panToken = null;
    panSource = null;
    panStart = panObserved = panExpected = null;
    return had;
  }

  private boolean restorePan() {
    if (panToken == null) return false;
    var expected = navigationFrame;
    var original = panStart;
    // Clear native ownership before entering the original command, including unknown outcomes.
    endPan();
    if (expected != null) dispatch.accept(() -> outcome.accept(expected.restoreWindow(original)));
    return true;
  }

  void suspend() {
    endPan();
    navigationFrame = null;
    cancelPoint();
    closeOverlap();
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
    if (overlap != null) {
      prepareOverlap();
      return;
    }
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
    var acceptedText = selectionStatus();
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

  private Component selectionStatus() {
    var selected = frame.source().selected();
    return selected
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
    return panToken != null || pointer && capture != null;
  }

  @Override
  public boolean cancelCapturedInteraction() {
    boolean picker = overlap != null;
    if (picker) closeOverlap();
    boolean point = isFocused() && cancelPoint();
    boolean pan = endPan();
    if (picker && frame != null && frame.disclosure().allowed()) prepareStatus();
    return picker || point || pan;
  }

  @Override
  public boolean escapeCapturedInteraction() {
    poll();
    return restorePan() || cancelCapturedInteraction();
  }

  @Override
  public boolean dragCapturedPointer(double x, double y, int button, double dx, double dy) {
    return listDrag(x, y, button);
  }

  @Override
  public boolean releaseCapturedPointer(int button) {
    return listRelease(button);
  }

  boolean hasCapturedInteraction() {
    return panToken != null || capture != null;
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
    if (button == InputConstants.MOUSE_BUTTON_MIDDLE) {
      if (!isMouseOver(x, y) || !interact() || !canNavigate() || panToken != null) return false;
      TimeLaneParts.Window original;
      try {
        original = capturePanWindow(basis.source().stamp(), window, navigationFrame);
      } catch (design.inherent.reform.owner.PolicyRefusal refused) {
        outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
        return true;
      }
      panToken = new Object();
      panSource = basis.source();
      panStart = panExpected = original;
      panObserved = window;
      panX = x;
      panLeft = getX();
      panTop = getY();
      panWidth = getWidth();
      panHeight = getHeight();
      panRebase = false;
      return true;
    }
    if (button != InputConstants.MOUSE_BUTTON_LEFT || !isMouseOver(x, y) || !interact())
      return false;
    pointerBlocked = false;
    if (panToken != null) return true;
    if (capture != null) return true;
    if (overlap != null) {
      double localX = x - getX() - 6, localY = y - getY() - 6;
      int index = (int) Math.floor(localY / overlapRowHeight);
      if (localX >= 0
          && localX < plotWidth
          && localY >= 0
          && localY < plotHeight
          && index < overlap.rows().size()) {
        var expected = overlap;
        var choice = expected.rows().get(index).choice();
        chooseOverlap(expected, choice);
      } else {
        closeOverlap();
        prepareStatus();
      }
      return true;
    }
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
    } else {
      if (hits.total() > 1)
        overlap = new TimeLanePicker(frame, x - getX() - 6, y - getY() - 6, 5, overlapCapacity());
      prepareStatus();
    }
    return true;
  }

  @Override
  protected boolean listKey(int key) {
    return listKey(key, false, false);
  }

  @Override
  protected boolean listKey(int key, boolean fine, boolean shortcut) {
    if (!isFocused() || !interact() || shortcut) return false;
    if (overlap != null) return overlapKey(key);
    if (panToken != null) return key == InputConstants.KEY_ESCAPE ? restorePan() : false;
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
    if (!externalProposal() && canNavigate()) {
      var expected = navigationFrame;
      double center = plotWidth * .5;
      if (key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN) {
        double delta =
            plotWidth
                * navigationTuning.keyPanFraction()
                * (key == InputConstants.KEY_PAGEUP ? 1 : -1);
        dispatch.accept(() -> outcome.accept(expected.pan(delta)));
        return true;
      }
      if (key == InputConstants.getKey("key.keyboard.equal").getValue()
          || key == InputConstants.getKey("key.keyboard.minus").getValue()) {
        double scale =
            key == InputConstants.getKey("key.keyboard.equal").getValue()
                ? navigationTuning.keyZoomScale()
                : 1 / navigationTuning.keyZoomScale();
        dispatch.accept(() -> outcome.accept(expected.zoom(center, scale)));
        return true;
      }
      if (key == InputConstants.getKey("key.keyboard.r").getValue()) {
        dispatch.accept(() -> outcome.accept(expected.revealSelected()));
        return true;
      }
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
    if (button == InputConstants.MOUSE_BUTTON_MIDDLE && panToken != null) {
      if (!interact() || panToken == null || !canNavigate()) {
        endPan();
        return true;
      }
      if (panRebase) {
        panX = x;
        panRebase = false;
        return true;
      }
      var token = panToken;
      var expected = navigationFrame;
      double delta = x - panX;
      if (delta == 0) return true;
      panX = x;
      TimeLaneParts.Window proposedWindow;
      try {
        var currentWindow = capturePanWindow(panSource.stamp(), window, expected);
        var moved = currentWindow.plane(plotWidth, plotHeight).viewport().pan(delta);
        proposedWindow =
            new TimeLaneParts.Window(
                currentWindow.domain(),
                moved.first(),
                moved.last(),
                currentWindow.minimumValue(),
                currentWindow.maximumValue(),
                currentWindow.height());
      } catch (design.inherent.reform.owner.PolicyRefusal refused) {
        endPan();
        outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
        return true;
      } catch (IllegalArgumentException invalid) {
        endPan();
        dispatch.accept(() -> outcome.accept(expected.pan(delta)));
        return true;
      }
      dispatch.accept(
          () -> {
            if (panToken != token) return;
            panExpected = proposedWindow;
            try {
              var result = expected.pan(delta);
              if (!(result instanceof UiActionResult.Applied)) endPan();
              outcome.accept(result);
            } catch (RuntimeException | Error failed) {
              endPan();
              throw failed;
            }
          });
      return true;
    }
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
    if (button == InputConstants.MOUSE_BUTTON_MIDDLE) return endPan();
    return button == InputConstants.MOUSE_BUTTON_LEFT && listRelease();
  }

  @Override
  protected boolean listScroll(double x, double y, double horizontal, double vertical) {
    if (!isMouseOver(x, y) || !interact()) return false;
    // Do not let the parent scroll beneath a picker or an active point/window capture.
    if (overlap != null || capture != null || externalProposal() || panToken != null) return true;
    if (!canNavigate() || horizontal == 0 && vertical == 0) return false;
    var expected = navigationFrame;
    double anchor = Math.max(0, Math.min(plotWidth, x - getX() - 6));
    double delta = horizontal * navigationTuning.wheelPanUnits();
    double scale = Math.pow(navigationTuning.wheelZoomScale(), vertical);
    dispatch.accept(() -> outcome.accept(expected.panAndZoom(delta, anchor, scale)));
    return true;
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

  private int overlapCapacity() {
    int row =
        Math.max(
            Minecraft.getInstance().font.lineHeight + 8, theme.values().value(Role.CONTROL_HEIGHT));
    return Math.min(8, Math.max(1, plotHeight / row));
  }

  private void closeOverlap() {
    if (overlap != null) overlap.close();
    overlap = null;
    overlapLines = List.of();
    overlapRange = FormattedCharSequence.EMPTY;
    overlapCount = 0;
  }

  private static Component overlapUsage() {
    return Component.translatableWithFallback(
        "reform.ui.time_lane_picker_usage",
        "Up and Down inspect points. Page Up and Page Down browse pages; Home and End inspect the first and last hit. Enter or a row click requests selection. Escape closes the picker without selecting.");
  }

  private void prepareOverlap() {
    var picker = overlap;
    if (!picker.readable()) {
      closeOverlap();
      return;
    }
    overlapRowHeight =
        Math.max(
            Minecraft.getInstance().font.lineHeight + 8, theme.values().value(Role.CONTROL_HEIGHT));
    picker.resize(overlapCapacity());
    var rows = picker.rows();
    overlapHighlight = picker.cursor() - picker.start();
    var inspectedPoint = rows.get(overlapHighlight).point().entry();
    status =
        selectionStatus()
            .copy()
            .append(
                Component.translatableWithFallback(
                    "reform.ui.time_lane_picker_status",
                    "Overlapping points %s–%s of %s. Inspecting %s: time %s, value %s.",
                    picker.start() + 1,
                    picker.start() + rows.size(),
                    picker.total(),
                    inspectedPoint.id(),
                    Double.toString(inspectedPoint.key().time()),
                    Double.toString(inspectedPoint.key().value())));
    if (picker.stage() != TimeLanePicker.Stage.READY)
      status =
          status
              .copy()
              .append(" ")
              .append(
                  Component.translatableWithFallback(
                      picker.stage() == TimeLanePicker.Stage.UNKNOWN
                          ? "reform.ui.time_lane_picker_unknown"
                          : "reform.ui.time_lane_picker_requested",
                      picker.stage() == TimeLanePicker.Stage.UNKNOWN
                          ? "The selection outcome is unconfirmed. Check the original owner before choosing again."
                          : "Selection was requested. Check the original outcome before choosing again."));
    var font = Minecraft.getInstance().font;
    overlapLines =
        rows.stream()
            .map(
                row -> {
                  var point = row.point().entry();
                  var label =
                      Component.translatableWithFallback(
                          "reform.ui.time_lane_picker_row",
                          "%s · time %s, value %s",
                          point.id(),
                          Double.toString(point.key().time()),
                          Double.toString(point.key().value()));
                  return net.minecraft.locale.Language.getInstance()
                      .getVisualOrder(
                          font.substrByWidth(
                              theme.text(ClientTheme.TextRole.VALUE, label),
                              Math.max(1, plotWidth - 10)));
                })
            .toList();
    var range =
        Component.translatableWithFallback(
            "reform.ui.time_lane_picker_range",
            "Points %s–%s of %s",
            picker.start() + 1,
            picker.start() + rows.size(),
            picker.total());
    overlapRange =
        net.minecraft.locale.Language.getInstance()
            .getVisualOrder(
                font.substrByWidth(
                    theme.text(ClientTheme.TextRole.SUPPORT, range), Math.max(1, plotWidth)));
  }

  private void chooseOverlap(TimeLanePicker expected, TimeLanePicker.Choice choice) {
    dispatch.accept(
        () -> {
          try {
            var result = expected.choose(choice);
            outcome.accept(result);
            if (overlap == expected && result instanceof UiActionResult.Applied) closeOverlap();
          } finally {
            if (frame != null && frame.disclosure().allowed()) prepareStatus();
          }
        });
  }

  private boolean overlapKey(int key) {
    if (key == InputConstants.KEY_ESCAPE) {
      closeOverlap();
      prepareStatus();
      return true;
    }
    if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
      var expected = overlap;
      chooseOverlap(expected, expected.inspected());
      return true;
    }
    var move =
        switch (key) {
          case InputConstants.KEY_UP -> TimeLanePicker.Move.PREVIOUS;
          case InputConstants.KEY_DOWN -> TimeLanePicker.Move.NEXT;
          case InputConstants.KEY_PAGEUP -> TimeLanePicker.Move.PREVIOUS_PAGE;
          case InputConstants.KEY_PAGEDOWN -> TimeLanePicker.Move.NEXT_PAGE;
          case InputConstants.KEY_HOME -> TimeLanePicker.Move.FIRST;
          case InputConstants.KEY_END -> TimeLanePicker.Move.LAST;
          default -> null;
        };
    if (move == null) return key == InputConstants.KEY_SPACE;
    overlap.move(move);
    prepareStatus();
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
    if (overlap != null) return overlapUsage();
    var help = pointControl == null ? usage() : usage().copy().append(" ").append(pointUsage());
    return navigation == null
        ? help
        : help.copy().append(" ").append(windowUsage(navigationTuning));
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
      if (overlap != null) {
        if (!overlap.readable()) return;
        for (int i = 0; i < overlapLines.size(); i++) {
          int y = top + i * overlapRowHeight;
          if (i == overlapHighlight) {
            canvas.fill(
                left,
                y,
                left + plotWidth,
                y + overlapRowHeight,
                values.value(Role.SURFACE_SELECTED));
            canvas.fill(left, y, left + 2, y + overlapRowHeight, values.value(Role.LINE_SELECTED));
          }
          canvas.drawArgb(
              Minecraft.getInstance().font,
              overlapLines.get(i),
              left + 5,
              y + 4,
              theme.color(ClientTheme.TextRole.VALUE),
              false);
        }
        canvas.drawArgb(
            Minecraft.getInstance().font,
            overlapRange,
            left,
            top + plotHeight + 5,
            theme.color(ClientTheme.TextRole.SUPPORT),
            false);
        return;
      }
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
