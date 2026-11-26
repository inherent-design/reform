package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ReadingContentTest {
  @Test
  void authoredOrderAndRolesAreCachedWithoutScrapingActionsOrRunningProjections() {
    try (var owner = host()) {
      var status = new AtomicReference<UiLocal<String>>();
      var show = new AtomicReference<UiLocal<Boolean>>();
      var calls = new AtomicInteger();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                status.set(
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:status"), ValueTypes.text(128)),
                        "Waiting"));
                show.set(
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("test:show"), ValueTypes.bool()),
                        true));
                var text =
                    UiText.from(
                        status.get(),
                        value -> {
                          calls.incrementAndGet();
                          return Component.literal(value);
                        });
                return Views.section(
                    "section",
                    UiText.of(Component.literal("Results")),
                    List.of(
                        Views.text(
                            "purpose",
                            Component.literal("Purpose"),
                            Component.literal("Read without editing.")),
                        Views.status("status", text, UiText.of(Component.empty())),
                        Views.show(
                            "show",
                            show.get(),
                            child ->
                                Views.alert(
                                    "alert",
                                    UiText.of(Component.literal("Check the source")),
                                    UiText.of(Component.literal("The last read failed."))),
                            child -> Views.column("empty", List.of()))));
              },
              "fixed")) {
        var initial = tree.readingContent();
        assertEquals(
            List.of(
                UiReadingContent.Role.HEADING,
                UiReadingContent.Role.TEXT,
                UiReadingContent.Role.STATUS,
                UiReadingContent.Role.ALERT),
            initial.entries().stream().map(UiReadingContent.Entry::role).toList());
        assertEquals(
            "Results\nPurpose\nRead without editing.\nWaiting\nCheck the source\nThe last read failed.",
            initial.narrationMessage().getString());
        int before = calls.get();
        for (int i = 0; i < 8; i++) {
          assertSame(initial, tree.readingContent());
          initial.narrationMessage();
        }
        assertEquals(before, calls.get());
        assertFalse(tree.refresh(false));
        assertSame(initial, tree.readingContent());
        show.get().replace(false);
        status.get().replace("Finished");
        tree.refresh(false);
        assertEquals(3, tree.readingContent().entries().size());
        assertTrue(tree.readingContent().narrationMessage().getString().contains("Finished"));
        assertFalse(
            tree.readingContent().narrationMessage().getString().contains("last read failed"));
        assertTrue(
            initial.narrationMessage().getString().contains("Waiting"),
            "Previously returned snapshots stay immutable");
        assertThrows(UnsupportedOperationException.class, () -> initial.entries().clear());
      }
    }
  }

  private static OwnerContext host() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (thread != Thread.currentThread())
            throw new IllegalStateException("Owner thread required");
        },
        OwnerContext.Limits.STANDARD);
  }
}
