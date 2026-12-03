package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.*;
import java.util.*;
import java.util.function.Supplier;

/** Captured view requests over the original window owner; never a key or transport writer. */
public final class TimeLaneNavigation<S> implements AutoCloseable {
  private record Prepared<S>(
      UiTimeLane.Source<S> source,
      TimeLaneParts.Window window,
      double width,
      List<Long> revisions,
      UiAvailability availability) {}

  private final UiScope scope;
  private final TimeLaneParts<S> parts;
  private final UiCommand<TimeLaneParts.WindowChange<S>> requests;
  private final List<UiRead<?>> inputs;
  private Frame latest;
  private Prepared<S> enteredBasis;

  private static boolean sameInputs(Prepared<?> first, Prepared<?> second) {
    return first.source().equals(second.source())
        && first.window().equals(second.window())
        && first.revisions().equals(second.revisions())
        && first.availability().equals(second.availability());
  }

  TimeLaneNavigation(
      UiScope parent, TimeLaneParts<S> parts, UiCommand<TimeLaneParts.WindowChange<S>> requests) {
    this.parts = Objects.requireNonNull(parts);
    this.requests = Objects.requireNonNull(requests);
    var declared = Objects.requireNonNull(requests.dependencies());
    if (declared.size() > parent.limits().maximumDependencies())
      throw new PolicyRefusal(
          "lane.window_dependency_budget", "This window has too many presentation inputs.");
    Set<UiRead<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    var reads = new ArrayList<UiRead<?>>();
    for (var read :
        java.util.stream.Stream.concat(
                java.util.stream.Stream.<UiRead<?>>of(parts.source(), parts.window()),
                declared.stream())
            .toList()) {
      if (seen.add(Objects.requireNonNull(read))) reads.add(read);
    }
    inputs = List.copyOf(reads);
    parent.project(inputs, () -> null); // Root/lifetime/dependency checks precede child allocation.
    scope = parent.child();
  }

  private Prepared<S> prepare(double width) {
    var source = parts.source().snapshot().value();
    var window = parts.window().snapshot().value();
    if (source.parameter() != parts.parameter()
        || !source.lane().curve().domain().equals(window.domain()))
      throw new PolicyRefusal("lane.window_source", "The window belongs to a different lane.");
    window.plane(width, 1); // Validate measured geometry without changing the original window.
    return new Prepared<>(
        source,
        window,
        width,
        inputs.stream().map(input -> input.snapshot().revision()).toList(),
        Objects.requireNonNull(requests.availability()));
  }

  public List<UiRead<?>> dependencies() {
    scope.requireCurrent();
    return inputs;
  }

  /** Row help can inspect readiness without replacing the widget's measured frame. */
  public UiAvailability availability() {
    var attempt = scope.attemptProjection(inputs, () -> prepare(1).availability());
    if (attempt instanceof UiProjectionAttempt.Failed<UiAvailability> failed) throw failed.cause();
    return ((UiProjectionAttempt.Value<UiAvailability>) attempt).value();
  }

  /** Prepare outside paint. Retain only the current frame; no source refresh or frame queue. */
  public UiProjectionAttempt<Frame> capture(double width) {
    var captured = scope.attemptProjection(inputs, () -> prepare(width));
    if (captured instanceof UiProjectionAttempt.Failed<Prepared<S>> failed) {
      latest = null;
      RuntimeException cause =
          failed
              .disclosure()
              .refusal()
              .<RuntimeException>map(value -> value)
              .orElseGet(failed::cause);
      return new UiProjectionAttempt.Failed<>(cause, failed.disclosure());
    }
    var value = (UiProjectionAttempt.Value<Prepared<S>>) captured;
    if (enteredBasis != null && !sameInputs(enteredBasis, value.value())) enteredBasis = null;
    if (latest == null
        || !latest.prepared.equals(value.value())
        || !latest.disclosure.sameAdmission(value.disclosure()))
      latest = new Frame(value.value(), value.disclosure());
    return new UiProjectionAttempt.Value<>(latest, value.disclosure());
  }

  /** One cached view with original READ admission and explicit single-entry request semantics. */
  public final class Frame {
    private final Prepared<S> prepared;
    private final UiDisclosure disclosure;
    private boolean entered;

    private Frame(Prepared<S> prepared, UiDisclosure disclosure) {
      this.prepared = prepared;
      this.disclosure = disclosure;
    }

    public UiDisclosure disclosure() {
      return disclosure;
    }

    private void requireReadable() {
      disclosure
          .refusal()
          .ifPresent(
              failed -> {
                throw failed;
              });
    }

    public TimeLaneParts.Window window() {
      requireReadable();
      return prepared.window();
    }

    public UiAvailability availability() {
      requireReadable();
      return prepared.availability();
    }

    public S stamp() {
      requireReadable();
      return prepared.source().stamp();
    }

    private TimeLane.Plane plane() {
      return prepared.window().plane(prepared.width(), 1);
    }

    private TimeLane.Plane withViewport(TimeLane.Viewport viewport) {
      return new TimeLane.Plane(
          viewport, prepared.window().minimumValue(), prepared.window().maximumValue(), 1);
    }

    public UiActionResult pan(double deltaPixels) {
      return submit(() -> withViewport(plane().viewport().pan(deltaPixels)));
    }

    public UiActionResult zoom(double anchorX, double spanScale) {
      return submit(() -> withViewport(plane().viewport().zoom(anchorX, spanScale)));
    }

    /** One original request for both axes of a high-resolution wheel event. */
    public UiActionResult panAndZoom(double deltaPixels, double anchorX, double spanScale) {
      return submit(
          () -> withViewport(plane().viewport().pan(deltaPixels).zoom(anchorX, spanScale)));
    }

    /** Explicit restoration through the current owner, never a local rollback. */
    public UiActionResult restoreWindow(TimeLaneParts.Window original) {
      Objects.requireNonNull(original);
      return submit(
          () -> {
            if (!original.domain().equals(prepared.window().domain()))
              throw new PolicyRefusal(
                  "lane.window_domain", "This window belongs to a different time domain.");
            return original.plane(prepared.width(), 1);
          });
    }

    public UiActionResult revealSelected() {
      return submit(
          () -> {
            var id =
                prepared
                    .source()
                    .selected()
                    .orElseThrow(
                        () ->
                            new PolicyRefusal(
                                "lane.window_selection_missing", "Select a key to reveal."));
            if (prepared.source().lane().find(id).isEmpty())
              throw new PolicyRefusal("lane.key_missing", "This selected key is unavailable.");
            return prepared.source().lane().revealPoint(id, plane());
          });
    }

    private UiActionResult submit(Supplier<TimeLane.Plane> proposal) {
      TimeLaneParts.WindowChange<S> request;
      try {
        requireReadable();
        if (latest != this)
          throw new PolicyRefusal(
              "lane.window_frame_stale", "Use the current measured window view.");
        if (entered || (enteredBasis != null && sameInputs(enteredBasis, prepared)))
          throw new PolicyRefusal(
              "lane.window_requested", "Check the window request's result before trying again.");
        if (!prepared.availability().available())
          throw new PolicyRefusal(prepared.availability().report());
        var expected = prepared.window();
        TimeLaneParts.Window proposed;
        try {
          var projection = proposal.get();
          var viewport = projection.viewport();
          proposed =
              new TimeLaneParts.Window(
                  expected.domain(),
                  viewport.first(),
                  viewport.last(),
                  projection.minimumValue(),
                  projection.maximumValue(),
                  expected.height());
        } catch (IllegalArgumentException invalid) {
          var refused =
              new PolicyRefusal(
                  "lane.window_unrepresentable", "This window movement cannot be represented.");
          return new UiActionResult.Refused(refused.report(), Optional.of(invalid));
        }
        request =
            scope.project(
                inputs,
                () -> {
                  var current = prepare(prepared.width());
                  if (!current.availability().available())
                    throw new PolicyRefusal(current.availability().report());
                  if (!prepared.equals(current))
                    throw new PolicyRefusal(
                        "lane.window_changed", "The lane or window changed. Use the current view.");
                  return new TimeLaneParts.WindowChange<>(
                      prepared.source().stamp(), expected, proposed);
                });
      } catch (PolicyRefusal refused) {
        return new UiActionResult.Refused(refused.report(), Optional.of(refused));
      }
      // A current unchanged view is a local no-op, not an entered owner request. In particular,
      // do not require an owner publication for a value it already has before allowing movement.
      if (request.expected().equals(request.proposed())) return new UiActionResult.Applied();
      // No post-entry catch or inferred rollback; an exception remains an unknown entered outcome.
      entered = true;
      enteredBasis = prepared;
      var result = Objects.requireNonNull(requests.invoke(request));
      if (result instanceof UiActionResult.Refused) {
        entered = false;
        if (enteredBasis == prepared) enteredBasis = null;
      }
      return result;
    }
  }

  @Override
  public void close() {
    latest = null;
    enteredBasis = null;
    scope.close(); // Does not cancel an entered original operation.
  }
}
