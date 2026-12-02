package design.inherent.reform.presentation.ui;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.edit.DraftRevision;
import design.inherent.reform.operation.OperationHandle;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueType;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Scoped transient proposals. The original field or local cell remains the only accepted value. */
public final class UiGestures {
  private static final long MAXIMUM_BYTES = 16384;

  record InputStamp(String raw, long epoch, boolean accepted, boolean pending) {
    static InputStamp of(FieldFrontend.Input input) {
      return new InputStamp(input.raw(), input.epoch(), input.accepted(), input.pending());
    }
  }

  record Basis(
      Optional<DraftRevision> field,
      Optional<InputStamp> input,
      long local,
      Optional<UiSnapshot<?>> owner) {
    static Basis field(FieldState<?> state) {
      return new Basis(
          Optional.of(state.revision()), state.input().map(InputStamp::of), 0, Optional.empty());
    }

    static Basis local(long revision) {
      return new Basis(Optional.empty(), Optional.empty(), revision, Optional.empty());
    }

    static Basis owner(UiObservation.Available<?> value) {
      return new Basis(
          Optional.empty(), Optional.empty(), value.revision(), Optional.of(value.data()));
    }
  }

  private record Frame<V>(
      UiValueGesture.Phase phase,
      Optional<UiValueGesture.Capture> capture,
      Optional<V> proposal,
      Optional<Basis> basis,
      Optional<UUID> operation,
      ValidationReport report) {}

  private interface Target<V> {
    UiRead<?> source();

    default List<UiRead<?>> sources(UiScope scope) {
      return List.of(source());
    }

    default JsonElement encode(ValueType<V> type, V value) {
      return UiGestures.encode(type, value);
    }

    Basis current();

    Basis observed();

    default boolean sameBasis(UiScope scope, Basis expected, Basis current) {
      return expected.equals(current);
    }

    UiActionResult commit(Basis basis, V value);

    default void requireEditing() {}

    default UiDisclosure captureEditing(UiScope scope, List<UiRead<?>> reads) {
      return scope.captureDisclosure(this::requireEditing);
    }

    default AutoCloseable onRetire(Runnable action) {
      return () -> {};
    }
  }

  static <V> UiValueGesture<V> field(UiScope attachment, FieldBinding<?, V> field) {
    return field(attachment, field, null);
  }

  static <V> UiValueGesture<V> recordField(
      UiScope attachment, FieldBinding<?, V> field, List<FieldKey<?>> fields) {
    return field(attachment, field, fields);
  }

  private static <V> UiValueGesture<V> field(
      UiScope attachment, FieldBinding<?, V> field, List<FieldKey<?>> fields) {
    return new Controller<>(
        attachment,
        field.identity().type(),
        new Target<>() {
          private UiRead<UiAvailability> recordReadiness;

          public UiRead<?> source() {
            return field.state();
          }

          public List<UiRead<?>> sources(UiScope scope) {
            if (fields == null) return List.of(source());
            recordReadiness = field.observeRecordEditing(scope, fields);
            return List.of(source(), recordReadiness);
          }

          public JsonElement encode(ValueType<V> type, V value) {
            return fields == null
                ? UiGestures.encode(type, value)
                : field.recordEncoding(fields, value);
          }

          public Basis current() {
            return Basis.field(field.gestureBasis(fields));
          }

          public Basis observed() {
            var state = field.state().snapshot().value();
            if (!state.editing().available()) throw new PolicyRefusal(state.editing().report());
            if (recordReadiness != null && !recordReadiness.snapshot().value().available())
              throw new PolicyRefusal(recordReadiness.snapshot().value().report());
            return Basis.field(state);
          }

          public UiActionResult commit(Basis basis, V value) {
            return fields == null
                ? field.commitGesture(basis, value)
                : field.commitRecordGesture(basis, value, fields);
          }

          public void requireEditing() {
            field.requireGestureEditing();
            if (fields != null) {
              var ready = field.recordEditing(fields);
              if (!ready.available()) throw new PolicyRefusal(ready.report());
            }
          }

          public AutoCloseable onRetire(Runnable action) {
            return field.retireGesture(action);
          }
        });
  }

  /**
   * The local's own complete codec/budget still admits its final replacement. The declared type
   * describes proposals; it does not replace the local's actual contract or add document authority.
   */
  public static <V> UiValueGesture<V> local(
      UiScope attachment, UiLocal<V> local, ValueType<V> type) {
    Objects.requireNonNull(local);
    return new Controller<>(
        attachment,
        type,
        new Target<>() {
          public UiRead<?> source() {
            return local;
          }

          public Basis current() {
            return Basis.local(local.snapshot().revision());
          }

          public Basis observed() {
            return current();
          }

          public UiActionResult commit(Basis basis, V value) {
            if (!basis.equals(current())) throw stale();
            return UiBindings.local(local).changes().invoke(value);
          }
        });
  }

  /**
   * Borrows one scoped cached owner observation and its actual guarded edit command. The source
   * belongs to the same presentation root, normally through {@link UiScope#observe(UiReadKey,
   * UiRead)}. Its capture key freezes and bounds the complete stamp/value. No document, accepted
   * draft, history, persistence callback or observation refresh is created here.
   *
   * <p>The command is bound to that original target and must atomically recheck the captured stamp
   * and authority under its owner's thread/locking rules. A matching presentation revision cannot
   * replace that final check. Its dependencies and availability are cached presentation inputs.
   */
  public static <S, V> UiValueGesture<V> owner(
      UiScope attachment,
      UiRead<UiValueGesture.OwnedValue<S, V>> source,
      ValueType<V> type,
      UiCommand<UiValueGesture.OwnerEdit<S, V>> command) {
    Objects.requireNonNull(source);
    Objects.requireNonNull(command);
    return new Controller<>(
        attachment,
        type,
        new Target<>() {
          public UiRead<?> source() {
            return source;
          }

          public List<UiRead<?>> sources(UiScope scope) {
            var dependencies = command.dependencies();
            if (dependencies.size() >= scope.limits().maximumDependencies())
              throw new PolicyRefusal(
                  "gesture.dependency_budget",
                  "This control exceeds its declared presentation dependency allowance.");
            return java.util.stream.Stream.concat(
                    java.util.stream.Stream.<UiRead<?>>of(source),
                    dependencies.stream().filter(read -> read != source))
                .toList();
          }

          public Basis current() {
            var observed = source.snapshot();
            observed.value(); // Unavailable never becomes an invented target or default value.
            return Basis.owner((UiObservation.Available<?>) observed);
          }

          public Basis observed() {
            return current();
          }

          public JsonElement encode(ValueType<V> declared, V value) {
            var encoded = declared.codec().encodeStart(JsonOps.INSTANCE, declared.freeze(value));
            if (encoded.error().isPresent() || encoded.result().isEmpty())
              throw new PolicyRefusal(
                  "gesture.value_invalid", "Use a value accepted by the complete owner type.");
            return encoded.result().orElseThrow();
          }

          public void requireEditing() {
            var ready = command.availability();
            if (!ready.available()) throw new PolicyRefusal(ready.report());
          }

          public boolean sameBasis(UiScope scope, Basis expected, Basis current) {
            return scope.sameData(expected.owner().orElseThrow(), current.owner().orElseThrow());
          }

          public UiDisclosure captureEditing(UiScope scope, List<UiRead<?>> reads) {
            return scope.captureDisclosure(reads, this::requireEditing);
          }

          public UiActionResult commit(Basis basis, V value) {
            // Only this target creates these bases, from the original typed owned snapshot.
            @SuppressWarnings("unchecked")
            var captured = (UiValueGesture.OwnedValue<S, V>) basis.owner().orElseThrow().value();
            return command.invoke(new UiValueGesture.OwnerEdit<>(captured.stamp(), value));
          }
        });
  }

  static <V> JsonElement encode(ValueType<V> type, V value) {
    var encoded =
        type.codec().encodeStart(JsonOps.INSTANCE, type.freeze(Objects.requireNonNull(value)));
    if (encoded.error().isPresent()
        || encoded.result().filter(JsonElement::isJsonPrimitive).isEmpty())
      throw new PolicyRefusal(
          "gesture.value_invalid", "Use a value accepted by the declared scalar type.");
    return encoded.result().orElseThrow();
  }

  private static PolicyRefusal stale() {
    return new PolicyRefusal("gesture.stale", "The value or input changed. Start a new gesture.");
  }

  static long reportBytes(ValidationReport report) {
    long size = 64;
    for (var issue : report.issues()) {
      size +=
          128L
              + 2L * issue.code().length()
              + 2L * issue.fallback().length()
              + 2L * issue.path().toString().length();
      for (var path : issue.related()) size += 2L * path.toString().length();
      for (var argument : issue.arguments().entrySet())
        size += 2L * argument.getKey().length() + 2L * argument.getValue().length();
    }
    return size;
  }

  /** Status of the one original operation, without its result, report, or history. */
  record Submission(Optional<UUID> operation, boolean terminal) {}

  static UiRead<Submission> submission(UiValueGesture<?> gesture) {
    if (!(gesture instanceof Controller<?> controller))
      throw new IllegalArgumentException("An original scoped gesture is required");
    return controller.submission();
  }

  private static final class Controller<V> implements UiValueGesture<V> {
    private final UiScope scope;
    private final ValueType<V> type;
    private final Target<V> target;
    private final List<UiRead<?>> sources;
    private final UiLocal<Frame<V>> frame;
    private final UiRead<State<V>> state;
    private OperationHandle<?> submitted;
    private UiRead<Submission> submission;
    private UiDisclosure readAdmission = UiDisclosure.OPEN, editAdmission = UiDisclosure.OPEN;

    Controller(UiScope attachment, ValueType<V> type, Target<V> target) {
      this.type = Objects.requireNonNull(type);
      this.target = target;
      scope = attachment.child();
      try {
        // Register retirement before admitting any retained data or observations.
        var link = target.onRetire(this::close);
        scope.onRetire(
            () -> {
              submitted = null;
              readAdmission = UiDisclosure.OPEN;
              editAdmission = UiDisclosure.OPEN;
              try {
                link.close();
              } catch (RuntimeException failed) {
                throw failed;
              } catch (Exception failed) {
                throw new IllegalStateException(failed);
              }
            });
        sources = List.copyOf(target.sources(scope));
        var frameKey =
            new UiReadKey<Frame<V>>(
                DocumentId.parse("reform:value_gesture_frame"),
                new SnapshotPolicy<>() {
                  public Frame<V> freeze(Frame<V> value, SnapshotContext context) {
                    return new Frame<>(
                        value.phase(),
                        value.capture(),
                        value.proposal().map(v -> type.freeze(v, context)),
                        value.basis(),
                        value.operation(),
                        value.report());
                  }

                  public boolean equivalent(Frame<V> a, Frame<V> b) {
                    return a.phase() == b.phase()
                        && a.capture().equals(b.capture())
                        && a.basis().equals(b.basis())
                        && a.operation().equals(b.operation())
                        && a.report().equals(b.report())
                        && same(a.proposal(), b.proposal());
                  }
                },
                SnapshotContext.Limits.CONFIGURATION,
                Math.min(MAXIMUM_BYTES, scope.limits().maximumStateBytes()),
                this::weight);
        frame =
            scope.transientState(
                frameKey, empty(Phase.IDLE, Optional.empty(), ValidationReport.VALID));
        var key =
            new UiReadKey<State<V>>(
                DocumentId.parse("reform:value_gesture_state"),
                new SnapshotPolicy<>() {
                  public State<V> freeze(State<V> value, SnapshotContext context) {
                    return new State<>(
                        value.phase(),
                        value.capture(),
                        value.proposal().map(v -> type.freeze(v, context)),
                        value.operation(),
                        value.report());
                  }

                  public boolean equivalent(State<V> a, State<V> b) {
                    return a.phase() == b.phase()
                        && a.capture().equals(b.capture())
                        && a.operation().equals(b.operation())
                        && a.report().equals(b.report())
                        && same(a.proposal(), b.proposal());
                  }
                },
                SnapshotContext.Limits.CONFIGURATION,
                Math.min(MAXIMUM_BYTES, scope.limits().maximumStateBytes()),
                value ->
                    weight(
                        new Frame<>(
                            value.phase(),
                            value.capture(),
                            value.proposal(),
                            Optional.empty(),
                            value.operation(),
                            value.report())));
        state =
            scope.derive(
                key,
                java.util.stream.Stream.concat(java.util.stream.Stream.of(frame), sources.stream())
                    .toList(),
                values -> {
                  var value = values.value(frame);
                  if (value.phase() == Phase.ACTIVE) {
                    try {
                      requireAdmission();
                      if (!target.sameBasis(scope, value.basis().orElseThrow(), target.observed()))
                        throw stale();
                    } catch (PolicyRefusal refused) {
                      return new State<>(
                          Phase.REFUSED,
                          value.capture(),
                          Optional.empty(),
                          Optional.empty(),
                          refused.report());
                    }
                  }
                  return new State<>(
                      value.phase(),
                      value.capture(),
                      value.proposal(),
                      value.operation(),
                      value.report());
                });
      } catch (RuntimeException | Error failed) {
        try {
          scope.close();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
        throw failed;
      }
    }

    private UiRead<Submission> submission() {
      scope.requireCurrent();
      if (submission == null) {
        var key =
            new UiReadKey<Submission>(
                DocumentId.parse("reform:value_gesture_submission"),
                SnapshotPolicy.immutable(),
                SnapshotContext.Limits.CONFIGURATION,
                Math.min(128, scope.limits().maximumStateBytes()),
                ignored -> 64L);
        submission =
            scope.observe(
                key,
                new UiRead<>() {
                  private long revision;

                  public UiObservation<Submission> snapshot() {
                    if (submitted != null)
                      readAdmission
                          .refusal()
                          .ifPresent(
                              refused -> {
                                throw refused;
                              });
                    // Host refresh only reads this existing handle. It introduces no result
                    // retention,
                    // owner write, service request, cancellation, or completion callback.
                    var actual = submitted == null ? null : submitted.snapshot();
                    var value =
                        actual == null
                            ? new Submission(Optional.empty(), true)
                            : new Submission(Optional.of(actual.id()), actual.terminal());
                    return new UiObservation.Available<>(key.capture(value), ++revision);
                  }

                  public UiDisclosure disclosure() {
                    // Empty status contains no original request. A cancelled unsubmitted gesture
                    // must not make fresh READ admission depend on its permanently revoked lease.
                    return submitted == null ? UiDisclosure.OPEN : readAdmission;
                  }
                });
      }
      return submission;
    }

    private boolean same(Optional<V> first, Optional<V> second) {
      return first.isPresent() == second.isPresent()
          && (first.isEmpty() || type.equivalent(first.orElseThrow(), second.orElseThrow()));
    }

    private void requireAdmission() {
      readAdmission
          .refusal()
          .ifPresent(
              refusal -> {
                throw refusal;
              });
      editAdmission
          .refusal()
          .ifPresent(
              refusal -> {
                throw refusal;
              });
    }

    private long weight(Frame<V> value) {
      long size = 256 + reportBytes(value.report());
      if (value.proposal().isPresent())
        size +=
            2L
                * target
                    .encode(type, value.proposal().orElseThrow())
                    .toString()
                    .getBytes(StandardCharsets.UTF_8)
                    .length;
      if (value.basis().isPresent()) {
        var basis = value.basis().orElseThrow();
        if (basis.owner().isPresent()) {
          long retained = basis.owner().orElseThrow().retainedBytes();
          long limit = Math.min(MAXIMUM_BYTES, scope.limits().maximumStateBytes());
          if (retained < 0 || retained > limit - size)
            throw new PolicyRefusal(
                "gesture.proposal_budget",
                "This control cannot retain that owner target within its state budget.");
          size += retained;
        }
        size +=
            basis
                .field()
                .map(
                    v ->
                        256L
                            + 2L * v.sourceRevision().length()
                            + 2L * v.document().namespace().length()
                            + 2L * v.document().path().length())
                .orElse(32L);
        size += basis.input().map(v -> 64L + 2L * v.raw().length()).orElse(16L);
      }
      if (size > Math.min(MAXIMUM_BYTES, scope.limits().maximumStateBytes()))
        throw new PolicyRefusal(
            "gesture.proposal_budget",
            "This control cannot retain that proposal within its state budget. Use the original input.");
      return size;
    }

    private Frame<V> empty(Phase phase, Optional<Capture> capture, ValidationReport report) {
      return new Frame<>(
          phase, capture, Optional.empty(), Optional.empty(), Optional.empty(), report);
    }

    private UiActionResult.Refused refused(PolicyRefusal reason, boolean discard) {
      if (scope.isOpen()) {
        try {
          var prior = frame.snapshot().value();
          if (prior.phase() == Phase.SUBMITTING && !prior.report().complete())
            return new UiActionResult.Refused(reason.report(), Optional.of(reason));
          frame.replace(
              discard
                  ? empty(Phase.REFUSED, prior.capture(), reason.report())
                  : new Frame<>(
                      prior.phase(),
                      prior.capture(),
                      prior.proposal(),
                      prior.basis(),
                      prior.operation(),
                      reason.report()));
        } catch (PolicyRefusal | IllegalArgumentException unavailable) {
          // Budget/lifetime refusal preserves the prior cell. The actual refusal is still returned.
        }
      }
      return new UiActionResult.Refused(reason.report(), Optional.of(reason));
    }

    private UiActionResult.Refused invalid(IllegalArgumentException cause) {
      var reason =
          new PolicyRefusal(
              "gesture.value_invalid",
              "The proposal exceeds this control's admitted value or state budget.");
      refused(reason, false);
      return new UiActionResult.Refused(reason.report(), Optional.of(cause));
    }

    private void uncertain(RuntimeException failed) {
      try {
        frame.replace(
            empty(
                Phase.SUBMITTING,
                frame.snapshot().value().capture(),
                new PolicyRefusal(
                        "gesture.commit_unknown",
                        "The commit outcome could not be confirmed. Check the current value before trying again.",
                        false)
                    .report()));
      } catch (RuntimeException feedback) {
        if (feedback != failed) failed.addSuppressed(feedback);
      }
    }

    public UiRead<State<V>> state() {
      scope.requireCurrent();
      return state;
    }

    public Start begin(V initial) {
      try {
        scope.requireCurrent();
        var prior = frame.snapshot().value();
        if (prior.phase() == Phase.ACTIVE)
          throw new PolicyRefusal("gesture.active", "Finish or cancel the current gesture first.");
        if (prior.phase() == Phase.SUBMITTING
            || submitted != null && !submitted.snapshot().terminal())
          throw new PolicyRefusal(
              "gesture.commit_pending",
              "Check the requested commit before starting another gesture.");
        var basis = target.current();
        var read = scope.captureDisclosure(sources);
        var edit = target.captureEditing(scope, sources);
        read.refusal()
            .ifPresent(
                refusal -> {
                  throw refusal;
                });
        edit.refusal()
            .ifPresent(
                refusal -> {
                  throw refusal;
                });
        target.encode(type, initial);
        readAdmission = read;
        editAdmission = edit;
        var capture = new Capture(UUID.randomUUID());
        frame.replace(
            new Frame<>(
                Phase.ACTIVE,
                Optional.of(capture),
                Optional.of(initial),
                Optional.of(basis),
                Optional.empty(),
                ValidationReport.VALID));
        submitted = null;
        return new Start(new UiActionResult.Applied(), Optional.of(capture));
      } catch (PolicyRefusal blocked) {
        return new Start(refused(blocked, false), Optional.empty());
      } catch (IllegalArgumentException invalid) {
        return new Start(invalid(invalid), Optional.empty());
      }
    }

    private boolean matches(Capture capture, Frame<V> current) {
      return current.capture().filter(Objects.requireNonNull(capture)::equals).isPresent();
    }

    private UiActionResult.Refused staleCapture() {
      var reason =
          new PolicyRefusal("gesture.stale_capture", "This event belongs to a previous gesture.");
      return new UiActionResult.Refused(reason.report(), Optional.of(reason));
    }

    public UiActionResult update(Capture capture, V value) {
      try {
        scope.requireCurrent();
        var prior = frame.snapshot().value();
        if (!matches(capture, prior)) return staleCapture();
        if (prior.phase() != Phase.ACTIVE)
          throw new PolicyRefusal(
              "gesture.not_active", "Start a current gesture before changing its proposal.");
        try {
          requireAdmission();
          if (!target.sameBasis(scope, prior.basis().orElseThrow(), target.current()))
            throw stale();
        } catch (PolicyRefusal changed) {
          return refused(changed, true);
        }
        target.encode(type, value);
        frame.replace(
            new Frame<>(
                Phase.ACTIVE,
                prior.capture(),
                Optional.of(value),
                prior.basis(),
                Optional.empty(),
                ValidationReport.VALID));
        return new UiActionResult.Applied();
      } catch (PolicyRefusal blocked) {
        return refused(blocked, false);
      } catch (IllegalArgumentException invalid) {
        return invalid(invalid);
      }
    }

    public UiActionResult commit(Capture capture) {
      Frame<V> prior;
      try {
        scope.requireCurrent();
        prior = frame.snapshot().value();
        if (!matches(capture, prior)) return staleCapture();
        if (prior.phase() != Phase.ACTIVE)
          return refused(
              new PolicyRefusal("gesture.not_active", "Start a current gesture before committing."),
              false);
        requireAdmission();
        if (!target.sameBasis(scope, prior.basis().orElseThrow(), target.current())) throw stale();
        frame.replace(empty(Phase.SUBMITTING, prior.capture(), ValidationReport.VALID));
      } catch (PolicyRefusal blocked) {
        return refused(blocked, true);
      }
      // Beyond this boundary an entered operation may exist. Do not turn a later observer failure
      // into a claim that no edit happened, cancel it, retry it, or invoke Undo.
      UiActionResult result;
      try {
        result = target.commit(prior.basis().orElseThrow(), prior.proposal().orElseThrow());
      } catch (PolicyRefusal blocked) {
        return refused(blocked, true);
      } catch (RuntimeException failed) {
        uncertain(failed);
        throw failed;
      }
      try {
        if (result instanceof UiActionResult.Pending pending) {
          submitted = pending.operation();
          frame.replace(
              new Frame<>(
                  Phase.SUBMITTED,
                  prior.capture(),
                  Optional.empty(),
                  Optional.empty(),
                  Optional.of(submitted.snapshot().id()),
                  ValidationReport.VALID));
        } else if (result instanceof UiActionResult.Refused failure) {
          frame.replace(empty(Phase.REFUSED, prior.capture(), failure.report()));
        } else frame.replace(empty(Phase.COMMITTED, prior.capture(), ValidationReport.VALID));
      } catch (RuntimeException failed) {
        uncertain(failed);
        throw failed;
      }
      return result;
    }

    public UiActionResult cancel(Capture capture) {
      try {
        scope.requireCurrent();
        var prior = frame.snapshot().value();
        if (!matches(capture, prior)) return staleCapture();
        if (prior.phase() == Phase.COMMITTED)
          throw new PolicyRefusal(
              "gesture.commit_applied",
              "The local value was already changed. Cancellation cannot undo it.");
        if (prior.phase() == Phase.SUBMITTING || prior.phase() == Phase.SUBMITTED)
          throw new PolicyRefusal(
              "gesture.commit_requested",
              "The commit was requested. Check its actual outcome; cancellation cannot undo it.");
        frame.replace(empty(Phase.CANCELLED, prior.capture(), prior.report()));
        return new UiActionResult.Applied();
      } catch (PolicyRefusal blocked) {
        return refused(blocked, false);
      }
    }

    public void close() {
      scope.close();
    }
  }

  private UiGestures() {}
}
