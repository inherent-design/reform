package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ui.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class PopupBodyTest {
  private static UiCommand<Void> closeCommand() {
    return new UiCommand<>() {
      public UiAvailability availability() {
        return UiAvailability.READY;
      }

      public UiActionResult invoke(Void ignored) {
        return new UiActionResult.Applied();
      }
    };
  }

  @Test
  void scopedCompositionPreservesTheOneMaterializationAndItsExactAdmissionPacket() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD);
        var branch = root.child()) {
      var view = Views.text("body", Component.literal("Body"), Component.empty());
      var content = new PopupBody.Content(view, List.of());
      var calls = new AtomicInteger();
      var body =
          PopupBody.scoped(
              branch,
              PopupBody.compose(
                  context -> {
                    calls.incrementAndGet();
                    assertSame(branch, context.scope());
                    return content;
                  }));
      assertEquals(Optional.of(branch), body.lifetime());
      assertSame(content, body.materialize(new PopupContext(branch, closeCommand())));
      assertEquals(1, calls.get());
      assertThrows(UnsupportedOperationException.class, () -> content.fields().clear());
    }
  }

  @Test
  void ordinaryBodiesRetainTheirFunctionalConstructionShape() {
    try (var owner =
            new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var calls = new AtomicInteger();
      var view = Views.text("body", Component.literal("Body"), Component.empty());
      PopupBody body =
          context -> {
            calls.incrementAndGet();
            return view;
          };
      var materialized = body.materialize(new PopupContext(root, closeCommand()));
      assertSame(view, materialized.view());
      assertTrue(materialized.fields().isEmpty());
      assertEquals(1, calls.get());
    }
  }

  @Test
  void fieldAdmissionIsFiniteAndNeverTreatsMissingPartsAsAReadyField() {
    var view = Views.text("body", Component.literal("Body"), Component.empty());
    assertThrows(
        IllegalArgumentException.class,
        () -> new PopupBody.Content(view, Collections.nCopies(257, null)));
    assertThrows(
        NullPointerException.class,
        () -> new PopupBody.Content(view, Collections.singletonList(null)));
    assertThrows(NullPointerException.class, () -> new PopupBody.Content(null, List.of()));
  }
}
