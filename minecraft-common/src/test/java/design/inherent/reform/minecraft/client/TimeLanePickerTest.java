package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.*;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.operation.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Actual captured-frame selection, without a second owner or a native-input claim. */
class TimeLanePickerTest {
  private static final TimeCurve.Domain TICKS = new TimeCurve.Domain("test:picker_ticks");

  private record Stamp(UUID owner, long revision) {}

  private static final class Owner implements AutoCloseable {
    final OwnerContext context =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final UiScope root = UiScope.borrow(context, UiLimits.STANDARD);
    final Parameter<Double> parameter =
        new Parameter<>(
            "test:brightness", ValueTypes.decimal(0, 10), 1d, Set.of(TimeCurve.Interpolation.STEP));
    final UiReadKey<UiTimeLane.Source<Stamp>> key =
        new UiReadKey<>(
            DocumentId.parse("test:picker_source"),
            SnapshotPolicy.immutable(),
            SnapshotContext.Limits.CONFIGURATION,
            32768,
            value -> 256 + value.lane().entries().size() * 128L);
    final TimeLane lane =
        TimeLane.prepare(
            TICKS,
            IntStream.range(0, 130)
                .mapToObj(
                    i ->
                        new TimeLane.Entry(
                            "key:" + i,
                            new TimeCurve.Key(2 + i * 1e-6, 5, TimeCurve.Interpolation.STEP)))
                .toList(),
            Set.of(TimeCurve.Interpolation.STEP));
    final UUID identity = UUID.randomUUID();
    long revision = 1;
    int reads, calls;
    boolean readable = true, failAfterEntry;
    String selected = "key:0";
    UiActionResult result = new UiActionResult.Applied();
    final UiDisclosure grant =
        UiDisclosure.capture(
            () -> {
              if (!readable) throw new PolicyRefusal("owner.private", "This lane is private.");
            });
    final UiRead<UiTimeLane.Source<Stamp>> read =
        root.observe(
            key,
            new UiRead<>() {
              public UiObservation<UiTimeLane.Source<Stamp>> snapshot() {
                reads++;
                return new UiObservation.Available<>(
                    key.capture(
                        new UiTimeLane.Source<>(
                            parameter, new Stamp(identity, revision), lane, Optional.of(selected))),
                    revision);
              }

              public UiDisclosure disclosure() {
                return grant;
              }
            });
    final UiTimeLane<Stamp> control =
        new UiTimeLane<>(
            root,
            parameter,
            read,
            new UiCommand<>() {
              public UiAvailability availability() {
                return UiAvailability.READY;
              }

              public UiActionResult invoke(UiTimeLane.Selection<Stamp> request) {
                calls++;
                if (!request.stamp().equals(new Stamp(identity, revision)))
                  return new UiActionResult.Refused(
                      new PolicyRefusal("owner.stale", "Changed lane.").report(), Optional.empty());
                if (result instanceof UiActionResult.Applied) selected = request.keyId();
                if (failAfterEntry)
                  throw new IllegalStateException("Entered selection outcome unavailable");
                return result;
              }
            });

    TimeLanePicker picker() {
      var plane = new TimeLane.Plane(new TimeLane.Viewport(TICKS, 0, 10, 100), 0, 10, 100);
      return picker(control, plane);
    }

    private static <S> TimeLanePicker picker(UiTimeLane<S> control, TimeLane.Plane plane) {
      var attempt = control.capture(plane, 64);
      if (attempt instanceof UiProjectionAttempt.Value<UiTimeLane<S>.Frame> value)
        return new TimeLanePicker(value.value(), 20, 50, 5, 8);
      return fail("Expected readable original lane: " + attempt);
    }

    public void close() {
      root.close();
      context.close();
    }
  }

  @Test
  void pagingReachesTheLastActualHitWithoutReadingOrEnteringTheOwner() {
    try (var owner = new Owner();
        var picker = owner.picker()) {
      int reads = owner.reads;
      assertEquals(130, picker.total());
      assertEquals(8, picker.rows().size());
      var first = picker.rows().getFirst().choice();
      picker.move(TimeLanePicker.Move.LAST);
      assertEquals(128, picker.start());
      assertEquals(
          List.of("key:128", "key:129"),
          picker.rows().stream().map(row -> row.point().entry().id()).toList());
      assertInstanceOf(UiActionResult.Refused.class, picker.choose(first));
      picker.resize(1);
      assertEquals("key:129", picker.rows().getFirst().point().entry().id());
      picker.move(TimeLanePicker.Move.PREVIOUS_PAGE);
      assertEquals("key:128", picker.rows().getFirst().point().entry().id());
      picker.move(TimeLanePicker.Move.FIRST);
      picker.move(TimeLanePicker.Move.NEXT);
      picker.move(TimeLanePicker.Move.NEXT_PAGE);
      assertEquals(2, picker.cursor());
      assertEquals(reads, owner.reads);
      assertEquals(0, owner.calls);
      assertEquals("key:0", owner.selected);
    }
  }

  @Test
  void remeasuringKeepsTheInspectedKeyButRetiresOldPageOffers() {
    try (var owner = new Owner();
        var picker = owner.picker()) {
      picker.move(TimeLanePicker.Move.NEXT);
      var old = picker.inspected();
      picker.resize(3);
      assertEquals(1, picker.cursor());
      assertEquals("key:1", picker.rows().get(1).point().entry().id());
      assertEquals(3, picker.rows().size());
      assertInstanceOf(UiActionResult.Refused.class, picker.choose(old));
      assertEquals(0, owner.calls);
      for (int size : new int[] {0, 9, Integer.MAX_VALUE})
        assertThrows(IllegalArgumentException.class, () -> picker.resize(size));
      assertEquals(1, picker.cursor());
      assertEquals(3, picker.rows().size());
      assertSame(owner.result, picker.choose(picker.inspected()));
      assertEquals("key:1", owner.selected);
      assertEquals(1, owner.calls);
    }
  }

  @Test
  void exactDisplayedChoiceEntersTheOriginalCommandOnceAndCannotBeRetargeted() {
    try (var owner = new Owner();
        var other = owner.picker()) {
      var picker = owner.picker();
      try {
        assertInstanceOf(UiActionResult.Refused.class, picker.choose(other.inspected()));
        picker.move(TimeLanePicker.Move.LAST);
        var choice = picker.inspected();
        assertSame(owner.result, picker.choose(choice));
        assertEquals("key:129", owner.selected);
        assertEquals(1, owner.calls);
        assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
        assertEquals(1, owner.calls);
        picker.close();
        assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
        assertEquals(1, owner.calls);
      } finally {
        picker.close();
      }
    }
  }

  @Test
  void staleOrWithdrawnOriginalFramesNeverEnterSelection() {
    try (var owner = new Owner();
        var picker = owner.picker()) {
      var choice = picker.inspected();
      owner.revision++;
      owner.root.refreshObservations();
      assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
      assertEquals(0, owner.calls);
      owner.readable = false;
      assertFalse(picker.readable());
      assertThrows(PolicyRefusal.class, picker::rows);
      assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
      assertEquals(0, owner.calls);
    }
  }

  @Test
  void originalRefusalAndUnknownOutcomeAreNotRewrittenOrAutomaticallyRepeated() {
    try (var owner = new Owner();
        var picker = owner.picker()) {
      owner.result =
          new UiActionResult.Refused(
              new PolicyRefusal("owner.refused", "Not selected.").report(), Optional.empty());
      assertSame(owner.result, picker.choose(picker.inspected()));
      assertEquals(TimeLanePicker.Stage.READY, picker.stage());
      assertEquals("key:0", owner.selected);
      owner.result = new UiActionResult.Applied();
      owner.failAfterEntry = true;
      picker.move(TimeLanePicker.Move.LAST);
      var choice = picker.inspected();
      assertThrows(IllegalStateException.class, () -> picker.choose(choice));
      assertEquals("key:129", owner.selected);
      assertEquals(TimeLanePicker.Stage.UNKNOWN, picker.stage());
      assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
      assertEquals(2, owner.calls);
    }
  }

  @Test
  void closingARequestedSelectionDoesNotCancelTheActualOwnerOperation() {
    try (var owner = new Owner();
        var operations =
            new OperationScope(
                owner.context,
                owner.context.access(() -> true, () -> true),
                OperationScope.Limits.STANDARD)) {
      var picker = owner.picker();
      try {
        var descriptor =
            new OperationDescriptor<Integer, String>(
                DocumentId.parse("test:picker_selection"),
                ValueTypes.integer(0, 10),
                OwnerContext.Right.READ,
                Set.of(OperationDescriptor.Effect.INSPECT),
                Set.of(OperationDescriptor.EntryPoint.GUI));
        var work = new CompletableFuture<String>();
        operations.register(descriptor, (running, input) -> work);
        operations.freeze();
        var actual = operations.submit(descriptor, OperationDescriptor.EntryPoint.GUI, 0);
        owner.result = new UiActionResult.Pending(actual);
        var choice = picker.inspected();
        assertSame(owner.result, picker.choose(choice));
        assertEquals(TimeLanePicker.Stage.REQUESTED, picker.stage());
        assertInstanceOf(UiActionResult.Refused.class, picker.choose(choice));
        assertEquals(1, owner.calls);
        picker.close();
        assertFalse(work.isDone());
        work.complete("selected");
        assertTrue(work.isDone());
      } finally {
        picker.close();
      }
    }
  }
}
