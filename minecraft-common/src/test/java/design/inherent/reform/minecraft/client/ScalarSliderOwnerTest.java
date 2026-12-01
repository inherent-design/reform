package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.ScalarSliderParts;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Original non-settings history ownership through native parts; not a physical-input proof. */
class ScalarSliderOwnerTest {
  private static final ValueType<Double> NUMBER =
      ValueTypes.numericDisplay(
          ValueTypes.decimal(0, 100), NumericDisplay.percentStored().withSlider());
  private static final UiText LABEL = UiText.of(Component.literal("Amount"));
  private static final UiText HELP =
      UiText.of(Component.literal("Release to edit the original key."));

  private record Stamp(UUID scene, long revision) {}

  private static final class Owner implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Double>> key =
        new UiReadKey<>(
            DocumentId.parse("test:slider_original_key"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            256,
            ignored -> 96);
    final UiReadKey<Boolean> editKey =
        new UiReadKey<>(
            DocumentId.parse("test:slider_original_editing"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32,
            ignored -> 1);
    final UiLocal<Integer> unrelatedUi =
        root.local(
            new ViewStateKey<>(DocumentId.parse("test:unrelated_ui"), ValueTypes.integer(0, 1)), 0);
    final ArrayDeque<Double> undo = new ArrayDeque<>();
    UiObservation<UiValueGesture.OwnedValue<Stamp, Double>> publication;
    UiObservation<Boolean> editPublication;
    UiDisclosure readGrant = grant();
    final UiRead<UiValueGesture.OwnedValue<Stamp, Double>> read;
    final UiRead<Boolean> editing;
    final UiRead<ScalarSliderParts.Tuning> tuning;
    final List<UiRead<?>> declared;
    UUID scene = UUID.randomUUID();
    long revision = 1, publicationRevision;
    double amount = 7.25, unrelated = 91;
    int calls, dependencyCalls;
    boolean readable = true, editable = true, readUndeclared, writeInReadiness, failAfterEntry;
    UiValueGesture.OwnerEdit<Stamp, Double> received;

    Owner() {
      publish();
      read =
          root.observe(
              key,
              new UiRead<>() {
                public UiObservation<UiValueGesture.OwnedValue<Stamp, Double>> snapshot() {
                  return publication;
                }

                public UiDisclosure disclosure() {
                  return readGrant;
                }
              });
      editing = root.observe(editKey, () -> editPublication);
      declared = new ArrayList<>(List.of(read, editing));
      tuning =
          root.derive(
              new UiReadKey<>(
                  DocumentId.parse("test:slider_owner_tuning"),
                  SnapshotPolicy.immutable(),
                  SnapshotContext.Limits.CONFIGURATION,
                  128,
                  ignored -> 64),
              List.of(),
              ignored -> ScalarSliderParts.Tuning.DEFAULT);
    }

    Stamp stamp() {
      return new Stamp(scene, revision);
    }

    UiDisclosure grant() {
      return UiDisclosure.capture(
          () -> {
            if (!readable) throw new PolicyRefusal("owner.read_denied", "The key is private.");
          });
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              key.capture(new UiValueGesture.OwnedValue<>(stamp(), amount)), ++publicationRevision);
      editPublication =
          new UiObservation.Available<>(editKey.capture(editable), publicationRevision);
    }

    void refresh() {
      publish();
      root.refreshObservations();
    }

    UiCommand<UiValueGesture.OwnerEdit<Stamp, Double>> command() {
      return new UiCommand<>() {
        public List<UiRead<?>> dependencies() {
          dependencyCalls++;
          return declared;
        }

        public UiAvailability availability() {
          read.snapshot().value();
          if (readUndeclared) unrelatedUi.snapshot();
          if (writeInReadiness) unrelatedUi.replace(1);
          return editing.snapshot().value()
              ? UiAvailability.READY
              : UiAvailability.blocked("owner.edit_denied", "The key is read-only.");
        }

        public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Double> edit) {
          calls++;
          received = edit;
          if (!readable || !editable || !stamp().equals(edit.stamp()))
            return new UiActionResult.Refused(
                new PolicyRefusal("owner.stale_key", "Select the current key again.").report(),
                Optional.empty());
          undo.push(amount);
          amount = edit.value();
          revision++;
          if (failAfterEntry)
            throw new IllegalStateException("Outcome after owner entry is unknown");
          return new UiActionResult.Applied();
        }
      };
    }

    ScalarSliderParts.Control<Double> control() {
      return ScalarSliderParts.owner(LABEL, HELP, NUMBER, read, command(), tuning).attach(root);
    }

    public void close() {
      root.close();
      context.close();
    }
  }

  private static void applied(UiActionResult result) {
    assertInstanceOf(UiActionResult.Applied.class, result);
  }

  @Test
  void manySamplesCommitOneOriginalOwnerEditAndCancellationEntersNone() {
    try (var owner = new Owner()) {
      var control = owner.control();
      assertEquals("percent", control.presentation().unitId());
      assertEquals("7.25", control.presentation().canonical());
      var original = owner.stamp();
      var capture = control.begin().capture().orElseThrow();
      for (int i = 0; i <= 80; i++) applied(control.slide(capture, i / 100d));
      assertEquals(7.25, owner.amount);
      assertEquals(0, owner.calls);
      applied(control.commit(capture));
      assertEquals(new UiValueGesture.OwnerEdit<>(original, 80d), owner.received);
      assertEquals(1, owner.calls);
      assertEquals(1, owner.undo.size());
      owner.refresh();
      var cancelled = control.begin().capture().orElseThrow();
      applied(control.step(cancelled, -1));
      applied(control.cancel(cancelled));
      assertEquals(80, owner.amount);
      assertEquals(1, owner.calls);
      owner.amount = owner.undo.pop();
      owner.revision++;
      owner.refresh();
      assertEquals("7.25", control.presentation().canonical());
      assertEquals(91, owner.unrelated);
    }
  }

  @Test
  void editReadinessIsProjectedAndRestorationCannotReviveAnOldCapture() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .40));
      owner.editable = false;
      owner.refresh();
      assertFalse(control.presentation().availability().available());
      assertEquals(
          "owner.edit_denied",
          control.presentation().availability().report().issues().getFirst().code());
      assertEquals("7.25", control.presentation().canonical());
      assertInstanceOf(UiActionResult.Refused.class, control.commit(capture));
      owner.editable = true;
      owner.refresh();
      assertTrue(control.presentation().availability().available());
      assertThrows(PolicyRefusal.class, () -> control.slide(capture, .90));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void equivalentPublicationPreservesTheOriginalCaptureAndExactStamp() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var original = owner.stamp();
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .40));
      owner.refresh();
      applied(control.step(capture, 1));
      applied(control.commit(capture));
      assertEquals(new UiValueGesture.OwnerEdit<>(original, 41d), owner.received);
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void finalActualOwnerRejectsRevisionReplacementBeforeCacheRefresh() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .40));
      owner.revision++;
      assertInstanceOf(UiActionResult.Refused.class, control.commit(capture));
      assertEquals(1, owner.calls);
      assertEquals(7.25, owner.amount);
      assertTrue(owner.undo.isEmpty());
    }
  }

  @Test
  void declaredReadinessVectorIsCapturedOnceWithoutBorrowingASecondSource() {
    try (var owner = new Owner()) {
      var control = owner.control();
      assertEquals(1, owner.dependencyCalls);
      owner.declared.clear();
      var capture = control.begin().capture().orElseThrow();
      applied(control.step(capture, 1));
      applied(control.commit(capture));
      assertEquals(1, owner.dependencyCalls);
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void undeclaredReadsAndPresentationWritesRemainRefused() {
    for (boolean write : new boolean[] {false, true})
      try (var owner = new Owner()) {
        owner.readUndeclared = !write;
        owner.writeInReadiness = write;
        var control = owner.control();
        assertThrows(PolicyRefusal.class, control::presentation);
        assertThrows(PolicyRefusal.class, control::begin);
        assertEquals(0, owner.unrelatedUi.snapshot().value());
        assertEquals(0, owner.calls);
      }
  }

  @Test
  void foreignRootReadinessRefusesAndReleasesFailedAttachmentResources() {
    try (var owner = new Owner();
        var foreign = new Owner()) {
      owner.declared.add(foreign.editing);
      var before = owner.root.usage();
      assertThrows(PolicyRefusal.class, owner::control);
      assertEquals(before, owner.root.usage());
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void duplicateCommandDependenciesStillRefuseWithoutWeakeningTheKernelGuard() {
    try (var owner = new Owner()) {
      owner.declared.add(owner.editing);
      var before = owner.root.usage();
      assertThrows(PolicyRefusal.class, owner::control);
      assertEquals(before, owner.root.usage());
      assertEquals(0, owner.calls);
      assertEquals(7.25, owner.amount);
    }
  }

  @Test
  void privateReadWithdrawalRetiresCaptureAndOldCallbacksCannotRevive() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .40));
      owner.readable = false;
      owner.root.refreshObservations();
      assertThrows(PolicyRefusal.class, control::presentation);
      owner.readable = true;
      owner.readGrant = owner.grant();
      owner.refresh();
      assertThrows(PolicyRefusal.class, () -> control.slide(capture, .90));
      assertEquals(0, owner.calls);
      owner.root.close();
      assertThrows(PolicyRefusal.class, control::presentation);
      assertInstanceOf(UiActionResult.Refused.class, control.commit(capture));
    }
  }

  @Test
  void uncertainEnteredEditDisablesTheControlWithoutRetryOrCancellationAsUndo() {
    try (var owner = new Owner()) {
      var control = owner.control();
      var capture = control.begin().capture().orElseThrow();
      applied(control.slide(capture, .40));
      owner.failAfterEntry = true;
      assertThrows(IllegalStateException.class, () -> control.commit(capture));
      assertEquals(40, owner.amount);
      assertFalse(control.presentation().availability().available());
      assertInstanceOf(UiActionResult.Refused.class, control.cancel(capture));
      assertInstanceOf(UiActionResult.Refused.class, control.commit(capture));
      assertEquals(1, owner.calls);
      assertEquals(1, owner.undo.size());
    }
  }
}
