package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.*;
import design.inherent.reform.presentation.ui.*;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.concurrent.atomic.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/**
 * Actual mounted action completion only; separate native tests cover input/attachment admission.
 */
class MountedActionRetirementTest {
  @Test
  @SuppressWarnings("try") // The test deliberately retires the lifetime inside its own action.
  void actionMayRetireItsRootOrBorrowedLifetimeWithoutRefreshingTheClosedTree() throws Exception {
    for (boolean closeOwner : List.of(false, true)) {
      try (var owner =
          new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD)) {
        var calls = new AtomicInteger();
        var scopeRef = new AtomicReference<UiScope>();
        try (var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  scopeRef.set(scope);
                  return Views.action(
                      "close",
                      Component.literal("Close"),
                      new UiCommand<Void>() {
                        public List<UiRead<?>> dependencies() {
                          return List.of();
                        }

                        public UiAvailability availability() {
                          return UiAvailability.READY;
                        }

                        public UiActionResult invoke(Void ignored) {
                          calls.incrementAndGet();
                          if (closeOwner) owner.close();
                          else scope.close();
                          return new UiActionResult.Applied();
                        }
                      });
                },
                "original")) {
          Object node = tree.snapshot().getFirst().node();
          var invoke = MountedUiTree.class.getDeclaredMethod("invoke", node.getClass());
          invoke.setAccessible(true);
          invoke.invoke(tree, node);
          assertEquals(1, calls.get());
          assertFalse(scopeRef.get().isOpen());
          assertEquals(!closeOwner, owner.isOpen());
          var stale =
              assertThrows(InvocationTargetException.class, () -> invoke.invoke(tree, node));
          assertInstanceOf(PolicyRefusal.class, stale.getCause());
          assertEquals(1, calls.get(), "A retired callback cannot run another command");
        }
      }
    }
  }
}
