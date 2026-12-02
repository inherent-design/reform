package design.inherent.reform.presentation.ui;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** One selected-point proposal over the original typed owner; no accepted point or history copy. */
public final class UiTimeLanePoint<S, P> implements AutoCloseable {
  /**
   * Explicit original-unit mapping, called only in guarded update/input projections. Returning a
   * complete point must preserve its non-axis data. Native integer times, snapping, units, and
   * representability belong to this adapter and the complete owner type, never hidden rounding.
   */
  public interface Projection<P> {
    TimeLane.Position coordinates(P point);

    P propose(P point, TimeLane.Position position);
  }

  /**
   * The same original owner's selected point, complete type, key identity, and atomic command.
   * Stamps must have the same immutable value semantics in both owner publications. The key ID is
   * supplied from the original stamp, not inferred from coordinates, object identity, or a caption.
   */
  public record Binding<S, P>(
      UiRead<UiValueGesture.OwnedValue<S, P>> source,
      ValueType<P> type,
      UiCommand<UiValueGesture.OwnerEdit<S, P>> edits,
      Function<S, String> keyId,
      Projection<P> projection) {
    public Binding {
      Objects.requireNonNull(source);
      Objects.requireNonNull(type);
      Objects.requireNonNull(edits);
      Objects.requireNonNull(keyId);
      Objects.requireNonNull(projection);
    }
  }

  /** Exact original-unit text; no parsing, trimming, rounding, or normalization is implied. */
  public record EntryText(String time, String value) {
    public EntryText {
      Objects.requireNonNull(time);
      Objects.requireNonNull(value);
      if ((long) time.length() + value.length() > 4096)
        throw new IllegalArgumentException("A complete point entry exceeds its text allowance");
    }
  }

  /**
   * The original point's formatter/parser, evaluated under the cached-read guard, never paint.
   * Parse both raw strings into one complete P, preserving non-axis data. Native units, exact
   * integer/float admission, spelling, and representability remain explicit original decisions.
   */
  public interface TextAdapter<P> {
    EntryText format(P point);

    DecodedValue<P> parse(P basis, EntryText input);
  }

  /** Parser feedback and actual gesture/owner outcome; Applied does not imply Save or Apply. */
  public record TextAttempt(UiActionResult result, ValidationReport report) {
    public TextAttempt {
      Objects.requireNonNull(result);
      Objects.requireNonNull(report);
      if (result instanceof UiActionResult.Refused refused) {
        if (!refused.report().equals(report))
          throw new IllegalArgumentException("A text refusal must retain the same report");
      } else if (!report.valid())
        throw new IllegalArgumentException("Invalid text cannot have an admitted outcome");
    }
  }

  /** Cached display coordinates only. A host must retain the observation's READ disclosure. */
  public record Presentation(
      String keyId,
      TimeLane.Position position,
      UiAvailability editing,
      UiValueGesture.Phase phase) {}

  private final UiScope scope;
  private final Parameter<Double> parameter;
  private final UiRead<UiTimeLane.Source<S>> lane;
  private final Binding<S, P> binding;
  private final List<UiRead<?>> sources;
  private final UiCommand<UiValueGesture.OwnerEdit<S, P>> command;
  private final UiValueGesture<P> gesture;
  private final UiRead<Presentation> presented;
  private final UiRead<UiGestures.Submission> submission;

  UiTimeLanePoint(
      UiScope attachment,
      Parameter<Double> parameter,
      UiRead<UiTimeLane.Source<S>> lane,
      Binding<S, P> binding) {
    this.parameter = Objects.requireNonNull(parameter);
    this.lane = Objects.requireNonNull(lane);
    this.binding = Objects.requireNonNull(binding);
    var declared = List.copyOf(binding.edits().dependencies());
    Set<UiRead<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    var reads = new ArrayList<UiRead<?>>();
    for (var read :
        java.util.stream.Stream.concat(
                java.util.stream.Stream.<UiRead<?>>of(lane, binding.source()), declared.stream())
            .toList()) {
      Objects.requireNonNull(read);
      if (seen.add(read)) reads.add(read);
    }
    sources = List.copyOf(reads);
    attachment.project(sources, () -> null); // Root/dependency checks precede child allocation.
    scope = attachment.child();
    command =
        new UiCommand<>() {
          public List<UiRead<?>> dependencies() {
            return sources;
          }

          public UiAvailability availability() {
            current();
            return Objects.requireNonNull(binding.edits().availability());
          }

          public UiActionResult invoke(UiValueGesture.OwnerEdit<S, P> edit) {
            // The actual original owner still atomically checks stamp, authority and full domain.
            return Objects.requireNonNull(binding.edits().invoke(edit));
          }
        };
    UiValueGesture<P> created = null;
    try {
      created = UiGestures.owner(scope, binding.source(), binding.type(), command);
      gesture = created;
      submission = UiGestures.submission(gesture);
      presented =
          scope.derive(
              new UiReadKey<>(
                  DocumentId.parse("reform:time_lane_point_presentation"),
                  SnapshotPolicy.immutable(),
                  SnapshotContext.Limits.CONFIGURATION,
                  Math.min(16384, scope.limits().maximumStateBytes()),
                  UiTimeLanePoint::weight),
              java.util.stream.Stream.concat(
                      sources.stream(), java.util.stream.Stream.of(gesture.state(), submission))
                  .toList(),
              ignored -> presentationValue());
    } catch (RuntimeException | Error failure) {
      if (created != null) created.close();
      scope.close();
      throw failure;
    }
  }

  private UiValueGesture.OwnedValue<S, P> current() {
    var original = lane.snapshot().value();
    var point = binding.source().snapshot().value();
    String id = binding.keyId().apply(point.stamp());
    if (original.parameter() != parameter
        || !original.stamp().equals(point.stamp())
        || id == null
        || original.selected().filter(id::equals).isEmpty())
      throw new PolicyRefusal(
          "lane.point_changed", "Select the current original point before editing.");
    var entry = original.lane().find(id);
    if (entry.isEmpty())
      throw new PolicyRefusal("lane.key_missing", "This key is no longer available in the lane.");
    var position = Objects.requireNonNull(binding.projection().coordinates(point.value()));
    if (!position.sample().domain().equals(original.lane().curve().domain())
        || Double.compare(position.sample().time(), entry.get().key().time()) != 0
        || Double.compare(position.value(), entry.get().key().value()) != 0)
      throw new PolicyRefusal(
          "lane.point_mismatch", "The selected point does not match this original lane.");
    return point;
  }

  private Presentation presentationValue() {
    var original = current();
    var state = gesture.state().snapshot().value();
    P point = state.proposal().orElse(original.value());
    var position = Objects.requireNonNull(binding.projection().coordinates(point));
    var available = command.availability();
    if (state.phase() == UiValueGesture.Phase.SUBMITTING)
      available =
          UiAvailability.blocked(
              "gesture.commit_requested",
              "Check the current edit outcome before starting another gesture.");
    if (state.phase() == UiValueGesture.Phase.SUBMITTED) {
      var actual = submission.snapshot().value();
      if (!actual.operation().equals(state.operation()) || !actual.terminal())
        available =
            UiAvailability.blocked(
                "gesture.commit_pending",
                "Check the requested edit outcome before starting another gesture.");
    }
    return new Presentation(
        binding.keyId().apply(original.stamp()), position, available, state.phase());
  }

  private static long weight(Presentation value) {
    long bytes =
        256L + 2L * value.keyId().length() + 2L * value.position().sample().domain().id().length();
    for (var issue : value.editing().report().issues()) {
      bytes +=
          128L
              + 2L * issue.code().length()
              + 2L * issue.fallback().length()
              + 2L * issue.path().toString().length();
      for (var path : issue.related()) bytes += 2L * path.toString().length();
      for (var entry : issue.arguments().entrySet())
        bytes += 2L * entry.getKey().length() + 2L * entry.getValue().length();
    }
    return bytes;
  }

  public List<UiRead<?>> dependencies() {
    scope.requireCurrent();
    return java.util.stream.Stream.concat(
            sources.stream(), java.util.stream.Stream.of(gesture.state(), submission, presented))
        .toList();
  }

  /** Inputs for a bounded presentation attempt; the derived read is separately available below. */
  public List<UiRead<?>> captureDependencies() {
    scope.requireCurrent();
    return java.util.stream.Stream.concat(
            sources.stream(), java.util.stream.Stream.of(gesture.state(), submission))
        .toList();
  }

  /** Cache only during update/input and retain the attempt's original READ/lifetime disclosure. */
  public UiProjectionAttempt<Presentation> capture() {
    return scope.attemptProjection(captureDependencies(), this::presentationValue);
  }

  public UiRead<Presentation> presentation() {
    scope.requireCurrent();
    return presented;
  }

  public UiRead<UiValueGesture.State<P>> state() {
    return gesture.state();
  }

  public UiValueGesture.Start begin() {
    var original =
        scope.project(
            sources,
            () -> {
              var ready = command.availability();
              if (!ready.available()) throw new PolicyRefusal(ready.report());
              return current().value();
            });
    return gesture.begin(original);
  }

  public UiActionResult move(UiValueGesture.Capture capture, TimeLane.Position position) {
    Objects.requireNonNull(position);
    P next;
    try {
      next =
          scope.project(
              dependencies(),
              () -> {
                current();
                if (!position
                    .sample()
                    .domain()
                    .equals(lane.snapshot().value().lane().curve().domain()))
                  throw new PolicyRefusal(
                      "lane.point_domain", "Use the original point's time domain.");
                var state = gesture.state().snapshot().value();
                if (state.phase() != UiValueGesture.Phase.ACTIVE
                    || state.capture().filter(capture::equals).isEmpty())
                  throw new PolicyRefusal("gesture.stale", "Start a new point gesture.");
                return Objects.requireNonNull(
                    binding.projection().propose(state.proposal().orElseThrow(), position));
              });
    } catch (PolicyRefusal refusal) {
      return new UiActionResult.Refused(refusal.report(), Optional.of(refusal));
    }
    return gesture.update(capture, next);
  }

  /**
   * Format only the actual accepted owner observation, retaining its original READ disclosure. An
   * active frontend keeps its own exact raw text/caret rather than formatting over a draft.
   */
  public UiProjectionAttempt<EntryText> captureText(TextAdapter<P> adapter) {
    Objects.requireNonNull(adapter);
    return scope.attemptProjection(
        List.of(lane, binding.source()),
        () -> Objects.requireNonNull(adapter.format(current().value())));
  }

  record TextBasis<S, P>(UiSnapshot<UiValueGesture.OwnedValue<S, P>> snapshot, EntryText text) {}

  List<UiRead<?>> textDependencies() {
    return List.of(lane, binding.source());
  }

  UiProjectionAttempt<TextBasis<S, P>> captureTextBasis(TextAdapter<P> adapter) {
    return scope.attemptProjection(
        textDependencies(),
        () -> {
          var point = current();
          var original =
              (UiObservation.Available<UiValueGesture.OwnedValue<S, P>>)
                  binding.source().snapshot();
          return new TextBasis<>(
              original.data(), Objects.requireNonNull(adapter.format(point.value())));
        });
  }

  boolean isOpen() {
    return scope.isOpen();
  }

  /** Two exact raw buffers sharing this controller's original point gesture and atomic command. */
  public UiTimeLanePointEntry<S, P> textEntry(TextAdapter<P> adapter) {
    return new UiTimeLanePointEntry<>(scope, this, binding.source(), adapter);
  }

  /**
   * Parse both strings against the complete current local point proposal. A refusal leaves that
   * proposal and the caller's raw text unchanged; it enters no owner command. Exact text never
   * travels through the display-coordinate propose adapter. Full type validation is shared with
   * pointer/keyboard gestures. Warnings remain in the returned report.
   */
  public TextAttempt previewText(
      UiValueGesture.Capture capture, TextAdapter<P> adapter, EntryText input) {
    Objects.requireNonNull(capture);
    Objects.requireNonNull(adapter);
    Objects.requireNonNull(input);
    DecodedValue<P> decoded;
    try {
      decoded =
          scope.project(
              captureDependencies(),
              () -> {
                current();
                var state = gesture.state().snapshot().value();
                if (state.phase() != UiValueGesture.Phase.ACTIVE
                    || state.capture().filter(capture::equals).isEmpty())
                  throw new PolicyRefusal("gesture.stale_capture", "Start a current point entry.");
                var parsed =
                    Objects.requireNonNull(adapter.parse(state.proposal().orElseThrow(), input));
                if (parsed.value().isPresent()) {
                  TimeLane.Position position;
                  try {
                    position =
                        Objects.requireNonNull(
                            binding.projection().coordinates(parsed.value().orElseThrow()));
                  } catch (IllegalArgumentException unrepresentable) {
                    var report =
                        parsed
                            .report()
                            .and(
                                new PolicyRefusal(
                                        "lane.point_coordinates",
                                        "This point cannot be represented in its original time/value display.")
                                    .report());
                    var refusal = new PolicyRefusal(report);
                    refusal.initCause(unrepresentable);
                    throw refusal;
                  }
                  if (!position
                      .sample()
                      .domain()
                      .equals(lane.snapshot().value().lane().curve().domain()))
                    throw new PolicyRefusal(
                        parsed
                            .report()
                            .and(
                                new PolicyRefusal(
                                        "lane.point_domain",
                                        "Use the original point's time domain.")
                                    .report()));
                }
                return parsed;
              });
    } catch (PolicyRefusal refused) {
      return textAttempt(
          new UiActionResult.Refused(refused.report(), Optional.of(refused)),
          ValidationReport.VALID);
    }
    if (decoded.value().isEmpty())
      return new TextAttempt(
          new UiActionResult.Refused(decoded.report(), Optional.empty()), decoded.report());
    return textAttempt(gesture.update(capture, decoded.value().orElseThrow()), decoded.report());
  }

  /**
   * Reparse the actual current text before committing; invalid text never commits an older preview.
   */
  public TextAttempt commitText(
      UiValueGesture.Capture capture, TextAdapter<P> adapter, EntryText input) {
    var preview = previewText(capture, adapter, input);
    if (!(preview.result() instanceof UiActionResult.Applied)) return preview;
    return textAttempt(commit(capture), preview.report());
  }

  private static TextAttempt textAttempt(UiActionResult result, ValidationReport parsed) {
    if (result instanceof UiActionResult.Refused refused) {
      var report = parsed.and(refused.report());
      return new TextAttempt(new UiActionResult.Refused(report, refused.cause()), report);
    }
    return new TextAttempt(result, parsed);
  }

  public UiActionResult commit(UiValueGesture.Capture capture) {
    try {
      boolean unchanged =
          scope.project(
              dependencies(),
              () -> {
                var state = gesture.state().snapshot().value();
                return state.phase() == UiValueGesture.Phase.ACTIVE
                    && state.capture().filter(capture::equals).isPresent()
                    && binding.type().equivalent(current().value(), state.proposal().orElseThrow());
              });
      if (unchanged) return gesture.cancel(capture);
    } catch (PolicyRefusal refusal) {
      return new UiActionResult.Refused(refusal.report(), Optional.of(refusal));
    }
    return gesture.commit(capture);
  }

  public UiActionResult cancel(UiValueGesture.Capture capture) {
    return gesture.cancel(capture);
  }

  @Override
  public void close() {
    gesture.close();
    scope.close();
  }
}
