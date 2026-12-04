package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.*;
import design.inherent.reform.edit.*;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.*;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("try") // Bounded executor cleanup is asserted in the owning test harness.
class FormEntryFactsTest {
  record Preferences(boolean enabled) {}

  private static final FieldPath PATH = FieldPath.ROOT.field("enabled");
  private static final FieldKey<Boolean> ENABLED = FieldKey.of("enabled", ValueTypes.bool());

  private static DocumentDefinition<Preferences> definition() {
    return new DocumentDefinition<>(
        DocumentId.parse("test:entry_facts"),
        1,
        RecordType.<Preferences>builder(v -> new Preferences(v.get(ENABLED)))
            .field(ENABLED, Preferences::enabled)
            .build(),
        () -> new Preferences(true));
  }

  @TempDir Path directory;

  @Test
  void declarationsCheckActualPathsAndDefinitionBeforeEnteringTheProvider() throws Exception {
    var definition = definition();
    var calls = new AtomicInteger();
    var provider =
        FormEntryFacts.of(
            definition,
            Set.of(PATH),
            (path, view) -> {
              calls.incrementAndGet();
              return ClientEntryFacts.EMPTY;
            });
    assertThrows(
        IllegalArgumentException.class,
        () -> FormEntryFacts.of(definition, Set.of(FieldPath.ROOT), (path, view) -> null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormEntryFacts.of(
                definition, Set.of(FieldPath.ROOT.field("missing")), (path, view) -> null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FormInformation.of(definition(), info -> FormInformation.Subject.EMPTY)
                .withEntryFacts(provider));
    try (var owner = new Harness(directory, definition())) {
      assertThrows(
          ExecutionException.class,
          () -> owner.call(() -> provider.capture(PATH, owner.actions.view())));
    }
    assertEquals(0, calls.get());
  }

  @Test
  void sameCachedFactsReachInformationWithoutAnotherProviderReadAndWithdrawWithReadAccess()
      throws Exception {
    try (var owner = new Harness(directory, definition())) {
      var calls = new AtomicInteger();
      var facts =
          new ClientEntryFacts(
              List.of(
                  ClientEntryFacts.application(
                      ClientEntryFacts.Application.NEW_WORLDS_ONLY,
                      Component.literal("Existing worlds are unchanged."))),
              Optional.of(
                  new ClientEntryFacts.Status(
                      ClientEntryFacts.State.READ_ONLY,
                      Component.literal("Read only: operator permission required."),
                      Component.literal("Ask an operator."))));
      var view =
          owner.call(
              () -> {
                var result = owner.view();
                result.withInformation(
                    FormInformation.of(owner.definition, info -> FormInformation.Subject.EMPTY)
                        .withEntryFacts(
                            FormEntryFacts.of(
                                owner.definition,
                                Set.of(PATH),
                                (path, state) -> {
                                  calls.incrementAndGet();
                                  return facts;
                                })));
                refresh(result);
                return result;
              });
      var capture =
          DocumentActions.result(
                  owner.call(
                      () ->
                          owner.actions.information(
                              OperationDescriptor.EntryPoint.GUI,
                              owner.actions.view().snapshot().orElseThrow().target(PATH))))
              .toCompletableFuture()
              .get(5, TimeUnit.SECONDS);
      int before = calls.get();
      var subject = owner.call(() -> view.describeInformation(capture));
      assertEquals(before, calls.get());
      assertEquals(facts.informationFacts(), subject.facts());
      owner.call(
          () -> {
            owner.read.set(false);
            refresh(view);
            return null;
          });
      assertTrue(owner.call(() -> snapshot(view).isEmpty()));
      assertTrue(owner.call(() -> view.entryFactsFailure(PATH).isEmpty()));
    }
  }

  @Test
  void providerFailureIsPersistentLocalAndNeverBecomesDraftValidationOrAnEdit() throws Exception {
    try (var owner = new Harness(directory, definition())) {
      var failure = new IllegalStateException("controlled owner observation failure");
      var calls = new AtomicInteger();
      var view =
          owner.call(
              () -> {
                var result = owner.view();
                result.withEntryFacts(
                    FormEntryFacts.of(
                        owner.definition,
                        Set.of(PATH),
                        (path, state) -> {
                          calls.incrementAndGet();
                          throw failure;
                        }));
                refresh(result);
                refresh(result);
                return result;
              });
      assertEquals(1, calls.get(), "Do not repeat a failed provider for an unchanged owner view");
      assertSame(failure, owner.call(() -> view.entryFactsFailure(PATH).orElseThrow()));
      assertEquals(
          ClientEntryFacts.State.FAILED,
          owner.call(() -> snapshot(view).get(PATH).status().orElseThrow().state()));
      assertFalse(owner.call(() -> owner.actions.view().dirty()));
      assertEquals(ValidationReport.VALID, owner.call(() -> owner.actions.view().validation()));
      var edit =
          owner.call(
              () -> owner.actions.edit(OperationDescriptor.EntryPoint.GUI, "enabled", "false"));
      DocumentActions.result(edit).toCompletableFuture().get(5, TimeUnit.SECONDS);
      assertTrue(owner.call(() -> owner.actions.view().dirty()));
      assertEquals(
          "false",
          owner.call(
              () ->
                  ((DraftNode.Scalar)
                          owner.actions.view().snapshot().orElseThrow().draft().at(PATH))
                      .raw()));
      assertEquals(ValidationReport.VALID, owner.call(() -> owner.actions.view().validation()));
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<FieldPath, ClientEntryFacts> snapshot(SettingsView<?> view) throws Exception {
    var field = SettingsView.class.getDeclaredField("entryFactsSnapshot");
    field.setAccessible(true);
    return (Map<FieldPath, ClientEntryFacts>) field.get(view);
  }

  private static void refresh(SettingsView<?> view) throws Exception {
    var method = SettingsView.class.getDeclaredMethod("refreshEntryFacts");
    method.setAccessible(true);
    method.invoke(view);
  }

  private static final class Harness implements AutoCloseable {
    final ExecutorService nativeOwner = Executors.newSingleThreadExecutor();
    final ExecutorService workers = Executors.newFixedThreadPool(2);
    final AtomicBoolean read = new AtomicBoolean(true);
    final DocumentDefinition<Preferences> definition;
    final OwnerContext context;
    final DocumentActions<Preferences> actions;

    Harness(Path directory, DocumentDefinition<Preferences> definition) throws Exception {
      this.definition = definition;
      long thread = call(() -> Thread.currentThread().threadId());
      context =
          new OwnerContext(
              nativeOwner,
              workers,
              () -> assertEquals(thread, Thread.currentThread().threadId()),
              OwnerContext.Limits.STANDARD);
      var json = new JsonLimits(8192, 32, 1024, 1024, 32, 1024);
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(StorageBinding.relative(directory, "facts.json"), 8192),
              JsonStore.Format.NEW_ENVELOPE,
              json,
              DraftLimits.CONFIGURATION);
      var owner = call(() -> new FileOwner<>(context, store, 16));
      var access = call(() -> context.access(read::get, () -> true));
      var session = call(() -> owner.open(access));
      session.initialize().toCompletableFuture().get(5, TimeUnit.SECONDS);
      actions =
          call(
              () ->
                  new DocumentActions<>(
                      context,
                      access,
                      new EditorActor<>(
                          context, session, definition, json, DraftLimits.CONFIGURATION, 32)));
      DocumentActions.result(call(() -> actions.load(OperationDescriptor.EntryPoint.GUI)))
          .toCompletableFuture()
          .get(5, TimeUnit.SECONDS);
    }

    SettingsView<Preferences> view() {
      return new SettingsView<>(
          null, Component.literal("Facts"), Component.empty(), definition, actions);
    }

    <T> T call(Callable<T> action) throws Exception {
      return nativeOwner.submit(action).get(5, TimeUnit.SECONDS);
    }

    public void close() throws Exception {
      call(
          () -> {
            context.close();
            return null;
          });
      workers.shutdownNow();
      nativeOwner.shutdownNow();
      assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
      assertTrue(nativeOwner.awaitTermination(5, TimeUnit.SECONDS));
    }
  }
}
