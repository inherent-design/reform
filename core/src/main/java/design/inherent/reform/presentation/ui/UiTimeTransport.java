package design.inherent.reform.presentation.ui;

import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Cached original transport observations and interactive requests. Owns no clock or seek worker.
 */
public final class UiTimeTransport<S> implements AutoCloseable {
  /** Actual service outcomes, not states inferred from a command return or matching position. */
  public enum Phase {
    PENDING,
    HELD,
    SETTLED,
    SUPERSEDED,
    UNKNOWN,
    FAILED
  }

  /**
   * The owner's current request observation. An absent caller identity preserves an original native
   * request that cannot be attributed to this control. Generation is scoped to the source stamp.
   */
  public record Observation(
      Optional<UUID> caller,
      long generation,
      ExactTime target,
      Phase phase,
      Optional<ExactTime> processedAtSettlement,
      ValidationReport report) {
    /**
     * Pending, held, superseded, uncertain, or failed observations assert no settlement witness.
     */
    public Observation(
        Optional<UUID> caller,
        long generation,
        ExactTime target,
        Phase phase,
        ValidationReport report) {
      this(caller, generation, target, phase, Optional.empty(), report);
    }

    public Observation {
      Objects.requireNonNull(caller);
      Objects.requireNonNull(target);
      Objects.requireNonNull(phase);
      Objects.requireNonNull(processedAtSettlement);
      Objects.requireNonNull(report);
      if (generation < 0) throw new IllegalArgumentException("A request generation is nonnegative");
      if ((phase == Phase.FAILED || phase == Phase.UNKNOWN) && report.valid())
        throw new IllegalArgumentException(
            "A failed or uncertain request requires a useful report");
      if (phase == Phase.SETTLED && !report.valid())
        throw new IllegalArgumentException("A settled request cannot have blocking failures");
      if ((phase == Phase.SETTLED) != processedAtSettlement.filter(target::equals).isPresent())
        throw new IllegalArgumentException(
            "Settlement requires its exact observed processed target");
      if (phase != Phase.SETTLED && processedAtSettlement.isPresent())
        throw new IllegalArgumentException(
            "An unsettled request cannot assert a settlement witness");
    }
  }

  /**
   * One immutable, cached owner publication. Its stamp identifies the original replay and
   * authority, not each changing position. Only the owner may assert settlement; equality alone
   * does not do so.
   */
  public record Source<S>(
      S stamp,
      ExactTime.Domain domain,
      Optional<ExactTime> processed,
      Optional<Observation> latest,
      Optional<Observation> tracked) {
    /** A publication without a retained request from this binding. */
    public Source(
        S stamp,
        ExactTime.Domain domain,
        Optional<ExactTime> processed,
        Optional<Observation> latest) {
      this(stamp, domain, processed, latest, Optional.empty());
    }

    public Source {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(domain);
      Objects.requireNonNull(processed);
      Objects.requireNonNull(latest);
      Objects.requireNonNull(tracked);
      processed.ifPresent(value -> requireDomain(domain, value));
      latest.ifPresent(value -> requireDomain(domain, value.target()));
      tracked.ifPresent(
          value -> {
            requireDomain(domain, value.target());
            if (value.caller().isEmpty())
              throw new IllegalArgumentException(
                  "A tracked request requires its actual caller identity");
          });
    }

    /** Exact owner-issued correlation only; an equal target never attributes another request. */
    public Optional<Observation> request(S expectedStamp, UUID caller) {
      Objects.requireNonNull(expectedStamp);
      Objects.requireNonNull(caller);
      if (!stamp.equals(expectedStamp)) return Optional.empty();
      return tracked
          .filter(value -> value.caller().filter(caller::equals).isPresent())
          .or(() -> latest.filter(value -> value.caller().filter(caller::equals).isPresent()));
    }
  }

  /**
   * An interactive request only. The owner must atomically recheck this source and bind the caller
   * identity to actual native entry. Required export samples use their original required service.
   */
  public record Seek<S>(S stamp, UUID caller, ExactTime target) {
    public Seek {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(caller);
      Objects.requireNonNull(target);
    }
  }

  private record Prepared<S>(Source<S> source, UiAvailability availability) {}

  private final UiScope scope;
  private final ExactTime.Domain domain;
  private final UiRead<Source<S>> source;
  private final UiCommand<Seek<S>> requests;
  private final List<UiRead<?>> dependencies;

  /** Borrows same-root cached reads and the existing service; closing never cancels native work. */
  public UiTimeTransport(
      UiScope attachment,
      ExactTime.Domain domain,
      UiRead<Source<S>> source,
      UiCommand<Seek<S>> requests) {
    Objects.requireNonNull(attachment);
    this.domain = Objects.requireNonNull(domain);
    this.source = Objects.requireNonNull(source);
    this.requests = Objects.requireNonNull(requests);
    var declared = Objects.requireNonNull(requests.dependencies());
    if (declared.size() >= attachment.limits().maximumDependencies())
      throw new PolicyRefusal(
          "transport.dependency_budget", "This transport exceeds its input allowance.");
    Set<UiRead<?>> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    var reads = new ArrayList<UiRead<?>>();
    seen.add(source);
    reads.add(source);
    for (var read : declared) if (seen.add(Objects.requireNonNull(read))) reads.add(read);
    dependencies = List.copyOf(reads);
    attachment.project(dependencies, () -> null);
    scope = attachment.child();
  }

  public List<UiRead<?>> dependencies() {
    scope.requireCurrent();
    return dependencies;
  }

  private Prepared<S> prepare() {
    var value = source.snapshot().value();
    if (!domain.equals(value.domain()))
      throw new PolicyRefusal(
          "transport.domain_changed", "This transport belongs to a different time domain.");
    return new Prepared<>(value, Objects.requireNonNull(requests.availability()));
  }

  /** Prepare outside paint. This never refreshes the original service or enters a request. */
  public UiProjectionAttempt<Frame> capture() {
    var attempt = scope.attemptProjection(dependencies, this::prepare);
    if (attempt instanceof UiProjectionAttempt.Failed<Prepared<S>> failed) {
      RuntimeException cause =
          failed
              .disclosure()
              .refusal()
              .<RuntimeException>map(value -> value)
              .orElseGet(failed::cause);
      return new UiProjectionAttempt.Failed<>(cause, failed.disclosure());
    }
    var value = (UiProjectionAttempt.Value<Prepared<S>>) attempt;
    return new UiProjectionAttempt.Value<>(
        new Frame(value.value(), value.disclosure()), value.disclosure());
  }

  /** Cached data and commands for the captured original source, never an accepted playhead. */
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

    public UiAvailability availability() {
      requireReadable();
      return prepared.availability();
    }

    /**
     * Request one exact position through the original owner. Position-only observations do not
     * retire a continuous scrub. Replaced sources, lost READ, and unavailable commands refuse.
     * Caller identities must be unique for new requests; no automatic retry or cancellation occurs.
     */
    public UiActionResult seek(UUID caller, ExactTime target) {
      Objects.requireNonNull(caller);
      Objects.requireNonNull(target);
      Seek<S> request;
      try {
        requireReadable();
        if (!domain.equals(target.domain()))
          throw new PolicyRefusal(
              "transport.target_domain", "Choose a position in this transport's time domain.");
        if (!prepared.availability().available())
          throw new PolicyRefusal(prepared.availability().report());
        request =
            scope.project(
                dependencies,
                () -> {
                  var current = prepare();
                  if (!prepared.source().stamp().equals(current.source().stamp()))
                    throw new PolicyRefusal(
                        "transport.source_changed",
                        "The replay changed. Use its current transport.");
                  if (!current.availability().available())
                    throw new PolicyRefusal(current.availability().report());
                  return new Seek<>(prepared.source().stamp(), caller, target);
                });
      } catch (PolicyRefusal refused) {
        return new UiActionResult.Refused(refused.report(), Optional.of(refused));
      }
      // Entered effects are never reclassified as pre-entry refusal or inferred rolled back.
      return Objects.requireNonNull(requests.invoke(request));
    }
  }

  private static void requireDomain(ExactTime.Domain domain, ExactTime value) {
    if (!domain.equals(value.domain()))
      throw new IllegalArgumentException("A transport observation requires its exact time domain");
  }

  @Override
  public void close() {
    scope.close();
  }
}
