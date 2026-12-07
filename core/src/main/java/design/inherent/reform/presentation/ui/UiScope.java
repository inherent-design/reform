package design.inherent.reform.presentation.ui;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.value.ValueType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Bounded presentation state and declared projections under a borrowed host lifetime. No document,
 * navigation shell, executor, persistence, or graphics service is constructed by this scope.
 */
public final class UiScope implements AutoCloseable {
  // One active callback may reach another UI kernel on this thread. Keep its declared read
  // admission across that boundary; this does not sandbox arbitrary Java callbacks or IO.
  private static final ThreadLocal<Set<? extends UiRead<?>>> ACTIVE_READS = new ThreadLocal<>();

  private static boolean containsRead(Set<? extends UiRead<?>> inputs, UiRead<?> read) {
    for (var admitted : inputs) if (admitted == read) return true;
    return false;
  }

  public record Usage(
      int scopes, int states, int projections, int dependencies, int closeHooks, long stateBytes) {}

  /** Closing a hook unregisters it; actual retirement attempts registered hooks exactly once. */
  public final class CloseHook implements AutoCloseable {
    private Runnable action;

    private CloseHook(Runnable action) {
      this.action = action;
    }

    @Override
    public void close() {
      if (action == null) return;
      kernel.owner.checkOwnerThread();
      // Actual host retirement may interrupt a trusted pure callback. Revoked scopes still need
      // to unregister cleanup hooks; live projections must not change lifecycle subscriptions.
      if (open) kernel.requireMutable();
      remove();
    }

    private Runnable remove() {
      var selected = action;
      if (selected != null) {
        action = null;
        hooks.remove(this);
        kernel.closeHooks--;
      }
      return selected;
    }
  }

  private abstract class Node<T> implements UiRead<T> {
    final long inspectionIdentity = kernel.nextInspectionIdentity();
    final UiCaptureKey<T> key;
    final Set<Projection<?>> dependents = new LinkedHashSet<>();
    UiObservation<T> cached;
    UiEvaluationFailure evaluationFailure;
    UiDisclosure disclosure = UiDisclosure.OPEN;
    final UiDisclosure lifetime = UiScope.this.lifetime;
    UiObservation<T> denied;
    long bytes;

    Node(UiCaptureKey<T> key) {
      this.key = key;
    }

    UiScope scope() {
      return UiScope.this;
    }

    @Override
    public final UiObservation<T> snapshot() {
      requireCurrent();
      var active = ACTIVE_READS.get();
      if ((kernel.reading != null && !kernel.reading.contains(this))
          || (active != null && !containsRead(active, this)))
        throw refusal(
            "ui.undeclared_dependency", "Declare this presentation input before reading it");
      var refused = disclosure.refusal();
      if (refused.isEmpty()) return cached;
      if (denied == null)
        denied =
            new UiObservation.Unavailable<>(
                refused.get().report(), Optional.of(refused.get()), ++kernel.revision);
      return denied;
    }

    @Override
    public final UiDisclosure disclosure() {
      requireCurrent();
      var active = ACTIVE_READS.get();
      if ((kernel.reading != null && !kernel.reading.contains(this))
          || (active != null && !containsRead(active, this)))
        throw refusal(
            "ui.undeclared_dependency", "Declare this presentation input before reading it");
      return disclosure;
    }

    @Override
    public final Optional<UiEvaluationFailure> evaluationFailure() {
      if (snapshot() == denied) return Optional.empty();
      return Optional.ofNullable(evaluationFailure);
    }

    boolean publish(UiSnapshot<T> snapshot) {
      return publish(snapshot, UiDisclosure.OPEN);
    }

    boolean publish(UiSnapshot<T> snapshot, UiDisclosure admitted) {
      requireCurrent();
      if (cached instanceof UiObservation.Available<T> prior
          && kernel.pure(Set.of(), () -> prior.data().sameData(snapshot))
          && publication == admitted) return false;
      var nextDisclosure = UiDisclosure.all(List.of(lifetime, admitted), disclosureLimit());
      long nextBytes = snapshot.retainedBytes();
      if (nextBytes < 0)
        throw refusal("ui.snapshot_invalid", "A cached observation has invalid payload accounting");
      if (nextBytes > kernel.limits.maximumStateBytes() - (kernel.stateBytes - bytes))
        throw budget("Cached presentation data exceeds its declared byte allowance");
      kernel.stateBytes += nextBytes - bytes;
      bytes = nextBytes;
      evaluationFailure = null;
      publication = admitted;
      disclosure = nextDisclosure;
      denied = null;
      cached = new UiObservation.Available<>(snapshot, ++kernel.revision);
      return true;
    }

    UiDisclosure publication = UiDisclosure.OPEN;

    void unavailable(PolicyRefusal failure, Throwable cause) {
      unavailable(failure, cause, UiDisclosure.OPEN);
    }

    void unavailable(PolicyRefusal failure, Throwable cause, UiDisclosure admitted) {
      var nextDisclosure = UiDisclosure.all(List.of(lifetime, admitted), disclosureLimit());
      evaluationFailure = null;
      kernel.stateBytes -= bytes;
      bytes = 0;
      publication = admitted;
      disclosure = nextDisclosure;
      denied = null;
      cached =
          new UiObservation.Unavailable<>(
              failure.report(), Optional.ofNullable(cause), ++kernel.revision);
    }

    void retire() {
      unavailable(refusal("ui.scope_closed", "This presentation scope has ended"), null);
      kernel.invalidate(this);
      dependents.clear();
    }
  }

  private final class Cell<T> extends Node<T> implements UiLocal<T> {
    final ValueType<T> literalType;

    Cell(UiCaptureKey<T> key, T initial, ValueType<T> literalType) {
      super(key);
      this.literalType = literalType;
      publish(kernel.pure(Set.of(), () -> key.capture(initial)));
    }

    @Override
    public void replace(T value) {
      requireWrite();
      var captured = kernel.pure(Set.of(), () -> key.capture(value));
      if (!publish(captured)) return;
      kernel.invalidate(this);
      kernel.flush();
    }
  }

  private final class Source<T> extends Node<T> implements UiOperationInspection {
    final UiRead<T> source;
    long seen = -1;
    UiDisclosure seenDisclosure;
    UiDisclosure unverifiedDisclosure;
    PolicyRefusal unverifiedRefusal;
    Optional<UiOperationInspection.Cached> inspectedOperation = Optional.empty();

    Source(UiCaptureKey<T> key, UiRead<T> source) {
      super(key);
      this.source = source;
    }

    @Override
    public Optional<UiOperationInspection.Cached> operationInspection() {
      requireCurrent();
      disclosure
          .refusal()
          .ifPresent(
              failed -> {
                throw failed;
              });
      return cached instanceof UiObservation.Available<?> ? inspectedOperation : Optional.empty();
    }

    @Override
    void unavailable(PolicyRefusal failure, Throwable cause, UiDisclosure admitted) {
      super.unavailable(failure, cause, admitted);
      inspectedOperation = Optional.empty();
    }

    void refresh() {
      if (!isOpen()) return;
      try {
        var next = kernel.pure(Set.of(source), source::snapshot);
        var admitted = kernel.pure(Set.of(source), source::disclosure);
        requireCurrent();
        // Admit the finite vector before invoking even its cached authority callbacks.
        UiDisclosure.all(List.of(lifetime, admitted), disclosureLimit());
        var refused = kernel.pure(Set.of(), admitted::refusal);
        if (refused.isPresent()) {
          if (!(cached instanceof UiObservation.Unavailable<?> prior)
              || !prior.report().equals(refused.get().report())
              || prior.cause().orElse(null) != refused.get()) {
            unavailable(refused.get(), refused.get());
            kernel.invalidate(this);
          }
          seen = -1;
          return;
        }
        if (next.revision() == seen && seenDisclosure == admitted) return;
        if (next instanceof UiObservation.Unavailable<T> missing) {
          unavailable(new PolicyRefusal(missing.report()), missing.cause().orElse(null), admitted);
          evaluationFailure =
              kernel.pure(Set.of(source), () -> source.evaluationFailure().orElse(null));
        } else {
          var captured =
              kernel.pure(
                  Set.of(source),
                  () ->
                      next instanceof UiObservation.Available<T> available
                              && key.owns(available.data())
                          ? available.data()
                          : key.capture(next.value()));
          var inspection =
              source instanceof UiOperationInspection observed
                  ? kernel.pure(Set.of(source), observed::operationInspection)
                  : Optional.<UiOperationInspection.Cached>empty();
          if (!publish(captured, admitted))
            cached = new UiObservation.Available<>(captured, ++kernel.revision);
          inspectedOperation = inspection;
        }
        seen = next.revision();
        seenDisclosure = admitted;
        kernel.invalidate(this);
      } catch (RuntimeException failed) {
        if (!open || !kernel.owner.isOpen()) return;
        var refusal =
            failed instanceof PolicyRefusal policy
                ? policy
                : refusal(
                    "ui.observation_unavailable",
                    "This cached observation is unavailable; inspect its cause");
        var admitted = failureDisclosure();
        if (!(cached instanceof UiObservation.Unavailable<T> prior)
            || !prior.report().equals(refusal.report())
            || publication != admitted
            || (evaluationFailure != null) != !(failed instanceof PolicyRefusal)) {
          unavailable(refusal, failed, admitted);
          if (!(failed instanceof PolicyRefusal))
            evaluationFailure = new UiEvaluationFailure(refusal.report(), failed);
          kernel.invalidate(this);
        }
        seen = -1;
      }
    }

    private UiDisclosure failureDisclosure() {
      try {
        var admitted = kernel.pure(Set.of(source), source::disclosure);
        UiDisclosure.all(List.of(lifetime, admitted), disclosureLimit());
        return admitted;
      } catch (RuntimeException unknown) {
        // No valid admission means no permission to publish potentially private diagnostics.
        // Keep the original observation cause internally, but suppress its current exposure.
        var safe =
            unknown instanceof PolicyRefusal policy
                ? policy
                : refusal("ui.disclosure_unavailable", "This content is unavailable.");
        if (unverifiedDisclosure == null || !unverifiedRefusal.report().equals(safe.report())) {
          unverifiedRefusal = safe;
          unverifiedDisclosure =
              UiDisclosure.capture(
                  () -> {
                    throw safe;
                  });
        }
        return unverifiedDisclosure;
      }
    }

    @Override
    void retire() {
      kernel.sources.remove(this);
      super.retire();
    }
  }

  private final class Projection<T> extends Node<T> {
    final List<Node<?>> inputs;
    final Function<UiInputs, T> compute;
    boolean dirty = true;
    boolean evaluating;

    Projection(UiCaptureKey<T> key, List<Node<?>> inputs, Function<UiInputs, T> compute) {
      super(key);
      this.inputs = inputs;
      this.compute = compute;
    }

    void evaluate() {
      if (!dirty) return;
      if (!isOpen()) {
        dirty = false;
        kernel.dirty.remove(this);
        return;
      }
      if (evaluating)
        throw refusal("ui.dependency_cycle", "Presentation dependencies contain a cycle");
      evaluating = true;
      var admitted = UiDisclosure.OPEN;
      try {
        for (var input : inputs) {
          if (input instanceof UiScope.Projection<?> projection) projection.evaluate();
          // Retirement already replaced this cache with a nonprivate unavailable observation.
          // Public reads of that closed scope still refuse, but this dependent can propagate it.
          var current = input.scope().isOpen() ? input.snapshot() : input.cached;
          if (current instanceof UiObservation.Unavailable<?> missing) {
            unavailable(
                new PolicyRefusal(missing.report()),
                missing.cause().orElse(null),
                input.scope().isOpen() ? input.disclosure() : UiDisclosure.OPEN);
            evaluationFailure =
                input.scope().isOpen() ? input.evaluationFailure().orElse(null) : null;
            return;
          }
        }
        var nextLeases = inputs.stream().map(Node::disclosure).toList();
        if (cached instanceof UiObservation.Available<T> && sameLeases(inputs))
          admitted = publication;
        else {
          var guards = new ArrayList<UiDisclosure>();
          guards.add(lifetime);
          guards.addAll(nextLeases);
          admitted = UiDisclosure.all(guards, disclosureLimit());
        }
        Map<UiRead<?>, UiObservation<?>> values = new IdentityHashMap<>();
        for (var input : inputs) values.put(input, input.cached);
        var captured =
            kernel.pure(Set.copyOf(inputs), () -> key.capture(compute.apply(new UiInputs(values))));
        // Trusted computation/codec callbacks may have ended the actual host lifetime.
        publish(captured, admitted);
        leases = nextLeases;
      } catch (PolicyRefusal failed) {
        if (open && kernel.owner.isOpen()) {
          unavailable(failed, failed, admitted);
          evaluationFailure = new UiEvaluationFailure(failed.report(), failed);
        }
      } catch (RuntimeException failed) {
        if (open && kernel.owner.isOpen()) {
          unavailable(
              refusal(
                  "ui.projection_failed", "The presentation projection failed; inspect its cause"),
              failed,
              admitted);
          evaluationFailure =
              new UiEvaluationFailure(((UiObservation.Unavailable<T>) cached).report(), failed);
        }
      } finally {
        evaluating = false;
        dirty = false;
        kernel.dirty.remove(this);
      }
    }

    private List<UiDisclosure> leases = List.of();

    private boolean sameLeases(List<Node<?>> inputs) {
      if (leases.size() != inputs.size()) return false;
      for (int i = 0; i < inputs.size(); i++)
        // Aggregates may be rebuilt when local data changes. Only the exact captured
        // gates matter here, not the aggregate wrapper or the current boolean result.
        if (!leases.get(i).sameAdmission(inputs.get(i).disclosure)) return false;
      return true;
    }

    @Override
    void retire() {
      for (var input : inputs) input.dependents.remove(this);
      kernel.dependencies -= inputs.size();
      kernel.projections--;
      kernel.dirty.remove(this);
      super.retire();
    }
  }

  private static final class Kernel {
    final OwnerContext owner;
    final UiLimits limits;
    final Set<UiScope.Projection<?>> dirty = new LinkedHashSet<>();
    final Set<UiScope.Source<?>> sources = new LinkedHashSet<>();
    Set<? extends UiRead<?>> reading;
    int scopes = 1, states, projections, dependencies, closeHooks, batch;
    long revision, stateBytes, inspectionSequence;
    boolean flushing;
    OwnerContext.CloseHook ownerHook;

    Kernel(OwnerContext owner, UiLimits limits) {
      this.owner = owner;
      this.limits = limits;
    }

    long nextInspectionIdentity() {
      return inspectionSequence = Math.incrementExact(inspectionSequence);
    }

    void requireMutable() {
      if (reading != null || ACTIVE_READS.get() != null)
        throw refusal(
            "ui.write_in_pure_phase", "Presentation computations cannot change state or scope");
    }

    <T> T pure(Set<? extends UiRead<?>> inputs, Supplier<T> work) {
      var active = ACTIVE_READS.get();
      if (active != null)
        for (var input : inputs)
          if (!containsRead(active, input))
            throw refusal(
                "ui.undeclared_dependency", "Nested presentation cannot add undeclared reads");
      var prior = reading;
      reading = inputs;
      ACTIVE_READS.set(inputs);
      try {
        return work.get();
      } finally {
        reading = prior;
        if (active == null) ACTIVE_READS.remove();
        else ACTIVE_READS.set(active);
      }
    }

    void invalidate(UiScope.Node<?> changed) {
      var pending = new ArrayDeque<UiScope.Node<?>>();
      var visited =
          java.util.Collections.newSetFromMap(new IdentityHashMap<UiScope.Node<?>, Boolean>());
      pending.add(changed);
      while (!pending.isEmpty()) {
        for (var dependent : pending.removeFirst().dependents)
          if (visited.add(dependent)) {
            dependent.dirty = true;
            dirty.add(dependent);
            pending.addLast(dependent);
          }
      }
    }

    void flush() {
      if (batch != 0 || flushing) return;
      flushing = true;
      try {
        while (!dirty.isEmpty()) dirty.iterator().next().evaluate();
      } finally {
        flushing = false;
      }
    }
  }

  private final Kernel kernel;
  private final long inspectionIdentity;
  private final UiScope parent;
  private final Object key;
  private final int depth;
  private final Map<Object, UiScope> children = new LinkedHashMap<>();
  private final Map<DocumentId, Node<?>> nodes = new LinkedHashMap<>();
  private final UiDisclosure lifetime = UiDisclosure.scopeLifetime(this);
  private final Set<CloseHook> hooks = new LinkedHashSet<>();
  private volatile boolean open = true;
  private volatile Throwable releaseFailure;
  private volatile Usage retiredUsage;

  private UiScope(Kernel kernel, UiScope parent, Object key) {
    this.kernel = kernel;
    inspectionIdentity = kernel.nextInspectionIdentity();
    this.parent = parent;
    this.key = key;
    depth = parent == null ? 0 : parent.depth + 1;
  }

  /** Borrows one actual host lifetime and installs one hook; closing the root never closes it. */
  public static UiScope borrow(OwnerContext host, UiLimits limits) {
    Objects.requireNonNull(host).requireOwner();
    if (ACTIVE_READS.get() != null)
      throw refusal(
          "ui.write_in_pure_phase", "Presentation computations cannot create another scope");
    var root = new UiScope(new Kernel(host, Objects.requireNonNull(limits)), null, "root");
    root.kernel.ownerHook = host.onClose(root::retireFromHost);
    return root;
  }

  public boolean isOpen() {
    return open && kernel.owner.isOpen();
  }

  /** Cached update identity for a host's update loop, not a render-time projection callback. */
  public long revision() {
    requireCurrent();
    return kernel.revision;
  }

  public UiLimits limits() {
    return kernel.limits;
  }

  /**
   * Structural containment in this exact presentation root. This does not establish the child's
   * current lifetime, disclosure, native attachment, or command authority.
   */
  public boolean contains(UiScope candidate) {
    requireCurrent();
    return candidate != null && candidate.kernel == kernel && candidate.within(this);
  }

  /** Opaque kernel-local identity, never an authored key, document ID or authorization token. */
  public long inspectionIdentity() {
    requireCurrent();
    return inspectionIdentity;
  }

  /**
   * Explicit developer capture outside paint/projection. Reads only committed graph metadata; never
   * polls a source, evaluates a projection, formats a value, or invokes a command. Current
   * disclosure checks run under the existing pure-phase mutation guard. Denied nodes are omitted.
   */
  public UiInspectionSnapshot inspect(UiInspectionSnapshot.Limits limits) {
    requireWrite();
    Objects.requireNonNull(limits);
    return kernel.pure(Set.of(), () -> inspectCached(limits));
  }

  private UiInspectionSnapshot inspectCached(UiInspectionSnapshot.Limits limits) {
    var scopes = new ArrayList<UiInspectionSnapshot.Scope>();
    var metadata = new ArrayList<UiInspectionSnapshot.Node>();
    var selected = new ArrayList<Node<?>>();
    var edges = new ArrayList<UiInspectionSnapshot.Dependency>();
    var operations = new ArrayList<UiInspectionSnapshot.Operation>();
    long includedBytes = 0;
    var admissions = new ArrayList<UiDisclosure>();
    admissions.add(lifetime);
    Set<Node<?>> included = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    var pending = new ArrayDeque<java.util.Iterator<UiScope>>();
    pending.push(List.of(this).iterator());
    boolean truncated = false;
    int redacted = 0, visits = 0;
    while (!pending.isEmpty()) {
      var iterator = pending.peek();
      if (!iterator.hasNext()) {
        pending.pop();
        continue;
      }
      if (scopes.size() == limits.maximumScopes()) {
        truncated = true;
        break;
      }
      var scope = iterator.next();
      scopes.add(
          new UiInspectionSnapshot.Scope(
              scope.inspectionIdentity, scope == this ? 0 : scope.parent.inspectionIdentity));
      for (var node : scope.nodes.values()) {
        if (visits++ == limits.maximumNodes()) {
          truncated = true;
          break;
        }
        boolean allowed = node.disclosure.allowed();
        requireCurrent();
        if (!allowed) {
          redacted++;
          continue;
        }
        admissions.add(node.disclosure);
        selected.add(node);
        included.add(node);
        includedBytes = Math.addExact(includedBytes, node.bytes);
        if (node instanceof UiScope.Source<?> source
            && node.cached instanceof UiObservation.Available<?>)
          source.inspectedOperation.ifPresent(
              observed ->
                  operations.add(
                      new UiInspectionSnapshot.Operation(
                          node.inspectionIdentity, observed.current(), observed.previous())));
        metadata.add(
            new UiInspectionSnapshot.Node(
                node.inspectionIdentity,
                scope.inspectionIdentity,
                node instanceof UiScope.Cell<?>
                    ? UiInspectionSnapshot.Kind.LOCAL
                    : node instanceof UiScope.Source<?>
                        ? UiInspectionSnapshot.Kind.SOURCE
                        : UiInspectionSnapshot.Kind.PROJECTION,
                node.cached instanceof UiObservation.Available<?>
                    ? UiInspectionSnapshot.State.AVAILABLE
                    : UiInspectionSnapshot.State.UNAVAILABLE,
                node.cached.revision()));
      }
      if (truncated) break;
      pending.push(scope.children.values().iterator());
    }
    int edgeVisits = 0;
    outer:
    for (var node : selected) {
      if (!(node instanceof UiScope.Projection<?> projection)) continue;
      for (var input : projection.inputs) {
        if (edgeVisits++ == limits.maximumEdges()) {
          truncated = true;
          break outer;
        }
        if (included.contains(input))
          edges.add(
              new UiInspectionSnapshot.Dependency(
                  input.inspectionIdentity, node.inspectionIdentity));
      }
    }
    var admitted = UiDisclosure.all(admissions, disclosureLimit());
    var guard =
        UiDisclosure.capture(
            () ->
                kernel.pure(
                    Set.of(),
                    () -> {
                      requireCurrent();
                      admitted
                          .refusal()
                          .ifPresent(
                              failed -> {
                                throw failed;
                              });
                      requireCurrent();
                      return null;
                    }));
    return new UiInspectionSnapshot(
        new UiInspectionSnapshot.Metadata(
            UiInspectionSnapshot.FORMAT_VERSION,
            kernel.revision,
            scopes,
            metadata,
            edges,
            truncated,
            redacted,
            OptionalLong.of(includedBytes),
            operations),
        guard,
        this);
  }

  /** Existing finite graph allowances also bound a flattened publication's disclosure checks. */
  public int disclosureLimit() {
    return (int)
        Math.min(
            Integer.MAX_VALUE,
            (long) kernel.limits.maximumScopes()
                + kernel.limits.maximumStates()
                + kernel.limits.maximumDependencies());
  }

  /** Capture current input leases during update; later hosts check these without reading data. */
  public UiDisclosure captureDisclosure(List<? extends UiRead<?>> inputs) {
    return project(
        inputs,
        () -> {
          var captured = new ArrayList<UiDisclosure>();
          captured.add(lifetime);
          for (var input : inputs) captured.add(input.disclosure());
          return UiDisclosure.all(captured, disclosureLimit());
        });
  }

  /**
   * Capture a service's cached READ/currentness check with this presentation lifetime. The callback
   * is trusted to avoid source reads and effects; writes to this kernel are refused during checks.
   * Bind immutable admitted identities in the closure. Capture a replacement only on readmission.
   */
  public UiDisclosure captureDisclosure(Runnable requireAdmission) {
    requireWrite();
    Objects.requireNonNull(requireAdmission);
    return UiDisclosure.capture(
        () ->
            kernel.pure(
                Set.of(),
                () -> {
                  requireCurrent();
                  requireAdmission.run();
                  return null;
                }));
  }

  /** Internal gesture guard over an explicit finite vector of this root's cached reads. */
  UiDisclosure captureDisclosure(List<? extends UiRead<?>> inputs, Runnable requireAdmission) {
    Objects.requireNonNull(requireAdmission);
    var reads = captureDisclosure(inputs); // Validates root, lifetime and dependency allowance.
    Set<UiRead<?>> admitted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    admitted.addAll(inputs);
    var check =
        UiDisclosure.capture(
            () ->
                kernel.pure(
                    admitted,
                    () -> {
                      requireCurrent();
                      requireAdmission.run();
                      return null;
                    }));
    return UiDisclosure.all(List.of(reads, check), disclosureLimit());
  }

  /** Compare owned capture data without granting reads, writes, or another source observation. */
  boolean sameData(UiSnapshot<?> first, UiSnapshot<?> second) {
    requireCurrent();
    return kernel.pure(Set.of(), () -> first.sameData(second));
  }

  /**
   * Projects an admitted native description from explicit cached reads. It adds no retained graph
   * edges and cannot mutate this kernel. Native rendering consumes the returned cached description.
   */
  public <T> T project(List<? extends UiRead<?>> inputs, Supplier<T> projection) {
    requireWrite();
    Objects.requireNonNull(projection);
    if (inputs.size() > kernel.limits.maximumDependencies())
      throw budget("Presentation projection input admission is full");
    Set<UiRead<?>> admitted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    for (var input : inputs) {
      if (!(input instanceof UiScope.Node<?> node)
          || node.scope().kernel != kernel
          || !node.scope().isOpen()) throw mismatch();
      admitted.add(input);
    }
    T result = kernel.pure(admitted, projection);
    requireCurrent();
    return result;
  }

  /**
   * A read-only, explicitly dependent projection attempt. Nested attempts may narrow, never expand,
   * the enclosing declared reads. No state, source observation, or lifecycle mutation is admitted.
   */
  public <T> UiProjectionAttempt<T> attemptProjection(
      List<? extends UiRead<?>> inputs, Supplier<T> projection) {
    requireCurrent();
    Objects.requireNonNull(projection);
    if (inputs.size() > kernel.limits.maximumDependencies())
      throw budget("Presentation projection input admission is full");
    Set<UiRead<?>> admitted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    for (var input : inputs) {
      if (!(input instanceof UiScope.Node<?> node)
          || node.scope().kernel != kernel
          || !node.scope().isOpen()) throw mismatch();
      if (kernel.reading != null && !kernel.reading.contains(input))
        throw refusal(
            "ui.undeclared_dependency", "Nested projections cannot add undeclared inputs");
      admitted.add(input);
    }
    var disclosure =
        kernel.pure(
            admitted,
            () -> {
              var leases = new ArrayList<UiDisclosure>();
              leases.add(lifetime);
              for (var input : inputs) leases.add(input.disclosure());
              return UiDisclosure.all(leases, disclosureLimit());
            });
    var refused = kernel.pure(Set.of(), disclosure::refusal);
    if (refused.isPresent()) return new UiProjectionAttempt.Failed<>(refused.get(), disclosure);
    try {
      T value = kernel.pure(admitted, projection);
      requireCurrent();
      return new UiProjectionAttempt.Value<>(value, disclosure);
    } catch (RuntimeException failed) {
      return new UiProjectionAttempt.Failed<>(failed, disclosure);
    }
  }

  /**
   * Retire an owned child subtree before transferring an already captured diagnostic admission.
   * Only this kernel's lifetime checks inside that consumed subtree are removed. Actual source,
   * host, and opaque extension guards remain. A failed retirement yields no successful transfer. If
   * diagnostic admission exceeds its finite allowance, retirement still runs and the returned
   * diagnostic admission is denied; it never exposes details through an unguarded replacement.
   */
  public UiDisclosure retireForFailure(UiScope child, UiDisclosure diagnostic) {
    requireWrite();
    Objects.requireNonNull(child);
    Objects.requireNonNull(diagnostic);
    if (child == this || child.kernel != kernel || !child.within(this)) throw mismatch();
    UiDisclosure retained;
    try {
      retained =
          UiDisclosure.all(
              List.of(lifetime, diagnostic.withoutLifetimesWithin(child)), disclosureLimit());
    } catch (PolicyRefusal full) {
      retained =
          UiDisclosure.all(
              List.of(
                  lifetime,
                  UiDisclosure.capture(
                      () -> {
                        throw full;
                      })),
              disclosureLimit());
    }
    child.close();
    requireCurrent();
    return retained;
  }

  boolean within(UiScope ancestor) {
    for (UiScope current = this; current != null; current = current.parent)
      if (current == ancestor) return true;
    return false;
  }

  public void requireCurrent() {
    kernel.owner.requireOwner();
    if (!open) throw refusal("ui.scope_closed", "This presentation scope has ended");
  }

  private void requireWrite() {
    requireCurrent();
    kernel.requireMutable();
  }

  /** A stable live child key retains its cells. Closing/removing it ends that lifetime. */
  public UiScope child(String childKey) {
    requireWrite();
    if (childKey == null || childKey.isBlank() || childKey.length() > 256)
      throw new IllegalArgumentException("A bounded stable component key is required");
    var existing = children.get(childKey);
    if (existing != null) return existing;
    return createChild(childKey);
  }

  /** An independently owned child; internal component scopes cannot collide with authored keys. */
  public UiScope child() {
    requireWrite();
    return createChild(new Object());
  }

  private UiScope createChild(Object childKey) {
    if (depth >= kernel.limits.maximumDepth() || kernel.scopes >= kernel.limits.maximumScopes())
      throw budget("Presentation scope admission is full");
    var child = new UiScope(kernel, this, childKey);
    children.put(childKey, child);
    kernel.scopes++;
    return child;
  }

  public <T> UiLocal<T> local(ViewStateKey<T> state, T initial) {
    return cell(state, initial);
  }

  /** Scope-local keyed state. Repeated access retains the original exact type, key, and value. */
  public <T> UiLocal<T> local(String key, ValueType<T> type, T initial) {
    requireWrite();
    Objects.requireNonNull(type);
    if (key == null || key.length() > 128 || !key.matches("[a-z0-9_./-]+"))
      throw new IllegalArgumentException(
          "Use a nonempty local key of at most 128 identity characters");
    var id = new DocumentId("reform", "local/" + key);
    var existing = nodes.get(id);
    if (existing != null) {
      if (!(existing instanceof UiScope.Cell<?> cell) || cell.literalType != type) throw mismatch();
      // The exact minted ValueType identity above establishes this cell's type parameter.
      @SuppressWarnings("unchecked")
      var typed = (UiLocal<T>) existing;
      return typed;
    }
    return cell(new ViewStateKey<>(id, type), initial, type);
  }

  /** Internal transient controller data; never admitted as a portable bookmark. */
  <T> UiLocal<T> transientState(UiReadKey<T> state, T initial) {
    return cell(state, initial);
  }

  private <T> UiLocal<T> cell(UiCaptureKey<T> state, T initial) {
    return cell(state, initial, null);
  }

  private <T> UiLocal<T> cell(UiCaptureKey<T> state, T initial, ValueType<T> literalType) {
    requireWrite();
    Objects.requireNonNull(state);
    var existing = nodes.get(state.id());
    if (existing != null) {
      if (existing.key != state || !(existing instanceof UiScope.Cell<?>)) throw mismatch();
      @SuppressWarnings("unchecked")
      var typed = (UiLocal<T>) existing;
      return typed;
    }
    if (kernel.states >= kernel.limits.maximumStates())
      throw budget("Presentation state admission is full");
    var cell = new Cell<>(state, initial, literalType);
    nodes.put(state.id(), cell);
    kernel.states++;
    return cell;
  }

  /**
   * Borrows an existing cached observation, not an IO or permission callback. The host explicitly
   * refreshes it outside paint. No change command, accepted draft, or source authority is created.
   */
  public <T> UiRead<T> observe(ViewStateKey<T> state, UiRead<T> source) {
    return observeCaptured(state, source);
  }

  /** Nonportable cached owner/input observations use their actual owned-payload contract. */
  public <T> UiRead<T> observe(UiReadKey<T> state, UiRead<T> source) {
    return observeCaptured(state, source);
  }

  private <T> UiRead<T> observeCaptured(UiCaptureKey<T> state, UiRead<T> source) {
    requireWrite();
    Objects.requireNonNull(state);
    Objects.requireNonNull(source);
    if (source instanceof UiScope.Node<?> node && node.scope().kernel == kernel)
      throw refusal("ui.binding_mismatch", "Use a declared derivation for this root's own reads");
    var existing = nodes.get(state.id());
    if (existing != null) {
      if (existing.key != state
          || !(existing instanceof UiScope.Source<?> observed)
          || observed.source != source) throw mismatch();
      @SuppressWarnings("unchecked")
      var typed = (UiRead<T>) existing;
      return typed;
    }
    if (kernel.states >= kernel.limits.maximumStates())
      throw budget("Presentation observation admission is full");
    var observed = new Source<>(state, source);
    nodes.put(state.id(), observed);
    kernel.states++;
    kernel.sources.add(observed);
    try {
      observed.refresh();
    } catch (Error failed) {
      if (nodes.remove(state.id(), observed)) {
        kernel.states--;
        observed.retire();
      }
      throw failed;
    }
    kernel.flush();
    return observed;
  }

  /** Polls only explicitly borrowed cached observations on the actual host's update turn. */
  public void refreshObservations() {
    requireWrite();
    kernel.batch++;
    try {
      for (var observed : List.copyOf(kernel.sources)) observed.refresh();
    } finally {
      kernel.batch--;
      if (isOpen()) kernel.flush();
    }
  }

  /** Poll one admitted cached source in this kernel, outside paint or pure projection. */
  public void refreshObservation(UiRead<?> observed) {
    requireWrite();
    if (!(observed instanceof UiScope.Source<?> source)
        || source.scope().kernel != kernel
        || !source.scope().isOpen()) throw mismatch();
    kernel.batch++;
    try {
      source.refresh();
    } finally {
      kernel.batch--;
      if (isOpen()) kernel.flush();
    }
  }

  /** Dependencies must be live reads from this root, declared once with a stable computation. */
  public <T> UiRead<T> derive(
      ViewStateKey<T> state,
      List<? extends UiRead<?>> dependencies,
      Function<UiInputs, T> compute) {
    return deriveCaptured(state, dependencies, compute);
  }

  public <T> UiRead<T> derive(
      UiReadKey<T> state, List<? extends UiRead<?>> dependencies, Function<UiInputs, T> compute) {
    return deriveCaptured(state, dependencies, compute);
  }

  private <T> UiRead<T> deriveCaptured(
      UiCaptureKey<T> state,
      List<? extends UiRead<?>> dependencies,
      Function<UiInputs, T> compute) {
    requireWrite();
    Objects.requireNonNull(state);
    Objects.requireNonNull(compute);
    if (dependencies.size() > kernel.limits.maximumDependencies())
      throw budget("Presentation dependency admission is full");
    var inputs = new ArrayList<Node<?>>();
    Set<UiRead<?>> unique = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    for (var dependency : List.copyOf(dependencies)) {
      if (!(dependency instanceof UiScope.Node<?> input)
          || input.scope().kernel != kernel
          || !input.scope().isOpen()
          || !unique.add(dependency))
        throw refusal(
            "ui.binding_mismatch", "Declare distinct live inputs from this presentation root");
      inputs.add(input);
    }
    var existing = nodes.get(state.id());
    if (existing != null) {
      if (existing.key != state
          || !(existing instanceof UiScope.Projection<?> projection)
          || !projection.inputs.equals(inputs)
          || projection.compute != compute) throw mismatch();
      @SuppressWarnings("unchecked")
      var typed = (UiRead<T>) existing;
      return typed;
    }
    if (kernel.projections >= kernel.limits.maximumProjections()
        || inputs.size() > kernel.limits.maximumDependencies() - kernel.dependencies)
      throw budget("Presentation dependency admission is full");
    var projection = new Projection<>(state, List.copyOf(inputs), compute);
    nodes.put(state.id(), projection);
    kernel.projections++;
    kernel.dependencies += inputs.size();
    for (var input : inputs) input.dependents.add(projection);
    try {
      projection.evaluate();
    } catch (Error failed) {
      if (nodes.remove(state.id(), projection)) projection.retire();
      throw failed;
    }
    return projection;
  }

  /**
   * Batches projection invalidation only; edits already performed are not rolled back on failure.
   */
  public void update(Runnable edits) {
    requireWrite();
    kernel.batch++;
    try {
      Objects.requireNonNull(edits).run();
    } finally {
      kernel.batch--;
      if (isOpen()) kernel.flush();
    }
  }

  /**
   * Register before allocating owned resources. Neither this hook nor the scope grants authority.
   */
  public CloseHook onRetire(Runnable cleanup) {
    requireWrite();
    Objects.requireNonNull(cleanup);
    if (kernel.closeHooks >= kernel.limits.maximumCloseHooks())
      throw budget("Presentation cleanup admission is full");
    var hook = new CloseHook(cleanup);
    hooks.add(hook);
    kernel.closeHooks++;
    return hook;
  }

  public Usage usage() {
    var retired = retiredUsage;
    if (retired != null) return retired;
    kernel.owner.checkOwnerThread();
    return new Usage(
        kernel.scopes,
        kernel.states,
        kernel.projections,
        kernel.dependencies,
        kernel.closeHooks,
        kernel.stateBytes);
  }

  /** Retained even after the borrowed host executor ends. This does not refund native resources. */
  public Optional<Throwable> releaseFailure() {
    return Optional.ofNullable(releaseFailure);
  }

  @Override
  public void close() {
    if (!open) return;
    requireWrite();
    retireFromHost();
  }

  private void retireFromHost() {
    if (!open) return;
    kernel.owner.checkOwnerThread();
    revokeTree();
    if (parent == null) kernel.ownerHook.close();
    Throwable failed = disposeTree();
    if (parent != null) parent.children.remove(key, this);
    if (kernel.owner.isOpen()) kernel.flush();
    if (failed instanceof RuntimeException failure) throw failure;
    if (failed instanceof Error failure) throw failure;
  }

  private void revokeTree() {
    open = false;
    for (var child : children.values()) child.revokeTree();
  }

  private Throwable disposeTree() {
    Throwable failed = null;
    var childList = new ArrayList<>(children.values());
    for (int index = childList.size() - 1; index >= 0; index--)
      failed = combine(failed, childList.get(index).disposeTree());
    children.clear();
    var selectedHooks = new ArrayList<>(hooks);
    for (int index = selectedHooks.size() - 1; index >= 0; index--) {
      var work = selectedHooks.get(index).remove();
      if (work == null) continue;
      try {
        work.run();
      } catch (RuntimeException | Error failure) {
        failed = combine(failed, failure);
      }
    }
    for (var node : nodes.values()) {
      if (!(node instanceof UiScope.Projection<?>)) kernel.states--;
      node.retire();
    }
    nodes.clear();
    kernel.scopes--;
    releaseFailure = failed;
    retiredUsage =
        new Usage(
            kernel.scopes,
            kernel.states,
            kernel.projections,
            kernel.dependencies,
            kernel.closeHooks,
            kernel.stateBytes);
    return failed;
  }

  private static Throwable combine(Throwable first, Throwable later) {
    if (later == null) return first;
    if (first == null) return later;
    if (first != later) first.addSuppressed(later);
    return first;
  }

  private static PolicyRefusal mismatch() {
    return refusal(
        "ui.binding_mismatch", "A retained presentation key has a different data contract");
  }

  private static PolicyRefusal budget(String message) {
    return refusal("ui.budget_exceeded", message);
  }

  private static PolicyRefusal refusal(String code, String message) {
    return new PolicyRefusal(code, message);
  }
}
