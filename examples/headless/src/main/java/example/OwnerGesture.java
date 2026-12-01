package example;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiAvailability;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiGestures;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiObservation;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiReadKey;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.presentation.ui.UiValueGesture;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.UUID;

/** A standalone history owner consumes only the packaged public API, without settings or a game. */
final class OwnerGesture {
  record Stamp(UUID target, long revision) {}

  private static final class Owner
      implements UiRead<UiValueGesture.OwnedValue<Stamp, Integer>>,
          UiCommand<UiValueGesture.OwnerEdit<Stamp, Integer>> {
    final UUID target = UUID.randomUUID();
    final UiReadKey<UiValueGesture.OwnedValue<Stamp, Integer>> key =
        new UiReadKey<>(
            DocumentId.parse("example:owner_amount"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            512,
            ignored -> 128);
    final ArrayDeque<Integer> history = new ArrayDeque<>();
    long revision = 1, publicationRevision;
    int amount = 7, calls;
    UiObservation<UiValueGesture.OwnedValue<Stamp, Integer>> publication;

    Owner() {
      publish();
    }

    void publish() {
      publication =
          new UiObservation.Available<>(
              key.capture(new UiValueGesture.OwnedValue<>(new Stamp(target, revision), amount)),
              ++publicationRevision);
    }

    public UiObservation<UiValueGesture.OwnedValue<Stamp, Integer>> snapshot() {
      return publication;
    }

    public UiAvailability availability() {
      return UiAvailability.READY;
    }

    public UiActionResult invoke(UiValueGesture.OwnerEdit<Stamp, Integer> edit) {
      calls++;
      if (!new Stamp(target, revision).equals(edit.stamp()))
        return new UiActionResult.Refused(
            new PolicyRefusal("example.stale_key", "Select the current original key.").report(),
            Optional.empty());
      if (edit.value() < 0 || edit.value() > 100)
        throw new IllegalArgumentException("The owner requires an amount from 0 through 100");
      history.addLast(amount);
      amount = edit.value();
      revision++;
      publish();
      return new UiActionResult.Applied();
    }

    void undo() {
      amount = history.removeLast();
      revision++;
      publish();
    }
  }

  static void verify() {
    try (var host =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var scope = UiScope.borrow(host, UiLimits.STANDARD)) {
      var owner = new Owner();
      var read = scope.observe(owner.key, owner);
      try (var gesture = UiGestures.owner(scope, read, ValueTypes.integer(0, 100), owner)) {
        var capture = gesture.begin(owner.amount).capture().orElseThrow();
        for (int value = 8; value <= 32; value++)
          require(
              gesture.update(capture, value) instanceof UiActionResult.Applied,
              "A valid proposal was refused");
        require(owner.amount == 7 && owner.calls == 0, "Local samples entered the owner");
        owner.publish();
        scope.refreshObservations();
        require(
            gesture.update(capture, 32) instanceof UiActionResult.Applied,
            "An unchanged owner publication cancelled the original capture");
        require(
            gesture.commit(capture) instanceof UiActionResult.Applied,
            "The original owner refused its current stamp");
        require(
            owner.amount == 32 && owner.calls == 1 && owner.history.size() == 1,
            "One gesture did not produce one owner history entry");
        owner.undo();
        scope.refreshObservations();
        require(owner.amount == 7, "Original owner Undo did not restore the value");
        capture = gesture.begin(owner.amount).capture().orElseThrow();
        owner.revision++;
        owner.publish();
        require(
            gesture.commit(capture) instanceof UiActionResult.Refused,
            "Final owner admission accepted an equal-valued stale target");
        require(owner.amount == 7 && owner.history.isEmpty(), "Stale commit changed owner history");
      }
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }

  private OwnerGesture() {}
}
