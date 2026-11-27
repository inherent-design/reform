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

  @Test
  void queryInputDoesNotInheritItsSubmitCommandsPrivateAdmission() {
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var privateKey =
          new ViewStateKey<>(DocumentId.parse("test:submit_private"), ValueTypes.text(128));
      UiRead<String> source =
          new UiRead<>() {
            final UiDisclosure admission =
                UiDisclosure.capture(
                    () -> {
                      if (!allowed.get())
                        throw new PolicyRefusal("test.read_denied", "Read access ended.");
                    });

            public UiObservation<String> snapshot() {
              return new UiObservation.Available<>(
                  privateKey.capture("Private submission reason"), 1);
            }

            public UiDisclosure disclosure() {
              return admission;
            }
          };
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                var privateRead = scope.observe(privateKey, source);
                var queryKey =
                    new UiReadKey<PickerState.Query>(
                        DocumentId.parse("test:local_query"),
                        design.inherent.reform.value.SnapshotPolicy.immutable(),
                        design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                        1024,
                        value -> 64L + 2L * value.text().length());
                var query =
                    scope.observe(
                        queryKey,
                        () ->
                            new UiObservation.Available<>(
                                queryKey.capture(new PickerState.Query("my query", 3, 1)), 1));
                UiCommand<PickerState.Query> edit =
                    new UiCommand<>() {
                      public List<UiRead<?>> dependencies() {
                        return List.of(query);
                      }

                      public UiAvailability availability() {
                        return UiAvailability.READY;
                      }

                      public UiActionResult invoke(PickerState.Query value) {
                        return new UiActionResult.Applied();
                      }
                    };
                UiCommand<Void> submit =
                    new UiCommand<>() {
                      public List<UiRead<?>> dependencies() {
                        return List.of(privateRead);
                      }

                      public UiAvailability availability() {
                        var current = privateRead.snapshot();
                        return current instanceof UiObservation.Unavailable<?> missing
                            ? new UiAvailability(false, missing.report())
                            : UiAvailability.blocked("test.submit_blocked", current.value());
                      }

                      public UiActionResult invoke(Void ignoredSubmit) {
                        throw new AssertionError("No model submission");
                      }
                    };
                return Views.queryInput(
                    "query",
                    new design.inherent.reform.minecraft.client.ui.QueryInputParts(
                        UiText.of(net.minecraft.network.chat.Component.literal("Search locally")),
                        UiText.of(
                            net.minecraft.network.chat.Component.literal("Public search help")),
                        query,
                        edit,
                        submit,
                        128));
              },
              "fixed")) {
        assertTrue(
            tree.snapshot().stream().anyMatch(row -> row.kind() == MountedUiTree.Kind.QUERY_INPUT));
        allowed.set(false);
        assertTrue(
            tree.snapshot().stream().anyMatch(row -> row.kind() == MountedUiTree.Kind.QUERY_INPUT),
            "A private submit dependency cannot hide the local query control");
        assertEquals(
            "Public search help",
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.QUERY_INPUT)
                .findFirst()
                .orElseThrow()
                .body()
                .getString(),
            "The control retains its own public help; control narration is a native-adapter observation");
        tree.refresh(false);
        assertTrue(
            tree.snapshot().stream().anyMatch(row -> row.kind() == MountedUiTree.Kind.QUERY_INPUT));
        assertTrue(tree.viewFailure().isEmpty());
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
