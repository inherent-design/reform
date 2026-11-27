package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class MountedDisclosureTest {
  @Test
  void currentReadingAndRowsWithdrawPrivateTextBeforePollingWithoutDisablingPublicContent() {
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var polls = new AtomicInteger();
      var key = new ViewStateKey<>(DocumentId.parse("test:private_text"), ValueTypes.text(128));
      class Source implements UiRead<String> {
        UiDisclosure admission = admit();

        UiDisclosure admit() {
          return UiDisclosure.capture(
              () -> {
                if (!allowed.get())
                  throw new PolicyRefusal("test.read_denied", "Read access ended.");
              });
        }

        public UiObservation<String> snapshot() {
          polls.incrementAndGet();
          return new UiObservation.Available<>(key.capture("Private title"), 1);
        }

        public UiDisclosure disclosure() {
          return admission;
        }
      }
      var source = new Source();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                var read = scope.observe(key, source);
                return Views.column(
                    "body",
                    List.of(
                        Views.text(
                            "private",
                            UiText.of(net.minecraft.network.chat.Component.empty()),
                            UiText.from(read, net.minecraft.network.chat.Component::literal)),
                        Views.text(
                            "public",
                            net.minecraft.network.chat.Component.literal("Public help"),
                            net.minecraft.network.chat.Component.empty())));
              },
              "fixed")) {
        assertTrue(tree.readingContent().narrationMessage().getString().contains("Private title"));
        var prior =
            tree.snapshot().stream()
                .filter(row -> row.body().getString().contains("Private title"))
                .findFirst()
                .orElseThrow();
        int before = polls.get();
        allowed.set(false);
        assertFalse(tree.readingContent().narrationMessage().getString().contains("Private title"));
        assertTrue(tree.readingContent().narrationMessage().getString().contains("Public help"));
        assertFalse(
            tree.snapshot().stream()
                .anyMatch(row -> row.body().getString().contains("Private title")));
        assertEquals(before, polls.get(), "Reading current exposure cannot poll its source");
        tree.refresh(false);
        assertTrue(tree.readingContent().narrationMessage().getString().contains("Public help"));
        assertTrue(
            tree.viewFailure().isEmpty(), "READ denial is not a retryable construction error");
        allowed.set(true);
        tree.refresh(false);
        assertFalse(tree.readingContent().narrationMessage().getString().contains("Private title"));
        source.admission = source.admit();
        tree.refresh(false);
        assertTrue(tree.readingContent().narrationMessage().getString().contains("Private title"));
        assertFalse(prior.disclosure().allowed(), "A new admission cannot authorize an old row");
      }
    }
  }

  private static OwnerContext host() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (Thread.currentThread() != thread)
            throw new IllegalStateException("Owner thread required");
        },
        OwnerContext.Limits.STANDARD);
  }
}
