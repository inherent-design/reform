package design.inherent.reform.minecraft.command;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.migration.*;
import design.inherent.reform.operation.OperationSnapshot;
import design.inherent.reform.owner.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Actual Brigadier, source owner, and file operations; no native game/client setup claim. */
class MigrationCommandsTest {
  @TempDir Path root;
  private static final String ORIGINAL = "{\"schemaVersion\":1,\"values\":4}";

  private final class Fixture implements AutoCloseable {
    final ExecutorService executor = Executors.newSingleThreadExecutor();
    final ExecutorService worker = Executors.newFixedThreadPool(2);
    final AtomicBoolean write = new AtomicBoolean(true), read = new AtomicBoolean(true);
    final AtomicInteger transforms = new AtomicInteger();
    final OwnerContext context;
    final FileOwner<Integer> owner;
    final MigrationActions<Integer> actions;
    final VersionedSource<Integer> source;
    final BlockingQueue<SettingsCommands.Reply> replies = new LinkedBlockingQueue<>();
    final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
    final Object actor = new Object();

    Fixture() throws Exception {
      Files.writeString(root.resolve("settings.json"), ORIGINAL);
      long thread = executor.submit(() -> Thread.currentThread().threadId()).get();
      context =
          new OwnerContext(
              executor,
              worker,
              () -> assertEquals(thread, Thread.currentThread().threadId()),
              OwnerContext.Limits.STANDARD);
      var old =
          Schema.of(DocumentId.parse("test:commands"), 1, ValueTypes.integer(0, 100), () -> 1);
      var schema = Schema.of(old.id(), 2, ValueTypes.integer(0, 100), () -> 2);
      var history =
          SchemaHistory.current(schema, DocumentId.parse("test:history"), 1)
              .stepValues(
                  old,
                  schema,
                  DocumentId.parse("test:upgrade"),
                  1,
                  value -> {
                    transforms.incrementAndGet();
                    return value + 1;
                  })
              .build();
      var store =
          new JsonStore<>(
              schema,
              new OwnedFile(StorageBinding.relative(root, "settings.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              new JsonLimits(8192, 32, 1024, 1024, 64, 4096),
              DraftLimits.CONFIGURATION);
      source = VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
      var access = executor.submit(() -> context.access(read::get, write::get)).get();
      owner = executor.submit(() -> new FileOwner<>(context, store, 8)).get();
      actions =
          executor
              .submit(() -> owner.migrations(source, MigrationOptions.reviewed(), access))
              .get();
      var target = new MigrationCommands.Target<>(schema.id(), context, access, actions);
      var binding =
          new MigrationCommands.Binding<Object, Integer>() {
            public Optional<MigrationCommands.Target<Integer>> existing(Object source) {
              return source == actor ? Optional.of(target) : Optional.empty();
            }

            public boolean available(Object source) {
              return source == actor && context.isOpen();
            }

            public void requireInvocation(Object source) {
              if (source != actor)
                throw new PolicyRefusal("owner.permission", "Current native actor required.");
            }

            public void reply(Object source, SettingsCommands.Reply reply) {
              assertSame(actor, source);
              replies.add(reply);
            }
          };
      dispatcher.register(
          LiteralArgumentBuilder.<Object>literal("settings")
              .then(MigrationCommands.branch(binding)));
    }

    int run(String command) throws Exception {
      return executor
          .submit(() -> dispatcher.execute("settings migration " + command, actor))
          .get(5, TimeUnit.SECONDS);
    }

    SettingsCommands.Reply terminal() throws Exception {
      for (int i = 0; i < 4; i++) {
        var value = replies.poll(5, TimeUnit.SECONDS);
        assertNotNull(value, "No terminal command response");
        if (value.kind() != SettingsCommands.Kind.QUEUED) return value;
      }
      throw new AssertionError("Repeated queued response");
    }

    UUID preview() throws Exception {
      assertEquals(1, run("preview"));
      var reply = terminal();
      assertTrue(
          reply.operation().orElseThrow().result().orElseThrow() instanceof MigrationPreview<?>);
      return reply.operationId().orElseThrow();
    }

    @Override
    public void close() {
      try {
        executor.submit(context::close).get(5, TimeUnit.SECONDS);
      } catch (Exception failed) {
        throw new AssertionError(failed);
      } finally {
        worker.shutdown();
        executor.shutdown();
        try {
          assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
          assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
          Thread.currentThread().interrupt();
          throw new AssertionError(interrupted);
        }
      }
    }
  }

  private Map<String, String> files() throws Exception {
    var result = new TreeMap<String, String>();
    try (var paths = Files.walk(root)) {
      for (var path : paths.filter(Files::isRegularFile).toList())
        result.put(
            root.relativize(path).toString(),
            Base64.getEncoder().encodeToString(Files.readAllBytes(path)));
    }
    return result;
  }

  @Test
  void readOperationsHaveNoEffectsAndOnlyTheLatestReviewedPlanCanCommit() throws Exception {
    try (var h = new Fixture()) {
      var before = files();
      assertEquals(1, h.run("inspect"));
      assertEquals(
          SourceSchemaState.UPGRADE_AVAILABLE,
          ((MigrationInspection) h.terminal().operation().orElseThrow().result().orElseThrow())
              .state());
      var first = h.preview();
      var second = h.preview();
      assertEquals(before, files());
      assertEquals(2, h.transforms.get());
      assertEquals(0, h.run("upgrade " + first));
      assertEquals(SettingsCommands.Kind.ERROR, h.terminal().kind());
      assertEquals(before, files());
      assertEquals(1, h.run("upgrade " + second));
      var reply = h.terminal();
      var receipt = (MigrationReceipt<?>) reply.operation().orElseThrow().result().orElseThrow();
      assertEquals(OwnedFile.Persistence.SAVED, receipt.persistence());
      assertEquals(MigrationPhase.SETTLED, receipt.phase());
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
      assertEquals(2, h.transforms.get());
      var saved = files();
      assertEquals(0, h.run("upgrade " + second));
      h.terminal();
      assertEquals(saved, files());
    }
  }

  @Test
  void revokedWriteAndChangedSourceCannotReuseReviewAsAuthority() throws Exception {
    try (var h = new Fixture()) {
      var plan = h.preview();
      var before = files();
      h.write.set(false);
      assertEquals(0, h.run("upgrade " + plan));
      assertEquals(SettingsCommands.Kind.ERROR, h.terminal().kind());
      assertEquals(before, files());
      h.write.set(true);
      assertEquals(0, h.run("upgrade " + plan));
      h.terminal();
      var fresh = h.preview();
      Files.writeString(root.resolve("settings.json"), "{\"schemaVersion\":2,\"values\":91}");
      var external = files();
      assertEquals(1, h.run("upgrade " + fresh));
      var refused = h.terminal().operation().orElseThrow();
      assertEquals(OperationSnapshot.State.REFUSED, refused.state());
      assertTrue(
          refused.report().issues().stream()
              .anyMatch(issue -> issue.code().equals("migration.source_conflict")));
      assertEquals(external, files());
      assertFalse(Files.exists(root.resolve(".reform-recovery")));
    }
  }

  @Test
  void explicitRestoreUsesFreshInspectionAndRetainsTheCurrentBytes() throws Exception {
    try (var h = new Fixture()) {
      var preview = h.preview();
      assertEquals(1, h.run("upgrade " + preview));
      var upgrade =
          (MigrationReceipt<?>) h.terminal().operation().orElseThrow().result().orElseThrow();
      var point = upgrade.recoveryPoint().orElseThrow();
      var target = Files.readString(root.resolve("settings.json"));
      assertEquals(0, h.run("restore " + point.operationId()));
      h.terminal();
      assertEquals(target, Files.readString(root.resolve("settings.json")));
      assertEquals(1, h.run("inspect"));
      h.terminal();
      assertEquals(1, h.run("restore " + point.operationId()));
      var restore =
          (MigrationReceipt<?>) h.terminal().operation().orElseThrow().result().orElseThrow();
      assertEquals(MigrationKind.RESTORE, restore.kind());
      assertEquals(OwnedFile.Persistence.SAVED, restore.persistence());
      assertNotEquals(upgrade.operationId(), restore.operationId());
      assertEquals(ORIGINAL, Files.readString(root.resolve("settings.json")));
      assertEquals(5, h.owner.handle().view().value().orElseThrow());
      assertEquals(1, h.run("inspect"));
      h.terminal();
      assertEquals(2, h.actions.status().recoveryPoints().size());
    }
  }

  @Test
  void idsAndUnrelatedActorsDoNotSelectAPlanOrCauseIo() throws Exception {
    try (var h = new Fixture()) {
      var before = files();
      assertEquals(0, h.run("upgrade malformed"));
      h.terminal();
      assertEquals(0, h.run("upgrade " + UUID.randomUUID()));
      h.terminal();
      assertEquals(0, h.run("resume " + UUID.randomUUID()));
      h.terminal();
      assertThrows(
          ExecutionException.class,
          () ->
              h.executor
                  .submit(() -> h.dispatcher.execute("settings migration inspect", new Object()))
                  .get(5, TimeUnit.SECONDS));
      assertEquals(before, files());
      assertEquals(0, h.transforms.get());
    }
  }

  @Test
  void reconcileMintsTheFreshContinuationAndResumeKeepsTheRetainedIdentity() throws Exception {
    try (var h = new Fixture()) {
      var candidate =
          design.inherent.reform.edit.DraftTree.from(
                  h.source.schema().type(), 5, DraftLimits.CONFIGURATION)
              .inspect(h.source.schema(), h.source.store().valueLimits())
              .candidate()
              .orElseThrow();
      var prepared = h.source.prepare(h.source.store().read(), candidate);
      UUID operation = UUID.randomUUID();
      var journal = new RecoveryJournal<>(h.source, "live-settings", MigrationOptions.reviewed());
      // A retained PREPARED fixture qualifies command adaptation, not a killed-process claim.
      journal.begin(operation, h.context.id(), prepared, () -> {});
      var retained = files();
      assertEquals(0, h.run("resume " + operation));
      h.terminal();
      assertEquals(retained, files());
      assertEquals(1, h.run("reconcile " + operation));
      var reconciliation =
          (MigrationReconciliation<?>)
              h.terminal().operation().orElseThrow().result().orElseThrow();
      assertEquals(SourceRelation.ORIGINAL, reconciliation.relation());
      assertEquals(retained, files());
      assertEquals(1, h.run("resume " + operation));
      var receipt =
          (MigrationReceipt<?>) h.terminal().operation().orElseThrow().result().orElseThrow();
      assertEquals(operation, receipt.operationId());
      assertEquals(OwnedFile.Persistence.SAVED, receipt.persistence());
      assertEquals(0, h.transforms.get());
      assertEquals(prepared.targetText(), Files.readString(root.resolve("settings.json")));
      assertEquals(MigrationPhase.SETTLED, journal.read(operation).phase());
    }
  }

  @Test
  void terminalHandlesRetainFactsAndClosedOwnersWithdrawLateDelivery() throws Exception {
    try (var h = new Fixture()) {
      UUID preview = h.preview();
      var before = files();
      assertEquals(1, h.run("status " + preview));
      var status = h.terminal();
      assertEquals(SettingsCommands.Kind.STATUS, status.kind());
      assertEquals(preview, status.operationId().orElseThrow());
      assertEquals(1, h.run("cancel " + preview));
      var cancellation = h.terminal();
      assertEquals(SettingsCommands.Kind.CANCELLATION, cancellation.kind());
      assertEquals(preview, cancellation.operationId().orElseThrow());
      assertEquals(
          OperationSnapshot.State.COMPLETED, cancellation.operation().orElseThrow().state());
      assertEquals(before, files());
      var entered = new CountDownLatch(2);
      var release = new CountDownLatch(1);
      for (int i = 0; i < 2; i++)
        h.worker.submit(
            () -> {
              entered.countDown();
              try {
                if (!release.await(5, TimeUnit.SECONDS))
                  throw new AssertionError("Test gate timeout");
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
              }
            });
      assertTrue(entered.await(5, TimeUnit.SECONDS));
      try {
        assertEquals(1, h.run("preview"));
        h.executor.submit(h.context::close).get(5, TimeUnit.SECONDS);
      } finally {
        release.countDown();
      }
      h.worker.shutdown();
      assertTrue(h.worker.awaitTermination(5, TimeUnit.SECONDS));
      h.executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
      var delivered = new ArrayList<SettingsCommands.Reply>();
      h.replies.drainTo(delivered);
      assertEquals(1, delivered.size());
      assertEquals(SettingsCommands.Kind.QUEUED, delivered.getFirst().kind());
      assertEquals(before, files());
    }
  }

  @Test
  void readWithdrawalHidesRetainedDataAndInvalidatesTheOldReview() throws Exception {
    try (var h = new Fixture()) {
      var review = h.preview();
      var before = files();
      h.read.set(false);
      assertEquals(0, h.run("status " + review));
      var hidden = h.terminal();
      assertEquals(SettingsCommands.Kind.ERROR, hidden.kind());
      assertEquals(review, hidden.operationId().orElseThrow());
      assertTrue(hidden.operation().isEmpty());
      assertEquals(0, h.run("upgrade " + review));
      h.terminal();
      h.read.set(true);
      assertEquals(0, h.run("upgrade " + review));
      h.terminal();
      assertEquals(before, files());
    }
  }
}
