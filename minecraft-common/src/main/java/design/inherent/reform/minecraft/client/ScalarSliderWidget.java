package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.minecraft.client.ui.ScalarSliderParts;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiValueGesture;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Stable live-leaf widget. Drawing consumes only synchronized native state. */
final class ScalarSliderWidget<V> extends NativeScalarSlider implements NativeCapturedInput {
  private enum Input {
    POINTER,
    KEY,
    WHEEL
  }

  private final ScalarSliderParts.Control<V> control;
  private UiValueGesture.Capture capture, pointerStart;
  private ScalarSliderParts.Tuning tuning = ScalarSliderParts.Tuning.DEFAULT;
  private ScalarSliderParts.Tuning capturedTuning = ScalarSliderParts.Tuning.DEFAULT;
  private BooleanSupplier attached = () -> false;
  private Consumer<Runnable> dispatch = ignored -> {};
  private Consumer<UiActionResult> outcome = ignored -> {};
  private Input input;
  private int heldKey;
  private boolean pointerBlocked, moved, rebase, finishQueued;
  private double startX, lastX, proposed;
  private int oldX, oldWidth;
  private long wheelDeadline;
  private Component label;
  private String displayUnit = "";

  ScalarSliderWidget(Component label, ScalarSliderParts.Control<V> control) {
    super(label);
    this.label = label;
    this.control = Objects.requireNonNull(control);
    setTooltip(
        net.minecraft.client.gui.components.Tooltip.create(
            Component.translatableWithFallback(
                "reform.ui.scalar_slider_help",
                "Drag to preview; release to edit. Shift moves more slowly. Escape cancels. Text entry stays exact.")));
  }

  void bind(
      Component label,
      ScalarSliderParts.Presentation presentation,
      ScalarSliderParts.Tuning tuning,
      BooleanSupplier attached,
      Consumer<Runnable> dispatch,
      Consumer<UiActionResult> outcome) {
    this.label = label;
    this.tuning = tuning;
    this.attached = attached;
    this.dispatch = dispatch;
    this.outcome = outcome;
    display(presentation);
  }

  private void display(ScalarSliderParts.Presentation presentation) {
    value = presentation.position();
    displayUnit = presentation.unitId();
    if (capture == null) proposed = value;
    var number = Component.literal(presentation.value());
    if (!presentation.unitId().isEmpty()) {
      var unit =
          presentation
              .unit()
              .<Component>map(
                  value ->
                      Component.translatableWithFallback(value.translationKey(), value.fallback()))
              .orElseGet(() -> Component.literal(presentation.unitId()));
      number.append(" ").append(unit);
    }
    setMessage(
        design.inherent.reform.minecraft.NumericComponents.value(presentation.caption(), number));
  }

  /** Update-loop maintenance only; no clock, owner, or value callbacks in paint/narration. */
  void poll() {
    if (capture == null) return;
    if (!active
        || !visible
        || !isFocused() && !Objects.equals(capture, pointerStart)
        || !attached.getAsBoolean()
        || !Minecraft.getInstance().isWindowActive()) {
      cancel();
      return;
    }
    if (oldX != getX() || oldWidth != getWidth()) {
      oldX = getX();
      oldWidth = getWidth();
      rebase = true;
    }
    if (input == Input.WHEEL && !finishQueued && System.nanoTime() >= wheelDeadline) {
      var expected = capture;
      // Dispatch refreshes mounted observations before running the effect. That refresh polls
      // this same live input again, so claim the finish before entering the dispatcher.
      finishQueued = true;
      dispatch.accept(() -> finish(expected));
    }
  }

  void suspend() {
    cancel();
    clearPresentation();
    attached = () -> false;
    dispatch = ignored -> {};
    outcome = ignored -> {};
  }

  /** Cached native input only; querying readiness never reads or edits its owner. */
  boolean hasCapturedInteraction() {
    return capture != null;
  }

  @Override
  public boolean cancelCapturedInteraction() {
    if (capture == null || !isFocused() || !admitted()) return false;
    return cancel();
  }

  private void clearPresentation() {
    label = Component.empty();
    displayUnit = "";
    value = proposed = 0;
    setMessage(Component.empty());
  }

  private boolean admitted() {
    return active && visible && attached.getAsBoolean() && Minecraft.getInstance().isWindowActive();
  }

  private boolean begin(Input kind) {
    if (!admitted() || capture != null) return false;
    try {
      var start = control.begin();
      outcome.accept(start.result());
      if (start.capture().isEmpty()) return false;
      capture = start.capture().orElseThrow();
      finishQueued = false;
      input = kind;
      capturedTuning = tuning;
      moved = false;
      proposed = value;
      oldX = getX();
      oldWidth = getWidth();
      rebase = false;
      return true;
    } catch (PolicyRefusal refused) {
      outcome.accept(new UiActionResult.Refused(refused.report(), java.util.Optional.of(refused)));
      return false;
    }
  }

  private void update(UiValueGesture.Capture expected, double next) {
    if (!Objects.equals(expected, capture)) return;
    try {
      var result = control.slide(expected, next);
      outcome.accept(result);
      if (result instanceof UiActionResult.Applied) {
        moved |= Double.compare(proposed, next) != 0;
        proposed = next;
      } else cancel();
    } catch (PolicyRefusal refused) {
      outcome.accept(new UiActionResult.Refused(refused.report(), java.util.Optional.of(refused)));
      cancel();
    }
  }

  @Override
  protected void press(double x, boolean fine) {
    // A real new press is a fresh boundary after a cancelled prior pointer capture.
    pointerBlocked = false;
    try {
      dispatch.accept(
          () -> {
            if (begin(Input.POINTER)) {
              pointerBlocked = false;
              // Native parents focus after onClick returns. Only this new capture may cross
              // dispatch's synchronous post-action poll before that handoff; later focus loss
              // still cancels, and window/attachment/admission checks always remain active.
              pointerStart = capture;
              startX = lastX = x;
            }
          });
    } finally {
      pointerStart = null;
    }
  }

  @Override
  protected boolean drag(double x, boolean fine) {
    if (pointerBlocked || input != Input.POINTER || capture == null) return false;
    var expected = capture;
    dispatch.accept(
        () -> {
          if (!admitted() || !isFocused()) {
            cancel();
            return;
          }
          if (rebase) {
            startX = lastX = x;
            rebase = false;
            return;
          }
          if (!moved && Math.abs(x - startX) < capturedTuning.dragThreshold()) return;
          double delta =
              (x - lastX)
                  / Math.max(1, getWidth() - 8)
                  * capturedTuning.dragGain()
                  * (fine ? capturedTuning.fineGain() : 1);
          lastX = x;
          update(expected, Math.max(0, Math.min(1, proposed + delta)));
        });
    return true;
  }

  @Override
  protected boolean release() {
    if (pointerBlocked) {
      pointerBlocked = false;
      return true;
    }
    if (input != Input.POINTER || capture == null) return false;
    var expected = capture;
    dispatch.accept(() -> finish(expected));
    return true;
  }

  @Override
  protected boolean key(int key, boolean pressed, boolean fine, boolean shortcut) {
    if (!pressed && key == heldKey) {
      heldKey = 0;
      if (input == Input.KEY && capture != null) {
        var expected = capture;
        dispatch.accept(() -> finish(expected));
      }
      return true;
    }
    if (!pressed || !isFocused() || !admitted()) return false;
    if (key == InputConstants.KEY_ESCAPE && capture != null) {
      cancel();
      return true;
    }
    if (shortcut) return false;
    boolean less = key == InputConstants.KEY_LEFT || key == InputConstants.KEY_DOWN;
    boolean more = key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_UP;
    boolean first = key == InputConstants.KEY_HOME, last = key == InputConstants.KEY_END;
    if (!less && !more && !first && !last) return false;
    if (heldKey != 0 && heldKey != key) return true;
    // Suppress repeats from a cancelled key until its actual release.
    if (heldKey == key && capture == null) return true;
    dispatch.accept(
        () -> {
          if (capture == null && !begin(Input.KEY)) return;
          if (input != Input.KEY) return;
          heldKey = key;
          var expected = capture;
          try {
            var result =
                first || last
                    ? control.slide(expected, first ? 0 : 1)
                    : control.step(expected, less ? -1 : 1);
            outcome.accept(result);
            if (result instanceof UiActionResult.Applied) moved = true;
            else cancel();
          } catch (PolicyRefusal refused) {
            outcome.accept(
                new UiActionResult.Refused(refused.report(), java.util.Optional.of(refused)));
            cancel();
          }
        });
    return true;
  }

  @Override
  protected boolean wheel(double x, double y, double amount, boolean fine) {
    if (!isFocused()
        || !isMouseOver(x, y)
        || !admitted()
        || !Double.isFinite(amount)
        || amount == 0
        || capture != null && input != Input.WHEEL) return false;
    dispatch.accept(
        () -> {
          if (capture == null && !begin(Input.WHEEL)) return;
          var expected = capture;
          try {
            // One native wheel event selects one declared step; no invented sub-step or truncation.
            var result = control.step(expected, amount > 0 ? 1 : -1);
            outcome.accept(result);
            if (result instanceof UiActionResult.Applied) {
              moved = true;
              wheelDeadline = System.nanoTime() + capturedTuning.wheelQuietMillis() * 1_000_000L;
            } else cancel();
          } catch (PolicyRefusal refused) {
            outcome.accept(
                new UiActionResult.Refused(refused.report(), java.util.Optional.of(refused)));
            cancel();
          }
        });
    return true;
  }

  private void finish(UiValueGesture.Capture expected) {
    if (!Objects.equals(capture, expected)) return;
    if (!admitted() || !isFocused()) {
      cancel();
      return;
    }
    var wasMoved = moved;
    capture = null;
    finishQueued = false;
    input = null;
    wheelDeadline = 0;
    outcome.accept(wasMoved ? control.commit(expected) : control.cancel(expected));
  }

  private boolean cancel() {
    var expected = capture;
    if (expected == null) return false;
    pointerBlocked |= input == Input.POINTER;
    capture = null;
    finishQueued = false;
    input = null;
    wheelDeadline = 0;
    try {
      var result = control.cancel(expected);
      outcome.accept(result);
      display(control.presentation(displayUnit));
      return result instanceof UiActionResult.Applied;
    } catch (PolicyRefusal retired) {
      /* The actual leaf or owner already retired this proposal. */
      clearPresentation();
      return false;
    }
  }

  @Override
  protected net.minecraft.network.chat.MutableComponent createNarrationMessage() {
    return Component.translatable(
        "gui.narrate.slider", label.copy().append(": ").append(getMessage()));
  }

  @Override
  public void updateWidgetNarration(
      net.minecraft.client.gui.narration.NarrationElementOutput output) {
    output.add(
        net.minecraft.client.gui.narration.NarratedElementType.TITLE, createNarrationMessage());
    if (active)
      output.add(
          net.minecraft.client.gui.narration.NarratedElementType.USAGE,
          Component.translatableWithFallback(
              "reform.ui.scalar_slider_usage",
              "Use arrow keys to preview; release to edit. Press Escape to cancel."));
  }
}
