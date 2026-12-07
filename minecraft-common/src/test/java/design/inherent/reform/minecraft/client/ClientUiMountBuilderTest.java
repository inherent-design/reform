package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.FormGeometry;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/** Refusals before allocation; successful native mounting is qualified in the disposable game. */
class ClientUiMountBuilderTest {
  @Test
  void missingHostConfigurationAndInvalidOffersRefuseBeforeTheFactoryRuns() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var calls = new AtomicInteger();
      UiBody body =
          scope -> {
            calls.incrementAndGet();
            return Views.text("body", Component.literal("Body"), Component.empty());
          };
      var builder = ClientUiMount.builder(ClientViewContext.borrow(owner));
      assertThrows(IllegalStateException.class, builder::build);
      builder.component(body);
      assertThrows(IllegalStateException.class, builder::build);
      builder.bounds(new FormGeometry.Placement(0, 0, 100, 100));
      assertThrows(IllegalStateException.class, builder::build);
      builder.theme(ClientTheme.standard()).bounds(new FormGeometry.Placement(0, 0, 0, 100));
      assertThrows(IllegalArgumentException.class, builder::build);
      assertEquals(0, calls.get());
      assertTrue(owner.isOpen(), "The parent lifetime is borrowed");
    }
  }

  @Test
  void typedComponentRequiresActualNonNullPropsBeforeAllocation() {
    try (var owner =
        new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
      var builder = ClientUiMount.builder(ClientViewContext.borrow(owner));
      UiComponent<String> component =
          (scope, props) -> {
            throw new AssertionError("No allocation");
          };
      assertThrows(NullPointerException.class, () -> builder.component(component, null));
      assertThrows(NullPointerException.class, () -> builder.component((UiBody) null));
      assertThrows(NullPointerException.class, () -> builder.bounds(null));
      assertThrows(NullPointerException.class, () -> builder.theme(null));
      assertThrows(NullPointerException.class, () -> builder.limits(null));
      assertTrue(owner.isOpen());
    }
  }
}
