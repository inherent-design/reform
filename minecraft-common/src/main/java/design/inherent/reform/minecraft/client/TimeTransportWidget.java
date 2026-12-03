package design.inherent.reform.minecraft.client;

import com.mojang.blaze3d.platform.InputConstants;
import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.minecraft.client.ui.TimeTransportParts;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ThemeValues.Role;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiTimeTransport;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Native interactive ruler. Painting uses cached geometry; the original service owns every seek.
 */
final class TimeTransportWidget extends NativeChoiceWidget implements NativeCapturedInput {
  private UiTimeTransport<?>.Frame frame;
  private TimeTransportParts<?> parts;
  private TimeTransportParts.Window window;
  private ClientTheme theme = ClientTheme.standard();
  private BooleanSupplier attached = () -> false;
  private Consumer<Runnable> dispatch = ignored -> {};
  private Consumer<UiActionResult> outcome = ignored -> {};
  private Function<Double, design.inherent.reform.validation.DecodedValue<ExactTime>> mapping;
  private final BooleanSupplier windowActive;
  private Object capture, sourceStamp;
  private ExactTime pending, lastDispatched;
  private ExactTime queuedTarget;
  private Object queuedRequest, inputEpoch;
  private UUID lastCaller;
  private Object lastSource;
  private boolean pointerBlocked, rebase;
  private int measuredX, measuredWidth, measuredHeight;
  private OptionalDouble processedX = OptionalDouble.empty(), requestedX = OptionalDouble.empty();
  private Component status = Component.empty(), first = Component.empty(), last = Component.empty();

  TimeTransportWidget(Component label) {
    this(label, () -> Minecraft.getInstance().isWindowActive());
  }

  TimeTransportWidget(Component label, BooleanSupplier windowActive) {
    super(label);
    this.windowActive = Objects.requireNonNull(windowActive);
  }

  static Component usage(TimeTransportParts<?> parts) {
    return Component.translatableWithFallback(
        "reform.ui.transport_usage",
        "Drag to request replay positions continuously. Filled marker: processed position; outlined marker: pending request. Outside the visible time span, no new target is requested; capture continues. Left/Right seek by %s; Shift uses %s. Home/End request the visible endpoints. Escape ends local scrubbing; entered seeks continue. This does not edit keys, save, or cancel native work.",
        exact(parts.keyStep()),
        exact(parts.fineStep()));
  }

  static Component exact(ExactTime time) {
    String number = time.numerator().toString();
    if (!time.denominator().equals(java.math.BigInteger.ONE)) number += "/" + time.denominator();
    String fallback =
        switch (time.domain().unit()) {
          case REPLAY_TICKS -> "replay ticks";
          case SECONDS -> "seconds";
          case WORLD_TICKS -> "world ticks";
          case OUTPUT_FRAMES -> "output frames";
          case UI_MONOTONIC_NANOS -> "monotonic nanoseconds";
        };
    var unit =
        Component.translatableWithFallback(
            "reform.ui.time_unit." + time.domain().unit().name().toLowerCase(java.util.Locale.ROOT),
            fallback);
    return Component.translatableWithFallback("reform.ui.exact_time", "%s %s", number, unit);
  }

  static Component status(UiTimeTransport.Source<?> source) {
    var processed =
        source
            .processed()
            .map(TimeTransportWidget::exact)
            .orElseGet(
                () ->
                    Component.translatableWithFallback(
                        "reform.ui.time_not_observed", "Not observed"));
    var text =
        Component.translatableWithFallback("reform.ui.processed_time", "Processed: %s", processed);
    source
        .latest()
        .ifPresent(request -> appendRequest(text, "requested_time", "Requested: %s — %s", request));
    source
        .tracked()
        .filter(
            value ->
                source
                    .latest()
                    .filter(
                        latest ->
                            latest.generation() == value.generation()
                                && latest.caller().equals(value.caller())
                                && latest.phase() == value.phase())
                    .isEmpty())
        .ifPresent(
            request -> appendRequest(text, "tracked_time", "Your request: %s — %s", request));
    return text;
  }

  private static void appendRequest(
      net.minecraft.network.chat.MutableComponent text,
      String key,
      String fallback,
      UiTimeTransport.Observation request) {
    var phase =
        switch (request.phase()) {
          case PENDING ->
              Component.translatableWithFallback(
                  "reform.ui.seek_pending", "Waiting for processing");
          case HELD -> Component.translatableWithFallback("reform.ui.seek_held", "Waiting");
          case SETTLED -> Component.translatableWithFallback("reform.ui.seek_settled", "Processed");
          case SUPERSEDED ->
              Component.translatableWithFallback("reform.ui.seek_superseded", "Superseded");
          case UNKNOWN ->
              Component.translatableWithFallback("reform.ui.seek_unknown", "Outcome unknown");
          case FAILED -> Component.translatableWithFallback("reform.ui.seek_failed", "Failed");
        };
    text.append(" · ")
        .append(
            Component.translatableWithFallback(
                "reform.ui." + key, fallback, exact(request.target()), phase));
    for (var issue : request.report().issues()) text.append(" ").append(issue.fallback());
  }

  void bind(
      Component label,
      UiTimeTransport<?>.Frame frame,
      TimeTransportParts<?> parts,
      TimeTransportParts.Window window,
      Function<Double, design.inherent.reform.validation.DecodedValue<ExactTime>> mapping,
      ClientTheme theme,
      BooleanSupplier attached,
      Consumer<Runnable> dispatch,
      Consumer<UiActionResult> outcome) {
    var source = frame.source();
    if (capture != null && !Objects.equals(sourceStamp, source.stamp())) cancel();
    if (!Objects.equals(lastSource, source.stamp())) {
      lastDispatched = null;
      lastCaller = null;
    }
    source
        .tracked()
        .filter(value -> value.caller().filter(id -> id.equals(lastCaller)).isPresent())
        .filter(
            value ->
                value.phase() == UiTimeTransport.Phase.SUPERSEDED
                    || value.phase() == UiTimeTransport.Phase.FAILED
                    || value.phase() == UiTimeTransport.Phase.UNKNOWN
                    || source
                        .latest()
                        .filter(latest -> latest.generation() > value.generation())
                        .isPresent())
        .ifPresent(ignored -> lastDispatched = null);
    if (capture != null && this.window != null && !this.window.equals(window)) {
      pending = null;
      rebase = true;
    }
    this.frame = frame;
    this.parts = parts;
    this.window = window;
    this.mapping = Objects.requireNonNull(mapping);
    this.theme = theme;
    this.attached = attached;
    this.dispatch = dispatch;
    this.outcome = outcome;
    setMessage(label);
    status = status(source);
    first = Component.literal(Double.toString(window.first()));
    last = Component.literal(Double.toString(window.last()));
    measure();
  }

  private boolean admitted() {
    return frame != null
        && active
        && visible
        && attached.getAsBoolean()
        && frame.disclosure().allowed()
        && windowActive.getAsBoolean();
  }

  private void measure() {
    if (getWidth() <= 12 || getHeight() <= 12 || frame == null) return;
    if (capture != null && (measuredX != getX() || measuredWidth != getWidth())) {
      pending = null;
      rebase = true;
    }
    measuredX = getX();
    measuredWidth = getWidth();
    measuredHeight = getHeight();
    var viewport = window.viewport(getWidth() - 12);
    var source = frame.source();
    processedX =
        source
            .processed()
            .map(time -> viewport.project(sample(time)))
            .orElse(OptionalDouble.empty());
    requestedX =
        source
            .latest()
            .filter(
                value ->
                    value.phase() == UiTimeTransport.Phase.PENDING
                        || value.phase() == UiTimeTransport.Phase.HELD
                        || value.phase() == UiTimeTransport.Phase.UNKNOWN)
            .map(value -> viewport.project(sample(value.target())))
            .orElse(OptionalDouble.empty());
  }

  private static TimeCurve.Sample sample(ExactTime value) {
    return new TimeCurve.Sample(
        value.domain().identity(),
        value.numerator().doubleValue() / value.denominator().doubleValue());
  }

  void poll() {
    if (frame == null) return;
    if (!admitted() || (capture != null && !isFocused())) {
      cancel();
      return;
    }
    measure();
    flush();
  }

  private void propose(double x) {
    double local = x - getX() - 6;
    if (!Double.isFinite(local) || local < 0 || local > getWidth() - 12) {
      pending = null; // Preserve capture without clamping onto an endpoint.
      return;
    }
    design.inherent.reform.validation.DecodedValue<ExactTime> target;
    try {
      target =
          Objects.requireNonNull(
              mapping.apply(window.viewport(getWidth() - 12).sampleAt(local).time()));
    } catch (PolicyRefusal refused) {
      pending = null;
      outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
      return;
    } catch (RuntimeException failed) {
      cancel();
      dispatch.accept(
          () -> {
            throw failed;
          });
      return;
    }
    if (!target.report().valid()) {
      pending = null;
      outcome.accept(new UiActionResult.Refused(target.report(), Optional.empty()));
      return;
    }
    var value = target.value().orElseThrow();
    if (!parts.domain().equals(value.domain())) {
      pending = null;
      var refused =
          new PolicyRefusal(
              "transport.mapping_domain", "The ruler returned a different time domain.");
      outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(refused)));
      return;
    }
    pending = value.equals(lastDispatched) ? null : value;
  }

  private void flush() {
    if (pending == null || !admitted()) return;
    var target = pending;
    var expected = frame.source().stamp();
    if (inputEpoch == null) inputEpoch = new Object();
    var expectedEpoch = inputEpoch;
    var expectedRequest = new Object();
    queuedRequest = expectedRequest;
    queuedTarget = target;
    lastSource = expected;
    pending = null; // Claim before dispatch refresh polls this same input again.
    dispatch.accept(
        () -> {
          if (queuedRequest != expectedRequest) return;
          if (inputEpoch != expectedEpoch
              || !admitted()
              || !isFocused()
              || !Objects.equals(expected, frame.source().stamp())) {
            queuedRequest = null;
            queuedTarget = null;
            return;
          }
          queuedRequest = null;
          queuedTarget = null;
          lastDispatched = target;
          lastSource = expected;
          lastCaller = UUID.randomUUID();
          try {
            var result = frame.seek(lastCaller, target);
            outcome.accept(result);
            if (result instanceof UiActionResult.Refused) {
              lastDispatched = null;
              lastCaller = null;
              cancel();
            }
          } catch (RuntimeException | Error entered) {
            lastDispatched = null;
            cancel();
            throw entered; // Retain an entered unknown outcome; never retry from polling.
          }
        });
  }

  private boolean cancel() {
    boolean held = capture != null;
    capture = null;
    sourceStamp = null;
    inputEpoch = null;
    queuedRequest = null;
    queuedTarget = null;
    pending = null;
    rebase = false;
    pointerBlocked = held;
    return held;
  }

  void suspend() {
    cancel();
    frame = null;
    parts = null;
    mapping = null;
    window = null;
    lastDispatched = null;
    lastCaller = null;
    lastSource = null;
    processedX = requestedX = OptionalDouble.empty();
    status = first = last = Component.empty();
    attached = () -> false;
    dispatch = ignored -> {};
    outcome = ignored -> {};
  }

  boolean hasCapturedInteraction() {
    return capture != null;
  }

  @Override
  public boolean hasPointerCapture() {
    return capture != null;
  }

  @Override
  public boolean cancelCapturedInteraction() {
    return cancel();
  }

  @Override
  public boolean dragCapturedPointer(double x, double y, int button, double dx, double dy) {
    return listDrag(x, y, button);
  }

  @Override
  public boolean releaseCapturedPointer(int button) {
    return listRelease(button);
  }

  @Override
  protected boolean listClick(double x, double y, int button) {
    if (button != InputConstants.MOUSE_BUTTON_LEFT || !admitted() || !isMouseOver(x, y))
      return false;
    pointerBlocked = false;
    setFocused(true);
    capture = new Object();
    inputEpoch = new Object();
    sourceStamp = frame.source().stamp();
    lastDispatched = null;
    measure();
    rebase = false;
    propose(x);
    return true;
  }

  @Override
  protected boolean listDrag(double x, double y, int button) {
    if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
    if (capture == null) return pointerBlocked;
    if (!admitted() || !isFocused()) {
      cancel();
      return true;
    }
    measure();
    if (rebase) {
      rebase = false;
      return true;
    }
    propose(x);
    return true;
  }

  @Override
  protected boolean listRelease(int button) {
    if (button != InputConstants.MOUSE_BUTTON_LEFT) return false;
    boolean consumed = capture != null || pointerBlocked;
    if (capture != null) flush();
    capture = null;
    sourceStamp = null;
    pending = null;
    pointerBlocked = false;
    return consumed;
  }

  @Override
  protected boolean listRelease() {
    return listRelease(InputConstants.MOUSE_BUTTON_LEFT);
  }

  @Override
  protected boolean listKey(int key) {
    return listKey(key, false, false);
  }

  @Override
  protected boolean listKey(int key, boolean fine, boolean shortcut) {
    if (!admitted() || !isFocused() || shortcut) return false;
    if (key == InputConstants.KEY_ESCAPE) return cancel();
    if (key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
      propose(getX() + 6 + (key == InputConstants.KEY_HOME ? 0 : getWidth() - 12));
      flush();
      return true;
    }
    if (key != InputConstants.KEY_LEFT && key != InputConstants.KEY_RIGHT) return false;
    var source = frame.source();
    var local = queuedTarget != null ? queuedTarget : lastDispatched;
    var base =
        Objects.equals(lastSource, source.stamp()) && local != null
            ? Optional.of(local)
            : source.processed();
    if (base.isEmpty()) return true;
    try {
      var step = fine ? parts.fineStep() : parts.keyStep();
      pending = base.orElseThrow().add(step.scale(key == InputConstants.KEY_LEFT ? -1 : 1, 1));
    } catch (IllegalArgumentException | ArithmeticException unrepresentable) {
      pending = null;
      var refused =
          new PolicyRefusal(
              "transport.step_unrepresentable", "This seek step cannot be represented.");
      outcome.accept(new UiActionResult.Refused(refused.report(), Optional.of(unrepresentable)));
      return true;
    }
    flush(); // Outside numeric preparation: entered exceptions keep their original meaning.
    return true;
  }

  @Override
  protected Component listNarration() {
    return getMessage().copy().append(". ").append(status);
  }

  @Override
  protected Component listUsage() {
    return parts == null ? Component.empty() : usage(parts);
  }

  @Override
  protected void drawList(FormCanvas canvas) {
    if (frame == null
        || !frame.disclosure().allowed()
        || !attached.getAsBoolean()
        || measuredWidth != getWidth()
        || measuredHeight != getHeight()) return;
    var values = theme.values();
    int left = getX() + 6, right = getRight() - 6, top = getY() + 8, bottom = getBottom() - 22;
    canvas.fill(getX(), getY(), getRight(), getBottom(), values.value(Role.SURFACE_FORM));
    canvas.enableScissor(getX(), getY(), getRight(), getBottom());
    try {
      canvas.hLine(left, right, bottom, values.value(Role.LINE));
      for (int i = 0; i <= 8; i++) {
        int x = left + (right - left) * i / 8;
        canvas.vLine(x, bottom - 4, bottom, values.value(Role.LINE));
      }
      if (processedX.isPresent()) {
        int x = left + (int) Math.round(processedX.getAsDouble());
        canvas.fill(x - 1, top, x + 2, bottom, values.value(Role.LINE_SELECTED));
      }
      if (requestedX.isPresent()) {
        int x = left + (int) Math.round(requestedX.getAsDouble());
        canvas.vLine(x - 3, top, bottom - 1, values.value(Role.FOCUS));
        canvas.vLine(x + 3, top, bottom - 1, values.value(Role.FOCUS));
        canvas.hLine(x - 3, x + 3, top, values.value(Role.FOCUS));
      }
      var font = Minecraft.getInstance().font;
      theme.draw(canvas, font, ClientTheme.TextRole.SUPPORT, first, left, bottom + 5, false);
      theme.draw(
          canvas,
          font,
          ClientTheme.TextRole.SUPPORT,
          last,
          right - font.width(last),
          bottom + 5,
          false);
    } finally {
      canvas.disableScissor();
    }
  }
}
