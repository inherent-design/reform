package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class MountedUnavailableDisclosureTest {
  private static final String PRIVATE = "Private diagnostic for source Cedar";

  private static final class Source implements UiRead<String> {
    final AtomicBoolean allowed = new AtomicBoolean(true);
    final ViewStateKey<String> key =
        new ViewStateKey<>(DocumentId.parse("test:missing_private_source"), ValueTypes.text(128));
    final UiDisclosure admission =
        UiDisclosure.capture(
            () -> {
              if (!allowed.get()) throw new PolicyRefusal("test.read_denied", "Read access ended.");
            });
    final IllegalStateException cause = new IllegalStateException(PRIVATE);
    int polls;
    boolean ready;
    long revision = 1;

    public UiObservation<String> snapshot() {
      polls++;
      if (ready) return new UiObservation.Available<>(key.capture(PRIVATE), revision);
      return new UiObservation.Unavailable<>(
          new PolicyRefusal("test.source_unavailable", PRIVATE).report(),
          Optional.of(cause),
          revision);
    }

    public UiDisclosure disclosure() {
      return admission;
    }
  }

  private static OwnerContext owner() {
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

  private static Component text(String value) {
    return Component.literal(value);
  }

  private static ViewSpec nested(UiScope scope, Source source) {
    var read = scope.observe(source.key, source);
    return Views.column(
        "outer",
        List.of(
            Views.section(
                "public_section",
                UiText.of(text("Public heading")),
                List.of(
                    Views.column(
                        "inner",
                        List.of(
                            Views.text(
                                "missing",
                                UiText.of(Component.empty()),
                                UiText.from(read, Component::literal))))))));
  }

  @Test
  void nestedUnavailableDisclosurePacketRetainsTheActualMissingSourcesAdmission() {
    var source = new Source();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var expanded =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("test:missing_expanded"), ValueTypes.bool()),
                          true);
                  return Views.column(
                      "all",
                      List.of(
                          Views.disclosure(
                              "details",
                              UiBindings.local(expanded),
                              DisclosureParts.retained(
                                  UiText.of(text("Public details")),
                                  UiText.of(Component.empty()),
                                  UiText.of(Component.empty()),
                                  child -> nested(child, source))),
                          Views.text("public", Component.empty(), text("Public sibling"))));
                },
                "fixed")) {
      var packet = tree.disclosureFailures().getFirst();
      assertTrue(
          packet.report().issues().getFirst().fallback().contains(PRIVATE),
          "Source failure stays useful while its READ admission holds");
      int polls = source.polls;
      source.allowed.set(false);
      assertThrows(
          PolicyRefusal.class,
          packet::report,
          "A public wrapper cannot authorize a nested private unavailable report");
      assertThrows(PolicyRefusal.class, packet::cause);
      assertTrue(tree.disclosureFailures().isEmpty());
      var reading = tree.readingContent().narrationMessage().getString();
      assertFalse(reading.contains(PRIVATE));
      assertTrue(reading.contains("Public sibling"));
      var actions =
          tree.snapshot().stream()
              .filter(row -> row.kind() == MountedUiTree.Kind.DISCLOSURE)
              .toList();
      assertEquals(1, actions.size());
      assertTrue(actions.getFirst().availability().available());
      assertEquals(polls, source.polls);
    }
  }

  @Test
  void nestedUnavailableRootFeedbackRetainsTheActualMissingSourcesAdmission() {
    var source = new Source();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            nested(scope, source),
                            Views.text("public", Component.empty(), text("Public sibling")))),
                "fixed")) {
      assertTrue(tree.readingContent().narrationMessage().getString().contains(PRIVATE));
      assertTrue(
          tree.viewFailure().isEmpty(), "Unavailable data is not a retryable construction failure");
      int polls = source.polls;
      source.allowed.set(false);
      var current = tree.readingContent().narrationMessage().getString();
      assertFalse(
          current.contains(PRIVATE),
          "Current root feedback must not borrow a public ancestor's admission");
      assertTrue(current.contains("Public sibling"));
      assertEquals(polls, source.polls);
    }
  }

  @Test
  void unavailableVectorDoesNotHideAnActualPartialRowReleaseFailure() {
    var source = new Source();
    source.ready = true;
    var release = new IllegalStateException("Private owned row release failed");
    var attempts = new java.util.concurrent.atomic.AtomicInteger();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) -> {
                  var read = scope.observe(source.key, source);
                  var items =
                      scope.derive(
                          new ViewStateKey<>(
                              DocumentId.parse("test:unavailable_rows"),
                              ValueTypes.list(ValueTypes.text(128), 2)),
                          List.of(read),
                          values -> List.of(values.value(read)));
                  return Views.forEach(
                      "rows",
                      items,
                      ValueTypes.text(128),
                      2,
                      value -> "stable",
                      (child, id, item, index) -> {
                        child.onRetire(
                            () -> {
                              attempts.incrementAndGet();
                              throw release;
                            });
                        return Views.text("body", Component.empty(), text(item.snapshot().value()));
                      });
                },
                "fixed")) {
      source.ready = false;
      source.revision++;
      tree.refresh(true);
      assertEquals(1, attempts.get(), "The actual partial row release was attempted once");
      var failure =
          tree.viewFailure()
              .orElseThrow(
                  () ->
                      new AssertionError(
                          "A source-unavailable wrapper cannot hide the failed release"));
      assertEquals(UiViewFailure.Kind.CLEANUP, failure.kind());
      assertEquals("ui.cleanup_failed", failure.summary().issues().getFirst().code());
      assertTrue(tree.snapshot().isEmpty(), "Failed retirement cannot retain interactive rows");
      assertFalse(tree.readingContent().narrationMessage().getString().contains(PRIVATE));
      int polls = source.polls;
      source.allowed.set(false);
      assertThrows(PolicyRefusal.class, failure::cause);
      assertThrows(PolicyRefusal.class, failure::report);
      assertEquals(polls, source.polls);
    }
  }

  @Test
  void ordinaryUnavailableDataCanRecoverWithoutAReleaseFailure() {
    var source = new Source();
    try (var owner = owner();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, ignored) ->
                    Views.column(
                        "all",
                        List.of(
                            nested(scope, source),
                            Views.text("public", Component.empty(), text("Public sibling")))),
                "fixed")) {
      assertTrue(tree.viewFailure().isEmpty());
      source.ready = true;
      source.revision++;
      tree.refresh(true);
      assertTrue(tree.viewFailure().isEmpty());
      var reading = tree.readingContent().narrationMessage().getString();
      assertTrue(reading.contains(PRIVATE));
      assertTrue(reading.contains("Public sibling"));
      source.allowed.set(false);
      int polls = source.polls;
      assertFalse(tree.readingContent().narrationMessage().getString().contains(PRIVATE));
      assertEquals(polls, source.polls);
    }
  }
}
