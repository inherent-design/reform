package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class HostEnvironmentTest {
  @Test
  void viewportOfferCannotAdmitAnArbitraryControlOrNestedGeometry() {
    var text = Views.text("text", Component.literal("Not a viewport"), Component.empty());
    assertThrows(
        IllegalArgumentException.class,
        () -> Views.viewport("bad", UiLayout.Offer.flexible(20, 80), text));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.viewport(
                "bad", UiLayout.Offer.flexible(20, 80), Views.column("column", List.of(text))));
  }

  @Test
  void explicitReadKeepsOneLifetimeAndWithdrawsOnHideWithoutPollingOtherSources() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var builds = new AtomicInteger();
      var polls = new AtomicInteger();
      var read = new AtomicReference<UiRead<Optional<UiHostEnvironment>>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var otherKey = UiHostEnvironment.key(DocumentId.parse("test:other_cached_source"));
                scope.observe(
                    otherKey,
                    () -> {
                      polls.incrementAndGet();
                      return new UiObservation.Available<>(otherKey.capture(Optional.empty()), 1);
                    });
                return Views.hostEnvironment(
                    "host",
                    (child, env) -> {
                      builds.incrementAndGet();
                      read.set(env);
                      return Views.text(
                          "body",
                          UiText.of(Component.literal("Host")),
                          UiText.from(
                              env,
                              value ->
                                  Component.literal(
                                      value
                                          .map(e -> e.body().width() + "x" + e.body().height())
                                          .orElse("Detached"))));
                    });
              },
              "fixed")) {
        assertTrue(read.get().snapshot().value().isEmpty());
        assertFalse(read.get() instanceof UiLocal<?>);
        int before = polls.get();
        var env =
            new UiHostEnvironment(
                new FormGeometry.Size(320, 240),
                9,
                "en_us",
                UiHostEnvironment.Direction.LEFT_TO_RIGHT,
                Optional.empty(),
                ThemeValues.standard().snapshot(),
                Optional.empty(),
                Set.of());
        tree.environment(Optional.of(env));
        assertEquals("320x240", tree.readingContent().entries().getFirst().body());
        long revision = read.get().snapshot().revision();
        tree.environment(Optional.of(env));
        assertEquals(revision, read.get().snapshot().revision());
        assertEquals(before, polls.get());
        assertEquals(1, builds.get());
        tree.hide();
        assertTrue(read.get().snapshot().value().isEmpty());
      }
      assertThrows(PolicyRefusal.class, () -> read.get().snapshot());
    }
  }
}
