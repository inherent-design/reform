package design.inherent.reform.owner;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.migration.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** An actual original-owner process. Its parent debugger only observes and terminates it. */
public final class MigrationCrashChild {
  static final String ORIGINAL = "{\"schemaVersion\":1,\"values\":4}";
  static final AtomicInteger TRANSFORMS = new AtomicInteger();

  private static final class Effect {
    final Path path;

    Effect(Path root) {
      path = root.resolve("effect.txt");
    }

    boolean isEffective(int value) {
      try {
        return Files.exists(path) && Files.readString(path).equals(Integer.toString(value));
      } catch (java.io.IOException failure) {
        throw new java.io.UncheckedIOException(failure);
      }
    }

    void apply(int value) {
      try {
        Files.writeString(path, Integer.toString(value));
      } catch (java.io.IOException failure) {
        throw new java.io.UncheckedIOException(failure);
      }
    }
  }

  private static <T> T await(CompletionStage<T> stage) throws Exception {
    return stage.toCompletableFuture().get(20, TimeUnit.SECONDS);
  }

  private static <T> T result(OperationHandle<T> handle) throws Exception {
    var value = await(handle.completion());
    if (value.state() != OperationSnapshot.State.COMPLETED)
      throw new AssertionError(value.state() + " " + value.report());
    return value.result().orElseThrow();
  }

  public static void main(String[] args) throws Exception {
    Path root = Path.of(args[0]);
    boolean commit = args[1].equals("commit");
    var ownerExecutor = Executors.newSingleThreadExecutor();
    var worker = Executors.newFixedThreadPool(2);
    OwnerContext context = null;
    try {
      long ownerThread = ownerExecutor.submit(() -> Thread.currentThread().threadId()).get();
      context =
          new OwnerContext(
              ownerExecutor,
              worker,
              () -> {
                if (Thread.currentThread().threadId() != ownerThread)
                  throw new AssertionError("Wrong owner thread");
              },
              OwnerContext.Limits.STANDARD);
      var actualContext = context;
      var old =
          Schema.of(DocumentId.parse("crash:settings"), 1, ValueTypes.integer(0, 100), () -> 1);
      var schema = Schema.of(old.id(), 2, ValueTypes.integer(0, 100), () -> 2);
      var history =
          SchemaHistory.current(schema, DocumentId.parse("crash:history"), 1)
              .stepValues(
                  old,
                  schema,
                  DocumentId.parse("crash:step"),
                  1,
                  value -> {
                    TRANSFORMS.incrementAndGet();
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
      var source = VersionedSource.bind(store, history, SchemaSourceFormat.envelope());
      var effect = new Effect(root);
      var access =
          ownerExecutor
              .submit(() -> actualContext.access(() -> true, () -> !args[1].equals("deny")))
              .get();
      var owner =
          ownerExecutor
              .submit(
                  () ->
                      new FileOwner<>(
                          actualContext,
                          store,
                          8,
                          ApplicationEffects.OWNER_PUBLICATION,
                          new LiveApplication<Integer>(effect::isEffective, effect::apply)))
              .get();
      var actions =
          ownerExecutor
              .submit(() -> owner.migrations(source, MigrationOptions.reviewed(), access))
              .get();
      if (commit) {
        var preview =
            result(
                ownerExecutor
                    .submit(() -> actions.preview(OperationDescriptor.EntryPoint.COMMAND))
                    .get());
        var receipt =
            result(
                ownerExecutor
                    .submit(
                        () ->
                            actions.commit(
                                OperationDescriptor.EntryPoint.COMMAND,
                                preview.plan().orElseThrow()))
                    .get());
        System.out.println(
            "COMMIT "
                + receipt.operationId()
                + " "
                + receipt.phase()
                + " "
                + receipt.persistence()
                + " transforms="
                + TRANSFORMS.get());
        for (var issue : receipt.report().issues())
          System.out.println("REPORT " + issue.code() + " " + issue.arguments());
        if (receipt.persistence() == OwnedFile.Persistence.REFUSED) {
          if (receipt.recoveryCreated()
              || receipt.recoveryPoint().isPresent()
              || receipt.originalReceipt().isPresent())
            throw new AssertionError("Unverified point or publication");
          if (!receipt
              .operationId()
              .equals(actions.status().lastReceipt().orElseThrow().operationId()))
            throw new AssertionError("Lost receipt");
        }
      } else {
        var journal = new RecoveryJournal<>(source, "live-settings", MigrationOptions.reviewed());
        var before =
            result(
                ownerExecutor
                    .submit(() -> actions.inspect(OperationDescriptor.EntryPoint.COMMAND))
                    .get());
        List<RecoveryJournal.Entry> entries;
        try {
          entries = journal.inventory();
        } catch (PolicyRefusal | java.io.IOException held) {
          if (before.report().valid()) throw new AssertionError("Partial journal was not held");
          System.out.println("HOLD transforms=" + TRANSFORMS.get());
          return;
        }
        if (entries.size() != 1) throw new AssertionError("Expected original operation");
        if (before.state() == SourceSchemaState.UNAVAILABLE) {
          if (actions.status().recoveryPoints().size() != 1
              || !actions.status().canReconcile()
              || actions.status().canRestore())
            throw new AssertionError(
                "Unreadable source hid verified recovery or offered restoration without a readable baseline");
          System.out.println("HISTORY_DISCOVERED 1");
        }
        var entry = entries.getFirst();
        if (!entry.settled()) {
          var reconciled =
              result(
                  ownerExecutor
                      .submit(
                          () ->
                              actions.reconcile(
                                  OperationDescriptor.EntryPoint.COMMAND, entry.operationId()))
                      .get());
          System.out.println("RELATION " + reconciled.relation());
          if (args[1].equals("deny")) {
            try {
              ownerExecutor
                  .submit(
                      () ->
                          actions.resume(
                              OperationDescriptor.EntryPoint.COMMAND,
                              reconciled.resumePlan().orElseThrow()))
                  .get();
              throw new AssertionError("Denied actor received a write handle");
            } catch (ExecutionException refused) {
              if (!(refused.getCause() instanceof PolicyRefusal failure)
                  || failure.report().issues().stream()
                      .noneMatch(i -> i.code().equals("owner.permission"))) throw refused;
            }
            System.out.println("DENIED");
          }
          if (args[1].equals("resume")) {
            var receipt =
                result(
                    ownerExecutor
                        .submit(
                            () ->
                                actions.resume(
                                    OperationDescriptor.EntryPoint.COMMAND,
                                    reconciled.resumePlan().orElseThrow()))
                        .get());
            if (!receipt.operationId().equals(entry.operationId()))
              throw new AssertionError("Changed operation");
            if (receipt.persistence() != OwnedFile.Persistence.SAVED)
              throw new AssertionError(
                  root.getFileName()
                      + " "
                      + receipt.persistence()
                      + " "
                      + receipt.phase()
                      + " "
                      + receipt.report());
            System.out.println("RESUME " + receipt.operationId() + " " + receipt.phase());
          }
        } else System.out.println("SETTLED " + entry.operationId());
        if (TRANSFORMS.get() != 0) throw new AssertionError("Transform replay");
        System.out.println("DONE transforms=" + TRANSFORMS.get());
      }
    } finally {
      if (context != null) {
        var closing = context;
        ownerExecutor.submit(closing::close).get(5, TimeUnit.SECONDS);
      }
      worker.shutdown();
      ownerExecutor.shutdown();
      if (!worker.awaitTermination(5, TimeUnit.SECONDS)
          || !ownerExecutor.awaitTermination(5, TimeUnit.SECONDS))
        throw new AssertionError("Workers remain");
    }
  }
}
