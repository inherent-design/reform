package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.value.SnapshotContext;
import design.inherent.reform.value.SnapshotPolicy;
import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Actual mounted dispatch admission across deferred work; no native client or painting. */
class MountedTransportDispatchTest {
  private static final ExactTime.Domain TICKS =
      new ExactTime.Domain(
          ExactTime.Unit.REPLAY_TICKS, new TimeCurve.Domain("test:mounted_transport"));

  private static ExactTime time(long value) {
    return ExactTime.of(TICKS, value, 1);
  }

  private static final class Fixture implements AutoCloseable {
    final OwnerContext owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
    final List<Runnable> deferred = new ArrayList<>();
    final List<UiTimeTransport.Seek<UUID>> calls = new ArrayList<>();
    final UiReadKey<UiTimeTransport.Source<UUID>> sourceKey = key("test:mounted_source");
    final UiReadKey<TimeTransportParts.Window> windowKey = key("test:mounted_window");
    UUID stamp = UUID.randomUUID();
    long publication = 1;
    boolean ready = true;
    final MountedUiTree tree;
    Object token;

    Fixture() throws ReflectiveOperationException {
      this(false);
    }

    Fixture(boolean focusFallback) throws ReflectiveOperationException {
      tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var source =
                    scope.observe(
                        sourceKey,
                        () ->
                            new UiObservation.Available<>(
                                sourceKey.capture(
                                    new UiTimeTransport.Source<>(
                                        stamp,
                                        TICKS,
                                        Optional.of(time(2)),
                                        Optional.empty(),
                                        Optional.empty())),
                                publication));
                var window =
                    scope.observe(
                        windowKey,
                        () ->
                            new UiObservation.Available<>(
                                windowKey.capture(new TimeTransportParts.Window(TICKS, 0, 10, 80)),
                                1));
                var command =
                    new UiCommand<UiTimeTransport.Seek<UUID>>() {
                      public UiAvailability availability() {
                        return ready
                            ? UiAvailability.READY
                            : UiAvailability.blocked(
                                "test.unavailable", "Transport is unavailable.");
                      }

                      public UiActionResult invoke(UiTimeTransport.Seek<UUID> request) {
                        calls.add(request);
                        return new UiActionResult.Applied();
                      }
                    };
                var transport =
                    Views.timeTransport(
                        "transport",
                        new TimeTransportParts<>(
                            UiText.of(Component.literal("Transport")),
                            UiText.of(Component.empty()),
                            TICKS,
                            source,
                            command,
                            window,
                            value -> DecodedValue.success(time(Math.round(value))),
                            time(1),
                            time(1)));
                return focusFallback
                    ? Views.focusRegion("transport-region", "transport", List.of(transport))
                    : transport;
              },
              "original");
      if (tree.failure().isPresent())
        throw new AssertionError(
            "Original mounted transport failed to project", tree.failure().orElseThrow());
      attach();
    }

    <T> UiReadKey<T> key(String id) {
      return new UiReadKey<>(
          DocumentId.parse(id),
          SnapshotPolicy.immutable(),
          SnapshotContext.Limits.CONFIGURATION,
          4096,
          ignored -> 1024);
    }

    void attach() {
      // Isolate the real attachment fence without entering native construction or bypassing its
      // client-thread guard. The separate packaged fixture covers actual root/native callbacks.
      try {
        token = new Object();
        var attachment = MountedUiTree.class.getDeclaredField("attachment");
        attachment.setAccessible(true);
        attachment.set(tree, token);
        var attached = MountedUiTree.class.getDeclaredField("attached");
        attached.setAccessible(true);
        attached.setBoolean(tree, true);
      } catch (ReflectiveOperationException failure) {
        throw new AssertionError(failure);
      }
    }

    @SuppressWarnings("unchecked")
    void queue() throws ReflectiveOperationException {
      var row = tree.snapshot().getFirst();
      Object node = row.node();
      var field = node.getClass().getDeclaredField("transportFrame");
      field.setAccessible(true);
      var frame = (UiTimeTransport<UUID>.Frame) field.get(node);
      var method =
          MountedUiTree.class.getDeclaredMethod(
              "dispatch",
              Object.class,
              node.getClass(),
              UiDisclosure.class,
              java.util.function.Function.class,
              Runnable.class,
              Runnable.class,
              java.util.function.BooleanSupplier.class);
      method.setAccessible(true);
      java.util.function.Function<Runnable, Runnable> guard = work -> () -> deferred.add(work);
      java.util.function.BooleanSupplier retained =
          () ->
              tree.snapshot().stream()
                  .anyMatch(
                      current -> current.node() == node && current.availability().available());
      method.invoke(
          tree,
          token,
          node,
          row.disclosure(),
          guard,
          (Runnable) () -> {},
          (Runnable) () -> frame.seek(UUID.randomUUID(), time(0)),
          retained);
      assertEquals(1, deferred.size());
      assertTrue(calls.isEmpty());
    }

    void drain() {
      deferred.removeFirst().run();
    }

    public void close() {
      tree.close();
      owner.close();
    }
  }

  @Test
  void originalRulerIsAnExplicitFocusFallbackWithoutEnteringItsCommand() throws Exception {
    try (var fixture = new Fixture(true)) {
      assertTrue(fixture.tree.failure().isEmpty());
      assertTrue(fixture.calls.isEmpty());
      assertTrue(
          fixture.tree.snapshot().stream()
              .anyMatch(row -> row.kind() == MountedUiTree.Kind.TIME_TRANSPORT));
    }
  }

  @Test
  void sameOriginalTransportSurvivesADeferredCallbackAcrossPanelReattachment() throws Exception {
    try (var fixture = new Fixture()) {
      fixture.queue();
      fixture.attach();
      fixture.drain();
      assertEquals(1, fixture.calls.size());
      assertEquals(fixture.stamp, fixture.calls.getFirst().stamp());
      assertEquals(time(0), fixture.calls.getFirst().target());
    }
  }

  @Test
  void replacedOriginalSourceRefusesTheDeferredCallback() throws Exception {
    try (var fixture = new Fixture()) {
      fixture.queue();
      fixture.stamp = UUID.randomUUID();
      fixture.publication++;
      fixture.tree.refresh(true);
      fixture.attach();
      fixture.drain();
      assertTrue(fixture.calls.isEmpty());
    }
  }

  @Test
  void withdrawnReadinessRefusesTheDeferredCallback() throws Exception {
    try (var fixture = new Fixture()) {
      fixture.queue();
      fixture.ready = false;
      fixture.tree.refresh(true);
      fixture.attach();
      fixture.drain();
      assertTrue(fixture.calls.isEmpty());
    }
  }

  @Test
  void closedMountRefusesTheDeferredCallback() throws Exception {
    try (var fixture = new Fixture()) {
      fixture.queue();
      fixture.tree.close();
      fixture.drain();
      assertTrue(fixture.calls.isEmpty());
    }
  }
}
