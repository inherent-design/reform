package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.definition.RecordTypes;
import design.inherent.reform.edit.DraftEdit;
import design.inherent.reform.edit.DraftLimits;
import design.inherent.reform.edit.DraftNode;
import design.inherent.reform.operation.DocumentActions;
import design.inherent.reform.operation.OperationDescriptor.EntryPoint;
import design.inherent.reform.operation.OperationHandle;
import design.inherent.reform.operation.OperationSnapshot;
import design.inherent.reform.owner.EditorActor;
import design.inherent.reform.owner.FileOwner;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.serialization.JsonLimits;
import design.inherent.reform.storage.JsonStore;
import design.inherent.reform.storage.OwnedFile;
import design.inherent.reform.storage.StorageBinding;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UiGesturesTest {
  @TempDir Path directory;

  record Profile(int count, int other) {}

  private static final ValueType<Integer> NUMBER = ValueTypes.integer(0, 100);
  private static final FieldPath COUNT = FieldPath.ROOT.field("count"),
      OTHER = FieldPath.ROOT.field("other");
  private static final ValueType<Profile> TYPE =
      RecordTypes.record(java.lang.invoke.MethodHandles.lookup(), Profile.class)
          .field("count", FieldKey.of("count", NUMBER))
          .field("other", FieldKey.of("other", NUMBER))
          .build();

  private static final class Queue implements Executor {
    boolean hold;
    final ArrayDeque<Runnable> pending = new ArrayDeque<>();

    public void execute(Runnable work) {
      if (hold) pending.addLast(work);
      else work.run();
    }

    void drain() {
      while (!pending.isEmpty()) pending.removeFirst().run();
    }
  }

  private final class Host implements AutoCloseable {
    final Queue queue = new Queue();
    final OwnerContext context =
        new OwnerContext(queue, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final DocumentActions<Profile> actions;
    final EditorActor<Profile> actor;
    final UiScope scope;
    final FieldBinding<Profile, Integer> field;
    final Path file;
    final byte[] source;
    boolean read = true, write = true, recordEditable = true;
    Optional<FieldFrontend.Input> input = Optional.empty();

    Host() throws Exception {
      file = directory.resolve(UUID.randomUUID() + ".json");
      var definition =
          new DocumentDefinition<>(
              DocumentId.parse("test:gestures"), 1, TYPE, () -> new Profile(7, 2));
      var json = new JsonLimits(8192, 32, 1024, 512, 64, 1024);
      var store =
          new JsonStore<>(
              definition,
              new OwnedFile(
                  StorageBinding.relative(directory, file.getFileName().toString()), 8192, 4096),
              JsonStore.Format.NEW_ENVELOPE,
              json,
              DraftLimits.CONFIGURATION);
      var owner = new FileOwner<>(context, store, 16);
      var access = context.access(() -> read, () -> write);
      var session = owner.open(access);
      session.initialize().toCompletableFuture().join();
      actor = new EditorActor<>(context, session, definition, json, DraftLimits.CONFIGURATION, 32);
      actions = new DocumentActions<>(context, access, actor);
      done(actions.load(EntryPoint.GUI));
      scope = UiScope.borrow(context, UiLimits.STANDARD);
      field =
          FieldBinding.bind(
              scope,
              actions,
              COUNT,
              NUMBER,
              new FieldFrontend() {
                public Optional<Input> input() {
                  return input;
                }

                public UiAvailability editing() {
                  return UiAvailability.READY;
                }

                public UiAvailability submission() {
                  return UiAvailability.READY;
                }
              });
      source = Files.readAllBytes(file);
    }

    void refresh() {
      scope.refreshObservations();
    }

    void edit(FieldPath path, String value) {
      done(
          actions.edit(
              EntryPoint.GUI,
              new DraftEdit(
                  actions.view().snapshot().orElseThrow().target(path).typing(),
                  new DraftEdit.SetRaw(value))));
      refresh();
    }

    String raw(FieldPath path) {
      return ((DraftNode.Scalar) actions.view().snapshot().orElseThrow().draft().at(path)).raw();
    }

    public void close() {
      queue.hold = false;
      queue.drain();
      scope.close();
      actions.close();
      context.close();
    }
  }

  /**
   * One caller's captured interaction; the product protocol still checks each supplied identity.
   */
  private static final class Driver<V> implements AutoCloseable {
    final UiValueGesture<V> delegate;
    UiValueGesture.Capture capture;

    Driver(UiValueGesture<V> delegate) {
      this.delegate = delegate;
    }

    UiRead<UiValueGesture.State<V>> state() {
      return delegate.state();
    }

    UiActionResult begin(V value) {
      var started = delegate.begin(value);
      started.capture().ifPresent(next -> capture = next);
      return started.result();
    }

    UiActionResult update(V value) {
      return delegate.update(capture, value);
    }

    UiActionResult commit() {
      return delegate.commit(capture);
    }

    UiActionResult cancel() {
      return delegate.cancel(capture);
    }

    public void close() {
      delegate.close();
    }
  }

  private static <V> Driver<V> driver(UiValueGesture<V> gesture) {
    return new Driver<>(gesture);
  }

  private FieldBinding<Profile, Profile> recordField(Host h) {
    return FieldBinding.bind(
        h.scope,
        h.actions,
        FieldPath.ROOT,
        TYPE,
        new FieldFrontend() {
          public Optional<Input> input() {
            return h.input;
          }

          public UiAvailability editing() {
            return UiAvailability.READY;
          }

          public UiAvailability submission() {
            return UiAvailability.READY;
          }

          public UiAvailability recordEditing(java.util.List<String> fields) {
            return h.recordEditable
                ? UiAvailability.READY
                : UiAvailability.blocked("test.record_readonly", "A selected field is read-only.");
          }
        });
  }

  private static void done(OperationHandle<?> operation) {
    var result = operation.completion().toCompletableFuture().join();
    assertEquals(
        OperationSnapshot.State.COMPLETED, result.state(), () -> result.report().toString());
  }

  private static void applied(UiActionResult result) {
    assertInstanceOf(UiActionResult.Applied.class, result);
  }

  private static String refusal(UiActionResult result) {
    return assertInstanceOf(UiActionResult.Refused.class, result)
        .report()
        .issues()
        .getFirst()
        .code();
  }

  @Test
  void manyLocalSamplesBecomeOneActualOwnerEditAndOneUndo() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      var usage = h.scope.usage();
      applied(gesture.begin(8));
      for (int i = 9; i <= 90; i++) applied(gesture.update(i));
      assertEquals("7", h.raw(COUNT));
      assertFalse(h.actions.view().dirty());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
      assertEquals(90, gesture.state().snapshot().value().proposal().orElseThrow());
      assertEquals(usage.states(), h.scope.usage().states());
      var request = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      done(request.operation());
      h.refresh();
      assertEquals("90", h.raw(COUNT));
      assertEquals(UiValueGesture.Phase.SUBMITTED, gesture.state().snapshot().value().phase());
      assertEquals(
          request.operation().snapshot().id(),
          gesture.state().snapshot().value().operation().orElseThrow());
      assertEquals("gesture.commit_requested", refusal(gesture.cancel()));
      assertEquals("90", h.raw(COUNT));
      done(h.actions.undo(EntryPoint.GUI));
      h.refresh();
      assertEquals("7", h.raw(COUNT));
      assertFalse(h.actions.view().dirty());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void aLateCommitFromACancelledGestureCannotCommitTheNextProposal() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      var oldCapture = gesture.capture;
      java.util.function.Supplier<UiActionResult> late = () -> gesture.delegate.commit(oldCapture);
      applied(gesture.cancel());
      applied(gesture.begin(32));
      var before = gesture.state().snapshot();
      assertEquals("gesture.stale_capture", refusal(gesture.delegate.update(oldCapture, 90)));
      assertInstanceOf(UiActionResult.Refused.class, late.get());
      assertEquals("gesture.stale_capture", refusal(gesture.delegate.cancel(oldCapture)));
      assertEquals(before.revision(), gesture.state().snapshot().revision());
      assertEquals("7", h.raw(COUNT));
      assertEquals(32, gesture.state().snapshot().value().proposal().orElseThrow());
      assertTrue(gesture.state().snapshot().value().report().valid());
      done(assertInstanceOf(UiActionResult.Pending.class, gesture.commit()).operation());
      assertEquals("32", h.raw(COUNT));
    }
  }

  @Test
  void captureFromAnotherControllerCannotEnterTheSameOwnersField() throws Exception {
    try (var h = new Host();
        var first = driver(h.field.gesture(h.scope));
        var second = driver(h.field.gesture(h.scope))) {
      applied(first.begin(16));
      applied(second.begin(32));
      assertNotEquals(first.capture, second.capture);
      assertEquals("gesture.stale_capture", refusal(first.delegate.update(second.capture, 90)));
      assertEquals("gesture.stale_capture", refusal(first.delegate.commit(second.capture)));
      assertEquals(16, first.state().snapshot().value().proposal().orElseThrow());
      done(assertInstanceOf(UiActionResult.Pending.class, first.commit()).operation());
      assertEquals("gesture.stale", refusal(second.commit()));
      assertEquals("16", h.raw(COUNT));
    }
  }

  @Test
  void aRepeatedCommitCannotEraseTheAlreadyRequestedOperationIdentity() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      var request = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      done(request.operation());
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
      var state = gesture.state().snapshot().value();
      assertEquals(UiValueGesture.Phase.SUBMITTED, state.phase());
      assertEquals(request.operation().snapshot().id(), state.operation().orElseThrow());
      assertEquals("gesture.commit_requested", refusal(gesture.cancel()));
      assertEquals("16", h.raw(COUNT));
    }
  }

  @Test
  void cancellationAndCommittedUndoPreserveAnOriginalInvalidField() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      h.edit(COUNT, "-");
      applied(gesture.begin(16));
      applied(gesture.update(32));
      applied(gesture.cancel());
      assertEquals("-", h.raw(COUNT));
      assertEquals(UiValueGesture.Phase.CANCELLED, gesture.state().snapshot().value().phase());
      applied(gesture.begin(16));
      done(assertInstanceOf(UiActionResult.Pending.class, gesture.commit()).operation());
      done(h.actions.undo(EntryPoint.GUI));
      h.refresh();
      assertEquals("-", h.raw(COUNT));
      assertFalse(h.actions.view().validation().valid());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void completeOwnerValidationAndInvalidSiblingRemainAuthoritative() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      h.edit(OTHER, "broken");
      applied(gesture.begin(16));
      done(assertInstanceOf(UiActionResult.Pending.class, gesture.commit()).operation());
      h.refresh();
      assertEquals("16", h.raw(COUNT));
      assertEquals("broken", h.raw(OTHER));
      assertFalse(h.actions.view().validation().valid());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void anotherFieldEditRefusesTheCapturedProposalWithoutRebasing() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      h.edit(OTHER, "3");
      assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      assertEquals("gesture.stale", refusal(gesture.commit()));
      assertEquals("7", h.raw(COUNT));
      assertEquals("3", h.raw(OTHER));
      assertEquals(
          "gesture.stale", gesture.state().snapshot().value().report().issues().getFirst().code());
    }
  }

  @Test
  void inputEpochIsStrictWhileCaretAndSelectionAloneDoNotRetarget() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      h.input = Optional.of(new FieldFrontend.Input("7", 1, 1, 1, true, false));
      h.refresh();
      applied(gesture.begin(16));
      h.input = Optional.of(new FieldFrontend.Input("7", 1, 0, 1, true, false));
      h.refresh();
      applied(gesture.update(17));
      h.input = Optional.of(new FieldFrontend.Input("8", 2, 1, 1, false, true));
      h.refresh();
      assertEquals("gesture.input_pending", refusal(gesture.update(18)));
      assertEquals("7", h.raw(COUNT));
      assertEquals("gesture.input_pending", refusal(gesture.begin(18)));
    }
  }

  @Test
  void readWithdrawalRevokesRetainedReadsAndLeasesAndWriteWithdrawalPreventsCommit()
      throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      var retained = gesture.state();
      var disclosure = retained.disclosure();
      h.read = false;
      assertFalse(disclosure.allowed());
      assertInstanceOf(UiObservation.Unavailable.class, retained.snapshot());
      assertThrows(PolicyRefusal.class, () -> retained.snapshot().value());
      assertInstanceOf(UiActionResult.Refused.class, gesture.update(17));
      applied(gesture.cancel());
      h.read = true;
      h.refresh();
      applied(gesture.begin(18));
      h.write = false;
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
      assertEquals("7", h.raw(COUNT));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void observedReadWithdrawalCannotReviveAnOldProposalAfterReadRestoration() throws Exception {
    observedWithdrawalCannotRevive(true);
  }

  @Test
  void observedWriteWithdrawalCannotReviveAnOldProposalAfterWriteRestoration() throws Exception {
    observedWithdrawalCannotRevive(false);
  }

  private void observedWithdrawalCannotRevive(boolean reading) throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      if (reading) {
        var admission = gesture.state().disclosure();
        h.read = false;
        assertFalse(admission.allowed());
      } else {
        h.write = false;
        h.refresh();
        assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      }
      h.read = true;
      h.write = true;
      h.refresh();
      assertEquals(
          UiValueGesture.Phase.REFUSED,
          gesture.state().snapshot().value().phase(),
          "An observed authority loss cannot revive a captured gesture");
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
      assertEquals("7", h.raw(COUNT));
      applied(gesture.cancel());
      applied(gesture.begin(17));
      applied(gesture.cancel());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void queuedCommitHasARealReceiptAndCancellationCannotClaimRollback() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      h.queue.hold = true;
      var pending = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      assertFalse(pending.operation().snapshot().terminal());
      assertEquals("gesture.commit_requested", refusal(gesture.cancel()));
      assertEquals("gesture.commit_pending", refusal(gesture.begin(20)));
      assertEquals("7", h.raw(COUNT));
      h.queue.drain();
      done(pending.operation());
      assertEquals("16", h.raw(COUNT));
      applied(gesture.begin(20));
      applied(gesture.cancel());
      assertEquals("16", h.raw(COUNT));
    }
  }

  @Test
  void mutationBoundaryRejectsACommitOvertakenAfterInvocation() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      h.queue.hold = true;
      var pending = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      var overtaking = h.actor.setRaw(COUNT, "9");
      h.queue.drain();
      overtaking.toCompletableFuture().join();
      assertEquals(OperationSnapshot.State.REFUSED, pending.operation().snapshot().state());
      assertEquals(
          "edit.stale_target", pending.operation().snapshot().report().issues().getFirst().code());
      assertEquals("9", h.raw(COUNT));
      assertEquals(UiValueGesture.Phase.SUBMITTED, gesture.state().snapshot().value().phase());
      assertEquals("gesture.commit_requested", refusal(gesture.cancel()));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void aRefusedQueuedCommitCannotSplitTheOriginalActorsUnrelatedTypingGroup() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      h.edit(COUNT, "8");
      applied(gesture.begin(16));
      h.queue.hold = true;
      var request = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      var overtaking = h.actor.setRaw(COUNT, "9");
      h.queue.drain();
      overtaking.toCompletableFuture().join();
      assertEquals(OperationSnapshot.State.REFUSED, request.operation().snapshot().state());
      h.queue.hold = false;
      h.edit(COUNT, "10");
      done(h.actions.undo(EntryPoint.GUI));
      h.refresh();
      assertEquals("7", h.raw(COUNT), "A refused action must not split the admitted typing group");
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void retiringPresentationAfterSubmissionDoesNotEraseOrCancelTheActualOwnerReceipt()
      throws Exception {
    try (var h = new Host()) {
      var gesture = driver(h.field.gesture(h.scope));
      applied(gesture.begin(16));
      h.queue.hold = true;
      var request = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
      gesture.close();
      assertFalse(request.operation().snapshot().cancellationRequested());
      assertInstanceOf(UiActionResult.Refused.class, gesture.update(32));
      h.queue.drain();
      done(request.operation());
      assertEquals("16", h.raw(COUNT));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void attachmentAndFieldRetirementReleaseControllerStateWithoutClosingTheOwner() throws Exception {
    try (var h = new Host()) {
      var usage = h.scope.usage();
      var attachment = h.scope.child();
      var gesture = driver(h.field.gesture(attachment));
      applied(gesture.begin(16));
      var retained = gesture.state();
      var disclosure = retained.disclosure();
      attachment.close();
      assertEquals(usage, h.scope.usage());
      assertFalse(disclosure.allowed());
      assertThrows(PolicyRefusal.class, retained::snapshot);
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
      assertEquals("7", h.raw(COUNT));
      var another = driver(h.field.gesture(h.scope));
      applied(another.begin(17));
      h.field.close();
      assertInstanceOf(UiActionResult.Refused.class, another.update(18));
      assertEquals(0, h.scope.usage().states());
      assertEquals(0, h.scope.usage().projections());
      assertTrue(h.actions.view().snapshot().isPresent());
    }
  }

  @Test
  void foreignPresentationRootsRefuseWithoutRetainingPartialResources() throws Exception {
    try (var h = new Host();
        var foreign = UiScope.borrow(h.context, UiLimits.STANDARD)) {
      var before = h.scope.usage();
      var other = foreign.usage();
      assertThrows(PolicyRefusal.class, () -> h.field.gesture(foreign));
      assertEquals(before, h.scope.usage());
      assertEquals(other, foreign.usage());
    }
  }

  @Test
  void ownerContextShutdownRetiresAnActiveProposalWithoutCallingClosedOwnerServices()
      throws Exception {
    try (var h = new Host()) {
      var gesture = driver(h.field.gesture(h.scope));
      applied(gesture.begin(16));
      var read = gesture.state();
      var disclosure = read.disclosure();
      assertDoesNotThrow(h.context::close);
      assertFalse(disclosure.allowed());
      assertThrows(PolicyRefusal.class, read::snapshot);
      assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
      var usage = h.scope.usage();
      assertEquals(0, usage.scopes());
      assertEquals(0, usage.states());
      assertEquals(0, usage.projections());
      assertEquals(0, usage.dependencies());
      assertEquals(0, usage.closeHooks());
      assertEquals(0, usage.stateBytes());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void localToolUsesNoDocumentAndItsOriginalCellRemainsTheOnlyValue() {
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var local = scope.local(new ViewStateKey<>(DocumentId.parse("test:tool"), NUMBER), 7);
      try (var gesture = driver(UiGestures.local(scope, local, NUMBER))) {
        applied(gesture.begin(16));
        applied(gesture.update(32));
        assertEquals(7, local.snapshot().value());
        applied(gesture.cancel());
        assertEquals(7, local.snapshot().value());
        applied(gesture.begin(16));
        applied(gesture.commit());
        assertEquals(16, local.snapshot().value());
        assertEquals(UiValueGesture.Phase.COMMITTED, gesture.state().snapshot().value().phase());
        assertEquals("gesture.commit_applied", refusal(gesture.cancel()));
        assertEquals(16, local.snapshot().value());
        applied(gesture.begin(32));
        local.replace(17);
        assertEquals("gesture.stale", refusal(gesture.commit()));
        assertEquals(17, local.snapshot().value());
      }
    }
  }

  @Test
  void invalidOrOversizedProposalKeepsTheLastAdmittedStateAndLocalSchemaStillChecksCommit() {
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var type = ValueTypes.text(12000);
      var local =
          scope.local(
              new ViewStateKey<>(DocumentId.parse("test:tool"), ValueTypes.text(8)), "start");
      try (var gesture = driver(UiGestures.local(scope, local, type))) {
        applied(gesture.begin("small"));
        assertEquals("gesture.proposal_budget", refusal(gesture.update("z".repeat(10000))));
        assertEquals("gesture.proposal_budget", refusal(gesture.update("😀".repeat(2100))));
        assertEquals("small", gesture.state().snapshot().value().proposal().orElseThrow());
        assertEquals("start", local.snapshot().value());
        applied(gesture.update("too long for actual cell"));
        assertInstanceOf(UiActionResult.Refused.class, gesture.commit());
        assertEquals("start", local.snapshot().value());
        assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      }
    }
  }

  @Test
  void reloadAndNewNativeInputEpochRefuseEvenWhenTheVisibleNumberIsUnchanged() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      h.input = Optional.of(new FieldFrontend.Input("7", 1, 1, 1, true, false));
      h.refresh();
      applied(gesture.begin(16));
      h.input = Optional.of(new FieldFrontend.Input("7", 2, 1, 1, true, false));
      h.refresh();
      assertEquals("gesture.stale", refusal(gesture.commit()));
      applied(gesture.begin(17));
      done(h.actions.load(EntryPoint.GUI));
      h.refresh();
      assertEquals("gesture.stale", refusal(gesture.commit()));
      assertEquals("7", h.raw(COUNT));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void rejectedBeginAndInvalidUpdateKeepThePreviousProposalAndDeclaredDomain() throws Exception {
    try (var h = new Host();
        var gesture = driver(h.field.gesture(h.scope))) {
      applied(gesture.begin(16));
      assertEquals("gesture.active", refusal(gesture.begin(32)));
      assertEquals(16, gesture.state().snapshot().value().proposal().orElseThrow());
      assertEquals("gesture.value_invalid", refusal(gesture.update(101)));
      var state = gesture.state().snapshot().value();
      assertEquals(UiValueGesture.Phase.ACTIVE, state.phase());
      assertEquals(16, state.proposal().orElseThrow());
      assertEquals("gesture.value_invalid", state.report().issues().getFirst().code());
      assertEquals("7", h.raw(COUNT));
      applied(gesture.cancel());
    }
  }

  @Test
  void stateAdmissionFailureReleasesOnlyPartialControllerResources() {
    var limits = new UiLimits(16, 8, 1, 8, 16, 16, 4096);
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, limits)) {
      var local = scope.local(new ViewStateKey<>(DocumentId.parse("test:tool"), NUMBER), 7);
      var before = scope.usage();
      assertThrows(PolicyRefusal.class, () -> UiGestures.local(scope, local, NUMBER));
      assertEquals(before, scope.usage());
      assertEquals(7, local.snapshot().value());
    }
  }

  @Test
  void structuralFieldsAreExplicitlyUnsupportedWithoutReplacingTheirChildren() throws Exception {
    try (var h = new Host();
        var field = FieldBinding.bind(h.scope, h.actions, FieldPath.ROOT, TYPE);
        var gesture = driver(field.gesture(h.scope))) {
      assertEquals("gesture.scalar_required", refusal(gesture.begin(new Profile(16, 2))));
      assertEquals("7", h.raw(COUNT));
      assertEquals("2", h.raw(OTHER));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void explicitRecordSamplesCommitThroughOneExactOwnerEditAndUndo() throws Exception {
    try (var h = new Host();
        var field = recordField(h);
        var gesture =
            driver(
                field.recordGesture(
                    h.scope,
                    java.util.List.of(
                        FieldKey.of("count", NUMBER), FieldKey.of("other", NUMBER))))) {
      applied(gesture.begin(new Profile(7, 2)));
      for (int i = 8; i <= 30; i++) applied(gesture.update(new Profile(i, i - 5)));
      assertEquals("7", h.raw(COUNT));
      assertEquals("2", h.raw(OTHER));
      assertFalse(h.actions.view().dirty());
      done(assertInstanceOf(UiActionResult.Pending.class, gesture.commit()).operation());
      h.refresh();
      assertEquals("30", h.raw(COUNT));
      assertEquals("25", h.raw(OTHER));
      done(h.actions.undo(EntryPoint.GUI));
      h.refresh();
      assertEquals("7", h.raw(COUNT));
      assertEquals("2", h.raw(OTHER));
      assertFalse(h.actions.view().dirty());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void queuedRecordCommitRefusesOvertakingEditAndRetiresAllPresentationResources()
      throws Exception {
    try (var h = new Host();
        var field = recordField(h)) {
      var usage = h.scope.usage();
      try (var gesture =
          driver(field.recordGesture(h.scope, java.util.List.of(FieldKey.of("count", NUMBER))))) {
        applied(gesture.begin(new Profile(16, 2)));
        h.queue.hold = true;
        var pending = assertInstanceOf(UiActionResult.Pending.class, gesture.commit());
        var overtaking = h.actor.setRaw(OTHER, "9");
        h.queue.drain();
        overtaking.toCompletableFuture().join();
        assertEquals(OperationSnapshot.State.REFUSED, pending.operation().snapshot().state());
        assertEquals(
            "edit.stale_target",
            pending.operation().snapshot().report().issues().getFirst().code());
        assertEquals("7", h.raw(COUNT));
        assertEquals("9", h.raw(OTHER));
      }
      assertEquals(usage, h.scope.usage());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void recordGestureCannotChangeUnselectedFieldsOrAnAlreadyChangedRevision() throws Exception {
    try (var h = new Host();
        var field = recordField(h);
        var gesture =
            driver(field.recordGesture(h.scope, java.util.List.of(FieldKey.of("count", NUMBER))))) {
      applied(gesture.begin(new Profile(7, 2)));
      applied(gesture.update(new Profile(16, 9)));
      assertEquals("gesture.record_unselected", refusal(gesture.commit()));
      assertEquals("7", h.raw(COUNT));
      assertEquals("2", h.raw(OTHER));
      applied(gesture.begin(new Profile(7, 2)));
      applied(gesture.update(new Profile(16, 2)));
      h.edit(OTHER, "9");
      assertEquals("gesture.stale", refusal(gesture.commit()));
      assertEquals("7", h.raw(COUNT));
      assertEquals("9", h.raw(OTHER));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void recordChildReadinessIsObservedAndUnknownFrontendsDoNotGrantEditing() throws Exception {
    try (var h = new Host();
        var field = recordField(h);
        var gesture =
            driver(field.recordGesture(h.scope, java.util.List.of(FieldKey.of("count", NUMBER))));
        var unknown =
            FieldBinding.bind(h.scope, h.actions, FieldPath.ROOT, TYPE, h.field.frontend());
        var unsupported =
            driver(
                unknown.recordGesture(h.scope, java.util.List.of(FieldKey.of("count", NUMBER))))) {
      assertEquals(
          "field.record_frontend_unsupported", refusal(unsupported.begin(new Profile(7, 2))));
      applied(gesture.begin(new Profile(7, 2)));
      h.recordEditable = false;
      h.refresh();
      assertEquals(UiValueGesture.Phase.REFUSED, gesture.state().snapshot().value().phase());
      assertTrue(gesture.state().snapshot().value().proposal().isEmpty());
      assertEquals("test.record_readonly", refusal(gesture.commit()));
      assertEquals("7", h.raw(COUNT));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void recordInvalidRawAndPendingFrontendInputAreRetainedInsteadOfReplaced() throws Exception {
    try (var h = new Host();
        var field = recordField(h);
        var gesture =
            driver(field.recordGesture(h.scope, java.util.List.of(FieldKey.of("count", NUMBER))))) {
      h.edit(OTHER, "broken");
      assertEquals("gesture.record_input_invalid", refusal(gesture.begin(new Profile(7, 2))));
      assertEquals("broken", h.raw(OTHER));
      h.edit(OTHER, "2");
      h.input = Optional.of(new FieldFrontend.Input("7", 1, 1, 1, false, true));
      h.refresh();
      assertEquals("gesture.input_pending", refusal(gesture.begin(new Profile(7, 2))));
      assertEquals("7", h.raw(COUNT));
      assertEquals("2", h.raw(OTHER));
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void recordSelectionChecksExactTypesBeforeAllocatingControllerState() throws Exception {
    try (var h = new Host();
        var field = recordField(h)) {
      var usage = h.scope.usage();
      assertEquals(
          "gesture.record_field_mismatch",
          assertThrows(
                  PolicyRefusal.class,
                  () ->
                      field.recordGesture(
                          h.scope,
                          java.util.List.of(FieldKey.of("count", ValueTypes.integer(0, 100)))))
              .report()
              .issues()
              .getFirst()
              .code());
      assertThrows(
          IllegalArgumentException.class, () -> field.recordGesture(h.scope, java.util.List.of()));
      assertThrows(
          IllegalArgumentException.class,
          () ->
              field.recordGesture(
                  h.scope,
                  java.util.List.of(FieldKey.of("count", NUMBER), FieldKey.of("count", NUMBER))));
      assertEquals(usage, h.scope.usage());
      assertArrayEquals(h.source, Files.readAllBytes(h.file));
    }
  }

  @Test
  void anUnexpectedCommitExceptionRemainsUnconfirmedAndCannotBeAutomaticallyRetried() {
    var fail = new java.util.concurrent.atomic.AtomicBoolean();
    ValueType<Integer> actual =
        new ValueType<>() {
          public com.mojang.serialization.Codec<Integer> codec() {
            return NUMBER.codec();
          }

          public ValueShape shape() {
            return NUMBER.shape();
          }

          public SnapshotPolicy<Integer> snapshotPolicy() {
            return (value, context) -> {
              if (fail.get()) throw new IllegalStateException("Actual cell snapshot failure");
              return value;
            };
          }
        };
    try (var context =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(context, UiLimits.STANDARD)) {
      var local = scope.local(new ViewStateKey<>(DocumentId.parse("test:tool"), actual), 7);
      try (var gesture = driver(UiGestures.local(scope, local, NUMBER))) {
        applied(gesture.begin(16));
        fail.set(true);
        assertThrows(IllegalStateException.class, gesture::commit);
        fail.set(false);
        var state = gesture.state().snapshot().value();
        assertEquals(UiValueGesture.Phase.SUBMITTING, state.phase());
        assertEquals("gesture.commit_unknown", state.report().issues().getFirst().code());
        assertFalse(state.report().complete());
        assertEquals("gesture.commit_pending", refusal(gesture.begin(32)));
        assertEquals("gesture.commit_requested", refusal(gesture.cancel()));
        assertEquals(
            "gesture.commit_unknown",
            gesture.state().snapshot().value().report().issues().getFirst().code());
        assertFalse(gesture.state().snapshot().value().report().complete());
        assertEquals(7, local.snapshot().value());
      }
    }
  }
}
