package design.inherent.reform.migration;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.storage.*;
import design.inherent.reform.validation.*;
import design.inherent.reform.value.ValueTypes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Internal original-owner service. FileOwner alone can mint the supplied source-lane bridge. */
public final class MigrationService<T> implements MigrationActions<T> {
  private record Observed(
      TextStore.Read<?> read,
      design.inherent.reform.definition.SchemaHistory.Classification classification,
      List<RecoveryJournal.Entry> points,
      ValidationReport report,
      boolean historyReady,
      Optional<RecoveryPointRef> restoreHold) {}

  private record Restore(RecoveryPointRef point, MigrationInspection inspection) {}

  private record Mutation(FileOwner<?>.SourceTurn turn, SettingsHandle.Revision revision) {}

  @FunctionalInterface
  private interface RetainedWriter<T> {
    TextStore.Write<T> write(RecoveryJournal.Entry entry) throws Exception;
  }

  private record Persisted(
      RecoveryJournal.Entry entry,
      TextStore.Read<?> saved,
      OwnedFile.Persistence persistence,
      ValidationReport report) {}

  private final Object issuer = new Object();
  private final FileOwner<T>.MigrationPort owner;
  private final OwnerContext context;
  private final VersionedSource<T> source;
  private final MigrationOptions options;
  private final RecoveryJournal<T> journal;
  private final OperationScope operations;
  private final OperationDescriptor<UUID, MigrationInspection> inspect;
  private final OperationDescriptor<UUID, MigrationPreview<T>> preview;
  private final OperationDescriptor<UUID, MigrationReceipt<T>> commit, resume, restore;
  private final OperationDescriptor<UUID, MigrationReconciliation<T>> reconcile;
  private final Map<UUID, MigrationPlan<T>> plans = new ConcurrentHashMap<>();
  private final Map<UUID, MigrationResumePlan<T>> continuations = new ConcurrentHashMap<>();
  private final Map<UUID, Restore> restores = new ConcurrentHashMap<>();
  private final Object requestGate = new Object();
  private volatile MigrationStatus status =
      new MigrationStatus(
          Optional.empty(),
          Optional.empty(),
          false,
          false,
          false,
          false,
          Optional.empty(),
          List.of(),
          ValidationReport.VALID);
  private volatile boolean closed;
  private long epoch;
  private Optional<String> observedRevision = Optional.empty();

  public MigrationService(
      FileOwner<T>.MigrationPort owner, VersionedSource<T> source, MigrationOptions options) {
    this.owner = Objects.requireNonNull(owner);
    context = owner.context();
    owner.require(OwnerContext.Right.READ);
    this.source = Objects.requireNonNull(source);
    owner.requireSource(source);
    this.options = Objects.requireNonNull(options);
    if (source.history().supportedVersions().size() > options.limits().maximumVersions())
      throw new PolicyRefusal(
          "migration.capacity", "The history exceeds this owner's version limit.");
    journal = new RecoveryJournal<>(source, owner.role(), options);
    operations = new OperationScope(context, owner.access(), OperationScope.Limits.STANDARD);
    inspect = descriptor("inspect", OwnerContext.Right.READ);
    preview = descriptor("preview", OwnerContext.Right.READ);
    commit = descriptor("commit", OwnerContext.Right.WRITE);
    resume = descriptor("resume", OwnerContext.Right.WRITE);
    restore = descriptor("restore", OwnerContext.Right.WRITE);
    reconcile = descriptor("reconcile", OwnerContext.Right.READ);
    operations.register(inspect, (execution, request) -> readOperation(execution));
    operations.register(preview, (execution, request) -> previewOperation(execution));
    operations.register(
        reconcile, (execution, operation) -> reconcileOperation(execution, operation));
    operations.register(
        commit, (execution, request) -> commitOperation(execution, take(plans, request)));
    operations.register(
        resume, (execution, request) -> resumeOperation(execution, take(continuations, request)));
    operations.register(
        restore, (execution, request) -> restoreOperation(execution, take(restores, request)));
    operations.freeze();
    context.onClose(
        () -> {
          closed = true;
          status =
              new MigrationStatus(
                  Optional.empty(),
                  status.activeOperation(),
                  false,
                  false,
                  false,
                  false,
                  status.lastReceipt(),
                  List.of(),
                  failure("owner.closed", "This settings owner is closed.", false));
          plans.clear();
          continuations.clear();
          restores.clear();
        });
  }

  /** Internal worker-side source admission. The original caller still checks actual READ/WRITE. */
  public void admitOrdinarySource(TextStore.Read<T> observed) throws IOException {
    owner.current();
    var pending = journal.inventory().stream().filter(entry -> !entry.settled()).findFirst();
    if (pending.isPresent())
      throw new PolicyRefusal(
          new ValidationReport(
              List.of(
                  new Issue(
                      "migration.recovery_pending",
                      Issue.Severity.ERROR,
                      FieldPath.ROOT,
                      List.of(),
                      Map.of(
                          "document",
                          source.schema().id().toString(),
                          "operation",
                          pending.orElseThrow().operationId().toString()),
                      "Reconcile the previous source operation before editing or saving this document.")),
              true));
    if (!observed.source().present()) return;
    final java.util.OptionalInt version;
    try {
      version = source.select(observed.source().text().orElseThrow()).schemaVersion();
    } catch (design.inherent.reform.serialization.JsonInputException invalid) {
      throw new PolicyRefusal(
          failure(
              invalid.code(),
              "The source version could not be admitted for ordinary editing; inspect its retained data.",
              true));
    }
    if (version.isPresent() && version.getAsInt() == source.schema().schemaVersion()) return;
    String code =
        version.isEmpty()
            ? "migration.unversioned"
            : version.getAsInt() > source.schema().schemaVersion()
                ? "migration.too_new"
                : source.history().supportedVersions().contains(version.getAsInt())
                    ? "migration.requires_confirmation"
                    : "migration.unsupported_version";
    var arguments = new LinkedHashMap<String, String>();
    arguments.put("document", source.schema().id().toString());
    arguments.put("expectedVersion", Integer.toString(source.schema().schemaVersion()));
    if (version.isPresent()) arguments.put("observedVersion", Integer.toString(version.getAsInt()));
    throw new PolicyRefusal(
        new ValidationReport(
            List.of(
                new Issue(
                    code,
                    Issue.Severity.ERROR,
                    FieldPath.ROOT,
                    List.of(),
                    arguments,
                    "Inspect and resolve this source version before ordinary editing or saving.")),
            true));
  }

  /** Only a real FileOwner initializer can supply this one-shot turn. */
  public CompletionStage<FileOwner.Receipt<T>> initialize(FileOwner<T>.InitializationTurn turn) {
    Objects.requireNonNull(turn);
    return context
        .onOwner(
            () -> {
              turn.require(owner, OwnerContext.Right.READ);
              return inspect(OperationDescriptor.EntryPoint.INTERNAL);
            })
        .thenCompose(MigrationService::completed)
        .thenCompose(
            inspection ->
                context
                    .onOwner(() -> initializeInspected(turn, inspection))
                    .thenCompose(stage -> stage));
  }

  private CompletionStage<FileOwner.Receipt<T>> initializeInspected(
      FileOwner<T>.InitializationTurn turn, MigrationInspection inspection) {
    turn.require(owner, OwnerContext.Right.READ);
    if (!status.report().valid())
      return CompletableFuture.completedStage(turn.refused(status.report()));
    if (status.activeOperation().isPresent())
      return CompletableFuture.completedStage(
          turn.refused(
              failure(
                  "migration.recovery_pending",
                  "A previous source operation needs inspection and reconciliation before initialization.",
                  false)));
    if (inspection.state() == SourceSchemaState.CURRENT
        || inspection.state() == SourceSchemaState.MISSING)
      return turn.exact(owner).thenCompose(this::refreshAfterExact);
    if (inspection.restoreHold.isPresent())
      return CompletableFuture.completedStage(
          turn.refused(
              failure(
                  "migration.restore_hold",
                  "The restored source is retained; review and explicitly upgrade it when ready.",
                  true)));
    if (inspection.state() != SourceSchemaState.UPGRADE_AVAILABLE)
      return CompletableFuture.completedStage(turn.refused(inspection.report()));
    if (options.policy() != MigrationPolicy.AUTO_DECLARED)
      return CompletableFuture.completedStage(
          turn.refused(
              failure(
                  options.policy() == MigrationPolicy.DISABLED
                      ? "migration.disabled"
                      : "migration.requires_confirmation",
                  options.policy() == MigrationPolicy.DISABLED
                      ? "Source migration is disabled for this owner."
                      : "Review the declared upgrade before changing this source.",
                  true)));
    turn.require(owner, OwnerContext.Right.WRITE);
    return completed(preview(OperationDescriptor.EntryPoint.INTERNAL))
        .thenCompose(
            review ->
                context.onOwner(
                    () -> {
                      turn.require(owner, OwnerContext.Right.WRITE);
                      var plan =
                          review
                              .plan()
                              .orElseThrow(
                                  () ->
                                      review.report().valid()
                                          ? stale()
                                          : new PolicyRefusal(review.report()));
                      if (plan.inspection.restoreHold.isPresent())
                        throw new PolicyRefusal(
                            "migration.restore_hold",
                            "The restored source requires an explicit reviewed upgrade.");
                      return commit(OperationDescriptor.EntryPoint.INTERNAL, plan);
                    }))
        .thenCompose(MigrationService::completed)
        .thenApply(turn::migrated);
  }

  private CompletionStage<FileOwner.Receipt<T>> refreshAfterExact(FileOwner.Receipt<T> receipt) {
    return owner
        .serialized(
            () ->
                context
                    .onOwner(
                        () -> {
                          owner.require(OwnerContext.Right.READ);
                          return true;
                        })
                    .thenCompose(admitted -> observe(owner::current))
                    .thenCompose(
                        value ->
                            context.onOwner(
                                () -> {
                                  owner.require(OwnerContext.Right.READ);
                                  capture(value, false);
                                  return receipt;
                                })))
        .exceptionally(unavailable -> receipt);
  }

  private static <R> CompletionStage<R> completed(OperationHandle<R> handle) {
    return handle
        .completion()
        .thenApply(result -> result.result().orElseThrow(() -> new PolicyRefusal(result.report())));
  }

  private <R> OperationDescriptor<UUID, R> descriptor(String name, OwnerContext.Right right) {
    return new OperationDescriptor<>(
        DocumentId.parse("reform:migration/" + name),
        ValueTypes.uuid(),
        right,
        right == OwnerContext.Right.READ
            ? Set.of(OperationDescriptor.Effect.INSPECT)
            : Set.of(
                OperationDescriptor.Effect.PERSIST,
                OperationDescriptor.Effect.PUBLISH,
                OperationDescriptor.Effect.APPLY),
        Set.of(OperationDescriptor.EntryPoint.values()),
        Optional.of(source.schema().id()));
  }

  @Override
  public MigrationStatus status() {
    return status;
  }

  @Override
  public OperationHandle<MigrationInspection> inspect(OperationDescriptor.EntryPoint entry) {
    return operations.submit(inspect, entry, new UUID(0, 0));
  }

  @Override
  public OperationHandle<MigrationPreview<T>> preview(OperationDescriptor.EntryPoint entry) {
    return operations.submit(preview, entry, new UUID(0, 0));
  }

  @Override
  public OperationHandle<MigrationReconciliation<T>> reconcile(
      OperationDescriptor.EntryPoint entry, UUID operation) {
    return operations.submit(reconcile, entry, Objects.requireNonNull(operation));
  }

  @Override
  public OperationHandle<MigrationReceipt<T>> commit(
      OperationDescriptor.EntryPoint entry, MigrationPlan<T> plan) {
    Objects.requireNonNull(plan);
    if (plan.issuer != issuer) throw foreign();
    return submit(commit, entry, plans, plan);
  }

  @Override
  public OperationHandle<MigrationReceipt<T>> resume(
      OperationDescriptor.EntryPoint entry, MigrationResumePlan<T> plan) {
    Objects.requireNonNull(plan);
    if (plan.issuer != issuer) throw foreign();
    return submit(resume, entry, continuations, plan);
  }

  @Override
  public OperationHandle<MigrationReceipt<T>> restore(
      OperationDescriptor.EntryPoint entry,
      RecoveryPointRef point,
      MigrationInspection expectedCurrent) {
    own(expectedCurrent);
    return submit(
        restore, entry, restores, new Restore(Objects.requireNonNull(point), expectedCurrent));
  }

  private <I, R> OperationHandle<R> submit(
      OperationDescriptor<UUID, R> descriptor,
      OperationDescriptor.EntryPoint entry,
      Map<UUID, I> pending,
      I input) {
    context.requireOwner();
    UUID request = UUID.randomUUID();
    synchronized (requestGate) {
      if (plans.size() + continuations.size() + restores.size()
          >= OperationScope.Limits.STANDARD.maximumActive())
        throw new PolicyRefusal("operation.busy", "Migration request admission is full.");
      pending.put(request, input);
    }
    try {
      var handle = operations.submit(descriptor, entry, request);
      handle.completion().whenComplete((result, failure) -> pending.remove(request));
      return handle;
    } catch (RuntimeException refused) {
      pending.remove(request);
      throw refused;
    }
  }

  private static <I> I take(Map<UUID, I> pending, UUID request) {
    var input = pending.remove(request);
    if (input == null) throw foreign();
    return input;
  }

  private <R> CompletionStage<R> readLane(
      OperationScope.Execution execution,
      Function<SettingsHandle.Revision, CompletionStage<R>> action) {
    return owner.serialized(
        () ->
            context
                .onOwner(
                    () -> {
                      checkpoint(execution);
                      owner.require(OwnerContext.Right.READ);
                      return owner.revision();
                    })
                .thenCompose(action));
  }

  private CompletionStage<MigrationInspection> readOperation(OperationScope.Execution execution) {
    return readLane(
        execution,
        revision ->
            observe(execution)
                .thenCompose(
                    value ->
                        context.onOwner(
                            () -> {
                              checkpoint(execution);
                              owner.require(OwnerContext.Right.READ);
                              return capture(value, false);
                            })));
  }

  private CompletionStage<Observed> observe(OperationScope.Execution execution) {
    return observe(() -> checkpoint(execution));
  }

  private CompletionStage<Observed> observe(Runnable current) {
    return context.onWorker(
        () -> {
          current.run();
          TextStore.Read<T> read;
          SchemaHistory.Classification classification;
          try {
            read = source.store().read();
            classification =
                read.source().present()
                    ? source.classify(read.source().text().orElseThrow())
                    : new SchemaHistory.Classification(
                        SourceSchemaState.MISSING, OptionalInt.empty(), ValidationReport.VALID);
          } catch (IOException unavailable) {
            read = null;
            classification =
                new SchemaHistory.Classification(
                    SourceSchemaState.UNAVAILABLE,
                    OptionalInt.empty(),
                    failure(
                        "storage.unavailable",
                        "The source could not be read; preserve it and inspect its access.",
                        false));
          }
          List<RecoveryJournal.Entry> points = List.of();
          ValidationReport report = classification.report();
          boolean historyReady = false;
          try {
            points = journal.inventory();
            historyReady = true;
          } catch (PolicyRefusal refused) {
            report = bounded(report.and(refused.report()));
          } catch (IOException unavailable) {
            report =
                bounded(
                    report.and(
                        failure(
                            "migration.recovery_unavailable",
                            "Recovery history could not be inspected; preserve it before continuing.",
                            false)));
          }
          current.run();
          var hold =
              read == null ? Optional.<RecoveryPointRef>empty() : journal.restoreHold(points, read);
          if (hold.isPresent())
            report =
                report.and(
                    new ValidationReport(
                        List.of(
                            new Issue(
                                "migration.restore_hold",
                                Issue.Severity.INFO,
                                FieldPath.ROOT,
                                List.of(),
                                Map.of("operation", hold.orElseThrow().operationId().toString()),
                                "Automatic schema upgrades are held for these restored source bytes.")),
                        true));
          return new Observed(read, classification, points, report, historyReady, hold);
        });
  }

  private MigrationInspection capture(Observed value, boolean hasPlan) {
    context.requireOwner();
    var revision =
        value.read() == null ? Optional.<String>empty() : Optional.of(value.read().revision());
    if (!revision.equals(observedRevision)) {
      epoch++;
      observedRevision = revision;
    }
    if (value.read() != null) owner.observe(typed(value.read()));
    else owner.observeUnavailable(value.classification().report());
    var inspection =
        MigrationInspection.observed(
            issuer,
            epoch,
            source.schema().id(),
            source.schema().schemaVersion(),
            value.read(),
            new SchemaHistory.Classification(
                value.classification().state(),
                value.classification().observedVersion(),
                bounded(value.report())),
            value.restoreHold());
    boolean write = false;
    try {
      owner.require(OwnerContext.Right.WRITE);
      write = true;
    } catch (PolicyRefusal refused) {
      /* cached readiness only */
    }
    boolean enabled = options.policy() != MigrationPolicy.DISABLED && value.historyReady();
    boolean unresolved = value.points().stream().anyMatch(point -> !point.settled());
    var points =
        value.points().stream()
            .map(
                point ->
                    new RecoveryPointSummary(
                        point.point(),
                        point.kind(),
                        point.fromVersion(),
                        point.toVersion(),
                        point.byteCount(),
                        point.settled(),
                        !point.settled()))
            .toList();
    status =
        new MigrationStatus(
            Optional.of(inspection),
            value.points().stream()
                .filter(point -> !point.settled())
                .map(RecoveryJournal.Entry::operationId)
                .findFirst(),
            enabled
                && inspection.report().valid()
                && inspection.state() == SourceSchemaState.UPGRADE_AVAILABLE,
            enabled && write && hasPlan && !unresolved,
            !value.points().isEmpty(),
            enabled
                && write
                && !unresolved
                && value.read() != null
                && value.read().source().present()
                && !points.isEmpty(),
            status.lastReceipt(),
            points,
            bounded(value.report()));
    return inspection;
  }

  private CompletionStage<MigrationPreview<T>> previewOperation(
      OperationScope.Execution execution) {
    return readLane(
        execution,
        revision ->
            observe(execution)
                .thenCompose(
                    value ->
                        context.onOwner(
                            () -> {
                              checkpoint(execution);
                              owner.require(OwnerContext.Right.READ);
                              return capture(value, false);
                            }))
                .thenCompose(
                    inspection ->
                        context.onWorker(
                            () -> {
                              checkpoint(execution);
                              if (inspection.state() != SourceSchemaState.UPGRADE_AVAILABLE
                                  || !inspection.report().valid()
                                  || options.policy() == MigrationPolicy.DISABLED)
                                return new MigrationPreview<T>(
                                    inspection,
                                    Optional.empty(),
                                    Optional.empty(),
                                    inspection.report());
                              var read = checkedRead(inspection);
                              try {
                                var selected = source.select(read.source().text().orElseThrow());
                                var historical =
                                    source
                                        .history()
                                        .schemaAt(inspection.observedVersion().orElseThrow())
                                        .orElseThrow();
                                var draft =
                                    DraftTree.fromParsed(
                                        historical.type(),
                                        selected.parsed(),
                                        selected.values(),
                                        source.store().draftLimits());
                                var candidate =
                                    source
                                        .history()
                                        .upgrade(
                                            inspection.observedVersion().orElseThrow(),
                                            draft,
                                            source.store().valueLimits(),
                                            source.store().draftLimits(),
                                            () -> checkpoint(execution));
                                var prepared = source.prepare(read, candidate);
                                var original =
                                    read.source()
                                        .text()
                                        .orElseThrow()
                                        .getBytes(StandardCharsets.UTF_8);
                                var target = prepared.targetText().getBytes(StandardCharsets.UTF_8);
                                var plan =
                                    MigrationPlan.issue(
                                        issuer,
                                        inspection,
                                        prepared,
                                        revision,
                                        source.history().id(),
                                        source
                                            .history()
                                            .route(inspection.observedVersion().orElseThrow()),
                                        hash(original),
                                        hash(target),
                                        original.length,
                                        target.length,
                                        ValidationReport.VALID,
                                        changes(draft, candidate.draft()));
                                return new MigrationPreview<T>(
                                    inspection,
                                    Optional.of(plan),
                                    Optional.of(prepared.candidate()),
                                    ValidationReport.VALID);
                              } catch (PolicyRefusal refused) {
                                return new MigrationPreview<T>(
                                    inspection,
                                    Optional.empty(),
                                    Optional.empty(),
                                    bounded(refused.report()));
                              } catch (
                                  design.inherent.reform.serialization.JsonInputException invalid) {
                                return new MigrationPreview<T>(
                                    inspection,
                                    Optional.empty(),
                                    Optional.empty(),
                                    failure(
                                        invalid.code(),
                                        "The historical source could not be selected for preview.",
                                        true));
                              }
                            }))
                .thenCompose(
                    result ->
                        context.onOwner(
                            () -> {
                              checkpoint(execution);
                              owner.require(OwnerContext.Right.READ);
                              if (result.plan().isPresent() && result.inspection().epoch == epoch) {
                                var before = status;
                                boolean write = false;
                                try {
                                  owner.require(OwnerContext.Right.WRITE);
                                  write = true;
                                } catch (PolicyRefusal refused) {
                                  /* no write readiness */
                                }
                                status =
                                    new MigrationStatus(
                                        before.source(),
                                        before.activeOperation(),
                                        before.canPreview(),
                                        write
                                            && before.activeOperation().isEmpty()
                                            && before.report().valid(),
                                        before.canReconcile(),
                                        before.canRestore(),
                                        before.lastReceipt(),
                                        before.recoveryPoints(),
                                        result.report());
                              }
                              return result;
                            })));
  }

  private CompletionStage<MigrationReconciliation<T>> reconcileOperation(
      OperationScope.Execution execution, UUID operation) {
    return readLane(
        execution,
        revision ->
            observe(execution)
                .thenCompose(
                    value ->
                        context.onOwner(
                            () -> {
                              checkpoint(execution);
                              owner.require(OwnerContext.Right.READ);
                              return capture(value, false);
                            }))
                .thenCompose(
                    inspection ->
                        context.onWorker(
                            () -> {
                              checkpoint(execution);
                              RecoveryJournal.Entry entry;
                              try {
                                entry = journal.read(operation);
                              } catch (PolicyRefusal refused) {
                                return new MigrationReconciliation<T>(
                                    inspection,
                                    SourceRelation.UNAVAILABLE,
                                    Optional.empty(),
                                    bounded(refused.report()));
                              } catch (IOException unavailable) {
                                return new MigrationReconciliation<T>(
                                    inspection,
                                    SourceRelation.UNAVAILABLE,
                                    Optional.empty(),
                                    failure(
                                        "migration.recovery_unavailable",
                                        "The selected recovery operation could not be read.",
                                        false));
                              }
                              var relation = relation(inspection, entry);
                              Optional<MigrationResumePlan<T>> plan = Optional.empty();
                              ValidationReport report = inspection.report();
                              if (relation == SourceRelation.OTHER
                                  || relation == SourceRelation.MISSING)
                                report =
                                    report.and(
                                        new ValidationReport(
                                            List.of(
                                                new Issue(
                                                    "migration.source_conflict",
                                                    Issue.Severity.ERROR,
                                                    FieldPath.ROOT,
                                                    List.of(),
                                                    Map.of(
                                                        "document",
                                                        source.schema().id().toString(),
                                                        "operation",
                                                        operation.toString(),
                                                        "relation",
                                                        relation.name()),
                                                    relation == SourceRelation.MISSING
                                                        ? "The source is missing; preserve its recovery material and resolve the absence before resuming."
                                                        : "The source matches neither retained revision; preserve the current file before selecting recovery.")),
                                            true));
                              if (!entry.declarationsMatch())
                                report =
                                    report.and(
                                        failure(
                                            "migration.declaration_changed",
                                            "Recovery declarations changed; preserve the original history for review.",
                                            true));
                              else if (!entry.settled()
                                  && options.policy() != MigrationPolicy.DISABLED
                                  && (relation == SourceRelation.ORIGINAL
                                      || relation == SourceRelation.TARGET))
                                plan =
                                    Optional.of(
                                        MigrationResumePlan.issue(
                                            issuer, inspection, entry, revision, relation));
                              return new MigrationReconciliation<T>(
                                  inspection, relation, plan, bounded(report));
                            }))
                .thenCompose(
                    result ->
                        context.onOwner(
                            () -> {
                              checkpoint(execution);
                              owner.require(OwnerContext.Right.READ);
                              var before = status;
                              status =
                                  new MigrationStatus(
                                      before.source(),
                                      before.activeOperation(),
                                      before.canPreview(),
                                      false,
                                      before.canReconcile(),
                                      before.canRestore(),
                                      before.lastReceipt(),
                                      before.recoveryPoints(),
                                      result.report());
                              return result;
                            })));
  }

  private <R> CompletionStage<R> mutate(
      OperationScope.Execution execution,
      MigrationInspection inspection,
      SettingsHandle.Revision expected,
      Function<Mutation, CompletionStage<R>> work) {
    return owner.serialized(
        () ->
            context
                .onOwner(
                    () -> {
                      checkpoint(execution);
                      owner.require(OwnerContext.Right.WRITE);
                      enabled();
                      own(inspection);
                      if (inspection.epoch != epoch || expected != owner.revision()) throw stale();
                      return new Mutation(owner.claim(), expected);
                    })
                .thenCompose(
                    turn -> {
                      try {
                        return work.apply(turn)
                            .whenComplete((result, failure) -> turn.turn().close());
                      } catch (RuntimeException failed) {
                        turn.turn().close();
                        throw failed;
                      }
                    }));
  }

  private CompletionStage<MigrationReceipt<T>> commitOperation(
      OperationScope.Execution execution, MigrationPlan<T> plan) {
    own(plan.inspection);
    if (plan.issuer != issuer || plan.consumed) throw foreign();
    plan.consumed = true;
    UUID operation = UUID.randomUUID();
    return mutate(
        execution,
        plan.inspection,
        plan.ownerRevision,
        turn ->
            prepareOperation(
                operation,
                MigrationKind.UPGRADE,
                () -> {
                  checkpoint(execution);
                  return journal.beginReviewed(
                      operation,
                      context.id(),
                      plan.prepared,
                      plan.inspection.restoreHold,
                      () -> checkpoint(execution));
                },
                entry ->
                    persist(
                        execution,
                        entry,
                        plan.inspection,
                        ignored -> source.write(plan.prepared, owner::current),
                        turn.revision(),
                        false)));
  }

  private CompletionStage<MigrationReceipt<T>> prepareOperation(
      UUID operation,
      MigrationKind kind,
      Callable<RecoveryJournal.Entry> preparation,
      Function<RecoveryJournal.Entry, CompletionStage<MigrationReceipt<T>>> continuation) {
    return context
        .onWorker(
            () -> {
              try {
                return new Preparation<T>(preparation.call(), null);
              } catch (RecoveryJournal.PreparationFailure failed) {
                if (!failed.operationId().equals(operation)) throw foreign();
                return new Preparation<T>(
                    null, failedPreparation(operation, kind, failed.getCause()));
              }
            })
        .thenCompose(
            prepared ->
                prepared.failure() == null
                    ? continuation.apply(prepared.entry())
                    : refreshAfterMutation(prepared.failure()));
  }

  private record Preparation<T>(RecoveryJournal.Entry entry, MigrationReceipt<T> failure) {}

  private MigrationReceipt<T> failedPreparation(
      UUID operation, MigrationKind kind, Throwable failed) {
    String material = "UNAVAILABLE";
    try {
      owner.current();
      if (!journal.containsOperation(operation)) material = "ABSENT";
      else {
        try {
          return receipt(
              journal.read(operation),
              OwnedFile.Persistence.REFUSED,
              Optional.empty(),
              report(failed));
        } catch (PolicyRefusal | IOException incomplete) {
          material = "INCOMPLETE";
        }
      }
    } catch (PolicyRefusal | IOException unavailable) {
      /* keep unknown material explicit */
    }
    var detail =
        new ValidationReport(
            List.of(
                new Issue(
                    "migration.recovery_preparation",
                    Issue.Severity.ERROR,
                    FieldPath.ROOT,
                    List.of(),
                    Map.of(
                        "document",
                        source.schema().id().toString(),
                        "operation",
                        operation.toString(),
                        "material",
                        material),
                    switch (material) {
                      case "ABSENT" ->
                          "Recovery preparation failed before a recovery operation was created; the source writer was not entered.";
                      case "INCOMPLETE" ->
                          "Recovery preparation is incomplete; preserve its existing files and inspect them before retrying. The source writer was not entered.";
                      default ->
                          "Recovery preparation could not be verified; preserve any existing material and inspect it before retrying. The source writer was not entered.";
                    })),
            !material.equals("UNAVAILABLE"));
    return new MigrationReceipt<>(
        operation,
        kind,
        MigrationPhase.HELD,
        OwnedFile.Persistence.REFUSED,
        Optional.empty(),
        false,
        Optional.empty(),
        bounded(report(failed).and(detail)));
  }

  private CompletionStage<MigrationReceipt<T>> resumeOperation(
      OperationScope.Execution execution, MigrationResumePlan<T> plan) {
    own(plan.inspection);
    if (plan.issuer != issuer || plan.consumed) throw foreign();
    plan.consumed = true;
    return mutate(
        execution,
        plan.inspection,
        plan.ownerRevision,
        turn ->
            context
                .onWorker(
                    () -> {
                      checkpoint(execution);
                      var actual = journal.read(plan.retained.operationId());
                      if (!actual.lastRecordHash().equals(plan.retained.lastRecordHash())
                          || !actual.declarationsMatch()) throw stale();
                      requireActualSource(plan.inspection);
                      return actual;
                    })
                .thenCompose(
                    entry ->
                        persist(
                            execution,
                            entry,
                            plan.inspection,
                            currentEntry -> {
                              var prepared =
                                  journal.prepareWrite(currentEntry, checkedRead(plan.inspection));
                              return source.write(prepared, owner::current);
                            },
                            turn.revision(),
                            true)));
  }

  private CompletionStage<MigrationReceipt<T>> restoreOperation(
      OperationScope.Execution execution, Restore selection) {
    own(selection.inspection());
    UUID operation = UUID.randomUUID();
    return context
        .onOwner(owner::revision)
        .thenCompose(
            expected ->
                mutate(
                    execution,
                    selection.inspection(),
                    expected,
                    turn ->
                        prepareOperation(
                            operation,
                            MigrationKind.RESTORE,
                            () -> {
                              checkpoint(execution);
                              return journal.beginRestore(
                                  operation,
                                  context.id(),
                                  selection.point(),
                                  checkedRead(selection.inspection()),
                                  () -> checkpoint(execution));
                            },
                            entry ->
                                persist(
                                    execution,
                                    entry,
                                    selection.inspection(),
                                    currentEntry -> {
                                      var prepared =
                                          journal.prepareWrite(
                                              currentEntry, checkedRead(selection.inspection()));
                                      return source.write(prepared, owner::current);
                                    },
                                    turn.revision(),
                                    false))));
  }

  private CompletionStage<MigrationReceipt<T>> persist(
      OperationScope.Execution execution,
      RecoveryJournal.Entry initial,
      MigrationInspection inspection,
      RetainedWriter<T> write,
      SettingsHandle.Revision expected,
      boolean resuming) {
    var observedEntry = new java.util.concurrent.atomic.AtomicReference<>(initial);
    var initiallyObserved =
        relation(inspection, initial) == SourceRelation.TARGET
            ? (initial.originalHash().equals(initial.targetHash())
                ? OwnedFile.Persistence.UNCHANGED
                : OwnedFile.Persistence.SAVED)
            : initial.persistence().orElse(OwnedFile.Persistence.REFUSED);
    var observedPersistence = new java.util.concurrent.atomic.AtomicReference<>(initiallyObserved);
    var originalReceipt = new java.util.concurrent.atomic.AtomicReference<CommitReceipt<T>>();
    return context
        .onOwner(
            () -> {
              checkpoint(execution);
              owner.require(OwnerContext.Right.WRITE);
              if (owner.revision() != expected) throw stale();
              return true;
            })
        .thenCompose(
            admitted ->
                context.onWorker(
                    () -> {
                      var entry = initial;
                      try {
                        checkpoint(execution);
                        requireActualSource(inspection);
                        if (entry.phase() == MigrationPhase.PREPARING)
                          entry =
                              journal.append(
                                  entry,
                                  context.id(),
                                  MigrationPhase.PREPARED,
                                  entry.persistence(),
                                  entry.application(),
                                  () -> checkpoint(execution));
                        if (entry.phase() == MigrationPhase.PUBLICATION_PENDING)
                          entry =
                              journal.append(
                                  entry,
                                  context.id(),
                                  MigrationPhase.HELD,
                                  entry.persistence(),
                                  entry.application(),
                                  owner::current);
                        var relation = relation(inspection, entry);
                        OwnedFile.Persistence persistence;
                        if (relation == SourceRelation.TARGET)
                          persistence =
                              entry.originalHash().equals(entry.targetHash())
                                  ? OwnedFile.Persistence.UNCHANGED
                                  : OwnedFile.Persistence.SAVED;
                        else {
                          if (relation != SourceRelation.ORIGINAL) throw stale();
                          if (entry.phase() != MigrationPhase.WRITE_ENTERED)
                            entry =
                                journal.append(
                                    entry,
                                    context.id(),
                                    MigrationPhase.WRITE_ENTERED,
                                    entry.persistence(),
                                    entry.application(),
                                    () -> checkpoint(execution));
                          observedEntry.set(entry);
                          checkpoint(execution);
                          observedPersistence.set(OwnedFile.Persistence.UNKNOWN);
                          var actual = write.write(entry);
                          persistence = actual.persistence().state();
                          observedPersistence.set(persistence);
                        }
                        owner.current();
                        var saved = source.store().read();
                        if (!saved.source().present()
                            || !hash(saved
                                    .source()
                                    .text()
                                    .orElseThrow()
                                    .getBytes(StandardCharsets.UTF_8))
                                .equals(entry.targetHash()))
                          return new Persisted(
                              entry,
                              saved,
                              persistence,
                              failure(
                                  "migration.source_conflict",
                                  "The source does not match the retained target; inspect it before continuing.",
                                  false));
                        var classified = source.classify(saved.source().text().orElseThrow());
                        if (entry.kind() == MigrationKind.UPGRADE
                                && classified.state() != SourceSchemaState.CURRENT
                            || entry.kind() == MigrationKind.RESTORE
                                && (classified.state() != entry.toState()
                                    || !classified.observedVersion().equals(entry.toVersion())))
                          return new Persisted(
                              entry,
                              saved,
                              OwnedFile.Persistence.UNKNOWN,
                              failure(
                                  "migration.declaration_changed",
                                  "The observed target no longer matches its declared schema.",
                                  false));
                        if (persistence != OwnedFile.Persistence.UNCHANGED)
                          persistence = OwnedFile.Persistence.SAVED;
                        observedPersistence.set(persistence);
                        if (entry.phase() != MigrationPhase.SOURCE_CONFIRMED)
                          entry =
                              journal.append(
                                  entry,
                                  context.id(),
                                  MigrationPhase.SOURCE_CONFIRMED,
                                  Optional.of(persistence),
                                  Optional.empty(),
                                  owner::current);
                        observedEntry.set(entry);
                        return new Persisted(entry, saved, persistence, ValidationReport.VALID);
                      } catch (Exception failed) {
                        observedEntry.set(entry);
                        return new Persisted(
                            entry, null, observedPersistence.get(), report(failed));
                      }
                    }))
        .thenCompose(
            persisted ->
                context.onOwner(
                    () -> {
                      owner.current();
                      if (persisted.persistence() == OwnedFile.Persistence.SAVED
                          || persisted.persistence() == OwnedFile.Persistence.UNCHANGED) {
                        owner.invalidateEditors();
                        epoch++;
                        observedRevision = Optional.empty();
                      }
                      return persisted;
                    }))
        .thenCompose(
            persisted -> {
              if (!persisted.report().valid() || persisted.saved() == null)
                return finishHeld(persisted);
              return context
                  .onWorker(
                      () ->
                          journal.append(
                              persisted.entry(),
                              context.id(),
                              MigrationPhase.PUBLICATION_PENDING,
                              Optional.of(persisted.persistence()),
                              Optional.empty(),
                              owner::current))
                  .thenCompose(
                      publishing -> {
                        observedEntry.set(publishing);
                        return context
                            .onOwner(
                                () ->
                                    owner.publish(
                                        typed(persisted.saved()),
                                        persisted.persistence(),
                                        expected,
                                        resuming))
                            .thenCompose(stage -> stage)
                            .thenCompose(
                                receipt -> {
                                  originalReceipt.set(receipt);
                                  return context.onWorker(
                                      () -> {
                                        var phase =
                                            receipt.application()
                                                    == CommitReceipt.Application.UNAVAILABLE
                                                ? MigrationPhase.HELD
                                                : MigrationPhase.SETTLED;
                                        var settled =
                                            journal.append(
                                                publishing,
                                                context.id(),
                                                phase,
                                                Optional.of(persisted.persistence()),
                                                Optional.of(receipt.application()),
                                                owner::current);
                                        observedEntry.set(settled);
                                        return receipt(
                                            settled,
                                            persisted.persistence(),
                                            Optional.of(receipt),
                                            receipt
                                                .persistenceReport()
                                                .and(receipt.applicationReport()));
                                      });
                                });
                      })
                  .exceptionally(
                      failed ->
                          receipt(
                              observedEntry.get(),
                              observedPersistence.get(),
                              Optional.ofNullable(originalReceipt.get()),
                              report(failed)));
            })
        .exceptionally(
            failed ->
                receipt(
                    observedEntry.get(),
                    observedPersistence.get(),
                    Optional.ofNullable(originalReceipt.get()),
                    report(failed)))
        .thenCompose(this::refreshAfterMutation);
  }

  private CompletionStage<MigrationReceipt<T>> finishHeld(Persisted persisted) {
    return context.onWorker(
        () -> {
          var cancelled =
              persisted.report().issues().stream()
                  .anyMatch(issue -> issue.code().equals("operation.cancelled"));
          var entry =
              journal.append(
                  persisted.entry(),
                  context.id(),
                  cancelled ? MigrationPhase.CANCELLED : MigrationPhase.HELD,
                  Optional.of(persisted.persistence()),
                  persisted.entry().application(),
                  owner::current);
          return receipt(entry, persisted.persistence(), Optional.empty(), persisted.report());
        });
  }

  private MigrationReceipt<T> receipt(
      RecoveryJournal.Entry entry,
      OwnedFile.Persistence persisted,
      Optional<CommitReceipt<T>> original,
      ValidationReport report) {
    return new MigrationReceipt<>(
        entry.operationId(),
        entry.kind(),
        entry.phase(),
        persisted,
        Optional.of(entry.point()),
        true,
        original,
        bounded(report));
  }

  private CompletionStage<MigrationReceipt<T>> refreshAfterMutation(MigrationReceipt<T> receipt) {
    return context
        .onOwner(
            () -> {
              owner.require(OwnerContext.Right.READ);
              return true;
            })
        .thenCompose(admitted -> observe(owner::current))
        .thenCompose(
            value ->
                context.onOwner(
                    () -> {
                      owner.require(OwnerContext.Right.READ);
                      capture(value, false);
                      cacheReceipt(receipt);
                      return receipt;
                    }))
        .exceptionally(
            unavailable -> {
              // Status refresh cannot erase an already confirmed source or publication receipt.
              cacheReceipt(receipt);
              return receipt;
            });
  }

  private void cacheReceipt(MigrationReceipt<T> receipt) {
    if (closed) return;
    var before = status;
    boolean absent =
        receipt.report().issues().stream()
            .anyMatch(
                issue ->
                    issue.code().equals("migration.recovery_preparation")
                        && "ABSENT".equals(issue.arguments().get("material")));
    var active =
        receipt.phase() == MigrationPhase.SETTLED || absent
            ? before.activeOperation().filter(id -> !id.equals(receipt.operationId()))
            : Optional.of(receipt.operationId());
    status =
        new MigrationStatus(
            before.source(),
            active,
            before.canPreview() && active.isEmpty(),
            false,
            !absent && (before.canReconcile() || active.isPresent()),
            before.canRestore() && active.isEmpty(),
            Optional.of(receipt),
            before.recoveryPoints(),
            bounded(before.report().and(receipt.report())));
  }

  private SourceRelation relation(MigrationInspection inspection, RecoveryJournal.Entry entry) {
    if (inspection.observed == null) return SourceRelation.UNAVAILABLE;
    if (!inspection.observed.source().present()) return SourceRelation.MISSING;
    var hash =
        hash(inspection.observed.source().text().orElseThrow().getBytes(StandardCharsets.UTF_8));
    if (hash.equals(entry.targetHash())) return SourceRelation.TARGET;
    if (hash.equals(entry.originalHash())) return SourceRelation.ORIGINAL;
    return SourceRelation.OTHER;
  }

  private void requireActualSource(MigrationInspection inspection) throws IOException {
    var actual = source.store().read();
    var baseline = checkedRead(inspection);
    if (!actual.source().revision().equals(baseline.source().revision())
        || !actual.source().text().equals(baseline.source().text())) throw stale();
  }

  @SuppressWarnings(
      "unchecked") // Only this service mints observations from its exact source store.
  private TextStore.Read<T> checkedRead(MigrationInspection inspection) {
    own(inspection);
    if (inspection.observed == null)
      throw new PolicyRefusal(
          "migration.source_unavailable", "The source has no admitted observation.", false);
    return (TextStore.Read<T>) inspection.observed;
  }

  @SuppressWarnings("unchecked") // Persisted is created only from this exact typed source.
  private TextStore.Read<T> typed(TextStore.Read<?> read) {
    return (TextStore.Read<T>) read;
  }

  private void own(MigrationInspection inspection) {
    if (Objects.requireNonNull(inspection).issuer != issuer) throw foreign();
  }

  private void enabled() {
    if (options.policy() == MigrationPolicy.DISABLED)
      throw new PolicyRefusal("migration.disabled", "Source migration is disabled for this owner.");
  }

  private void checkpoint(OperationScope.Execution execution) {
    owner.current();
    if (closed) throw new PolicyRefusal("owner.closed", "This source owner is closed.");
    execution.checkpoint();
  }

  private MigrationChangeSummary changes(DraftTree original, DraftTree target) {
    var paths = new ArrayList<FieldPath>();
    int[] omitted = {0};
    changes(original.root(), target.root(), FieldPath.ROOT, paths, omitted);
    return new MigrationChangeSummary(paths, paths.size(), omitted[0], omitted[0] == 0);
  }

  private void changes(
      DraftNode original, DraftNode target, FieldPath path, List<FieldPath> paths, int[] omitted) {
    if (original != null && target != null && DraftNode.sameValue(original, target)) return;
    if (original instanceof DraftNode.ObjectValue from
        && target instanceof DraftNode.ObjectValue to) {
      var keys = new LinkedHashSet<>(from.fields().keySet());
      keys.addAll(to.fields().keySet());
      for (var key : keys)
        changes(from.fields().get(key), to.fields().get(key), path.field(key), paths, omitted);
    } else if (paths.size() < options.limits().maximumChanges()) paths.add(path);
    else omitted[0]++;
  }

  private ValidationReport bounded(ValidationReport report) {
    int maximum = options.limits().maximumDiagnostics();
    if (report.issues().size() <= maximum) return report;
    var issues = new ArrayList<>(report.issues().subList(0, maximum - 1));
    issues.add(
        Issue.error(
            "migration.diagnostic_limit",
            FieldPath.ROOT,
            "Additional diagnostics were omitted; inspection is incomplete."));
    return new ValidationReport(issues, false);
  }

  private static ValidationReport failure(String code, String message, boolean complete) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, message)), complete);
  }

  private static ValidationReport report(Throwable failed) {
    while (failed instanceof CompletionException && failed.getCause() != null)
      failed = failed.getCause();
    return failed instanceof PolicyRefusal refused
        ? refused.report()
        : failure(
            "migration.unavailable",
            "The operation did not complete; inspect the source and recovery history before retrying.",
            false);
  }

  private static PolicyRefusal foreign() {
    return new PolicyRefusal(
        "migration.foreign_plan",
        "The selection belongs to another source service or was already consumed.");
  }

  private static PolicyRefusal stale() {
    return new PolicyRefusal(
        "migration.source_conflict",
        "The source or owner changed; inspect it and review a fresh selection.");
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
