package design.inherent.reform.owner;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.Schema;
import design.inherent.reform.edit.Candidate;
import design.inherent.reform.edit.DraftTree;
import design.inherent.reform.owner.CommitReceipt.Application;
import design.inherent.reform.owner.CommitReceipt.Persistence;
import design.inherent.reform.storage.OwnedFile;
import design.inherent.reform.storage.TextStore;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A context-owned text document. All actor sessions share one bounded persistence/publication lane.
 * Native gateways supply actual actor access; a snapshot or proposal is never an authority grant.
 */
public final class FileOwner<T> {
  public enum Initialization {
    CREATE_DEFAULTS,
    DEFER_MISSING
  }

  private enum Mode {
    LIVE,
    STARTUP,
    NEW_WORLD_DEFAULTS,
    STAGED_FILE
  }

  private static final String DEFAULTS_EXPLANATION =
      "Saved defaults are available for later new worlds. They do not change an open recipe or a running world.";
  private static final List<CommitReceipt.Requirement> DEFAULTS_REQUIREMENTS =
      List.of(
          new CommitReceipt.Requirement(
              FieldPath.ROOT, CommitReceipt.RequirementKind.NEW_WORLD, DEFAULTS_EXPLANATION));
  private static final String STARTUP_EXPLANATION =
      "Read at the next game or dedicated-server process start. Saved choices do not change this"
          + " process's active selection.";
  private static final List<CommitReceipt.Requirement> STARTUP_REQUIREMENTS =
      List.of(
          new CommitReceipt.Requirement(
              FieldPath.ROOT, CommitReceipt.RequirementKind.GAME_RESTART, STARTUP_EXPLANATION));

  /** An authorized observation, bound to this document and this particular actor session. */
  public static final class Observation<T> implements OwnerObservation<T> {
    private final Object owner;
    private final UUID context, session;
    private final TextStore.Read<T> saved;
    private final DocumentRead<T> document;
    private final SettingsHandle.View<T> effective;
    private final SourceInfo provenance;
    private final ApplicationEffects applicationEffects;
    private final boolean hasEffectiveView;

    private Observation(
        Object owner,
        UUID context,
        UUID session,
        TextStore.Read<T> saved,
        SettingsHandle.View<T> effective,
        SourceInfo provenance,
        ApplicationEffects applicationEffects,
        boolean hasEffectiveView,
        Optional<ValidationReport> editingRefusal) {
      this.owner = owner;
      this.context = context;
      this.session = session;
      this.saved = saved;
      this.document =
          editingRefusal
              .<DocumentRead<T>>map(report -> new UnavailableRead<T>(saved.revision(), report))
              .orElse(saved);
      this.effective = effective;
      this.provenance = provenance;
      this.applicationEffects = applicationEffects;
      this.hasEffectiveView = hasEffectiveView;
    }

    public UUID context() {
      return context;
    }

    public UUID session() {
      return session;
    }

    @Override
    public DocumentRead<T> document() {
      return document;
    }

    public TextStore.Read<T> saved() {
      return saved;
    }

    public SettingsHandle.View<T> effective() {
      return effective;
    }

    @Override
    public SourceInfo provenance() {
      return provenance;
    }

    @Override
    public ApplicationEffects applicationEffects() {
      return applicationEffects;
    }

    @Override
    public Optional<SettingsHandle.View<T>> effectiveView() {
      return hasEffectiveView ? Optional.of(effective) : Optional.empty();
    }
  }

  private record UnavailableRead<T>(String revision, ValidationReport report)
      implements DocumentRead<T> {
    @Override
    public Optional<DraftTree> draft() {
      return Optional.empty();
    }

    @Override
    public Optional<Candidate<T>> candidate() {
      return Optional.empty();
    }
  }

  private record ReadAdmission<T>(
      TextStore.Read<T> saved, Optional<ValidationReport> editingRefusal) {}

  private record Proposal<T>(Observation<T> baseline, TextStore.PreparedWrite<T> output) {}

  private record InitializationRead<T>(TextStore<T> storage, SettingsHandle.Revision expected) {}

  private record Applied(Application state, ValidationReport report) {}

  /** A one-shot complete candidate; persistence and actual authorization still have to succeed. */
  public static final class Prepared<T> implements PreparedEdit<T> {
    private final Object owner;
    private final UUID session, context;
    private final DocumentId document;
    private Proposal<T> proposal;

    private Prepared(
        Object owner, UUID session, UUID context, DocumentId document, Proposal<T> proposal) {
      this.owner = owner;
      this.session = session;
      this.context = context;
      this.document = document;
      this.proposal = proposal;
    }

    @Override
    public UUID context() {
      return context;
    }

    @Override
    public UUID session() {
      return session;
    }

    @Override
    public DocumentId document() {
      return document;
    }

    private synchronized Proposal<T> take(Object expectedOwner, UUID expectedSession) {
      if (owner != expectedOwner || !session.equals(expectedSession))
        throw new PolicyRefusal("owner.session", "Proposal belongs to another document or session");
      if (proposal == null)
        throw new PolicyRefusal("owner.consumed", "Commit proposal was already submitted");
      var result = proposal;
      proposal = null;
      return result;
    }
  }

  /**
   * Independent disk/application facts. A revoked reader receives no newly observed file contents.
   * NOT_ATTEMPTED and UNKNOWN are distinct; neither means that an earlier save was rolled back.
   */
  public record Receipt<T>(
      Persistence persistence,
      Application application,
      Optional<String> savedRevision,
      Optional<Observation<T>> observation,
      ValidationReport persistenceReport,
      ValidationReport applicationReport,
      List<Requirement> requirements)
      implements CommitReceipt<T> {
    public Receipt {
      Objects.requireNonNull(persistence);
      Objects.requireNonNull(application);
      Objects.requireNonNull(savedRevision);
      Objects.requireNonNull(observation);
      Objects.requireNonNull(persistenceReport);
      Objects.requireNonNull(applicationReport);
      requirements = List.copyOf(requirements);
    }
  }

  public final class Session implements DocumentSession<T> {
    private final UUID id = UUID.randomUUID();
    private final OwnerContext.Access access;
    private final AtomicBoolean open = new AtomicBoolean(true);

    private Session(OwnerContext.Access access) {
      this.access = access;
    }

    @Override
    public DocumentId document() {
      return runtime.handle().document();
    }

    @Override
    public Schema<T> schema() {
      current();
      return storage.schema();
    }

    @Override
    public UUID context() {
      return context.id();
    }

    @Override
    public Set<Operation> operations() {
      return mode == Mode.LIVE
          ? Set.of(Operation.READ, Operation.COMMIT, Operation.APPLY_SAVED)
          : Set.of(Operation.READ, Operation.COMMIT);
    }

    public UUID id() {
      return id;
    }

    public boolean isOpen() {
      return open.get() && access.isOpen();
    }

    private void current() {
      access.requireCurrent();
      if (!open.get()) throw new PolicyRefusal("owner.closed", "This document session is closed");
    }

    private void require(OwnerContext.Right right) {
      current();
      access.require(right);
      current();
    }

    @SuppressWarnings(
        "unchecked") // Identity and session are checked before the backend-specific cast.
    private Observation<T> ownObservation(OwnerObservation<T> input) {
      if (!(input instanceof Observation<?> observed)
          || observed.owner != identity
          || !observed.session.equals(id))
        throw new PolicyRefusal(
            "owner.session", "Observation belongs to another document or session");
      return (Observation<T>) observed;
    }

    private void baseline(Observation<T> observed) {
      Objects.requireNonNull(observed);
      if (observed.owner != identity || !observed.session.equals(id))
        throw new PolicyRefusal(
            "owner.session", "Observation belongs to another document or session");
      current();
    }

    private void revision(SettingsHandle.Revision expected) {
      revision(expected, OwnerContext.Right.WRITE);
    }

    private void revision(SettingsHandle.Revision expected, OwnerContext.Right right) {
      require(right);
      if (expected != runtime.handle().view().revision())
        throw new PolicyRefusal("owner.revision", "Effective values changed; observe them again");
    }

    /** No default initialization or effective publication occurs when browsing saved data. */
    public CompletionStage<Observation<T>> read() {
      return read(false);
    }

    @Override
    public CompletionStage<Observation<T>> readForEditing() {
      return read(true);
    }

    private CompletionStage<Observation<T>> read(boolean editing) {
      return lane.submit(
              () ->
                  context
                      .onOwner(
                          () -> {
                            require(OwnerContext.Right.READ);
                            return storage;
                          })
                      .thenCompose(
                          source ->
                              context.onWorker(
                                  () -> {
                                    var observed = readForEditor(source);
                                    var service = migrationActions;
                                    Optional<ValidationReport> refusal = Optional.empty();
                                    if (editing && service != null) {
                                      try {
                                        service.admitOrdinarySource(observed);
                                      } catch (PolicyRefusal blocked) {
                                        refusal = Optional.of(blocked.report());
                                      } catch (java.io.IOException unavailable) {
                                        refusal =
                                            Optional.of(
                                                problem(
                                                    "migration.recovery_unavailable",
                                                    "Recovery history could not be inspected; preserve it before editing.",
                                                    false));
                                      }
                                    }
                                    return new ReadAdmission<T>(observed, refusal);
                                  }))
                      .thenCompose(
                          saved ->
                              context.onOwner(
                                  () -> {
                                    require(OwnerContext.Right.READ);
                                    return observation(saved.saved(), saved.editingRefusal());
                                  })))
          .whenComplete(
              (ignored, failure) -> {
                if (failure != null) sourceFailure(failure);
              });
    }

    /** Complete pure preparation runs on the explicit worker, not on the widget/native thread. */
    public CompletionStage<Prepared<T>> prepare(OwnerObservation<T> input, DraftTree draft) {
      final Observation<T> observed;
      try {
        observed = ownObservation(input);
      } catch (PolicyRefusal refused) {
        return CompletableFuture.<Prepared<T>>failedFuture(refused).minimalCompletionStage();
      }
      Objects.requireNonNull(draft);
      return context
          .onOwner(
              () -> {
                baseline(observed);
                revision(observed.effective.revision(), OwnerContext.Right.READ);
                return storage;
              })
          .thenCompose(
              source ->
                  context.onWorker(
                      () -> {
                        current();
                        var service = migrationActions;
                        if (service != null) service.admitOrdinarySource(observed.saved);
                        return source.prepareWrite(observed.saved, draft);
                      }))
          .thenCompose(
              output ->
                  context.onOwner(
                      () -> {
                        baseline(observed);
                        revision(observed.effective.revision(), OwnerContext.Right.READ);
                        return new Prepared<>(
                            identity,
                            id,
                            context.id(),
                            document(),
                            new Proposal<>(observed, output));
                      }));
    }

    /** Commit admission checks actual WRITE permission after earlier document operations finish. */
    public CompletionStage<Receipt<T>> commit(PreparedEdit<T> input) {
      if (!(Objects.requireNonNull(input) instanceof Prepared<?> prepared))
        throw new PolicyRefusal("owner.session", "Preparation belongs to another backend");
      @SuppressWarnings(
          "unchecked") // Exact owner/session is verified by take before returning the proposal.
      var proposal = ((Prepared<T>) prepared).take(identity, id);
      return lane.submit(
          () ->
              context
                  .onOwner(
                      () -> {
                        baseline(proposal.baseline());
                        revision(proposal.baseline().effective.revision());
                        return storage;
                      })
                  .<CompletionStage<Receipt<T>>>handle(
                      (source, failure) ->
                          failure != null
                              ? CompletableFuture.completedStage(unattempted(failure))
                              : write(
                                  () -> source.write(proposal.output(), this::current),
                                  proposal.baseline().effective.revision()))
                  .thenCompose(stage -> stage));
    }

    /**
     * Explicit admitted initialization. Opening a form or reading a missing file never does this.
     */
    public CompletionStage<Receipt<T>> initialize() {
      var service = migrationActions;
      if (service == null) return initializeExact();
      var turn = new InitializationTurn(this);
      return context
          .onOwner(
              () -> {
                turn.begin(migrationPort);
                return true;
              })
          .thenCompose(admitted -> service.initialize(turn))
          .exceptionally(this::unattempted)
          .whenComplete((result, failure) -> turn.close());
    }

    private CompletionStage<Receipt<T>> initializeExact() {
      if (initialization == Initialization.DEFER_MISSING)
        return lane.submit(
            () ->
                context
                    .onOwner(
                        () -> {
                          require(OwnerContext.Right.READ);
                          return new InitializationRead<>(
                              storage, runtime.handle().view().revision());
                        })
                    .thenCompose(
                        admitted ->
                            context
                                .onWorker(
                                    () -> {
                                      var observed = readForEditor(admitted.storage());
                                      var service = migrationActions;
                                      if (service != null) service.admitOrdinarySource(observed);
                                      return observed;
                                    })
                                .thenCompose(
                                    saved ->
                                        finish(
                                            Persistence.NOT_ATTEMPTED,
                                            Optional.empty(),
                                            saved,
                                            ValidationReport.VALID,
                                            admitted.expected(),
                                            null)))
                    .exceptionally(this::unattempted));
      return lane.submit(
          () ->
              context
                  .onOwner(
                      () -> {
                        require(OwnerContext.Right.WRITE);
                        return new InitializationRead<>(
                            storage, runtime.handle().view().revision());
                      })
                  .<CompletionStage<Receipt<T>>>handle(
                      (admitted, failure) ->
                          failure != null
                              ? CompletableFuture.completedStage(unattempted(failure))
                              : write(
                                  () ->
                                      admitted.storage().initializeDefaultsIfMissing(this::current),
                                  admitted.expected()))
                  .thenCompose(stage -> stage));
    }

    /**
     * Read saved bytes again and apply only that unchanged observation. This operation performs no
     * file write, even when a previous save succeeded but its application was refused.
     */
    public CompletionStage<Receipt<T>> applySaved(OwnerObservation<T> input) {
      if (mode != Mode.LIVE)
        return CompletableFuture.<Receipt<T>>failedFuture(
                new PolicyRefusal(
                    "owner.unsupported",
                    "Future-use choices cannot be applied to a current process or world"))
            .minimalCompletionStage();
      final Observation<T> observed;
      try {
        observed = ownObservation(input);
      } catch (PolicyRefusal refused) {
        return CompletableFuture.<Receipt<T>>failedFuture(refused).minimalCompletionStage();
      }
      return lane.submit(
          () ->
              context
                  .onOwner(
                      () -> {
                        baseline(observed);
                        revision(observed.effective.revision());
                        return storage;
                      })
                  .thenCompose(source -> context.onWorker(source::read))
                  .thenCompose(
                      actual -> {
                        if (!actual.source().revision().equals(observed.saved.source().revision()))
                          return finish(
                              Persistence.NOT_ATTEMPTED,
                              Optional.empty(),
                              actual,
                              ValidationReport.VALID,
                              observed.effective.revision(),
                              problem(
                                  "owner.saved_revision",
                                  "Saved bytes changed; review them again",
                                  true));
                        return finish(
                            Persistence.NOT_ATTEMPTED,
                            Optional.empty(),
                            actual,
                            ValidationReport.VALID,
                            observed.effective.revision(),
                            null);
                      })
                  .exceptionally(this::unattempted));
    }

    private CompletionStage<Receipt<T>> write(
        Callable<TextStore.Write<T>> writer, SettingsHandle.Revision expected) {
      var started = new AtomicBoolean();
      return context
          .onWorker(
              () -> {
                current();
                var service = migrationActions;
                if (service != null) service.admitOrdinarySource(storage.read());
                current();
                started.set(true);
                return writer.call();
              })
          .<CompletionStage<Receipt<T>>>handle(
              (written, failure) -> {
                if (failure != null) sourceFailure(failure);
                if (failure != null)
                  return CompletableFuture.completedStage(
                      started.get()
                          ? receipt(
                              Persistence.UNKNOWN,
                              Application.UNAVAILABLE,
                              Optional.empty(),
                              Optional.empty(),
                              problem(
                                  "storage.unknown",
                                  "Persistence returned no reliable receipt; reconcile saved data",
                                  false),
                              report(failure))
                          : unattempted(failure));
                var persisted = written.persistence();
                boolean ready =
                    persisted.state() == OwnedFile.Persistence.SAVED
                        || persisted.state() == OwnedFile.Persistence.UNCHANGED;
                return finish(
                    Persistence.valueOf(persisted.state().name()),
                    persisted.observed().map(OwnedFile.Snapshot::revision),
                    written.observation().orElse(null),
                    persistenceReport(persisted),
                    expected,
                    ready
                        ? null
                        : problem(
                            "owner.not_applied",
                            "Persistence did not confirm the submitted values",
                            false));
              })
          .thenCompose(stage -> stage);
    }

    private CompletionStage<Receipt<T>> finish(
        Persistence persistence,
        Optional<String> savedRevision,
        TextStore.Read<T> saved,
        ValidationReport persistenceReport,
        SettingsHandle.Revision expected,
        ValidationReport prevented) {
      return application(saved, expected, prevented)
          .thenCompose(
              applied ->
                  context
                      .onOwner(
                          () -> {
                            Optional<Observation<T>> observed = Optional.empty();
                            if (saved != null)
                              try {
                                require(OwnerContext.Right.READ);
                                observed = Optional.of(observation(saved));
                              } catch (PolicyRefusal hidden) {
                                // Retain the receipt without disclosing newly observed private
                                // data.
                              }
                            return receipt(
                                persistence,
                                applied.state(),
                                savedRevision,
                                observed,
                                persistenceReport,
                                applied.report());
                          })
                      .exceptionally(
                          failure ->
                              receipt(
                                  persistence,
                                  applied.state(),
                                  savedRevision,
                                  Optional.empty(),
                                  persistenceReport,
                                  applied.report())));
    }

    private CompletionStage<Applied> application(
        TextStore.Read<T> saved, SettingsHandle.Revision expected, ValidationReport prevented) {
      if (prevented != null) return CompletableFuture.completedStage(applicationFailure(prevented));
      if (saved == null)
        return CompletableFuture.completedStage(
            applicationFailure(
                problem("owner.observation", "Saved values are unavailable", false)));
      if (saved.candidate().isEmpty()) {
        if (mode == Mode.STARTUP || mode == Mode.STAGED_FILE)
          return CompletableFuture.completedStage(applicationFailure(saved.report()));
        return context
            .onOwner(
                () -> {
                  require(OwnerContext.Right.WRITE);
                  runtime.observationFailed(saved.report());
                  return applicationFailure(saved.report());
                })
            .exceptionally(failure -> applicationFailure(report(failure)));
      }
      if (mode == Mode.STARTUP
          || mode == Mode.STAGED_FILE
          || !saved.source().present() && initialization == Initialization.DEFER_MISSING)
        return CompletableFuture.completedStage(
            new Applied(Application.STAGED, ValidationReport.VALID));
      return runtime
          .publishAsync(
              context,
              expected,
              saved.candidate().orElseThrow(),
              this::authorizedWrite,
              liveApplication)
          .handle(
              (view, failure) ->
                  failure == null
                      ? new Applied(
                          mode == Mode.NEW_WORLD_DEFAULTS
                              ? Application.STAGED
                              : mode == Mode.LIVE && !applicationRequirements.isEmpty()
                                  ? Application.PARTIAL
                                  : Application.APPLIED,
                          ValidationReport.VALID)
                      : applicationFailure(report(failure)));
    }

    private boolean authorizedWrite() {
      require(OwnerContext.Right.WRITE);
      return true;
    }

    private Observation<T> observation(TextStore.Read<T> saved) {
      return observation(saved, Optional.empty());
    }

    private Observation<T> observation(
        TextStore.Read<T> saved, Optional<ValidationReport> editingRefusal) {
      sourceObservation.updateAndGet(before -> before.observed(saved));
      return new Observation<>(
          identity,
          context.id(),
          id,
          saved,
          runtime.handle().view(),
          saved.state() == TextStore.State.MISSING && saved.candidate().isPresent()
              ? new SourceInfo(
                  "unsaved-defaults",
                  "Declared defaults; no saved document exists",
                  storage.provenance().location())
              : storage.provenance(),
          applicationEffects,
          mode != Mode.STAGED_FILE,
          editingRefusal);
    }

    private Receipt<T> unattempted(Throwable failure) {
      sourceFailure(failure);
      return receipt(
          Persistence.NOT_ATTEMPTED,
          Application.NOT_ATTEMPTED,
          Optional.empty(),
          Optional.empty(),
          report(failure),
          ValidationReport.VALID);
    }

    private void sourceFailure(Throwable failure) {
      Throwable actual = failure;
      while (actual instanceof CompletionException && actual.getCause() != null)
        actual = actual.getCause();
      if (actual instanceof java.io.IOException && context.isOpen() && access.isOpen())
        sourceObservation.updateAndGet(
            before ->
                before.failed(
                    problem("storage.unavailable", "The saved source could not be read.", false)));
    }

    @Override
    public DocumentSession.EditorLease retainEditor(java.util.function.BooleanSupplier dirty) {
      current();
      synchronized (editorGate) {
        if (evolving)
          throw new PolicyRefusal(
              "migration.busy", "The source is changing; wait for its outcome.");
        if (editors.size() >= MAXIMUM_EDITORS)
          throw new PolicyRefusal("owner.busy", "Editor admission is full for this source.");
        var lease = new Editing(this, Objects.requireNonNull(dirty));
        editors.add(lease);
        return lease;
      }
    }

    @Override
    public void close() {
      open.set(false);
      synchronized (editorGate) {
        for (var editor : List.copyOf(editors)) if (editor.session == this) editor.close();
      }
    }
  }

  /** One real initializer invocation. This cannot be manufactured from an entry-point enum. */
  public final class InitializationTurn implements AutoCloseable {
    private final Session session;
    private final AtomicBoolean started = new AtomicBoolean();
    private volatile boolean open = true;

    private InitializationTurn(Session session) {
      this.session = session;
    }

    private void begin(MigrationPort expected) {
      if (!started.compareAndSet(false, true))
        throw new PolicyRefusal("owner.consumed", "The initialization turn was already entered.");
      require(expected, OwnerContext.Right.READ);
    }

    public void require(MigrationPort expected, OwnerContext.Right right) {
      if (!open || !started.get() || expected != migrationPort || session.access != expected.access)
        throw new PolicyRefusal(
            "owner.session", "Initialization must use its original actor and source binding.");
      session.require(right);
    }

    public CompletionStage<Receipt<T>> exact(MigrationPort expected) {
      require(expected, OwnerContext.Right.READ);
      return session.initializeExact();
    }

    public Receipt<T> refused(ValidationReport report) {
      return session.unattempted(new PolicyRefusal(report));
    }

    @SuppressWarnings("unchecked") // The retained service supplies this exact FileOwner's receipt.
    public Receipt<T> migrated(design.inherent.reform.migration.MigrationReceipt<T> migration) {
      var receipt = migration.originalReceipt();
      if (receipt.isPresent() && receipt.orElseThrow() instanceof FileOwner.Receipt<?> actual)
        return (Receipt<T>) actual;
      return refused(migration.report());
    }

    @Override
    public void close() {
      open = false;
    }
  }

  /**
   * Internal bridge to this exact original owner. Only FileOwner can mint it; a migration service
   * borrows its context and source lane rather than allocating another owner or writer.
   */
  public final class MigrationPort {
    private final design.inherent.reform.storage.VersionedSource<T> source;
    private final OwnerContext.Access access;
    private final Session actor;

    private MigrationPort(
        design.inherent.reform.storage.VersionedSource<T> source, OwnerContext.Access access) {
      this.source = source;
      this.access = access;
      actor = new Session(access);
    }

    public void requireSource(design.inherent.reform.storage.VersionedSource<?> expected) {
      if (source != expected)
        throw new PolicyRefusal(
            "migration.foreign_plan", "Migration must retain this exact source binding.");
      current();
    }

    public OwnerContext context() {
      return context;
    }

    public OwnerContext.Access access() {
      return access;
    }

    public String role() {
      return switch (mode) {
        case LIVE -> "live-settings";
        case STARTUP -> "startup-choices";
        case NEW_WORLD_DEFAULTS -> "world-defaults";
        case STAGED_FILE -> "staged-settings";
      };
    }

    public void current() {
      access.requireCurrent();
      if (storage != source.store())
        throw new PolicyRefusal("owner.closed", "This source owner is closed or changed.");
    }

    public void require(OwnerContext.Right right) {
      current();
      access.require(right);
      current();
    }

    public void observeUnavailable(ValidationReport report) {
      require(OwnerContext.Right.READ);
      sourceObservation.updateAndGet(before -> before.failed(report));
    }

    public void observe(TextStore.Read<T> observed) {
      require(OwnerContext.Right.READ);
      actor.observation(observed);
    }

    public SettingsHandle.Revision revision() {
      require(OwnerContext.Right.READ);
      return runtime.handle().view().revision();
    }

    public <R> CompletionStage<R> serialized(java.util.function.Supplier<CompletionStage<R>> work) {
      return lane.submit(work);
    }

    public SourceTurn claim() {
      require(OwnerContext.Right.WRITE);
      synchronized (editorGate) {
        if (evolving)
          throw new PolicyRefusal("migration.busy", "Another source operation is unresolved.");
        if (editors.stream().anyMatch(Editing::busy))
          throw new PolicyRefusal(
              "migration.dirty_editors",
              "Finish or revert pending edits before changing the source schema.");
        evolving = true;
        return new SourceTurn();
      }
    }

    public void invalidateEditors() {
      context.requireOwner();
      current();
      synchronized (editorGate) {
        if (!evolving) throw new IllegalStateException("Source changes require an admitted turn");
        for (var editor : List.copyOf(editors)) editor.session.close();
      }
    }

    /**
     * Original publication path, keeping uncertain entered external effects out of automatic
     * replay.
     */
    public CompletionStage<Receipt<T>> publish(
        TextStore.Read<T> saved,
        design.inherent.reform.storage.OwnedFile.Persistence persistence,
        SettingsHandle.Revision expected,
        boolean externalMayHaveEntered) {
      require(OwnerContext.Right.WRITE);
      ValidationReport prevented =
          saved.candidate().isEmpty()
              ? problem(
                  "migration.restore_hold",
                  "The restored source is retained; current-schema editing and application remain unavailable until an explicit upgrade.",
                  true)
              : null;
      if (externalMayHaveEntered && liveApplication != null) {
        boolean confirmed = false;
        try {
          confirmed =
              saved.candidate().isPresent()
                  && liveApplication.isEffective().test(saved.candidate().orElseThrow().value());
        } catch (RuntimeException unavailable) {
          // Unknown remains unknown; arbitrary callback messages may contain source data.
        }
        require(OwnerContext.Right.WRITE);
        if (!confirmed)
          prevented =
              problem(
                  "owner.effect_unconfirmed",
                  "Saved values are retained; reconcile their previous application before applying again.",
                  false);
      }
      return actor.finish(
          Persistence.valueOf(persistence.name()),
          Optional.of(saved.source().revision()),
          saved,
          ValidationReport.VALID,
          expected,
          prevented);
    }
  }

  /**
   * One source-schema mutation turn; clean editor callbacks remain blocked until actual settlement.
   */
  public final class SourceTurn implements AutoCloseable {
    private boolean open = true;

    private SourceTurn() {}

    @Override
    public void close() {
      synchronized (editorGate) {
        if (!open) return;
        open = false;
        evolving = false;
      }
    }
  }

  private volatile design.inherent.reform.migration.MigrationService<T> migrationActions;
  private design.inherent.reform.migration.MigrationOptions migrationOptions;

  /** Configure one retained evolution service over this owner's exact source and actual access. */
  public design.inherent.reform.migration.MigrationActions<T> migrations(
      design.inherent.reform.storage.VersionedSource<T> source,
      design.inherent.reform.migration.MigrationOptions options,
      OwnerContext.Access access) {
    var port = migrationPort(source, access);
    Objects.requireNonNull(options);
    if (migrationActions != null) {
      if (!migrationOptions.equals(options))
        throw new PolicyRefusal(
            "migration.declaration_changed",
            "This owner already retains different migration options.");
      return migrationActions;
    }
    var actions = new design.inherent.reform.migration.MigrationService<>(port, source, options);
    migrationOptions = options;
    migrationActions = actions;
    return actions;
  }

  private MigrationPort migrationPort;

  MigrationPort migrationPort(
      design.inherent.reform.storage.VersionedSource<T> source, OwnerContext.Access access) {
    context.requireOwner();
    Objects.requireNonNull(source);
    if (source.store() != storage)
      throw new PolicyRefusal(
          "migration.foreign_plan", "Versioned sources must retain this exact owner's store.");
    if (!Objects.requireNonNull(access).context().equals(context.id()))
      throw new PolicyRefusal("owner.context", "Migration access belongs to another context.");
    access.require(OwnerContext.Right.READ);
    if (migrationPort != null) {
      if (migrationPort.source != source || migrationPort.access != access)
        throw new PolicyRefusal(
            "migration.foreign_plan", "This owner already has another retained migration binding.");
      return migrationPort;
    }
    migrationPort = new MigrationPort(source, access);
    return migrationPort;
  }

  private final class Editing implements DocumentSession.EditorLease {
    private final Session session;
    private java.util.function.BooleanSupplier dirty;
    private int active;
    private boolean closed;

    private Editing(Session session, java.util.function.BooleanSupplier dirty) {
      this.session = session;
      this.dirty = dirty;
    }

    public void begin() {
      synchronized (editorGate) {
        if (closed || !session.isOpen())
          throw new PolicyRefusal("owner.closed", "This editor is closed.");
        if (evolving)
          throw new PolicyRefusal(
              "migration.busy", "The source is changing; wait for its outcome.");
        active++;
      }
    }

    public void end() {
      synchronized (editorGate) {
        if (active == 0) throw new IllegalStateException("Unbalanced editor activity");
        active--;
        if (closed && active == 0) editors.remove(this);
      }
    }

    public void close() {
      synchronized (editorGate) {
        closed = true;
        dirty = null;
        if (active == 0) editors.remove(this);
      }
    }

    boolean busy() {
      if (active != 0) return true;
      if (closed) return false;
      try {
        return dirty.getAsBoolean();
      } catch (RuntimeException unavailable) {
        throw new PolicyRefusal(
            "migration.editor_unavailable", "The editor state could not be inspected.", false);
      }
    }
  }

  private final Object editorGate = new Object();
  private final java.util.Set<Editing> editors = new java.util.HashSet<>();
  private static final int MAXIMUM_EDITORS = 64;
  private boolean evolving;

  private final Object identity = new Object();
  private final java.util.concurrent.atomic.AtomicReference<SavedObservation<T>> sourceObservation =
      new java.util.concurrent.atomic.AtomicReference<>(SavedObservation.unobserved());
  private final java.util.concurrent.atomic.AtomicReference<CommitReceipt<T>> lastReceipt =
      new java.util.concurrent.atomic.AtomicReference<>();
  private final OwnerContext context;
  private final RuntimePolicy<T> runtime;
  private final SerialLane lane;
  private final ApplicationEffects applicationEffects;
  private final List<CommitReceipt.Requirement> applicationRequirements;
  private final Mode mode;
  private final Initialization initialization;
  private volatile TextStore<T> storage;
  private volatile LiveApplication<T> liveApplication;

  public FileOwner(OwnerContext context, TextStore<T> storage, int maximumOperations) {
    this(context, storage, maximumOperations, ApplicationEffects.OWNER_PUBLICATION);
  }

  public FileOwner(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      ApplicationEffects applicationEffects) {
    this(context, storage, maximumOperations, applicationEffects, Optional.empty());
  }

  /** Bind a real external live effect to this file's ordinary publication lane. */
  public FileOwner(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      ApplicationEffects applicationEffects,
      LiveApplication<T> liveApplication) {
    this(context, storage, maximumOperations, applicationEffects, Optional.of(liveApplication));
  }

  private FileOwner(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      ApplicationEffects applicationEffects,
      Optional<LiveApplication<T>> liveApplication) {
    this(
        context,
        storage,
        maximumOperations,
        applicationEffects,
        new RuntimePolicy<>(storage.schema(), context::checkOwnerThread),
        Mode.LIVE,
        Initialization.CREATE_DEFAULTS,
        liveApplication.orElse(null));
  }

  private FileOwner(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      ApplicationEffects applicationEffects,
      RuntimePolicy<T> runtime,
      Mode mode,
      Initialization initialization,
      LiveApplication<T> liveApplication) {
    this.context = Objects.requireNonNull(context);
    context.requireOwner();
    this.storage = Objects.requireNonNull(storage);
    this.applicationEffects = Objects.requireNonNull(applicationEffects);
    this.mode = Objects.requireNonNull(mode);
    applicationRequirements =
        switch (mode) {
          case STARTUP -> STARTUP_REQUIREMENTS;
          case NEW_WORLD_DEFAULTS -> DEFAULTS_REQUIREMENTS;
          case STAGED_FILE ->
              applicationEffects.rules().stream()
                  .flatMap(rule -> rule.requirements().stream())
                  .toList();
          case LIVE ->
              liveApplication == null ? deferredRequirements(applicationEffects) : List.of();
        };
    this.initialization = Objects.requireNonNull(initialization);
    this.liveApplication = liveApplication;
    lane = new SerialLane(maximumOperations);
    this.runtime = runtime;
    context.onClose(
        () -> {
          try {
            lane.close();
          } finally {
            this.storage = null;
            this.liveApplication = null;
            runtime.close();
          }
        });
  }

  private static List<CommitReceipt.Requirement> deferredRequirements(ApplicationEffects effects) {
    return effects.rules().stream()
        .flatMap(
            rule -> {
              var timings = java.util.EnumSet.copyOf(rule.timings());
              timings.remove(ApplicationEffects.Timing.OWNER_PUBLICATION);
              return timings.isEmpty()
                  ? java.util.stream.Stream.<CommitReceipt.Requirement>empty()
                  : new ApplicationEffects.Rule(rule.path(), timings, rule.explanation())
                      .requirements().stream();
            })
        .distinct()
        .toList();
  }

  /**
   * An immutable process-start selection, independently supplied by its trusted loader owner.
   * Registration does not read or initialize the source. The optional actual active candidate is
   * validated/copied on the worker before the owner is exposed; absence never substitutes defaults.
   * Saves only stage the next process's choices and offer no application-only operation.
   */
  public static <T> CompletionStage<FileOwner<T>> startup(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      Optional<Candidate<T>> active) {
    Objects.requireNonNull(context).requireOwner();
    Objects.requireNonNull(storage);
    Objects.requireNonNull(active);
    if (maximumOperations < 1)
      throw new IllegalArgumentException("Document operation limit must be positive");
    if (active.isPresent() && active.orElseThrow().schema() != storage.schema())
      throw new IllegalArgumentException("Active startup selection belongs to another definition");
    var runtime = new RuntimePolicy<>(storage.schema(), context::checkOwnerThread);
    CompletionStage<?> prepared =
        active.isEmpty()
            ? CompletableFuture.completedStage(null)
            : runtime.publishAsync(
                context,
                runtime.handle().view().revision(),
                active.orElseThrow(),
                () -> {
                  context.requireCurrent();
                  return true;
                });
    return prepared
        .thenCompose(
            ignored ->
                context.onOwner(
                    () ->
                        new FileOwner<>(
                            context,
                            storage,
                            maximumOperations,
                            ApplicationEffects.root(
                                ApplicationEffects.Timing.GAME_RESTART, STARTUP_EXPLANATION),
                            runtime,
                            Mode.STARTUP,
                            Initialization.CREATE_DEFAULTS,
                            null)))
        .toCompletableFuture()
        .minimalCompletionStage();
  }

  /** Saved defaults belong to later new worlds; the handle never represents an active recipe. */
  public static <T> FileOwner<T> newWorldDefaults(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      Initialization initialization) {
    return new FileOwner<>(
        context,
        storage,
        maximumOperations,
        ApplicationEffects.root(ApplicationEffects.Timing.NEW_WORLD, DEFAULTS_EXPLANATION),
        new RuntimePolicy<>(storage.schema(), context::checkOwnerThread),
        Mode.NEW_WORLD_DEFAULTS,
        initialization,
        null);
  }

  /** Persist a future-use source whose effective values are owned and applied elsewhere. */
  public static <T> FileOwner<T> stagedFile(
      OwnerContext context,
      TextStore<T> storage,
      int maximumOperations,
      Initialization initialization,
      ApplicationEffects effects) {
    if (Objects.requireNonNull(effects).rules().isEmpty())
      throw new IllegalArgumentException("A staged source needs an owner application declaration");
    return new FileOwner<>(
        context,
        storage,
        maximumOperations,
        effects,
        new RuntimePolicy<>(storage.schema(), context::checkOwnerThread),
        Mode.STAGED_FILE,
        initialization,
        null);
  }

  private TextStore.Read<T> readForEditor(TextStore<T> source) throws java.io.IOException {
    var observed = source.read();
    return initialization == Initialization.DEFER_MISSING
        ? source.withMissingDefaults(observed)
        : observed;
  }

  /**
   * Trusted runtime reads only. Administrative reads use a bound session and current permission.
   */
  public SettingsHandle<T> handle() {
    if (mode == Mode.STAGED_FILE)
      throw new IllegalStateException("Staged files do not publish an effective handle");
    return runtime.handle();
  }

  /** Trusted cached source facts; no read or default initialization occurs here. */
  public SavedObservation<T> savedObservation() {
    return sourceObservation.get();
  }

  /** The original latest receipt, including partial persistence/application observations. */
  public Optional<CommitReceipt<T>> lastReceipt() {
    return Optional.ofNullable(lastReceipt.get());
  }

  public Session open(OwnerContext.Access access) {
    context.requireOwner();
    if (!Objects.requireNonNull(access).context().equals(context.id()))
      throw new PolicyRefusal("owner.context", "Access belongs to another owner context");
    access.require(OwnerContext.Right.READ);
    return new Session(access);
  }

  private static ValidationReport report(Throwable failure) {
    while (failure instanceof CompletionException && failure.getCause() != null)
      failure = failure.getCause();
    return failure instanceof PolicyRefusal refused
        ? refused.report()
        : problem("owner.unavailable", "The owner operation could not complete", false);
  }

  private static Applied applicationFailure(ValidationReport report) {
    boolean unavailable =
        !report.complete()
            || report.issues().stream().anyMatch(issue -> issue.code().equals("owner.closed"));
    return new Applied(unavailable ? Application.UNAVAILABLE : Application.REFUSED, report);
  }

  private static ValidationReport persistenceReport(OwnedFile.Result result) {
    if (result.failure().isEmpty()) return ValidationReport.VALID;
    Throwable failure = result.failure().orElseThrow();
    for (int i = 0; i < 8 && failure != null; i++) {
      if (failure instanceof PolicyRefusal refused) return refused.report();
      failure = failure.getCause();
    }
    return problem(
        "storage.failure", "The file backend reported a persistence or cleanup failure", false);
  }

  private static ValidationReport problem(String code, String message, boolean complete) {
    return new ValidationReport(List.of(Issue.error(code, FieldPath.ROOT, message)), complete);
  }

  private Receipt<T> receipt(
      Persistence persistence,
      Application application,
      Optional<String> savedRevision,
      Optional<Observation<T>> observation,
      ValidationReport persistenceReport,
      ValidationReport applicationReport) {
    var receipt =
        new Receipt<T>(
            persistence,
            application,
            savedRevision,
            observation,
            persistenceReport,
            applicationReport,
            application == Application.STAGED || application == Application.PARTIAL
                ? applicationRequirements
                : List.of());
    if (context.isOpen()) lastReceipt.set(receipt);
    return receipt;
  }
}
