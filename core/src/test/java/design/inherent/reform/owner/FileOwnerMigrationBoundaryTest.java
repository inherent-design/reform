package design.inherent.reform.owner;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.migration.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.serialization.*;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Original core owner/executor behavior, not a native screen or complete migration-service proof.
 */
class FileOwnerMigrationBoundaryTest {
  @TempDir Path root;
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);

  private static <T> T await(CompletionStage<T> stage) throws Exception {
    return stage.toCompletableFuture().get(5, TimeUnit.SECONDS);
  }

  private static void waitFor(CountDownLatch latch) {
    try {
      assertTrue(latch.await(5, TimeUnit.SECONDS));
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError(interrupted);
    }
  }

  /** Exact fixture-owned grammar, not a claim of generic properties migration or source offsets. */
  private static final class ExplicitText implements SchemaSourceFormat {
    public DocumentId id() {
      return DocumentId.parse("test:version-value-text");
    }

    public int revision() {
      return 1;
    }

    public SourceSchemaValue inspect(String text, JsonLimits limits) throws JsonInputException {
      var match =
          java.util.regex.Pattern.compile("version=([1-9][0-9]*)\\nvalue=(-?[0-9]+)\\n")
              .matcher(text);
      if (!match.matches())
        throw new JsonInputException(
            "text.shape", "$", "Expected the declared version/value text format");
      int version;
      try {
        version = Integer.parseInt(match.group(1));
      } catch (NumberFormatException invalid) {
        throw new JsonInputException(
            "text.version", "$", "The declared source version is not an admitted positive integer");
      }
      return new SourceSchemaValue(
          java.util.OptionalInt.of(version),
          JsonInput.read(match.group(2), limits),
          SourcePath.ROOT);
    }
  }

  private TextStore<Integer> textStore(
      Schema<Integer> schema, SchemaSourceFormat format, AtomicInteger encodes) {
    return new TextStore<Integer>(
        schema,
        new OwnedFile(StorageBinding.relative(root, "settings.txt"), 8192),
        JSON,
        DraftLimits.CONFIGURATION,
        "test-versioned-text",
        "Declared version/value text fixture") {
      protected DraftTree decode(String text) {
        try {
          var selected = format.inspect(text, JSON);
          if (selected.schemaVersion().orElseThrow() != schema.schemaVersion())
            throw new IllegalArgumentException("Historical text version");
          return DraftTree.fromParsed(
              schema.type(), selected.parsed(), selected.values(), DraftLimits.CONFIGURATION);
        } catch (JsonInputException invalid) {
          throw new IllegalArgumentException(invalid);
        }
      }

      protected String encode(
          Read<Integer> baseline, design.inherent.reform.edit.Candidate<Integer> candidate) {
        encodes.incrementAndGet();
        return "version=" + schema.schemaVersion() + "\nvalue=" + candidate.authoredJson() + "\n";
      }

      protected void validateEncoded(String text) throws JsonInputException {
        var selected = format.inspect(text, JSON);
        if (selected.schemaVersion().orElseThrow() != schema.schemaVersion())
          throw new JsonInputException(
              "text.version", "$", "Expected the current declared text version");
      }
    };
  }

  private final class Fixture implements AutoCloseable {
    final ExecutorService ownerExecutor = Executors.newSingleThreadExecutor();
    final ExecutorService worker = Executors.newFixedThreadPool(2);
    final Schema<Integer> old =
        Schema.of(DocumentId.parse("test:evolving"), 1, ValueTypes.integer(0, 100), () -> 1);
    final Schema<Integer> schema = Schema.of(old.id(), 2, ValueTypes.integer(0, 100), () -> 2);
    final AtomicInteger transforms = new AtomicInteger();
    final SchemaHistory<Integer> history =
        SchemaHistory.current(schema, DocumentId.parse("test:history"), 1)
            .stepValues(
                old,
                schema,
                DocumentId.parse("test:step"),
                1,
                value -> {
                  transforms.incrementAndGet();
                  return value + 1;
                })
            .build();
    final AtomicBoolean read = new AtomicBoolean(true), write = new AtomicBoolean(true);
    final AtomicInteger applications = new AtomicInteger(),
        effective = new AtomicInteger(-1),
        encodes = new AtomicInteger();
    final OwnerContext context;
    final OwnerContext.Access access;
    final TextStore<Integer> store;
    final VersionedSource<Integer> source;
    final FileOwner<Integer> owner;
    final FileOwner<Integer>.Session session;
    final FileOwner<Integer>.MigrationPort port;
    final EditorActor<Integer> editor;

    Fixture() throws Exception {
      this(Optional.empty());
    }

    Fixture(Optional<MigrationOptions> versioned) throws Exception {
      this(versioned, false);
    }

    Fixture(Optional<MigrationOptions> versioned, boolean text) throws Exception {
      long thread = nativeCall(() -> Thread.currentThread().threadId());
      context =
          new OwnerContext(
              ownerExecutor,
              worker,
              () -> assertEquals(thread, Thread.currentThread().threadId()),
              OwnerContext.Limits.STANDARD);
      var format = text ? new ExplicitText() : SchemaSourceFormat.envelope();
      store =
          text
              ? textStore(schema, format, encodes)
              : new JsonStore<>(
                  schema,
                  new OwnedFile(StorageBinding.relative(root, "settings.json"), 8192),
                  JsonStore.Format.NEW_ENVELOPE,
                  JSON,
                  DraftLimits.CONFIGURATION);
      source = VersionedSource.bind(store, history, format);
      access = nativeCall(() -> context.access(read::get, write::get));
      owner =
          nativeCall(
              () ->
                  new FileOwner<>(
                      context,
                      store,
                      8,
                      ApplicationEffects.OWNER_PUBLICATION,
                      new LiveApplication<>(
                          value -> effective.get() == value,
                          value -> {
                            applications.incrementAndGet();
                            effective.set(value);
                          })));
      session = nativeCall(() -> owner.open(access));
      port = nativeCall(() -> owner.migrationPort(source, access));
      if (versioned.isPresent())
        nativeCall(() -> owner.migrations(source, versioned.orElseThrow(), access));
      await(session.initialize());
      editor =
          nativeCall(
              () ->
                  new EditorActor<>(context, session, schema, JSON, DraftLimits.CONFIGURATION, 8));
      await(editor.load());
    }

    <T> T nativeCall(Callable<T> work) throws Exception {
      return ownerExecutor.submit(work).get(5, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
      try {
        nativeCall(
            () -> {
              context.close();
              return null;
            });
      } catch (Exception failure) {
        throw new AssertionError(failure);
      } finally {
        worker.shutdown();
        ownerExecutor.shutdown();
        try {
          assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
          assertTrue(ownerExecutor.awaitTermination(5, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new AssertionError(interrupted);
        }
      }
    }
  }

  @Test
  void disabledServiceClassifiesButDoesNotSelectOrExecuteEvolution() throws Exception {
    try (var h = new Fixture()) {
      var retained =
          new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed())
              .begin(UUID.randomUUID(), h.context.id(), historicalPreparation(h), () -> {});
      var disabled =
          new MigrationOptions(
              MigrationPolicy.DISABLED, MigrationLimits.standard(), RecoveryRetention.standard());
      var actions = h.nativeCall(() -> h.owner.migrations(h.source, disabled, h.access));
      var before = fileTree(root);
      var inspected =
          result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI)));
      assertEquals(SourceSchemaState.UPGRADE_AVAILABLE, inspected.state());
      assertFalse(actions.status().canPreview());
      assertFalse(actions.status().canRestore());
      var preview = result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.GUI)));
      assertTrue(preview.plan().isEmpty());
      var reconciled =
          result(
              h.nativeCall(
                  () ->
                      actions.reconcile(
                          OperationDescriptor.EntryPoint.GUI, retained.operationId())));
      assertEquals(SourceRelation.ORIGINAL, reconciled.relation());
      assertTrue(reconciled.resumePlan().isEmpty());
      var restore =
          await(
              h.nativeCall(
                      () ->
                          actions.restore(
                              OperationDescriptor.EntryPoint.GUI,
                              actions.status().recoveryPoints().getFirst().point(),
                              inspected))
                  .completion());
      assertEquals(OperationSnapshot.State.REFUSED, restore.state());
      assertEquals(before, fileTree(root));
      assertEquals(1, h.transforms.get());
      assertEquals(1, h.applications.get());
    }
  }

  @Test
  void retentionRefusalThroughTheActualServiceKeepsEveryExistingPointAndSource() throws Exception {
    try (var h = new Fixture()) {
      Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
      var options =
          new MigrationOptions(
              MigrationPolicy.REQUIRE_CONFIRMATION,
              MigrationLimits.standard(),
              new RecoveryRetention(1, 8L * 1024 * 1024));
      var actions = h.nativeCall(() -> h.owner.migrations(h.source, options, h.access));
      var first = result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.GUI)));
      result(
          h.nativeCall(
              () ->
                  actions.commit(OperationDescriptor.EntryPoint.GUI, first.plan().orElseThrow())));
      Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":8}");
      var before = fileTree(root);
      var second = result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.GUI)));
      var refused =
          await(
              h.nativeCall(
                      () ->
                          actions.commit(
                              OperationDescriptor.EntryPoint.GUI, second.plan().orElseThrow()))
                  .completion());
      assertEquals(OperationSnapshot.State.REFUSED, refused.state());
      assertTrue(
          refused.report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.capacity")));
      assertTrue(refused.result().isEmpty());
      assertEquals(before, fileTree(root));
      assertEquals(2, h.applications.get());
      assertEquals(1, actions.status().recoveryPoints().size());
    }
  }

  @Test
  void unreadableCurrentSourceDoesNotHideItsVerifiedRecoveryInventory() throws Exception {
    try (var h = new Fixture()) {
      var prepared = historicalPreparation(h);
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      UUID operation = UUID.randomUUID();
      journal.begin(operation, h.context.id(), prepared, () -> {});
      Files.delete(h.store.binding().path());
      Files.createDirectory(h.store.binding().path());
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var before = fileTree(root);
      var inspected =
          result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.COMMAND)));
      assertEquals(SourceSchemaState.UNAVAILABLE, inspected.state());
      assertEquals(1, actions.status().recoveryPoints().size());
      assertEquals(operation, actions.status().recoveryPoints().getFirst().point().operationId());
      assertTrue(actions.status().canReconcile());
      assertFalse(actions.status().canRestore());
      var reconciled =
          result(
              h.nativeCall(
                  () -> actions.reconcile(OperationDescriptor.EntryPoint.COMMAND, operation)));
      assertEquals(SourceRelation.UNAVAILABLE, reconciled.relation());
      assertTrue(reconciled.resumePlan().isEmpty());
      assertEquals(before, fileTree(root));
      assertTrue(Files.isDirectory(h.store.binding().path()));
      assertEquals(2, h.effective.get());
    }
  }

  @Test
  void versionedInitializationPreservesStartupStagedAndFutureDefaultsRoles() throws Exception {
    try (var h = new Fixture()) {
      long nativeThread = h.nativeCall(() -> Thread.currentThread().threadId());
      for (String kind :
          java.util.List.of("startup-selected", "startup-unknown", "staged", "defaults")) {
        var old =
            Schema.of(DocumentId.parse("test:" + kind), 1, ValueTypes.integer(0, 100), () -> 1);
        var current = Schema.of(old.id(), 2, ValueTypes.integer(0, 100), () -> 2);
        var transforms = new AtomicInteger();
        var history =
            SchemaHistory.current(current, DocumentId.parse("test:" + kind + "-history"), 1)
                .stepValues(
                    old,
                    current,
                    DocumentId.parse("test:" + kind + "-step"),
                    1,
                    value -> {
                      assertNotEquals(nativeThread, Thread.currentThread().threadId());
                      transforms.incrementAndGet();
                      return value + 1;
                    })
                .build();
        var store =
            new JsonStore<>(
                current,
                new OwnedFile(StorageBinding.relative(root, kind + ".json"), 8192),
                JsonStore.Format.NEW_ENVELOPE,
                JSON,
                DraftLimits.CONFIGURATION);
        Files.writeString(store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
        var source = VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
        var boot =
            kind.equals("startup-selected")
                ? Optional.of(
                    DraftTree.from(current.type(), 77, DraftLimits.CONFIGURATION)
                        .inspect(current, JSON)
                        .candidate()
                        .orElseThrow())
                : Optional.<design.inherent.reform.edit.Candidate<Integer>>empty();
        var owner =
            await(
                h.nativeCall(
                    () -> {
                      if (kind.startsWith("startup"))
                        return FileOwner.startup(h.context, store, 8, boot);
                      return CompletableFuture.completedStage(
                          kind.equals("defaults")
                              ? FileOwner.newWorldDefaults(
                                  h.context, store, 8, FileOwner.Initialization.DEFER_MISSING)
                              : FileOwner.stagedFile(
                                  h.context,
                                  store,
                                  8,
                                  FileOwner.Initialization.CREATE_DEFAULTS,
                                  ApplicationEffects.root(
                                      ApplicationEffects.Timing.GAME_RESTART,
                                      "Applied at the next process start.")));
                    }));
        var access = h.nativeCall(() -> h.context.access(() -> true, () -> true));
        var actions =
            h.nativeCall(() -> owner.migrations(source, MigrationOptions.automatic(), access));
        var session = h.nativeCall(() -> owner.open(access));
        var initialized = await(session.initialize());
        assertEquals(CommitReceipt.Persistence.SAVED, initialized.persistence(), kind);
        assertEquals(CommitReceipt.Application.STAGED, initialized.application(), kind);
        assertEquals(5, owner.savedObservation().value().orElseThrow(), kind);
        assertEquals(5, store.read().candidate().orElseThrow().value(), kind);
        assertEquals(1, transforms.get(), kind);
        assertEquals(
            SourceSchemaState.CURRENT, actions.status().source().orElseThrow().state(), kind);
        if (kind.equals("startup-selected"))
          assertEquals(77, owner.handle().view().value().orElseThrow());
        else if (kind.equals("startup-unknown"))
          assertTrue(owner.handle().view().value().isEmpty());
        else if (kind.equals("defaults"))
          assertEquals(5, owner.handle().view().value().orElseThrow());
        else assertThrows(IllegalStateException.class, owner::handle);
        assertEquals(
            kind.equals("defaults")
                ? CommitReceipt.RequirementKind.NEW_WORLD
                : CommitReceipt.RequirementKind.GAME_RESTART,
            initialized.requirements().getFirst().kind(),
            kind);
        assertEquals(2, h.effective.get());
        assertEquals(1, h.applications.get());
        session.close();
      }
    }
  }

  @Test
  void versionedDeferredDefaultsRemainUnsavedWithoutAnInventedActiveFallback() throws Exception {
    try (var h = new Fixture()) {
      var store =
          new JsonStore<>(
              h.schema,
              new OwnedFile(StorageBinding.relative(root, "missing-defaults.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              JSON,
              DraftLimits.CONFIGURATION);
      var source = VersionedSource.bind(store, h.history, SchemaSourceFormat.envelope());
      var owner =
          h.nativeCall(
              () ->
                  FileOwner.newWorldDefaults(
                      h.context, store, 8, FileOwner.Initialization.DEFER_MISSING));
      var access = h.nativeCall(() -> h.context.access(() -> true, () -> true));
      var actions =
          h.nativeCall(() -> owner.migrations(source, MigrationOptions.automatic(), access));
      var session = h.nativeCall(() -> owner.open(access));
      var initialized = await(session.initialize());
      assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, initialized.persistence());
      assertEquals(CommitReceipt.Application.STAGED, initialized.application());
      assertFalse(Files.exists(store.binding().path()));
      assertTrue(owner.savedObservation().value().isEmpty());
      assertTrue(owner.handle().view().value().isEmpty());
      assertEquals(SourceSchemaState.MISSING, actions.status().source().orElseThrow().state());
      assertEquals(
          2, initialized.observation().orElseThrow().document().candidate().orElseThrow().value());
      session.close();
    }
  }

  @Test
  void explicitTextEvolutionUsesTheOriginalEncoderWriterAndLiveOwner() throws Exception {
    try (var h = new Fixture(Optional.empty(), true)) {
      String historical = "version=1\nvalue=4\n";
      Files.writeString(h.store.binding().path(), historical);
      assertEquals(TextStore.State.UNAVAILABLE, h.store.read().state());
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var before = fileTree(root);
      int encodes = h.encodes.get();
      int effects = h.applications.get();
      var preview =
          result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.COMMAND)));
      assertEquals(SourceSchemaState.UPGRADE_AVAILABLE, preview.inspection().state());
      assertEquals(before, fileTree(root));
      assertEquals(encodes + 1, h.encodes.get());
      assertEquals(effects, h.applications.get());
      var saved =
          result(
              h.nativeCall(
                  () ->
                      actions.commit(
                          OperationDescriptor.EntryPoint.COMMAND, preview.plan().orElseThrow())));
      assertEquals(OwnedFile.Persistence.SAVED, saved.persistence());
      assertEquals(MigrationPhase.SETTLED, saved.phase());
      assertEquals("version=2\nvalue=5\n", Files.readString(h.store.binding().path()));
      assertEquals(encodes + 1, h.encodes.get());
      assertEquals(1, h.transforms.get());
      assertEquals(effects + 1, h.applications.get());
      assertEquals(5, h.effective.get());
      var retained =
          new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed())
              .read(saved.operationId());
      assertEquals(historical, retained.originalText());
      assertEquals("version=2\nvalue=5\n", retained.targetText());
      assertEquals(SourceSchemaState.CURRENT, actions.status().source().orElseThrow().state());
    }
  }

  @Test
  void failedRecoveryPreparationReturnsItsOperationAndPreservesSourceWithoutPublication()
      throws Exception {
    try (var h = new Fixture()) {
      String original = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), original);
      var limits = new MigrationLimits(32, 31, 128, 64, 128, 8);
      var actions =
          h.nativeCall(
              () ->
                  h.owner.migrations(
                      h.source,
                      new MigrationOptions(
                          MigrationPolicy.REQUIRE_CONFIRMATION,
                          limits,
                          RecoveryRetention.standard()),
                      h.access));
      var preview =
          result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.COMMAND)));
      int effects = h.applications.get();
      var receipt =
          result(
              h.nativeCall(
                  () ->
                      actions.commit(
                          OperationDescriptor.EntryPoint.COMMAND, preview.plan().orElseThrow())));
      assertEquals(OwnedFile.Persistence.REFUSED, receipt.persistence());
      assertFalse(receipt.recoveryCreated());
      assertTrue(receipt.recoveryPoint().isEmpty());
      assertTrue(receipt.originalReceipt().isEmpty());
      assertEquals(MigrationPhase.HELD, receipt.phase());
      assertTrue(
          receipt.report().issues().stream().anyMatch(i -> i.code().equals("migration.capacity")));
      assertEquals(
          receipt.operationId(), actions.status().lastReceipt().orElseThrow().operationId());
      assertTrue(actions.status().activeOperation().isEmpty());
      assertFalse(actions.status().canReconcile());
      assertEquals(original, Files.readString(h.store.binding().path()));
      assertEquals(effects, h.applications.get());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  @Test
  void dirtyOriginalEditorBlocksEvolutionAndAnAdmittedTurnBlocksNewEdits() throws Exception {
    try (var h = new Fixture()) {
      var original = Files.readString(h.store.binding().path());
      await(h.editor.setRaw(FieldPath.ROOT, "7"));
      assertTrue(h.editor.view().dirty());
      var refusal = h.nativeCall(() -> assertThrows(PolicyRefusal.class, h.port::claim));
      assertEquals("migration.dirty_editors", refusal.report().issues().getFirst().code());
      assertEquals(original, Files.readString(h.store.binding().path()));
      await(h.editor.revert());
      var turn = h.nativeCall(h.port::claim);
      try {
        var failed =
            assertThrows(
                ExecutionException.class, () -> await(h.editor.setRaw(FieldPath.ROOT, "8")));
        assertInstanceOf(PolicyRefusal.class, failed.getCause());
        assertFalse(h.editor.view().dirty());
      } finally {
        turn.close();
      }
      await(h.editor.setRaw(FieldPath.ROOT, "8"));
      assertTrue(h.editor.view().dirty());
      assertEquals(original, Files.readString(h.store.binding().path()));
    }
  }

  @Test
  void queuedAndClosedButUndrainedEditorWorkRemainBusyUntilTheActualWorkerReturns()
      throws Exception {
    try (var h = new Fixture()) {
      var entered = new CountDownLatch(2);
      var release = new CountDownLatch(1);
      for (int i = 0; i < 2; i++)
        h.worker.submit(
            () -> {
              entered.countDown();
              waitFor(release);
            });
      waitFor(entered);
      var edit = h.editor.setRaw(FieldPath.ROOT, "9");
      try {
        assertFalse(h.editor.view().dirty());
        h.nativeCall(() -> assertThrows(PolicyRefusal.class, h.port::claim));
        h.editor.close();
        h.nativeCall(() -> assertThrows(PolicyRefusal.class, h.port::claim));
      } finally {
        release.countDown();
      }
      assertThrows(ExecutionException.class, () -> await(edit));
      h.nativeCall(h.port::claim).close();
    }
  }

  @Test
  void migrationAndOrdinaryReadsUseTheSameOriginalLaneAndRetirementClosesOldCallbacks()
      throws Exception {
    try (var h = new Fixture()) {
      var gate = new CompletableFuture<Void>();
      var active = h.port.serialized(() -> gate.minimalCompletionStage());
      var observed = h.session.read();
      assertFalse(observed.toCompletableFuture().isDone());
      gate.complete(null);
      await(active);
      await(observed);
      var turn = h.nativeCall(h.port::claim);
      try {
        h.nativeCall(
            () -> {
              h.port.invalidateEditors();
              return null;
            });
      } finally {
        turn.close();
      }
      assertFalse(h.session.isOpen());
      assertThrows(ExecutionException.class, () -> await(h.editor.setRaw(FieldPath.ROOT, "11")));
      assertEquals("live-settings", h.port.role());
    }
  }

  @Test
  void unknownEnteredExternalApplicationIsNotRepeatedButActualReadbackCanConfirmIt()
      throws Exception {
    try (var h = new Fixture()) {
      var original = h.store.read();
      var draft = DraftTree.from(h.schema.type(), 12, DraftLimits.CONFIGURATION);
      var candidate = draft.inspect(h.schema, JSON).candidate().orElseThrow();
      var persisted = h.store.write(original, candidate);
      assertEquals(OwnedFile.Persistence.SAVED, persisted.persistence().state());
      var saved = persisted.observation().orElseThrow();
      var expected = h.nativeCall(h.port::revision);
      int applications = h.applications.get();
      var unavailable =
          await(
              h.nativeCall(
                  () -> h.port.publish(saved, persisted.persistence().state(), expected, true)));
      assertEquals(CommitReceipt.Persistence.SAVED, unavailable.persistence());
      assertEquals(CommitReceipt.Application.UNAVAILABLE, unavailable.application());
      assertEquals(applications, h.applications.get());
      h.effective.set(12);
      var confirmed =
          await(
              h.nativeCall(
                  () -> h.port.publish(saved, persisted.persistence().state(), expected, true)));
      assertEquals(CommitReceipt.Application.APPLIED, confirmed.application());
      assertEquals(applications, h.applications.get());
      assertEquals(12, h.owner.handle().view().value().orElseThrow());
    }
  }

  @Test
  void readAccessAndAPlanDoNotGrantWriteOrRetargetTheOriginalBinding() throws Exception {
    try (var h = new Fixture()) {
      assertSame(h.port, h.nativeCall(() -> h.owner.migrationPort(h.source, h.access)));
      var other = VersionedSource.bind(h.store, h.history, SchemaSourceFormat.envelope());
      h.nativeCall(
          () -> assertThrows(PolicyRefusal.class, () -> h.owner.migrationPort(other, h.access)));
      h.write.set(false);
      h.nativeCall(() -> assertThrows(PolicyRefusal.class, h.port::claim));
      h.port.current(); // worker lifetime is not WRITE authority
      assertTrue(h.editor.view().snapshot().isPresent());
      assertEquals(0, FileOwner.MigrationPort.class.getConstructors().length);
    }
  }

  @Test
  void
      borrowedPresentationUsesTheOriginalDirtySessionWithoutRequiringItsOwnerThreadForRegistration()
          throws Exception {
    try (var h = new Fixture()) {
      var presentationOwner = Executors.newSingleThreadExecutor();
      try {
        long thread =
            presentationOwner
                .submit(() -> Thread.currentThread().threadId())
                .get(5, TimeUnit.SECONDS);
        var presentation =
            new OwnerContext(
                presentationOwner,
                h.worker,
                () -> assertEquals(thread, Thread.currentThread().threadId()),
                OwnerContext.Limits.STANDARD);
        var session = h.nativeCall(() -> h.owner.open(h.access));
        var actor =
            presentationOwner
                .submit(
                    () ->
                        EditorActor.presenting(
                            presentation, session, h.schema, JSON, DraftLimits.CONFIGURATION, 8))
                .get(5, TimeUnit.SECONDS);
        try {
          await(actor.load());
          await(actor.setRaw(FieldPath.ROOT, "17"));
          assertTrue(actor.view().dirty());
          h.nativeCall(() -> assertThrows(PolicyRefusal.class, h.port::claim));
          assertFalse(h.editor.view().dirty());
        } finally {
          presentationOwner
              .submit(
                  () -> {
                    presentation.close();
                    return null;
                  })
              .get(5, TimeUnit.SECONDS);
        }
        h.nativeCall(h.port::claim).close();
        assertTrue(h.session.isOpen());
      } finally {
        presentationOwner.shutdown();
        assertTrue(presentationOwner.awaitTermination(5, TimeUnit.SECONDS));
      }
    }
  }

  private static <R> R result(OperationHandle<R> handle) throws Exception {
    var completed = await(handle.completion());
    assertEquals(
        OperationSnapshot.State.COMPLETED, completed.state(), completed.report().toString());
    return completed.result().orElseThrow();
  }

  @Test
  void actualServicePreviewsWithoutEffectsThenCommitsOnceThroughTheOriginalOwner()
      throws Exception {
    try (var h = new Fixture()) {
      String historical = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), historical);
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      assertSame(
          actions,
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access)));
      var inspected =
          result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.INTERNAL)));
      assertEquals(SourceSchemaState.UPGRADE_AVAILABLE, inspected.state());
      assertEquals(historical, Files.readString(h.store.binding().path()));
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
      var preview = result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.GUI)));
      assertEquals(5, preview.candidate().orElseThrow().value());
      assertEquals(1, h.transforms.get());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
      assertEquals(1, h.applications.get());
      var plan = preview.plan().orElseThrow();
      var receipt =
          result(h.nativeCall(() -> actions.commit(OperationDescriptor.EntryPoint.GUI, plan)));
      assertEquals(MigrationPhase.SETTLED, receipt.phase());
      assertEquals(OwnedFile.Persistence.SAVED, receipt.persistence());
      assertEquals(
          CommitReceipt.Application.APPLIED, receipt.originalReceipt().orElseThrow().application());
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
      assertEquals(2, h.applications.get());
      assertEquals(1, h.transforms.get());
      assertFalse(h.session.isOpen());
      var duplicate =
          await(
              h.nativeCall(() -> actions.commit(OperationDescriptor.EntryPoint.GUI, plan))
                  .completion());
      assertEquals(OperationSnapshot.State.REFUSED, duplicate.state());
      assertEquals(1, h.transforms.get());
      assertEquals(SourceSchemaState.CURRENT, actions.status().source().orElseThrow().state());
      assertEquals(1, actions.status().recoveryPoints().size());
      assertEquals(0, MigrationInspection.class.getConstructors().length);
      assertEquals(0, MigrationPlan.class.getConstructors().length);
      assertEquals(0, MigrationResumePlan.class.getConstructors().length);
    }
  }

  @Test
  void sourceConflictAndRevokedWriteRefuseBeforeAnyRecoveryOrSourceEffects() throws Exception {
    try (var h = new Fixture()) {
      Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var preview =
          result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.COMMAND)));
      h.write.set(false);
      h.nativeCall(
          () ->
              assertThrows(
                  PolicyRefusal.class,
                  () ->
                      actions.commit(
                          OperationDescriptor.EntryPoint.INTERNAL, preview.plan().orElseThrow())));
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
      h.write.set(true);
      String external = "{\"schemaVersion\":2,\"values\":91}";
      Files.writeString(h.store.binding().path(), external);
      var refused =
          await(
              h.nativeCall(
                      () ->
                          actions.commit(
                              OperationDescriptor.EntryPoint.COMMAND, preview.plan().orElseThrow()))
                  .completion());
      assertEquals(OperationSnapshot.State.REFUSED, refused.state());
      assertEquals(external, Files.readString(h.store.binding().path()));
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
      assertEquals(1, h.applications.get());
    }
  }

  @Test
  void actualRestoreCanRecoverMalformedButAdmissibleCurrentTextWithoutAParallelEditor()
      throws Exception {
    try (var h = new Fixture()) {
      String historical = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), historical);
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var preview = result(h.nativeCall(() -> actions.preview(OperationDescriptor.EntryPoint.GUI)));
      var upgraded =
          result(
              h.nativeCall(
                  () ->
                      actions.commit(
                          OperationDescriptor.EntryPoint.GUI, preview.plan().orElseThrow())));
      String malformed = "{readable malformed source";
      Files.writeString(h.store.binding().path(), malformed);
      var current = result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI)));
      assertEquals(SourceSchemaState.INVALID, current.state());
      assertTrue(actions.status().canRestore());
      var restored =
          result(
              h.nativeCall(
                  () ->
                      actions.restore(
                          OperationDescriptor.EntryPoint.GUI,
                          upgraded.recoveryPoint().orElseThrow(),
                          current)));
      assertEquals(OwnedFile.Persistence.SAVED, restored.persistence());
      assertEquals(MigrationKind.RESTORE, restored.kind());
      assertEquals(MigrationPhase.SETTLED, restored.phase());
      assertEquals(
          CommitReceipt.Application.REFUSED,
          restored.originalReceipt().orElseThrow().application());
      assertEquals(historical, Files.readString(h.store.binding().path()));
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
      assertEquals(2, h.applications.get());
      assertEquals(1, h.transforms.get());
      assertEquals(
          SourceSchemaState.UPGRADE_AVAILABLE,
          result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI))).state());
      var points = actions.status().recoveryPoints();
      assertEquals(2, points.size());
      assertTrue(points.stream().allMatch(RecoveryPointSummary::settled));
    }
  }

  @Test
  void versionedMissingSourceUsesTheOriginalInitializerAndCachesTheActualCreatedVersion()
      throws Exception {
    try (var h = new Fixture(Optional.of(MigrationOptions.automatic()))) {
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.automatic(), h.access));
      assertEquals(2, h.owner.handle().view().value().orElseThrow());
      assertEquals(1, h.applications.get());
      assertEquals(0, h.transforms.get());
      assertEquals(SourceSchemaState.CURRENT, actions.status().source().orElseThrow().state());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
      assertEquals(0, FileOwner.InitializationTurn.class.getConstructors().length);
    }
  }

  @Test
  void reviewedInitializationRetainsOldBytesAndAutomaticInitializationUsesActualOwnerAuthority()
      throws Exception {
    try (var h = new Fixture()) {
      String historical = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), historical);
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var denied = await(h.session.initialize());
      assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, denied.persistence());
      assertTrue(
          denied.persistenceReport().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.requires_confirmation")));
      assertEquals(historical, Files.readString(h.store.binding().path()));
      assertEquals(0, h.transforms.get());
      assertEquals(
          SourceSchemaState.UPGRADE_AVAILABLE, actions.status().source().orElseThrow().state());
      assertEquals(2, h.owner.handle().view().value().orElseThrow());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  @Test
  void automaticUpgradeDoesNotUndoAnExplicitRestoreAcrossFreshOwnerInitialization()
      throws Exception {
    String historical = "{\"schemaVersion\":1,\"values\":4}";
    try (var h = new Fixture()) {
      Files.writeString(h.store.binding().path(), historical);
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.automatic(), h.access));
      var initialization = await(h.session.initialize());
      assertEquals(CommitReceipt.Persistence.SAVED, initialization.persistence());
      assertEquals(CommitReceipt.Application.APPLIED, initialization.application());
      assertEquals(1, h.transforms.get());
      var upgraded = actions.status().lastReceipt().orElseThrow();
      var current = result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI)));
      result(
          h.nativeCall(
              () ->
                  actions.restore(
                      OperationDescriptor.EntryPoint.GUI,
                      upgraded.recoveryPoint().orElseThrow(),
                      current)));
      assertEquals(historical, Files.readString(h.store.binding().path()));
    }
    try (var fresh = new Fixture(Optional.of(MigrationOptions.automatic()))) {
      var actions =
          fresh.nativeCall(
              () ->
                  fresh.owner.migrations(fresh.source, MigrationOptions.automatic(), fresh.access));
      assertEquals(historical, Files.readString(fresh.store.binding().path()));
      assertEquals(0, fresh.transforms.get());
      assertEquals(0, fresh.applications.get());
      assertEquals(
          SourceSchemaState.UPGRADE_AVAILABLE, actions.status().source().orElseThrow().state());
      assertTrue(
          actions.status().report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.restore_hold")));
      assertTrue(fresh.editor.view().snapshot().isEmpty());
    }
  }

  @Test
  void unrelatedReadOnlyActorCannotBorrowAutomaticInitializerWriteAuthority() throws Exception {
    try (var h = new Fixture()) {
      String historical = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), historical);
      h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.automatic(), h.access));
      var readonly = h.nativeCall(() -> h.context.access(() -> true, () -> false));
      var reader = h.nativeCall(() -> h.owner.open(readonly));
      var refused = await(reader.initialize());
      assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, refused.persistence());
      assertEquals(historical, Files.readString(h.store.binding().path()));
      assertEquals(0, h.transforms.get());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  private static VersionedSource.Prepared<Integer> historicalPreparation(Fixture h)
      throws Exception {
    Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
    var selected = h.source.select(Files.readString(h.store.binding().path()));
    var historical =
        DraftTree.fromParsed(
            h.old.type(), selected.parsed(), selected.values(), DraftLimits.CONFIGURATION);
    var candidate = h.history.upgrade(1, historical, JSON, DraftLimits.CONFIGURATION, () -> {});
    return h.source.prepare(h.store.read(), candidate);
  }

  @Test
  void ordinarySaveCannotReplaceAFileWhosePreviousMigrationIsUnresolved() throws Exception {
    try (var h = new Fixture()) {
      var prepared = historicalPreparation(h);
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      var entry = journal.begin(java.util.UUID.randomUUID(), h.context.id(), prepared, () -> {});
      journal.append(
          entry,
          h.context.id(),
          MigrationPhase.WRITE_ENTERED,
          Optional.empty(),
          Optional.empty(),
          () -> {});
      assertEquals(
          OwnedFile.Persistence.SAVED, h.source.write(prepared, () -> {}).persistence().state());
      h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var session = h.nativeCall(() -> h.owner.open(h.access));
      var observation = await(session.read());
      var draft = DraftTree.from(h.schema.type(), 6, DraftLimits.CONFIGURATION);
      try {
        var ordinary = await(session.prepare(observation, draft));
        var receipt = await(session.commit(ordinary));
        assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, receipt.persistence());
        assertTrue(
            receipt.persistenceReport().issues().stream()
                .anyMatch(issue -> issue.code().equals("migration.recovery_pending")));
      } catch (ExecutionException refused) {
        var policy = assertInstanceOf(PolicyRefusal.class, refused.getCause());
        assertTrue(
            policy.report().issues().stream()
                .anyMatch(issue -> issue.code().equals("migration.recovery_pending")));
      }
      assertEquals(prepared.targetText(), Files.readString(h.store.binding().path()));
      assertEquals(1, h.applications.get());
    }
  }

  @Test
  void ordinaryPreparationCannotSilentlyReplaceAHistoricalSourceWithACurrentDraft()
      throws Exception {
    try (var h = new Fixture()) {
      String historical = "{\"schemaVersion\":1,\"values\":4}";
      Files.writeString(h.store.binding().path(), historical);
      h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var observation = await(h.session.read());
      var draft = DraftTree.from(h.schema.type(), 6, DraftLimits.CONFIGURATION);
      var failed =
          assertThrows(
              ExecutionException.class, () -> await(h.session.prepare(observation, draft)));
      assertInstanceOf(PolicyRefusal.class, failed.getCause());
      assertEquals(historical, Files.readString(h.store.binding().path()));
      assertEquals(0, h.transforms.get());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  @Test
  void explicitCurrentSchemaRepairStillUsesTheOriginalOrdinaryWriter() throws Exception {
    try (var h = new Fixture()) {
      Files.writeString(
          h.store.binding().path(), "{\"schemaVersion\":2,\"values\":\"wrong integer\"}");
      h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var observation = await(h.session.read());
      var prepared =
          await(
              h.session.prepare(
                  observation, DraftTree.from(h.schema.type(), 6, DraftLimits.CONFIGURATION)));
      var receipt = await(h.session.commit(prepared));
      assertEquals(CommitReceipt.Persistence.SAVED, receipt.persistence());
      assertEquals(CommitReceipt.Application.APPLIED, receipt.application());
      assertEquals(6, h.owner.handle().view().value().orElseThrow());
      assertEquals(0, h.transforms.get());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  @Test
  void deferredDefaultsCannotPublishValuesWhenRecoveryMaterialIsIncomplete() throws Exception {
    // Synchronous core fixture; this does not claim native thread or world behavior.
    var context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    try {
      var old =
          Schema.of(
              DocumentId.parse("test:deferred-defaults"), 1, ValueTypes.integer(0, 100), () -> 1);
      var current = Schema.of(old.id(), 2, ValueTypes.integer(0, 100), () -> 2);
      var history =
          SchemaHistory.current(current, DocumentId.parse("test:defaults-history"), 1)
              .stepValues(
                  old, current, DocumentId.parse("test:defaults-step"), 1, value -> value + 1)
              .build();
      var store =
          new JsonStore<>(
              current,
              new OwnedFile(StorageBinding.relative(root, "defaults.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              JSON,
              DraftLimits.CONFIGURATION);
      var source = VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
      Files.writeString(store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
      var parsed = source.select(Files.readString(store.binding().path()));
      var candidate =
          history.upgrade(
              1,
              DraftTree.fromParsed(
                  old.type(), parsed.parsed(), parsed.values(), DraftLimits.CONFIGURATION),
              JSON,
              DraftLimits.CONFIGURATION,
              () -> {});
      var prepared = source.prepare(store.read(), candidate);
      var journal = new RecoveryJournal<>(source, "world-defaults", MigrationOptions.reviewed());
      var entry = journal.begin(java.util.UUID.randomUUID(), context.id(), prepared, () -> {});
      assertEquals(
          OwnedFile.Persistence.SAVED, source.write(prepared, () -> {}).persistence().state());
      try (var paths = Files.walk(root.resolve(".reform-recovery"), 3)) {
        var intent =
            paths
                .filter(
                    path ->
                        path.getFileName().toString().equals("intent.json")
                            && path.getParent()
                                .getFileName()
                                .toString()
                                .equals(entry.operationId().toString()))
                .findFirst()
                .orElseThrow();
        Files.delete(intent);
      }
      var owner =
          FileOwner.newWorldDefaults(context, store, 8, FileOwner.Initialization.DEFER_MISSING);
      var access = context.access(() -> true, () -> true);
      owner.migrations(source, MigrationOptions.reviewed(), access);
      var receipt = await(owner.open(access).initialize());
      assertEquals(SettingsHandle.Availability.UNINITIALIZED, owner.handle().view().availability());
      assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, receipt.persistence());
      assertEquals(CommitReceipt.Application.NOT_ATTEMPTED, receipt.application());
      assertFalse(receipt.persistenceReport().valid());
      assertEquals(prepared.targetText(), Files.readString(store.binding().path()));
    } finally {
      context.close();
    }
  }

  @Test
  void restoringCurrentSchemaBytesDoesNotBlockOrdinaryCurrentVersionInitialization()
      throws Exception {
    try (var h = new Fixture()) {
      Files.writeString(h.store.binding().path(), "{\"schemaVersion\":1,\"values\":4}");
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.automatic(), h.access));
      await(h.session.initialize());
      var upgrade = actions.status().lastReceipt().orElseThrow();
      var current = result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI)));
      var historical =
          result(
              h.nativeCall(
                  () ->
                      actions.restore(
                          OperationDescriptor.EntryPoint.GUI,
                          upgrade.recoveryPoint().orElseThrow(),
                          current)));
      var old = result(h.nativeCall(() -> actions.inspect(OperationDescriptor.EntryPoint.GUI)));
      var restoredCurrent =
          result(
              h.nativeCall(
                  () ->
                      actions.restore(
                          OperationDescriptor.EntryPoint.GUI,
                          historical.recoveryPoint().orElseThrow(),
                          old)));
      assertEquals(MigrationPhase.SETTLED, restoredCurrent.phase());
      assertEquals(SourceSchemaState.CURRENT, actions.status().source().orElseThrow().state());
      var freshSession = h.nativeCall(() -> h.owner.open(h.access));
      var initialized = await(freshSession.initialize());
      assertEquals(CommitReceipt.Persistence.UNCHANGED, initialized.persistence());
      assertEquals(CommitReceipt.Application.APPLIED, initialized.application());
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
      assertEquals(1, h.transforms.get());
      assertEquals(2, h.applications.get());
    }
  }

  private static String fileIdentity(Path path) throws Exception {
    var attributes = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class);
    var digest =
        java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
    return java.util.HexFormat.of().formatHex(digest)
        + ":"
        + attributes.fileKey()
        + ":"
        + attributes.lastModifiedTime()
        + ":"
        + attributes.size();
  }

  private static java.util.Map<String, String> fileTree(Path root) throws Exception {
    var result = new java.util.TreeMap<String, String>();
    try (var paths = Files.walk(root, 4)) {
      for (var path : paths.filter(Files::isRegularFile).toList())
        result.put(root.relativize(path).toString(), fileIdentity(path));
    }
    return java.util.Map.copyOf(result);
  }

  @Test
  void retainedOriginalResumeAndOriginalApplicationOnlyRecoveryDoNotRepeatPersistenceOrTransforms()
      throws Exception {
    try (var h = new Fixture()) {
      // Controlled retained boundary, not a claim that this test killed a JVM.
      var prepared = historicalPreparation(h);
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      var retained = journal.begin(java.util.UUID.randomUUID(), h.context.id(), prepared, () -> {});
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var before = fileTree(root);
      var inspection =
          result(
              h.nativeCall(
                  () ->
                      actions.reconcile(
                          OperationDescriptor.EntryPoint.GUI, retained.operationId())));
      assertEquals(SourceRelation.ORIGINAL, inspection.relation());
      assertEquals(before, fileTree(root));
      assertEquals(1, h.transforms.get());
      var resumed =
          result(
              h.nativeCall(
                  () ->
                      actions.resume(
                          OperationDescriptor.EntryPoint.GUI,
                          inspection.resumePlan().orElseThrow())));
      assertEquals(retained.operationId(), resumed.operationId());
      assertEquals(OwnedFile.Persistence.SAVED, resumed.persistence());
      assertEquals(MigrationPhase.HELD, resumed.phase());
      assertEquals(
          CommitReceipt.Application.UNAVAILABLE,
          resumed.originalReceipt().orElseThrow().application());
      assertEquals(1, h.applications.get());
      assertEquals(1, h.transforms.get());
      assertEquals(prepared.targetText(), Files.readString(h.store.binding().path()));
      var currentIdentity = fileIdentity(h.store.binding().path());
      var session = h.nativeCall(() -> h.owner.open(h.access));
      var blockedEditing = await(session.readForEditing());
      assertTrue(blockedEditing.document().draft().isEmpty());
      assertTrue(
          blockedEditing.document().report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.recovery_pending")));
      var actual = await(session.read());
      var beforeApplication = fileTree(root);
      var application = await(session.applySaved(actual));
      assertEquals(CommitReceipt.Persistence.NOT_ATTEMPTED, application.persistence());
      assertEquals(CommitReceipt.Application.APPLIED, application.application());
      assertEquals(2, h.applications.get());
      assertEquals(beforeApplication, fileTree(root));
      var reconcileBefore = fileTree(root);
      var reconciled =
          result(
              h.nativeCall(
                  () ->
                      actions.reconcile(
                          OperationDescriptor.EntryPoint.COMMAND, retained.operationId())));
      assertEquals(SourceRelation.TARGET, reconciled.relation());
      assertEquals(reconcileBefore, fileTree(root));
      var settled =
          result(
              h.nativeCall(
                  () ->
                      actions.resume(
                          OperationDescriptor.EntryPoint.COMMAND,
                          reconciled.resumePlan().orElseThrow())));
      assertEquals(MigrationPhase.SETTLED, settled.phase());
      assertEquals(retained.operationId(), settled.operationId());
      assertEquals(OwnedFile.Persistence.SAVED, settled.persistence());
      assertEquals(
          CommitReceipt.Application.APPLIED, settled.originalReceipt().orElseThrow().application());
      assertEquals(currentIdentity, fileIdentity(h.store.binding().path()));
      assertEquals(2, h.applications.get());
      assertEquals(1, h.transforms.get());
      assertTrue(actions.status().activeOperation().isEmpty());
    }
  }

  @Test
  void targetReadbackAfterUnacknowledgedWriteSkipsReplacementAndVerifiesActualApplication()
      throws Exception {
    try (var h = new Fixture()) {
      var prepared = historicalPreparation(h);
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      var retained = journal.begin(java.util.UUID.randomUUID(), h.context.id(), prepared, () -> {});
      retained =
          journal.append(
              retained,
              h.context.id(),
              MigrationPhase.WRITE_ENTERED,
              Optional.empty(),
              Optional.empty(),
              () -> {});
      h.source.write(prepared, () -> {});
      h.effective.set(5); // independent native readback fixture; cached owner value is still2
      var operation = retained.operationId();
      var identity = fileIdentity(h.store.binding().path());
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      var reconciled =
          result(
              h.nativeCall(
                  () -> actions.reconcile(OperationDescriptor.EntryPoint.INTERNAL, operation)));
      assertEquals(SourceRelation.TARGET, reconciled.relation());
      var resumed =
          result(
              h.nativeCall(
                  () ->
                      actions.resume(
                          OperationDescriptor.EntryPoint.INTERNAL,
                          reconciled.resumePlan().orElseThrow())));
      assertEquals(operation, resumed.operationId());
      assertEquals(MigrationPhase.SETTLED, resumed.phase());
      assertEquals(OwnedFile.Persistence.SAVED, resumed.persistence());
      assertEquals(
          CommitReceipt.Application.APPLIED, resumed.originalReceipt().orElseThrow().application());
      assertEquals(identity, fileIdentity(h.store.binding().path()));
      assertEquals(1, h.applications.get());
      assertEquals(1, h.transforms.get());
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
    }
  }

  @Test
  void conflictingOrMissingSourceReconciliationIsReadOnlyAndHasAnActionableConflict()
      throws Exception {
    try (var h = new Fixture()) {
      var prepared = historicalPreparation(h);
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      var retained = journal.begin(java.util.UUID.randomUUID(), h.context.id(), prepared, () -> {});
      var actions =
          h.nativeCall(() -> h.owner.migrations(h.source, MigrationOptions.reviewed(), h.access));
      Files.writeString(h.store.binding().path(), "{\"schemaVersion\":2,\"values\":99}");
      var before = fileTree(root);
      var other =
          result(
              h.nativeCall(
                  () ->
                      actions.reconcile(
                          OperationDescriptor.EntryPoint.GUI, retained.operationId())));
      assertEquals(SourceRelation.OTHER, other.relation());
      assertTrue(other.resumePlan().isEmpty());
      assertTrue(
          other.report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.source_conflict")));
      assertEquals(before, fileTree(root));
      Files.delete(h.store.binding().path());
      var missingBefore = fileTree(root);
      var missing =
          result(
              h.nativeCall(
                  () ->
                      actions.reconcile(
                          OperationDescriptor.EntryPoint.GUI, retained.operationId())));
      assertEquals(SourceRelation.MISSING, missing.relation());
      assertTrue(missing.resumePlan().isEmpty());
      assertTrue(
          missing.report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.source_conflict")));
      assertEquals(missingBefore, fileTree(root));
      assertEquals(1, h.transforms.get());
      assertEquals(1, h.applications.get());
    }
  }
}
