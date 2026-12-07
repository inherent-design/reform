package example;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.migration.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.*;
import java.util.Comparator;
import java.util.concurrent.*;

/** Public packaged API example. All writes belong to one disposable example directory. */
public final class VersionedPreferences {
  public record Old(int distance) {}

  public record Current(int distance, String label) {}

  public static final Schema<Old> OLD =
      Schema.record("example:evolving", Old.class)
          .schemaVersion(1)
          .defaults(new Old(4))
          .field("distance", ValueTypes.integer(1, 512))
          .build();
  public static final Schema<Current> CURRENT =
      Schema.record("example:evolving", Current.class)
          .schemaVersion(2)
          .defaults(new Current(64, "Example"))
          .field("distance", ValueTypes.integer(1, 512))
          .field("label", ValueTypes.text(128))
          .build();
  public static final SchemaHistory<Current> HISTORY =
      SchemaHistory.current(CURRENT, DocumentId.parse("example:evolving_history"), 1)
          .stepValues(
              OLD,
              CURRENT,
              DocumentId.parse("example:add_label"),
              1,
              old -> new Current(old.distance(), "Example"))
          .build();
  private static final String HISTORICAL = "{\"schemaVersion\":1,\"values\":{\"distance\":7}}";
  private static final JsonLimits JSON = new JsonLimits(8192, 32, 1024, 1024, 64, 4096);

  private static final class Fixture implements AutoCloseable {
    final ExecutorService nativeExecutor = Executors.newSingleThreadExecutor();
    final ExecutorService workers = Executors.newFixedThreadPool(2);
    final OwnerContext context;
    final OwnerContext.Access access;
    final FileOwner<Current> owner;
    final FileOwner<Current>.Session session;
    final MigrationActions<Current> migrations;

    Fixture(Path directory, MigrationOptions options) throws Exception {
      long thread = nativeExecutor.submit(() -> Thread.currentThread().threadId()).get();
      context =
          new OwnerContext(
              nativeExecutor,
              workers,
              () -> {
                if (Thread.currentThread().threadId() != thread)
                  throw new IllegalStateException("Wrong owner thread");
              },
              OwnerContext.Limits.STANDARD);
      var store =
          new JsonStore<>(
              CURRENT,
              new OwnedFile(StorageBinding.relative(directory, "preferences.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              JSON,
              DraftLimits.CONFIGURATION);
      var source = VersionedSource.bind(store, HISTORY, SchemaSourceFormat.envelope());
      access = call(() -> context.access(() -> true, () -> true));
      owner = call(() -> new FileOwner<>(context, store, 8));
      session = call(() -> owner.open(access));
      migrations = call(() -> owner.migrations(source, options, access));
    }

    <T> T call(Callable<T> action) throws Exception {
      return nativeExecutor.submit(action).get(5, TimeUnit.SECONDS);
    }

    <T> T result(Callable<OperationHandle<T>> action) throws Exception {
      var result = call(action).completion().toCompletableFuture().get(5, TimeUnit.SECONDS);
      if (result.state() != OperationSnapshot.State.COMPLETED)
        throw new IllegalStateException(result.state() + ": " + result.report());
      return result.result().orElseThrow();
    }

    public void close() {
      try {
        nativeExecutor.submit(context::close).get(5, TimeUnit.SECONDS);
      } catch (Exception failure) {
        throw new IllegalStateException("Owner closure failed", failure);
      } finally {
        nativeExecutor.close();
        workers.close();
      }
    }
  }

  static void verify() throws Exception {
    Path directory = Files.createTempDirectory("reform-example-migration-");
    Path file = directory.resolve("preferences.json");
    try {
      Files.writeString(file, HISTORICAL); // Only the new, task-owned fixture is seeded.
      try (var f = new Fixture(directory, MigrationOptions.reviewed())) {
        var inspected =
            f.result(() -> f.migrations.inspect(OperationDescriptor.EntryPoint.COMMAND));
        var preview = f.result(() -> f.migrations.preview(OperationDescriptor.EntryPoint.COMMAND));
        require(
            inspected.state() == SourceSchemaState.UPGRADE_AVAILABLE, "Historical classification");
        require(Files.readString(file).equals(HISTORICAL), "Preview must not write");
        require(
            preview.candidate().orElseThrow().value().equals(new Current(7, "Example")),
            "Typed transform");
        var receipt =
            f.result(
                () ->
                    f.migrations.commit(
                        OperationDescriptor.EntryPoint.COMMAND, preview.plan().orElseThrow()));
        require(receipt.persistence() == OwnedFile.Persistence.SAVED, "Confirmed upgrade");
        var saved = Files.readString(file);
        var reconciled =
            f.result(
                () ->
                    f.migrations.reconcile(
                        OperationDescriptor.EntryPoint.COMMAND, receipt.operationId()));
        require(Files.readString(file).equals(saved), "Reconcile must not write");
        // An unsettled operation may offer a service-minted resume plan. This settled case must
        // not.
        require(reconciled.resumePlan().isEmpty(), "Settled operation is not retried");
        var current = f.result(() -> f.migrations.inspect(OperationDescriptor.EntryPoint.COMMAND));
        var restored =
            f.result(
                () ->
                    f.migrations.restore(
                        OperationDescriptor.EntryPoint.COMMAND,
                        receipt.recoveryPoint().orElseThrow(),
                        current));
        require(restored.persistence() == OwnedFile.Persistence.SAVED, "Conditional restore");
        require(Files.readString(file).equals(HISTORICAL), "Exact old bytes restored");
      }
      try (var f = new Fixture(directory, MigrationOptions.automatic())) {
        f.session.initialize().toCompletableFuture().get(5, TimeUnit.SECONDS);
        require(
            Files.readString(file).equals(HISTORICAL), "Fresh automatic owner honors restore hold");
        var preview = f.result(() -> f.migrations.preview(OperationDescriptor.EntryPoint.COMMAND));
        var upgraded =
            f.result(
                () ->
                    f.migrations.commit(
                        OperationDescriptor.EntryPoint.COMMAND, preview.plan().orElseThrow()));
        require(
            upgraded.persistence() == OwnedFile.Persistence.SAVED,
            "Explicit upgrade clears selected hold");
      }
      var currentBytes = Files.readString(file);
      try (var f = new Fixture(directory, MigrationOptions.automatic())) {
        f.session.initialize().toCompletableFuture().get(5, TimeUnit.SECONDS);
        require(Files.readString(file).equals(currentBytes), "Fresh current source is a no-op");
      }
    } finally {
      // This example created and owns the whole temporary fixture. No real user path is selected.
      try (var paths = Files.walk(directory)) {
        for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
      }
    }
  }

  private static void require(boolean result, String message) {
    if (!result) throw new IllegalStateException(message);
  }

  private VersionedPreferences() {}
}
