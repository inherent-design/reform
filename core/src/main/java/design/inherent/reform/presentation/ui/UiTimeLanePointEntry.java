package design.inherent.reform.presentation.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** UI-local exact text over one existing point controller, not another point or history writer. */
public final class UiTimeLanePointEntry<S, P> implements AutoCloseable {
  public enum Field {
    TIME,
    VALUE
  }

  public enum Stage {
    READY,
    EDITING,
    APPLIED,
    PENDING,
    UNKNOWN
  }

  /** Opaque displayed basis, minted only here. This is identity data, never edit authority. */
  public static final class Stamp<S, P> {
    private final UUID controller, epoch;
    private final UiSnapshot<UiValueGesture.OwnedValue<S, P>> basis;
    private final UiTimeLanePoint.EntryText initial;
    private final UiDisclosure read;

    private Stamp(
        UUID controller,
        UUID epoch,
        UiSnapshot<UiValueGesture.OwnedValue<S, P>> basis,
        UiTimeLanePoint.EntryText initial,
        UiDisclosure read) {
      this.controller = controller;
      this.epoch = epoch;
      this.basis = basis;
      this.initial = initial;
      this.read = read;
    }

    private Stamp<S, P> atEpoch(UUID next) {
      return new Stamp<>(controller, next, basis, initial, read);
    }
  }

  /** Guarded raw text and feedback only. APPLIED is a command receipt, not observed Save/Apply. */
  public record Presentation<S, P>(
      UiTextBuffer.State<Stamp<S, P>> time,
      UiTextBuffer.State<Stamp<S, P>> value,
      Stage stage,
      ValidationReport report,
      boolean evaluationFailed) {}

  private record Draft<S, P>(
      Stamp<S, P> stamp,
      UiTextBuffer time,
      UiTextBuffer value,
      Optional<UiValueGesture.Capture> capture,
      Stage stage,
      ValidationReport report,
      Optional<UUID> failure) {}

  private record Frame<S, P>(UUID epoch, Optional<Draft<S, P>> draft) {}

  private final UUID identity = UUID.randomUUID();
  private final UiScope scope;
  private final UiTimeLanePoint<S, P> point;
  private final UiRead<UiValueGesture.OwnedValue<S, P>> source;
  private final UiTimeLanePoint.TextAdapter<P> adapter;
  private final UiLocal<Frame<S, P>> frame;
  private final UiRead<Presentation<S, P>> presentation;
  private final UiRead<UiAvailability> editing;
  private final UiRead<UiAvailability> submissionReady;
  private final List<UiRead<?>> submissionReads;
  private final List<UiRead<?>> reads, authoring;
  private UiValueGesture.Capture activeCapture;

  private record Failure(UUID id, UiEvaluationFailure value) {}

  private Failure failure;

  UiTimeLanePointEntry(
      UiScope parent,
      UiTimeLanePoint<S, P> point,
      UiRead<UiValueGesture.OwnedValue<S, P>> source,
      UiTimeLanePoint.TextAdapter<P> adapter) {
    this.point = Objects.requireNonNull(point);
    this.source = Objects.requireNonNull(source);
    this.adapter = Objects.requireNonNull(adapter);
    scope = parent.child();
    try {
      scope.onRetire(
          () -> {
            try {
              releaseCapture();
            } finally {
              failure = null;
            }
          });
      frame =
          scope.transientState(
              key("reform:point_entry_raw", UiTimeLanePointEntry::frameBytes),
              new Frame<>(UUID.randomUUID(), Optional.empty()));
      var textReads = new ArrayList<UiRead<?>>(point.textDependencies());
      textReads.add(frame);
      reads = List.copyOf(textReads);
      presentation =
          scope.derive(
              key("reform:point_entry_display", UiTimeLanePointEntry::viewBytes),
              reads,
              ignored -> present());
      var editReads = new ArrayList<UiRead<?>>(reads);
      editReads.add(presentation);
      editReads.addAll(point.captureDependencies());
      authoring = distinct(editReads);
      editing =
          scope.derive(
              key(
                  "reform:point_entry_editing",
                  value -> UiGestures.reportBytes(value.report()) + 64),
              authoring,
              ignored -> editingNow());
      submissionReady =
          scope.derive(
              key(
                  "reform:point_entry_submit",
                  value -> UiGestures.reportBytes(value.report()) + 64),
              List.of(editing, presentation),
              ignored ->
                  submitAvailability(
                      editing.snapshot().value(), presentation.snapshot().value().stage()));
      // The action targets this original point entry, not a caret or temporary capture. Its
      // current raw pair is reparsed at entry; original lane/point publications still retire it.
      var submitReads = new ArrayList<UiRead<?>>(point.textDependencies());
      submitReads.add(submissionReady);
      submissionReads = List.copyOf(submitReads);
    } catch (RuntimeException | Error failure) {
      try {
        scope.close();
      } catch (RuntimeException | Error cleanup) {
        if (cleanup != failure) failure.addSuppressed(cleanup);
      }
      throw failure;
    }
  }

  private <T> UiReadKey<T> key(String id, java.util.function.ToLongFunction<T> bytes) {
    return new UiReadKey<>(
        DocumentId.parse(id),
        SnapshotPolicy.immutable(),
        SnapshotContext.Limits.CONFIGURATION,
        Math.min(16384, scope.limits().maximumStateBytes()),
        bytes);
  }

  private static List<UiRead<?>> distinct(List<UiRead<?>> values) {
    Set<UiRead<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    return values.stream().filter(seen::add).toList();
  }

  private static long textBytes(UiTextBuffer value) {
    return 48L + 2L * value.text().length();
  }

  private static long stampBytes(Stamp<?, ?> value) {
    return 192L
        + value.basis.retainedBytes()
        + 2L * (value.initial.time().length() + value.initial.value().length());
  }

  private static long frameBytes(Frame<?, ?> value) {
    return 64L
        + value
            .draft()
            .map(
                v ->
                    stampBytes(v.stamp())
                        + textBytes(v.time())
                        + textBytes(v.value())
                        + UiGestures.reportBytes(v.report())
                        + 128)
            .orElse(0L);
  }

  private static long viewBytes(Presentation<?, ?> value) {
    return 192L
        + stampBytes(value.time().stamp())
        + textBytes(value.time().buffer())
        + textBytes(value.value().buffer())
        + UiGestures.reportBytes(value.report());
  }

  private static void requireRead(Stamp<?, ?> stamp) {
    stamp
        .read
        .refusal()
        .ifPresent(
            refused -> {
              throw refused;
            });
  }

  private boolean matchesCurrent(Stamp<S, P> stamp) {
    var observed = source.snapshot();
    if (!(observed instanceof UiObservation.Available<UiValueGesture.OwnedValue<S, P>> available))
      return false;
    observed.value();
    return scope.sameData(available.data(), stamp.basis);
  }

  private boolean followsCurrent(Draft<S, P> draft) {
    return draft.stage() == Stage.READY || draft.stage() == Stage.APPLIED;
  }

  private Presentation<S, P> present() {
    var state = frame.snapshot().value();
    var saved = state.draft();
    if (saved.isPresent()) {
      var raw = saved.orElseThrow();
      requireRead(raw.stamp());
      if (!followsCurrent(raw) || matchesCurrent(raw.stamp()))
        return new Presentation<>(
            new UiTextBuffer.State<>(raw.stamp(), raw.time()),
            new UiTextBuffer.State<>(raw.stamp(), raw.value()),
            raw.stage(),
            raw.report(),
            raw.failure().isPresent());
    }
    var captured = point.captureTextBasis(adapter);
    if (captured instanceof UiProjectionAttempt.Failed<?> failed) throw failed.cause();
    var value = (UiProjectionAttempt.Value<UiTimeLanePoint.TextBasis<S, P>>) captured;
    var basis = value.value();
    var stamp =
        new Stamp<>(identity, state.epoch(), basis.snapshot(), basis.text(), value.disclosure());
    return new Presentation<>(
        new UiTextBuffer.State<>(stamp, UiTextBuffer.atEnd(basis.text().time())),
        new UiTextBuffer.State<>(stamp, UiTextBuffer.atEnd(basis.text().value())),
        Stage.READY,
        ValidationReport.VALID,
        false);
  }

  private UiAvailability editingNow() {
    var shown = presentation.snapshot().value();
    requireRead(shown.time().stamp());
    if (!matchesCurrent(shown.time().stamp())) return stale();
    if (shown.stage() == Stage.UNKNOWN)
      return UiAvailability.blocked(
          "lane.entry_unknown", "Check the original edit outcome before entering another point.");
    if (shown.stage() == Stage.PENDING)
      return UiAvailability.blocked(
          "lane.entry_pending",
          "Check the requested edit, then use current values to start another entry.");
    if (shown.stage() == Stage.APPLIED)
      return UiAvailability.blocked(
          "lane.entry_observation_pending",
          "The edit was admitted. Wait for the original owner's current value before editing again.");
    var attempted = point.capture();
    if (attempted instanceof UiProjectionAttempt.Failed<?> failed) {
      if (failed.cause() instanceof PolicyRefusal refused)
        return new UiAvailability(false, refused.report());
      return UiAvailability.blocked(
          "lane.entry_unavailable", "Point editing is unavailable. Check its original source.");
    }
    var actual = ((UiProjectionAttempt.Value<UiTimeLanePoint.Presentation>) attempted).value();
    if (!actual.editing().available()) return actual.editing();
    if (actual.phase() == UiValueGesture.Phase.ACTIVE) {
      var current = point.state().snapshot().value();
      var draft = frame.snapshot().value().draft();
      if (draft.isEmpty()
          || draft.orElseThrow().capture().isEmpty()
          || !draft.orElseThrow().capture().equals(current.capture()))
        return UiAvailability.blocked(
            "gesture.active", "Finish or cancel the current point gesture before entering text.");
    }
    return UiAvailability.READY;
  }

  private static UiAvailability stale() {
    return UiAvailability.blocked(
        "lane.entry_stale",
        "The selected point changed. Your text is retained; use current values before editing the new point.");
  }

  public UiRead<Presentation<S, P>> presentation() {
    scope.requireCurrent();
    return presentation;
  }

  public UiRead<UiAvailability> editing() {
    scope.requireCurrent();
    return editing;
  }

  public UiRead<UiTextBuffer.State<Stamp<S, P>>> buffer(Field field) {
    Objects.requireNonNull(field);
    scope.requireCurrent();
    // Allocate each offered buffer once, not during native paint or per input event.
    return field == Field.TIME ? timeBuffer() : valueBuffer();
  }

  private UiRead<UiTextBuffer.State<Stamp<S, P>>> time, value;

  private UiRead<UiTextBuffer.State<Stamp<S, P>>> timeBuffer() {
    if (time == null)
      time =
          scope.derive(
              key("reform:point_entry_time", v -> stampBytes(v.stamp()) + textBytes(v.buffer())),
              List.of(presentation),
              values -> values.value(presentation).time());
    return time;
  }

  private UiRead<UiTextBuffer.State<Stamp<S, P>>> valueBuffer() {
    if (value == null)
      value =
          scope.derive(
              key("reform:point_entry_value", v -> stampBytes(v.stamp()) + textBytes(v.buffer())),
              List.of(presentation),
              values -> values.value(presentation).value());
    return value;
  }

  public UiCommand<UiTextBuffer.Change<Stamp<S, P>>> changes(Field field) {
    Objects.requireNonNull(field);
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return List.of(presentation);
      }

      public UiAvailability availability() {
        presentation.snapshot().value();
        return UiAvailability
            .READY; // Caret/copy and exact local text need no domain edit authority.
      }

      public UiActionResult invoke(UiTextBuffer.Change<Stamp<S, P>> input) {
        return change(field, input);
      }
    };
  }

  private UiActionResult change(Field field, UiTextBuffer.Change<Stamp<S, P>> change) {
    try {
      scope.requireCurrent();
      var state = frame.snapshot().value();
      var stamp = Objects.requireNonNull(change).stamp();
      if (!identity.equals(stamp.controller) || !state.epoch().equals(stamp.epoch))
        throw new PolicyRefusal(
            "lane.entry_event_stale", "This event belongs to a previous text entry.");
      requireRead(stamp);
      Draft<S, P> prior =
          state.draft().filter(d -> scope.sameData(d.stamp().basis, stamp.basis)).orElse(null);
      if (prior == null)
        prior =
            new Draft<>(
                stamp,
                UiTextBuffer.atEnd(stamp.initial.time()),
                UiTextBuffer.atEnd(stamp.initial.value()),
                Optional.empty(),
                Stage.READY,
                ValidationReport.VALID,
                Optional.empty());
      var nextTime = field == Field.TIME ? change.buffer() : prior.time();
      var nextValue = field == Field.VALUE ? change.buffer() : prior.value();
      new UiTimeLanePoint.EntryText(
          nextTime.text(), nextValue.text()); // Complete combined allowance.
      boolean textChanged =
          !nextTime.text().equals(prior.time().text())
              || !nextValue.text().equals(prior.value().text());
      if (textChanged
          && (prior.stage() == Stage.APPLIED
              || prior.stage() == Stage.PENDING
              || prior.stage() == Stage.UNKNOWN))
        throw new PolicyRefusal(
            "lane.entry_requested", "Check the original edit outcome before changing this entry.");
      var next =
          new Draft<>(
              prior.stamp(),
              nextTime,
              nextValue,
              prior.capture(),
              textChanged ? Stage.EDITING : prior.stage(),
              prior.report(),
              prior.failure());
      // Retain raw text before parsing. A state-budget refusal changes neither buffer nor gesture.
      frame.replace(new Frame<>(state.epoch(), Optional.of(next)));
      if (textChanged) preview(next);
      return new UiActionResult
          .Applied(); // UI-local buffer acceptance, never an owner edit receipt.
    } catch (PolicyRefusal refused) {
      return new UiActionResult.Refused(refused.report(), Optional.of(refused));
    } catch (IllegalArgumentException excessive) {
      var refused =
          new PolicyRefusal(
              "lane.entry_budget",
              "This entry exceeds its declared text or retained-state allowance. The previous text is retained.");
      return new UiActionResult.Refused(refused.report(), Optional.of(excessive));
    }
  }

  private Draft<S, P> withResult(
      Draft<S, P> raw,
      Optional<UiValueGesture.Capture> capture,
      Stage stage,
      ValidationReport report,
      Optional<UUID> diagnostic) {
    var next =
        new Draft<>(raw.stamp(), raw.time(), raw.value(), capture, stage, report, diagnostic);
    frame.replace(new Frame<>(raw.stamp().epoch, Optional.of(next)));
    if (diagnostic.isEmpty()) failure = null;
    return next;
  }

  private Draft<S, P> ensureCapture(Draft<S, P> raw) {
    var ready = scope.project(authoring, this::editingNow);
    if (!ready.available()) throw new PolicyRefusal(ready.report());
    var actual = point.state().snapshot().value();
    if (raw.capture().isPresent()
        && raw.capture().equals(actual.capture())
        && actual.phase() == UiValueGesture.Phase.ACTIVE) return raw;
    var admitted = new ArrayList<Draft<S, P>>(1);
    // Starting this local proposal and recording its ownership are one UI update. Publishing
    // the intermediate ACTIVE-but-not-yet-owned state would falsely disable the same action.
    // No original edit, history, or operation command enters in this batch.
    scope.update(
        () -> {
          var started = point.begin();
          if (started.result() instanceof UiActionResult.Refused refused)
            throw new PolicyRefusal(refused.report());
          activeCapture = started.capture().orElseThrow();
          admitted.add(
              withResult(
                  raw, Optional.of(activeCapture), Stage.EDITING, raw.report(), raw.failure()));
        });
    return admitted.getFirst();
  }

  private void preview(Draft<S, P> input) {
    Draft<S, P> raw = input;
    try {
      raw = ensureCapture(raw);
      var parsed = point.previewText(raw.capture().orElseThrow(), adapter, text(raw));
      withResult(raw, raw.capture(), Stage.EDITING, parsed.report(), Optional.empty());
    } catch (PolicyRefusal refused) {
      withResult(raw, raw.capture(), Stage.EDITING, refused.report(), Optional.empty());
    } catch (RuntimeException failed) {
      var report =
          new PolicyRefusal(
                  "lane.entry_parse_failed",
                  "The point text could not be checked. Your text is retained; check the original parser before submitting.",
                  false)
              .report();
      recordFailure(raw, raw.capture(), Stage.EDITING, report, failed);
    }
  }

  private void recordFailure(
      Draft<S, P> raw,
      Optional<UiValueGesture.Capture> capture,
      Stage stage,
      ValidationReport report,
      RuntimeException cause) {
    var previous = failure;
    var next = new Failure(UUID.randomUUID(), new UiEvaluationFailure(report, cause));
    failure = next;
    try {
      withResult(raw, capture, stage, report, Optional.of(next.id()));
    } catch (RuntimeException | Error failed) {
      failure = previous;
      throw failed;
    }
  }

  /** Original callback diagnostic, separately guarded; exception graphs are not captured values. */
  public UiProjectionAttempt<Optional<UiEvaluationFailure>> captureFailure() {
    var declared = new ArrayList<UiRead<?>>(reads);
    declared.add(presentation);
    return scope.attemptProjection(
        declared,
        () -> {
          presentation
              .snapshot()
              .value(); // Includes the retained raw basis's original READ admission.
          var raw = frame.snapshot().value().draft();
          return raw.isPresent()
                  && failure != null
                  && raw.orElseThrow().failure().filter(failure.id()::equals).isPresent()
              ? Optional.of(failure.value())
              : Optional.empty();
        });
  }

  private UiTimeLanePoint.EntryText text(Draft<S, P> raw) {
    return new UiTimeLanePoint.EntryText(raw.time().text(), raw.value().text());
  }

  public UiCommand<Void> submit() {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return submissionReads;
      }

      public UiAvailability availability() {
        return submissionReady.snapshot().value();
      }

      public UiActionResult invoke(Void ignored) {
        return commit();
      }
    };
  }

  private static UiAvailability submitAvailability(UiAvailability ready, Stage stage) {
    if (!ready.available()) return ready;
    if (stage != Stage.EDITING)
      return UiAvailability.blocked(
          "lane.entry_unchanged", "Enter a time or value before editing the point.");
    return ready; // Submit reparses the current raw pair, never an older valid preview.
  }

  private UiActionResult commit() {
    Draft<S, P> raw;
    try {
      scope.requireCurrent();
      var ready =
          scope.project(
              authoring,
              () -> submitAvailability(editingNow(), presentation.snapshot().value().stage()));
      if (!ready.available()) throw new PolicyRefusal(ready.report());
      raw = ensureCapture(frame.snapshot().value().draft().orElseThrow());
    } catch (PolicyRefusal refused) {
      return new UiActionResult.Refused(refused.report(), Optional.of(refused));
    }
    // Retire every old field callback before an operation may enter, even if the value is equal.
    var nextEpoch = UUID.randomUUID();
    raw =
        new Draft<>(
            raw.stamp().atEpoch(nextEpoch),
            raw.time(),
            raw.value(),
            raw.capture(),
            raw.stage(),
            raw.report(),
            raw.failure());
    frame.replace(new Frame<>(nextEpoch, Optional.of(raw)));
    var unknown =
        new PolicyRefusal(
                "lane.entry_outcome_unknown",
                "The edit outcome is unconfirmed. Check the original point before trying again.",
                false)
            .report();
    withResult(raw, raw.capture(), Stage.UNKNOWN, unknown, Optional.empty());
    try {
      var actual = point.commitText(raw.capture().orElseThrow(), adapter, text(raw));
      var phase = point.state().snapshot().value().phase();
      if (actual.result() instanceof UiActionResult.Pending) {
        activeCapture = null;
        withResult(raw, Optional.empty(), Stage.PENDING, actual.report(), Optional.empty());
      } else if (actual.result() instanceof UiActionResult.Applied) {
        activeCapture = null;
        withResult(
            raw,
            Optional.empty(),
            phase == UiValueGesture.Phase.CANCELLED ? Stage.READY : Stage.APPLIED,
            actual.report(),
            Optional.empty());
      } else {
        var stillActive =
            phase == UiValueGesture.Phase.ACTIVE
                ? raw.capture()
                : Optional.<UiValueGesture.Capture>empty();
        activeCapture = stillActive.orElse(null);
        withResult(raw, stillActive, Stage.EDITING, actual.report(), Optional.empty());
      }
      return actual.result();
    } catch (RuntimeException failed) {
      // A parser can fail before command entry. Preserve that known distinction when the current
      // original gesture is still readable; an unavailable or entered outcome stays unknown.
      boolean unentered = false;
      try {
        var observed = point.state().snapshot().value();
        unentered =
            observed.phase() == UiValueGesture.Phase.ACTIVE
                && observed.capture().equals(raw.capture());
      } catch (RuntimeException unavailable) {
        /* No invented outcome from an unreadable state. */
      }
      var report =
          unentered
              ? new PolicyRefusal(
                      "lane.entry_parse_failed",
                      "The point text could not be checked. Your text is retained; check the original parser before submitting.",
                      false)
                  .report()
              : unknown;
      recordFailure(
          raw,
          unentered ? raw.capture() : Optional.empty(),
          unentered ? Stage.EDITING : Stage.UNKNOWN,
          report,
          failed);
      return new UiActionResult.Refused(report, Optional.of(failed));
    }
  }

  /** Local raw/proposal reset only. An entered operation is neither undone nor cancelled. */
  public UiCommand<Void> useCurrent() {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return point.textDependencies();
      }

      public UiAvailability availability() {
        var read = point.captureTextBasis(adapter);
        if (read instanceof UiProjectionAttempt.Failed<?> failed) {
          if (failed.cause() instanceof PolicyRefusal refused)
            return new UiAvailability(false, refused.report());
          throw failed.cause();
        }
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        try {
          scope.requireCurrent();
          var ready = scope.project(point.textDependencies(), this::availability);
          if (!ready.available()) throw new PolicyRefusal(ready.report());
          releaseCapture();
          frame.replace(new Frame<>(UUID.randomUUID(), Optional.empty()));
          failure = null;
          return new UiActionResult.Applied();
        } catch (PolicyRefusal refused) {
          return new UiActionResult.Refused(refused.report(), Optional.of(refused));
        }
      }
    };
  }

  /** Discard local text even when the current original source is unavailable; no service effect. */
  public UiCommand<Void> discard() {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return List.of(frame);
      }

      public UiAvailability availability() {
        scope.requireCurrent();
        // A native caret/selection update retains view state without creating text to discard.
        return frame
                .snapshot()
                .value()
                .draft()
                .filter(draft -> draft.stage() != Stage.READY || draft.capture().isPresent())
                .isPresent()
            ? UiAvailability.READY
            : UiAvailability.blocked(
                "lane.entry_empty", "There is no local point text or proposal to discard.");
      }

      public UiActionResult invoke(Void ignored) {
        try {
          scope.requireCurrent();
          var ready = scope.project(List.of(frame), this::availability);
          if (!ready.available()) throw new PolicyRefusal(ready.report());
          releaseCapture();
          frame.replace(new Frame<>(UUID.randomUUID(), Optional.empty()));
          failure = null;
          return new UiActionResult.Applied();
        } catch (PolicyRefusal refused) {
          return new UiActionResult.Refused(refused.report(), Optional.of(refused));
        }
      }
    };
  }

  /**
   * Window/attachment interruption retains raw text and releases only this entry's local capture.
   */
  public void interrupt() {
    if (!scope.isOpen()) return;
    releaseCapture();
    var prior = frame.snapshot().value();
    if (prior.draft().isPresent()) {
      var raw = prior.draft().orElseThrow();
      withResult(raw, Optional.empty(), raw.stage(), raw.report(), raw.failure());
    }
  }

  private void releaseCapture() {
    var owned = activeCapture;
    activeCapture = null;
    if (owned != null && point.isOpen()) point.cancel(owned);
  }

  @Override
  public void close() {
    scope.close();
  }
}
