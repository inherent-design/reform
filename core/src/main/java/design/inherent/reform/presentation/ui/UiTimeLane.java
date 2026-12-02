package design.inherent.reform.presentation.ui;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.owner.PolicyRefusal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Scoped, read-only lane presentation and requests to the original selection owner. No accepted
 * selection, key value, history, transport, or settings document is created here.
 */
public final class UiTimeLane<S> implements AutoCloseable {
  /**
   * The original owner's cached publication. Its capture key must freeze and account for the
   * complete reachable stamp and lane. Missing requested IDs are retained rather than replaced.
   */
  public record Source<S>(
      Parameter<Double> parameter, S stamp, TimeLane lane, Optional<String> selected) {
    public Source {
      Objects.requireNonNull(parameter);
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(lane);
      Objects.requireNonNull(selected);
      selected.ifPresent(UiTimeLane::requireId);
    }
  }

  /**
   * The original service must atomically admit this exact stamp and key at actual command entry.
   */
  public record Selection<S>(S stamp, String keyId) {
    public Selection {
      Objects.requireNonNull(stamp);
      requireId(keyId);
    }
  }

  private record Prepared<S>(
      UiSnapshot<Source<S>> snapshot,
      Source<S> source,
      TimeLane.Plane plane,
      TimeLane.PointMatches points,
      UiAvailability selection) {}

  private final UiScope scope;
  private final Parameter<Double> parameter;
  private final UiRead<Source<S>> source;
  private final UiCommand<Selection<S>> selection;
  private final List<UiRead<?>> dependencies;

  /**
   * Borrows one same-root cached read and command. Dependencies are admitted once, by identity; the
   * declaration itself, not its ID string, identifies the displayed parameter. Closing this control
   * retires its frames without closing the borrowed source or original owner.
   */
  public UiTimeLane(
      UiScope attachment,
      Parameter<Double> parameter,
      UiRead<Source<S>> source,
      UiCommand<Selection<S>> selection) {
    Objects.requireNonNull(attachment);
    this.parameter = Objects.requireNonNull(parameter);
    this.source = Objects.requireNonNull(source);
    this.selection = Objects.requireNonNull(selection);
    var declared = Objects.requireNonNull(selection.dependencies());
    if (declared.size() >= attachment.limits().maximumDependencies())
      throw new PolicyRefusal(
          "lane.dependency_budget", "This lane exceeds its presentation input allowance.");
    Set<UiRead<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    var reads = new ArrayList<UiRead<?>>();
    seen.add(source);
    reads.add(source);
    for (var read : declared) {
      Objects.requireNonNull(read);
      if (seen.add(read)) reads.add(read);
    }
    dependencies = List.copyOf(reads);
    attachment.project(
        dependencies, () -> null); // Validate root/lifetime before allocating a child.
    scope = attachment.child();
  }

  public List<UiRead<?>> dependencies() {
    scope.requireCurrent();
    return dependencies;
  }

  /**
   * Edit the original selected typed point through its existing owner gesture and command. This
   * borrows this lane's scope, declaration, source, and selection identity; no second accepted
   * point or history service is created. Closing the lane retires the attached point control too.
   */
  public <P> UiTimeLanePoint<S, P> editPoints(UiTimeLanePoint.Binding<S, P> binding) {
    return new UiTimeLanePoint<>(scope, parameter, source, binding);
  }

  /**
   * Prepare during update, never paint. Work and retained point count use the lane's finite query
   * bounds. The caller retains only its current frame; no frame queue or source refresh is created.
   * A failed projection retains the exact disclosure of its original failure.
   */
  public UiProjectionAttempt<Frame> capture(TimeLane.Plane plane, int maximumPoints) {
    Objects.requireNonNull(plane);
    var attempt =
        scope.attemptProjection(
            dependencies,
            () -> {
              var observed = source.snapshot();
              var value = observed.value();
              requireParameter(value);
              var snapshot = ((UiObservation.Available<Source<S>>) observed).data();
              return new Prepared<>(
                  snapshot,
                  value,
                  plane,
                  value.lane().visiblePoints(plane, maximumPoints),
                  Objects.requireNonNull(selection.availability()));
            });
    if (attempt instanceof UiProjectionAttempt.Failed<Prepared<S>> failed) {
      RuntimeException cause =
          failed
              .disclosure()
              .refusal()
              .<RuntimeException>map(value -> value)
              .orElseGet(failed::cause);
      return new UiProjectionAttempt.Failed<>(cause, failed.disclosure());
    }
    var captured = (UiProjectionAttempt.Value<Prepared<S>>) attempt;
    return new UiProjectionAttempt.Value<>(
        new Frame(captured.value(), captured.disclosure()), captured.disclosure());
  }

  /**
   * One cached presentation with its captured READ/lifetime lease. Querying it never observes the
   * owner again. Its immutable data is not a transferable permission; select separately rechecks
   * current cached data and enters the original guarded command.
   */
  public final class Frame {
    private final Prepared<S> prepared;
    private final UiDisclosure disclosure;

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

    public Source<S> source() {
      requireReadable();
      return prepared.source();
    }

    public TimeLane.Plane plane() {
      requireReadable();
      return prepared.plane();
    }

    public TimeLane.PointMatches points() {
      requireReadable();
      return prepared.points();
    }

    public UiAvailability selectionAvailability() {
      requireReadable();
      return prepared.selection();
    }

    public TimeLane.PointMatches hit(double x, double y, double radius, int maximumCandidates) {
      requireReadable();
      return prepared.source().lane().hitPoints(prepared.plane(), x, y, radius, maximumCandidates);
    }

    /** Query a bounded page of this exact captured group; no owner refresh or selection occurs. */
    public TimeLane.PointMatches hit(
        double x, double y, double radius, int offset, int maximumCandidates) {
      requireReadable();
      return prepared
          .source()
          .lane()
          .hitPoints(prepared.plane(), x, y, radius, offset, maximumCandidates);
    }

    /**
     * Reproject this same cached owner frame after measured layout, outside paint. This observes no
     * source, changes no owner selection, and retains the exact captured stamp and READ lease.
     */
    public Frame reproject(TimeLane.Plane plane, int maximumPoints) {
      requireReadable();
      var points = prepared.source().lane().visiblePoints(plane, maximumPoints);
      return new Frame(
          new Prepared<>(
              prepared.snapshot(), prepared.source(), plane, points, prepared.selection()),
          disclosure);
    }

    /** Missing requested selection remains missing; no first key is selected implicitly. */
    public Optional<TimeLane.Entry> selected() {
      requireReadable();
      return prepared.source().selected().flatMap(prepared.source().lane()::find);
    }

    /**
     * Request one explicit original key. Pre-entry refusals enter no command; results after entry
     * remain the original result, including pending, refused, or an unknown outcome exception.
     */
    public UiActionResult select(String keyId) {
      Selection<S> request;
      try {
        requireReadable();
        if (!prepared.selection().available())
          throw new PolicyRefusal(prepared.selection().report());
        request =
            scope.project(
                dependencies,
                () -> {
                  var current = source.snapshot();
                  var value = current.value();
                  requireParameter(value);
                  if (!scope.sameData(
                      prepared.snapshot(), ((UiObservation.Available<Source<S>>) current).data()))
                    throw new PolicyRefusal(
                        "lane.stale", "The lane changed. Select the current key again.");
                  if (value.lane().find(keyId).isEmpty())
                    throw new PolicyRefusal(
                        "lane.key_missing", "This key is no longer available in the lane.");
                  var ready = selection.availability();
                  if (!ready.available()) throw new PolicyRefusal(ready.report());
                  return new Selection<>(prepared.source().stamp(), keyId);
                });
      } catch (PolicyRefusal refused) {
        return new UiActionResult.Refused(refused.report(), Optional.of(refused));
      }
      // Deliberately outside the pre-entry catch. Entered effects are never inferred rolled back.
      return Objects.requireNonNull(selection.invoke(request));
    }
  }

  private void requireParameter(Source<S> value) {
    if (value.parameter() != parameter)
      throw new PolicyRefusal(
          "lane.parameter_changed", "This lane belongs to a different parameter declaration.");
  }

  private static void requireId(String id) {
    if (!Objects.requireNonNull(id).matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}"))
      throw new IllegalArgumentException("Expected a bounded original lane key identity");
  }

  @Override
  public void close() {
    scope.close();
  }
}
