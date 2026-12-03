package design.inherent.reform.minecraft.client;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.presentation.ui.UiLimits;
import design.inherent.reform.presentation.ui.UiLocal;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.value.ValueTypes;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

/**
 * Model/projection lifecycle under each actual target classpath; not native paint qualification.
 */
class MountedUiTreeTest {
  @Test
  void actionOfferRetainsItsExactRowAcrossSiblingChangesButNotOriginalTargetChanges() {
    try (var owner = host()) {
      var sibling = new AtomicReference<UiLocal<String>>();
      var target = new AtomicReference<UiLocal<String>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                sibling.set(scope.local(textKey("action_sibling"), "Before"));
                target.set(scope.local(textKey("action_target"), "Original A"));
                var command =
                    new design.inherent.reform.presentation.ui.UiCommand<Void>() {
                      public List<design.inherent.reform.presentation.ui.UiRead<?>> dependencies() {
                        return List.of(target.get());
                      }

                      public design.inherent.reform.presentation.ui.UiAvailability availability() {
                        target.get().snapshot();
                        return design.inherent.reform.presentation.ui.UiAvailability.READY;
                      }

                      public design.inherent.reform.presentation.ui.UiActionResult invoke(
                          Void ignored) {
                        return fail("Projection and remount preparation cannot enter an action");
                      }
                    };
                return Views.column(
                    "body",
                    List.of(
                        Views.text(
                            "sibling",
                            UiText.from(sibling.get(), Component::literal),
                            UiText.of(Component.empty())),
                        Views.actions(
                            "actions",
                            List.of(
                                Views.action(
                                    "edit",
                                    UiText.of(Component.literal("Edit original")),
                                    UiText.of(Component.empty()),
                                    command)))));
              },
              "fixed")) {
        var offered =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.ACTION)
                .findFirst()
                .orElseThrow();
        sibling.get().replace("After: unrelated body text");
        assertTrue(tree.refresh(false), "The native host needs a remount for the changed sibling");
        assertTrue(
            tree.snapshot().stream().anyMatch(row -> row == offered),
            "The exact original action offer remains current while the old panel awaits remount");
        target.get().replace("Replacement B");
        assertTrue(tree.refresh(false));
        assertFalse(
            tree.snapshot().stream().anyMatch(row -> row == offered),
            "Never reuse an action offer after its original target changes");
      }
    }
  }

  @Test
  void historicalInspectionSurvivesUnrelatedStateButNotChangedPresentedContent() {
    assertHistoricalInspection(java.util.function.UnaryOperator.identity());
  }

  @Test
  void composedHistoricalInspectionSurvivesUnrelatedStateButNotChangedPresentedContent() {
    assertHistoricalInspection(
        content ->
            Views.section(
                "section",
                UiText.of(Component.literal("Section")),
                List.of(
                    Views.row(
                        "row",
                        new design.inherent.reform.presentation.UiLayout.Row(2, 4),
                        List.of(content)))));
  }

  private static void assertHistoricalInspection(
      java.util.function.UnaryOperator<ViewSpec> compose) {
    try (var owner = host()) {
      var shown = new AtomicReference<UiLocal<String>>();
      var unrelated = new AtomicReference<UiLocal<String>>();
      ClientUiInspectionSnapshot fresh;
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                shown.set(scope.local(textKey("inspection_shown"), "Before"));
                unrelated.set(scope.local(textKey("inspection_unrelated"), "Before"));
                return compose.apply(
                    Views.text(
                        "stable",
                        UiText.from(shown.get(), Component::literal),
                        UiText.of(Component.empty())));
              },
              "fixed")) {
        var packet =
            tree.inspect(
                design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD);
        var captured = packet.metadata();
        var offered =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.TEXT)
                .findFirst()
                .orElseThrow();
        long revision = tree.scope().revision();
        unrelated.get().replace("After");
        assertTrue(tree.scope().revision() > revision);
        assertFalse(tree.refresh(false), "Unchanged composition must not request a host remount");
        assertSame(
            offered,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.TEXT)
                .findFirst()
                .orElseThrow());
        assertSame(captured, packet.metadata(), "Unchanged committed content is still inspectable");

        shown.get().replace("Changed presented content");
        assertTrue(tree.refresh(false));
        assertNotSame(
            offered,
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.TEXT)
                .findFirst()
                .orElseThrow());
        assertEquals(
            "ui.inspection_stale",
            assertThrows(PolicyRefusal.class, packet::metadata)
                .report()
                .issues()
                .getFirst()
                .code());
        fresh =
            tree.inspect(
                design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD);
        fresh.metadata();
      }
      assertThrows(PolicyRefusal.class, fresh::metadata);
    }
  }

  @Test
  void additionalDocumentReadAdmissionGuardsEvenStaticMetadataAfterCapture() {
    try (var owner = host();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) ->
                    Views.text("static", Component.literal("Caption"), Component.empty()),
                "fixed")) {
      var readable = new java.util.concurrent.atomic.AtomicBoolean(true);
      Runnable requireRead =
          () -> {
            if (!readable.get())
              throw new PolicyRefusal("example.read_withdrawn", "Read withdrawn");
          };
      var admission = tree.scope().captureDisclosure(requireRead);
      var snapshot =
          tree.inspect(
              design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD,
              admission);
      assertEquals(1, snapshot.metadata().parts().size());
      readable.set(false);
      assertThrows(PolicyRefusal.class, snapshot::metadata);
      assertThrows(
          PolicyRefusal.class,
          () ->
              tree.inspect(
                  design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD,
                  admission));
      readable.set(true);
      assertThrows(PolicyRefusal.class, snapshot::metadata);
      var fresh = tree.scope().captureDisclosure(requireRead);
      assertEquals(
          1,
          tree.inspect(
                  design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD,
                  fresh)
              .metadata()
              .parts()
              .size());
    }
  }

  @Test
  void inspectionUsesCommittedOffersWithoutCallingTextFactoriesCommandsOrSources() {
    try (var owner = host()) {
      var textCalls = new AtomicInteger();
      var readinessCalls = new AtomicInteger();
      var invocations = new AtomicInteger();
      var input = new AtomicReference<UiLocal<String>>();
      var ready =
          new AtomicReference<>(
              design.inherent.reform.presentation.ui.UiAvailability.blocked(
                  "example.pending", "Secret contextual fallback"));
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var label = scope.local(textKey("private_label"), "Private caption");
                input.set(label);
                return Views.action(
                    "private-action-key",
                    UiText.from(
                        label,
                        value -> {
                          textCalls.incrementAndGet();
                          return Component.literal(value);
                        }),
                    UiText.of(Component.literal("Private help")),
                    new design.inherent.reform.presentation.ui.UiCommand<Void>() {
                      public List<design.inherent.reform.presentation.ui.UiRead<?>> dependencies() {
                        return List.of(label);
                      }

                      public design.inherent.reform.presentation.ui.UiAvailability availability() {
                        readinessCalls.incrementAndGet();
                        return ready.get();
                      }

                      public design.inherent.reform.presentation.ui.UiActionResult invoke(
                          Void ignored) {
                        invocations.incrementAndGet();
                        return new design.inherent.reform.presentation.ui.UiActionResult.Applied();
                      }
                    });
              },
              "fixed")) {
        int textBefore = textCalls.get(), readyBefore = readinessCalls.get();
        var snapshot =
            tree.inspect(
                design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD);
        var metadata = snapshot.metadata();
        assertEquals(1, metadata.parts().size());
        assertEquals(List.of("example.pending"), metadata.parts().getFirst().refusalCodes());
        assertFalse(metadata.parts().getFirst().available());
        assertFalse(metadata.locallyAttached());
        assertTrue(metadata.controls().isEmpty());
        assertFalse(metadata.toString().contains("Private"));
        assertFalse(metadata.toString().contains("Secret"));
        assertFalse(metadata.toString().contains("private-action-key"));
        assertEquals(textBefore, textCalls.get());
        assertEquals(readyBefore, readinessCalls.get());
        assertEquals(0, invocations.get());
        ready.set(design.inherent.reform.presentation.ui.UiAvailability.READY);
        input.get().replace("Updated private caption");
        tree.refresh(true);
        assertThrows(PolicyRefusal.class, snapshot::metadata);
        assertTrue(
            tree.inspect(
                    design.inherent.reform.presentation.ui.UiInspectionSnapshot.Limits.STANDARD)
                .metadata()
                .parts()
                .getFirst()
                .available());
      }
    }
  }

  @Test
  void errorBoundaryCannotRecoverPastFailedChildRetirement() {
    for (var mode : List.of("conditional", "disclosure", "keyed")) {
      try (var owner = host()) {
        var choice = new AtomicReference<UiLocal<Boolean>>();
        var unrelated = new AtomicReference<UiLocal<String>>();
        var fallbacks = new AtomicInteger();
        var cleanup = new IllegalStateException("Child cleanup failed: " + mode);
        try (var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  choice.set(
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:retirement_choice"), ValueTypes.bool()),
                          true));
                  unrelated.set(scope.local(textKey("retirement_unrelated"), "one"));
                  return Views.errored(
                      "boundary",
                      child -> {
                        ViewSpec.Branch removed =
                            branch -> {
                              branch.onRetire(
                                  () -> {
                                    throw cleanup;
                                  });
                              return Views.text(
                                  "content", Component.literal("First"), Component.empty());
                            };
                        return switch (mode) {
                          case "conditional" ->
                              Views.show(
                                  "conditional",
                                  choice.get(),
                                  removed,
                                  branch ->
                                      Views.text(
                                          "other", Component.literal("Second"), Component.empty()));
                          case "disclosure" ->
                              Views.disclosure(
                                  "disclosure",
                                  design.inherent.reform.presentation.ui.UiBindings.local(
                                      choice.get()),
                                  design.inherent.reform.minecraft.client.ui.DisclosureParts
                                      .disposable(
                                          UiText.of(Component.literal("Details")),
                                          UiText.of(Component.empty()),
                                          UiText.of(Component.empty()),
                                          removed));
                          default -> {
                            var type = ValueTypes.text(16);
                            var items =
                                child.derive(
                                    new ViewStateKey<>(
                                        DocumentId.parse("example:retirement_items"),
                                        ValueTypes.list(type, 2)),
                                    List.of(choice.get()),
                                    values ->
                                        values.value(choice.get()) ? List.of("row") : List.of());
                            yield Views.forEach(
                                "keyed",
                                items,
                                type,
                                2,
                                value -> value,
                                (row, key, item, index) -> removed.build(row));
                          }
                        };
                      },
                      (child, failure, reset) -> {
                        fallbacks.incrementAndGet();
                        return Views.text(
                            "wrong", Component.literal("Recovered"), Component.empty());
                      });
                },
                "fixed")) {
          choice.get().replace(false);
          tree.refresh(false);
          assertEquals(
              0, fallbacks.get(), "Cleanup failure must not become an ordinary fallback: " + mode);
          assertSame(cleanup, tree.failure().orElseThrow());
          var feedback = tree.viewFailure().orElseThrow();
          assertSame(cleanup, feedback.cause());
          assertEquals("ui.cleanup_failed", feedback.report().issues().getFirst().code());
          assertTrue(
              tree.snapshot().isEmpty(), "A poisoned lifetime withdraws old private content");
          var reading = tree.readingContent().narrationMessage().getString();
          assertTrue(reading.contains("Close the workspace or screen"));
          assertFalse(reading.contains("Child cleanup failed"), "Raw causes require diagnostics");
          unrelated.get().replace("two");
          tree.refresh(false);
          assertSame(
              cleanup,
              tree.failure().orElseThrow(),
              "An unrelated refresh cannot erase failed retirement");
          assertEquals(0, fallbacks.get());
        }
      }
    }
  }

  @Test
  void directTextProjectionFailureStaysLocalAndRemovedBoundaryResetCannotBeReplayed() {
    try (var owner = host()) {
      var input = new AtomicReference<UiLocal<String>>();
      var visible = new AtomicReference<UiLocal<Boolean>>();
      var resets = new AtomicReference<design.inherent.reform.presentation.ui.UiCommand<Void>>();
      var siblingCalls = new AtomicInteger();
      var builds = new AtomicInteger();
      var cause = new IllegalArgumentException("Text projection failed");
      var sibling =
          new design.inherent.reform.presentation.ui.UiCommand<Void>() {
            public design.inherent.reform.presentation.ui.UiAvailability availability() {
              return design.inherent.reform.presentation.ui.UiAvailability.READY;
            }

            public design.inherent.reform.presentation.ui.UiActionResult invoke(Void ignored) {
              siblingCalls.incrementAndGet();
              return new design.inherent.reform.presentation.ui.UiActionResult.Applied();
            }
          };
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                input.set(scope.local(textKey("direct_projection"), "Ready"));
                visible.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:boundary_visible"), ValueTypes.bool()),
                        true));
                return Views.column(
                    "whole",
                    List.of(
                        Views.action(
                            "sibling",
                            UiText.of(Component.literal("Sibling")),
                            UiText.of(Component.empty()),
                            sibling),
                        Views.show(
                            "branch",
                            visible.get(),
                            child ->
                                Views.errored(
                                    "boundary",
                                    content -> {
                                      builds.incrementAndGet();
                                      return Views.text(
                                          "content",
                                          UiText.of(Component.empty()),
                                          UiText.from(
                                              input.get(),
                                              value -> {
                                                if (value.equals("bad")) throw cause;
                                                return Component.literal(value);
                                              }));
                                    },
                                    (fallback, failure, reset) -> {
                                      assertSame(cause, failure.cause());
                                      resets.set(reset);
                                      return Views.action(
                                          "reset",
                                          UiText.of(Component.literal("Reset view")),
                                          UiText.of(Component.empty()),
                                          reset);
                                    }),
                            child ->
                                Views.text(
                                    "absent",
                                    Component.literal("Other view"),
                                    Component.empty()))));
              },
              "fixed")) {
        input.get().replace("bad");
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertTrue(tree.snapshot().getFirst().availability().available());
        assertEquals("Reset view", tree.snapshot().getLast().label().getString());
        assertEquals(
            0, siblingCalls.get(), "Neither evaluation nor fallback may execute sibling effects");
        visible.get().replace(false);
        tree.refresh(false);
        assertFalse(resets.get().availability().available());
        assertInstanceOf(
            design.inherent.reform.presentation.ui.UiActionResult.Refused.class,
            resets.get().invoke(null));
        assertEquals(1, builds.get());
        assertEquals("Other view", tree.snapshot().getLast().label().getString());
      }
    }
  }

  @Test
  void errorBoundaryResetRebuildsOnlyChildAndRejectsStaleRecoveryCommands() {
    try (var owner = host()) {
      var attempts = new AtomicInteger();
      var closes = new AtomicInteger();
      var resets =
          new java.util.ArrayList<design.inherent.reform.presentation.ui.UiCommand<Void>>();
      var input = new AtomicReference<UiLocal<String>>();
      var saved = new AtomicReference<UiLocal<String>>();
      var actual = new IllegalStateException("Exact failed view");
      var observed =
          new AtomicReference<design.inherent.reform.minecraft.client.ui.UiViewFailure>();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                input.set(scope.local(textKey("boundary_input"), "bad"));
                saved.set(scope.local(textKey("confirmed_save"), "Saved revision 42"));
                return Views.column(
                    "whole",
                    List.of(
                        Views.text(
                            "confirmed",
                            UiText.of(Component.empty()),
                            UiText.from(saved.get(), Component::literal)),
                        Views.errored(
                            "boundary",
                            child -> {
                              attempts.incrementAndGet();
                              child.onRetire(closes::incrementAndGet);
                              var computed =
                                  child.derive(
                                      textKey("boundary_derived"),
                                      List.of(input.get()),
                                      values -> {
                                        if (values.value(input.get()).equals("bad")) throw actual;
                                        return values.value(input.get());
                                      });
                              return Views.text(
                                  "value",
                                  UiText.of(Component.empty()),
                                  UiText.from(computed, Component::literal));
                            },
                            (child, failure, reset) -> {
                              observed.set(failure);
                              resets.add(reset);
                              return Views.action(
                                  "reset",
                                  UiText.of(Component.literal("Reset view")),
                                  UiText.of(Component.literal("Rebuild this view only.")),
                                  reset);
                            })));
              },
              "fixed");
      assertSame(actual, observed.get().cause());
      assertEquals(1, attempts.get());
      assertEquals(1, closes.get());
      assertEquals(
          List.of("Saved revision 42", "Rebuild this view only."),
          tree.snapshot().stream().map(r -> r.body().getString()).toList());
      tree.refresh(true);
      saved.get().replace("Saved revision 43");
      tree.refresh(false);
      assertEquals(
          1,
          attempts.get(),
          "Refreshing or an unrelated confirmed result cannot retry a failed view");
      var first = resets.getFirst();
      assertInstanceOf(
          design.inherent.reform.presentation.ui.UiActionResult.Applied.class, first.invoke(null));
      assertInstanceOf(
          design.inherent.reform.presentation.ui.UiActionResult.Refused.class, first.invoke(null));
      tree.refresh(false);
      assertEquals(2, attempts.get(), "A still-failing reset makes one attempt, not a retry loop");
      assertFalse(first.availability().available());
      input.get().replace("Recovered");
      tree.refresh(false);
      assertEquals(2, attempts.get(), "Source recovery cannot implicitly reset the declaration");
      var second = resets.getLast();
      assertInstanceOf(
          design.inherent.reform.presentation.ui.UiActionResult.Applied.class, second.invoke(null));
      tree.refresh(false);
      assertEquals(3, attempts.get());
      assertEquals("Recovered", tree.snapshot().getLast().body().getString());
      assertEquals("Saved revision 43", saved.get().snapshot().value());
      assertTrue(owner.isOpen());
      assertFalse(second.availability().available());
      tree.close();
      assertEquals(3, closes.get());
      assertEquals(0, tree.scope().usage().scopes());
      assertInstanceOf(
          design.inherent.reform.presentation.ui.UiActionResult.Refused.class, second.invoke(null));
    }
  }

  @Test
  void errorBoundaryCleansPartialConstructionAndDoesNotCatchItsOwnFallback() {
    try (var owner = host()) {
      var closes = new AtomicInteger();
      var actual = new IllegalArgumentException("Factory failure");
      var fallback = new IllegalArgumentException("Fallback failure");
      var reported = new AtomicReference<Throwable>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.errored(
                      "outer",
                      child ->
                          Views.errored(
                              "inner",
                              inner -> {
                                inner.onRetire(closes::incrementAndGet);
                                throw actual;
                              },
                              (inner, failure, reset) -> {
                                assertSame(actual, failure.cause());
                                throw fallback;
                              }),
                      (child, failure, reset) -> {
                        reported.set(failure.cause());
                        return Views.text(
                            "unavailable",
                            Component.literal("Unavailable"),
                            Component.literal("View failed"));
                      }),
              "fixed")) {
        assertSame(fallback, reported.get());
        assertEquals(1, closes.get());
        assertEquals("Unavailable", tree.snapshot().getFirst().label().getString());
      }
    }
  }

  @Test
  void errorBoundaryDoesNotTurnReadLossIntoAResettableErrorOrRetainPrivateContent() {
    try (var owner = host()) {
      boolean[] allowed = {true};
      var creates = new AtomicInteger();
      var fallbacks = new AtomicInteger();
      var key = textKey("boundary_private");
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.errored(
                      "private",
                      child -> {
                        creates.incrementAndGet();
                        var source =
                            child.observe(
                                key,
                                () -> {
                                  if (!allowed[0])
                                    throw new PolicyRefusal(
                                        "source.read_denied", "Read access ended.");
                                  return new design.inherent.reform.presentation.ui.UiObservation
                                      .Available<>(key.capture("Private value"), 1);
                                });
                        return Views.text(
                            "private_value",
                            UiText.of(Component.empty()),
                            UiText.from(source, Component::literal));
                      },
                      (child, failure, reset) -> {
                        fallbacks.incrementAndGet();
                        return Views.text(
                            "wrong", Component.empty(), Component.literal("Must not appear"));
                      }),
              "fixed");
      assertEquals("Private value", tree.snapshot().getFirst().body().getString());
      allowed[0] = false;
      tree.refresh(false);
      assertTrue(tree.snapshot().isEmpty());
      assertEquals(0, fallbacks.get());
      allowed[0] = true;
      tree.refresh(false);
      assertEquals("Private value", tree.snapshot().getFirst().body().getString());
      assertEquals(1, creates.get());
      tree.close();
    }
  }

  @Test
  void errorBoundaryCannotConcealCleanupFailure() {
    try (var owner = host()) {
      var releases = new AtomicInteger();
      var fallbacks = new AtomicInteger();
      var cleanup = new IllegalStateException("Actual cleanup failed");
      var declaration = new IllegalStateException("Factory failed");
      var failure =
          assertThrows(
              RuntimeException.class,
              () ->
                  MountedUiTree.open(
                      ClientViewContext.borrow(owner),
                      UiLimits.STANDARD,
                      (scope, props) ->
                          Views.errored(
                              "boundary",
                              child -> {
                                child.onRetire(
                                    () -> {
                                      releases.incrementAndGet();
                                      throw cleanup;
                                    });
                                throw declaration;
                              },
                              (child, failed, reset) -> {
                                fallbacks.incrementAndGet();
                                return Views.text("wrong", Component.empty(), Component.empty());
                              }),
                      "fixed"));
      assertSame(declaration, failure);
      assertSame(cleanup, failure.getSuppressed()[0]);
      assertEquals(1, releases.get());
      assertEquals(0, fallbacks.get());
      assertTrue(owner.isOpen());
    }
  }

  @Test
  void actionFlowKeepsIndependentCommandsStableIdentityAndDisclosureReadingOrder() {
    try (var owner = host()) {
      var label = new AtomicReference<UiLocal<String>>();
      var unrelated = new AtomicReference<UiLocal<String>>();
      var expanded = new AtomicReference<UiLocal<Boolean>>();
      var calls = new AtomicInteger();
      var command =
          new design.inherent.reform.presentation.ui.UiCommand<Void>() {
            public design.inherent.reform.presentation.ui.UiAvailability availability() {
              return design.inherent.reform.presentation.ui.UiAvailability.READY;
            }

            public design.inherent.reform.presentation.ui.UiActionResult invoke(Void ignored) {
              calls.incrementAndGet();
              return new design.inherent.reform.presentation.ui.UiActionResult.Applied();
            }
          };
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                label.set(scope.local(textKey("flow_label"), "Inspect"));
                unrelated.set(scope.local(textKey("flow_unrelated"), "Unchanged"));
                expanded.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:flow_open"), ValueTypes.bool()),
                        false));
                return Views.actions(
                    "actions",
                    List.of(
                        Views.action(
                            "inspect",
                            UiText.from(label.get(), Component::literal),
                            UiText.of(Component.literal("Inspect this selection.")),
                            command),
                        Views.disclosure(
                            "source",
                            design.inherent.reform.presentation.ui.UiBindings.local(expanded.get()),
                            design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                                UiText.of(Component.literal("Source")),
                                UiText.of(Component.empty()),
                                UiText.of(Component.empty()),
                                branch ->
                                    Views.text(
                                        "details",
                                        Component.empty(),
                                        Component.literal("Exact source facts"))))));
              },
              "fixed")) {
        var first = tree.snapshot().getFirst();
        var second = tree.snapshot().getLast();
        assertSame(first.flow(), second.flow());
        assertNotNull(first.flow());
        assertEquals(
            List.of("Inspect", "Show Source"),
            tree.snapshot().stream().map(r -> r.label().getString()).toList());
        unrelated.get().replace("New unrelated value");
        tree.refresh(false);
        assertSame(
            first,
            tree.snapshot().getFirst(),
            "Geometry decoration cannot invalidate unchanged action input");
        assertSame(second, tree.snapshot().getLast());
        expanded.get().replace(true);
        tree.refresh(false);
        var detail = tree.snapshot().getLast();
        assertNull(detail.flow(), "Expanded source content stays after its trigger row");
        assertTrue(detail.sectionAfter());
        assertEquals("Exact source facts", detail.body().getString());
        assertSame(first, tree.snapshot().getFirst());
        label.get().replace("Inspect current selection");
        tree.refresh(false);
        assertNotSame(
            first,
            tree.snapshot().getFirst(),
            "Changed declared input retires the previous action offer");
        assertSame(first.node(), tree.snapshot().getFirst().node());
        assertEquals(0, calls.get(), "Layout and projection cannot invoke an action");
      }
    }
  }

  @Test
  void actionFlowRejectsAmbiguousPartsAndDuplicateIdentitiesInsteadOfDroppingThem() {
    var text = Views.text("text", Component.empty(), Component.literal("Description"));
    assertThrows(IllegalArgumentException.class, () -> Views.actions("actions", List.of(text)));
    assertThrows(IllegalArgumentException.class, () -> Views.actions("actions", List.of()));
    var action =
        Views.disclosure(
            "source",
            new design.inherent.reform.presentation.ui.UiBinding<Boolean>() {
              public design.inherent.reform.presentation.ui.UiRead<Boolean> value() {
                throw new AssertionError("No source admission during declaration");
              }

              public design.inherent.reform.presentation.ui.UiCommand<Boolean> changes() {
                throw new AssertionError("No commands during declaration");
              }
            },
            design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                UiText.of(Component.literal("Source")),
                UiText.of(Component.empty()),
                UiText.of(Component.empty()),
                scope -> text));
    assertThrows(
        IllegalArgumentException.class, () -> Views.actions("actions", List.of(action, action)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            Views.actions(
                "actions",
                java.util.stream.IntStream.range(0, 33)
                    .mapToObj(
                        i ->
                            Views.disclosure(
                                "source-" + i,
                                ((ViewSpec.Disclosure) action).expanded(),
                                ((ViewSpec.Disclosure) action).parts()))
                    .toList()));
  }

  private static OwnerContext host() {
    return new OwnerContext(Runnable::run, Runnable::run, () -> {}, OwnerContext.Limits.STANDARD);
  }

  private static ViewStateKey<String> textKey(String id) {
    return new ViewStateKey<>(DocumentId.parse("example:" + id), ValueTypes.text(128));
  }

  @Test
  void unchangedDisclosureOfferSurvivesUnrelatedRevisionButChangedMeaningDoesNot() {
    try (var owner = host()) {
      var expanded = new AtomicReference<UiLocal<Boolean>>();
      var unrelated = new AtomicReference<UiLocal<String>>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                unrelated.set(scope.local(textKey("unrelated_offer"), "before"));
                expanded.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:offer_expanded"), ValueTypes.bool()),
                        false));
                return Views.disclosure(
                    "detail",
                    design.inherent.reform.presentation.ui.UiBindings.local(expanded.get()),
                    design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                        UiText.of(Component.literal("Details")),
                        UiText.of(Component.empty()),
                        UiText.of(Component.empty()),
                        branch ->
                            Views.text(
                                "content", Component.literal("Content"), Component.empty())));
              },
              "fixed")) {
        var offered = tree.snapshot().getFirst();
        long revision = tree.scope().revision();
        unrelated.get().replace("after");
        assertTrue(tree.scope().revision() > revision);
        assertFalse(tree.refresh(false), "An unchanged offer must not request a host remount");
        assertSame(offered, tree.snapshot().getFirst());
        expanded.get().replace(true);
        assertTrue(tree.refresh(false));
        assertNotSame(offered, tree.snapshot().getFirst());
        assertFalse(tree.snapshot().stream().anyMatch(row -> row == offered));
        assertEquals("Hide Details", tree.snapshot().getFirst().label().getString());
      }
    }
  }

  @Test
  void disclosureIsLazyAndExplicitlyRetainsOrDisposesItsContent() {
    for (var retention :
        design.inherent.reform.minecraft.client.ui.DisclosureParts.Retention.values()) {
      try (var owner = host()) {
        var expanded = new AtomicReference<UiLocal<Boolean>>();
        var content = new AtomicReference<UiLocal<String>>();
        var creates = new AtomicInteger();
        var closes = new AtomicInteger();
        var tree =
            MountedUiTree.open(
                ClientViewContext.borrow(owner),
                UiLimits.STANDARD,
                (scope, props) -> {
                  expanded.set(
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:expansion"), ValueTypes.bool()),
                          false));
                  return Views.disclosure(
                      "detail",
                      design.inherent.reform.presentation.ui.UiBindings.local(expanded.get()),
                      new design.inherent.reform.minecraft.client.ui.DisclosureParts(
                          UiText.of(Component.literal("Details")),
                          UiText.of(Component.literal("Help")),
                          UiText.of(Component.literal("Selection retained")),
                          branch -> {
                            creates.incrementAndGet();
                            branch.onRetire(closes::incrementAndGet);
                            content.set(branch.local(textKey("detail_text"), "Initial"));
                            return Views.text(
                                "content",
                                UiText.of(Component.empty()),
                                UiText.from(content.get(), Component::literal));
                          },
                          retention));
                },
                "fixed");
        assertEquals(0, creates.get());
        assertEquals("Show Details", tree.snapshot().getFirst().label().getString());
        assertTrue(tree.snapshot().getFirst().body().getString().contains("Selection retained"));
        expanded.get().replace(true);
        tree.refresh(false);
        content.get().replace("Edited");
        tree.refresh(false);
        assertEquals("Edited", tree.snapshot().getLast().body().getString());
        assertEquals("Hide Details", tree.snapshot().getFirst().label().getString());
        assertFalse(tree.snapshot().getFirst().body().getString().contains("Selection retained"));
        expanded.get().replace(false);
        tree.refresh(false);
        assertEquals(1, tree.snapshot().size());
        boolean retained =
            retention
                == design.inherent.reform.minecraft.client.ui.DisclosureParts.Retention.RETAIN;
        assertEquals(retained ? 0 : 1, closes.get());
        expanded.get().replace(true);
        tree.refresh(false);
        assertEquals(retained ? "Edited" : "Initial", tree.snapshot().getLast().body().getString());
        assertEquals(retained ? 1 : 2, creates.get());
        tree.close();
        assertEquals(creates.get(), closes.get());
        assertEquals(0, tree.scope().usage().scopes());
      }
    }
  }

  @Test
  void disclosureConstructionFailureKeepsTriggerAvailableAndRetriesOnlyAfterReopen() {
    try (var owner = host()) {
      var expanded = new AtomicReference<UiLocal<Boolean>>();
      var unrelated = new AtomicReference<UiLocal<String>>();
      var creates = new AtomicInteger();
      var closes = new AtomicInteger();
      var actual = new IllegalArgumentException("Exact failure");
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                expanded.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:failed_expansion"), ValueTypes.bool()),
                        true));
                unrelated.set(scope.local(textKey("unrelated_disclosure"), "first"));
                return Views.disclosure(
                    "detail",
                    design.inherent.reform.presentation.ui.UiBindings.local(expanded.get()),
                    design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                        UiText.of(Component.literal("Details")),
                        UiText.from(unrelated.get(), Component::literal),
                        UiText.of(Component.empty()),
                        branch -> {
                          branch.onRetire(closes::incrementAndGet);
                          if (creates.incrementAndGet() == 1) throw actual;
                          return Views.text(
                              "recovered", Component.empty(), Component.literal("Recovered"));
                        }));
              },
              "fixed");
      assertTrue(tree.snapshot().getFirst().availability().available());
      assertSame(actual, tree.disclosureFailures().getFirst().cause().orElseThrow());
      assertEquals(1, closes.get(), "Partial admission must be refunded");
      unrelated.get().replace("second");
      tree.refresh(false);
      assertEquals(1, creates.get(), "An unrelated update cannot repeat a failed factory");
      expanded.get().replace(false);
      tree.refresh(false);
      expanded.get().replace(true);
      tree.refresh(false);
      assertTrue(tree.disclosureFailures().isEmpty());
      assertEquals("Recovered", tree.snapshot().getLast().body().getString());
      tree.close();
      assertEquals(2, closes.get());
    }
  }

  @Test
  void disclosureContentReadLossClearsPrivateRowsWithoutDisablingTriggerAndRecoversSameScope() {
    try (var owner = host()) {
      var allowed = new boolean[] {true};
      var access = owner.access(() -> allowed[0], () -> false);
      var key = textKey("private_disclosure");
      var saved =
          new design.inherent.reform.presentation.ui.UiObservation.Available<>(
              key.capture("Private details"), 1);
      var creates = new AtomicInteger();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.disclosure(
                      "private",
                      design.inherent.reform.presentation.ui.UiBindings.local(
                          scope.local(
                              new ViewStateKey<>(
                                  DocumentId.parse("example:private_expansion"), ValueTypes.bool()),
                              true)),
                      design.inherent.reform.minecraft.client.ui.DisclosureParts.retained(
                          UiText.of(Component.literal("Details")),
                          UiText.of(Component.empty()),
                          UiText.of(Component.empty()),
                          branch -> {
                            creates.incrementAndGet();
                            var observed =
                                branch.observe(
                                    key,
                                    () -> {
                                      access.require(OwnerContext.Right.READ);
                                      return saved;
                                    });
                            return Views.text(
                                "content",
                                UiText.of(Component.empty()),
                                UiText.from(observed, Component::literal));
                          })),
              "fixed");
      assertEquals("Private details", tree.snapshot().getLast().body().getString());
      allowed[0] = false;
      tree.refresh(false);
      assertTrue(tree.snapshot().getFirst().availability().available());
      assertTrue(
          tree.snapshot().stream()
              .noneMatch(row -> row.body().getString().contains("Private details")));
      assertEquals(1, tree.disclosureFailures().size());
      assertTrue(tree.failure().isEmpty(), "A content failure must stay inside its disclosure");
      allowed[0] = true;
      tree.refresh(false);
      assertEquals("Private details", tree.snapshot().getLast().body().getString());
      assertEquals(1, creates.get());
      tree.close();
    }
  }

  @Test
  void controlledDisclosureToggleDoesNotInventAWriteWhenControllerRefuses() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var value =
          scope.local(
              new ViewStateKey<>(DocumentId.parse("example:refused_expansion"), ValueTypes.bool()),
              false);
      var refusal = new PolicyRefusal("example.refused", "Not now").report();
      var binding =
          new design.inherent.reform.presentation.ui.UiBinding<Boolean>() {
            public design.inherent.reform.presentation.ui.UiRead<Boolean> value() {
              return value;
            }

            public design.inherent.reform.presentation.ui.UiCommand<Boolean> changes() {
              return new design.inherent.reform.presentation.ui.UiCommand<>() {
                public design.inherent.reform.presentation.ui.UiAvailability availability() {
                  return design.inherent.reform.presentation.ui.UiAvailability.READY;
                }

                public design.inherent.reform.presentation.ui.UiActionResult invoke(
                    Boolean ignored) {
                  return new design.inherent.reform.presentation.ui.UiActionResult.Refused(
                      refusal, java.util.Optional.empty());
                }
              };
            }
          };
      assertInstanceOf(
          design.inherent.reform.presentation.ui.UiActionResult.Refused.class,
          design.inherent.reform.presentation.ui.UiBindings.toggle(binding).invoke(null));
      assertFalse(value.snapshot().value());
    }
  }

  @Test
  void unrelatedUpdatesDoNotReprojectTextOrReadiness() {
    try (var owner = host()) {
      var first = new AtomicReference<UiLocal<String>>();
      var second = new AtomicReference<UiLocal<String>>();
      var firstCalls = new AtomicInteger();
      var secondCalls = new AtomicInteger();
      var readiness = new AtomicInteger();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                first.set(scope.local(textKey("incremental_first"), "first"));
                second.set(scope.local(textKey("incremental_second"), "second"));
                var command =
                    new design.inherent.reform.presentation.ui.UiCommand<Void>() {
                      public design.inherent.reform.presentation.ui.UiAvailability availability() {
                        readiness.incrementAndGet();
                        return design.inherent.reform.presentation.ui.UiAvailability.READY;
                      }

                      public design.inherent.reform.presentation.ui.UiActionResult invoke(
                          Void ignored) {
                        return new design.inherent.reform.presentation.ui.UiActionResult.Applied();
                      }

                      public List<design.inherent.reform.presentation.ui.UiRead<?>> dependencies() {
                        return List.of(second.get());
                      }
                    };
                return Views.column(
                    "root",
                    List.of(
                        Views.text(
                            "first",
                            UiText.of(Component.empty()),
                            UiText.from(
                                first.get(),
                                value -> {
                                  firstCalls.incrementAndGet();
                                  return Component.literal(value);
                                })),
                        Views.text(
                            "second",
                            UiText.of(Component.empty()),
                            UiText.from(
                                second.get(),
                                value -> {
                                  secondCalls.incrementAndGet();
                                  return Component.literal(value);
                                })),
                        Views.action(
                            "action",
                            UiText.of(Component.literal("Action")),
                            UiText.of(Component.empty()),
                            command)));
              },
              "fixed")) {
        first.get().replace("changed");
        tree.refresh(false);
        assertEquals(2, firstCalls.get());
        assertEquals(1, secondCalls.get(), "Unrelated text must remain cached");
        assertEquals(1, readiness.get(), "Unrelated action readiness must remain cached");
        second.get().replace("also changed");
        tree.refresh(false);
        assertEquals(2, firstCalls.get());
        assertEquals(2, secondCalls.get());
        assertEquals(2, readiness.get());
      }
    }
  }

  @Test
  void earlierSuppressedCauseIsNotMisclassifiedAsANewCleanupFailure() {
    try (var owner = host()) {
      var failure = new IllegalStateException("actual row construction failure");
      var earlier = new IllegalArgumentException("earlier supplementary cause");
      failure.addSuppressed(earlier);
      var type = ValueTypes.text(128);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.forEach(
                      "rows",
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:suppressed_row"), ValueTypes.list(type, 4)),
                          List.of("row")),
                      type,
                      4,
                      value -> value,
                      (row, key, item, index) -> {
                        throw failure;
                      }),
              "fixed")) {
        assertEquals(
            1,
            tree.rowFailures().size(),
            "An earlier supplementary cause must not defeat the keyed row fallback");
        assertSame(failure, tree.rowFailures().getFirst().cause().orElseThrow());
        assertSame(earlier, failure.getSuppressed()[0]);
      }
    }
  }

  @Test
  void aNewRowCleanupFailureRemainsAFailedRetirement() {
    try (var owner = host()) {
      var failure = new IllegalStateException("construction");
      var cleanup = new IllegalStateException("cleanup");
      var failedScope = new AtomicReference<UiScope>();
      var type = ValueTypes.text(128);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.forEach(
                      "rows",
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:cleanup_row"), ValueTypes.list(type, 4)),
                          List.of("row")),
                      type,
                      4,
                      value -> value,
                      (row, key, item, index) -> {
                        failedScope.set(row);
                        row.onRetire(
                            () -> {
                              throw cleanup;
                            });
                        throw failure;
                      }),
              "fixed")) {
        assertTrue(tree.rowFailures().isEmpty());
        assertSame(failure, tree.failure().orElseThrow());
        assertSame(cleanup, failure.getSuppressed()[0]);
        assertSame(cleanup, failedScope.get().releaseFailure().orElseThrow());
      }
    }
  }

  @Test
  void keyedRowsRetainIdentityAcrossMoveButReadCurrentValuesAndIndices() {
    try (var owner = host()) {
      var items = new AtomicReference<UiLocal<List<String>>>();
      var state = new HashMap<String, UiLocal<String>>();
      var factories = new HashMap<String, Integer>();
      var closes = new HashMap<String, Integer>();
      var type = ValueTypes.text(128);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var source =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:rows"), ValueTypes.list(type, 8)),
                        List.of("a:One", "b:Two"));
                items.set(source);
                return Views.forEach(
                    "items",
                    source,
                    type,
                    4,
                    value -> value.substring(0, 1),
                    (row, key, item, index) -> {
                      factories.merge(key, 1, Integer::sum);
                      row.onRetire(() -> closes.merge(key, 1, Integer::sum));
                      var local = row.local(textKey("row_local"), "local " + key);
                      state.put(key, local);
                      return Views.column(
                          "entry",
                          List.of(
                              Views.text(
                                  "value",
                                  UiText.from(index, n -> Component.literal("Position " + n)),
                                  UiText.from(item, Component::literal)),
                              Views.text(
                                  "local",
                                  UiText.of(Component.empty()),
                                  UiText.from(local, Component::literal))));
                    });
              },
              "fixed")) {
        var a = tree.snapshot().get(0).node();
        var b = tree.snapshot().get(2).node();
        state.get("a").replace("keep a");
        items.get().replace(List.of("b:Updated", "a:One"));
        tree.refresh(false);
        assertSame(b, tree.snapshot().get(0).node());
        assertSame(a, tree.snapshot().get(2).node());
        assertEquals(
            List.of("b:Updated", "local b", "a:One", "keep a"),
            tree.snapshot().stream().map(r -> r.body().getString()).toList());
        assertEquals("Position 1", tree.snapshot().get(2).label().getString());
        assertEquals(java.util.Map.of("a", 1, "b", 1), factories);
        assertTrue(closes.isEmpty());
        items.get().replace(List.of("b:Updated"));
        tree.refresh(false);
        assertEquals(1, closes.get("a"));
        assertFalse(a.scope.isOpen());
        items.get().replace(List.of("a:New", "b:Updated"));
        tree.refresh(false);
        assertNotSame(a, tree.snapshot().getFirst().node());
        assertEquals("local a", tree.snapshot().get(1).body().getString());
        assertEquals(2, factories.get("a"));
      }
      assertEquals(java.util.Map.of("a", 2, "b", 1), closes);
    }
  }

  @Test
  void invalidKeyVectorsAndOversizedListsDoNotPartiallyPublishAndCanRecover() {
    try (var owner = host()) {
      var items = new AtomicReference<UiLocal<List<String>>>();
      var creates = new AtomicInteger();
      var type = ValueTypes.text(128);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var source =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:keys"), ValueTypes.list(type, 8)),
                        List.of("a", "b"));
                items.set(source);
                return Views.forEach(
                    "items",
                    source,
                    type,
                    3,
                    value -> value,
                    (row, key, item, index) -> {
                      creates.incrementAndGet();
                      return Views.text(
                          "value",
                          UiText.of(Component.empty()),
                          UiText.from(item, Component::literal));
                    });
              },
              "fixed")) {
        var before = tree.snapshot();
        for (var invalid : List.of(List.of("x", "x"), List.of(""), List.of("a", "b", "c", "d"))) {
          items.get().replace(invalid);
          tree.refresh(false);
          assertInstanceOf(PolicyRefusal.class, tree.failure().orElseThrow());
          assertEquals(before, tree.snapshot().subList(1, tree.snapshot().size()));
          assertEquals(
              "This list could not update.", tree.snapshot().getFirst().label().getString());
          assertEquals(2, creates.get());
        }
        items.get().replace(List.of("b", "a"));
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertSame(before.get(1).node(), tree.snapshot().get(0).node());
        assertEquals(2, creates.get());
      }
    }
  }

  @Test
  void failedRowKeepsItsSlotCauseAndKeyWithoutReplacingOtherRowsAndRetriesOnUpdate() {
    try (var owner = host()) {
      var items = new AtomicReference<UiLocal<List<String>>>();
      var creates = new HashMap<String, Integer>();
      var closes = new AtomicInteger();
      var failure = new IllegalStateException("actual row factory cause");
      var type = ValueTypes.text(128);
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var source =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:failed_rows"), ValueTypes.list(type, 8)),
                        List.of("a:Good", "b:Bad", "c:Good"));
                items.set(source);
                return Views.forEach(
                    "items",
                    source,
                    type,
                    4,
                    value -> value.substring(0, 1),
                    (row, key, item, index) -> {
                      creates.merge(key, 1, Integer::sum);
                      row.onRetire(closes::incrementAndGet);
                      row.local(textKey("partial_row"), "owned");
                      if (item.snapshot().value().endsWith("Bad")) throw failure;
                      return Views.text(
                          "value",
                          UiText.of(Component.empty()),
                          UiText.from(item, Component::literal));
                    });
              },
              "fixed");
      assertEquals(
          List.of(
              "a:Good", "This item could not be shown. Update the list to try again.", "c:Good"),
          tree.snapshot().stream().map(r -> r.body().getString()).toList());
      var first = tree.snapshot().getFirst().node();
      var last = tree.snapshot().getLast().node();
      var problem = tree.rowFailures().getFirst();
      assertEquals("b", problem.rowKey());
      assertEquals("ui.row_failed", problem.report().issues().getFirst().code());
      assertSame(failure, problem.cause().orElseThrow());
      assertEquals(1, closes.get());
      tree.refresh(false);
      assertEquals(1, creates.get("b"));
      items.get().replace(List.of("a:Good", "b:Repaired", "c:Good"));
      tree.refresh(false);
      assertTrue(tree.rowFailures().isEmpty());
      assertSame(first, tree.snapshot().getFirst().node());
      assertSame(last, tree.snapshot().getLast().node());
      assertEquals(2, creates.get("b"));
      assertEquals("b:Repaired", tree.snapshot().get(1).body().getString());
      tree.close();
      assertEquals(4, closes.get());
      assertEquals(0, tree.scope().usage().stateBytes());
      assertEquals(0, tree.scope().usage().scopes());
    }
  }

  @Test
  void factoriesMountOnceAndSnapshotReadsDoNotProject() {
    try (var owner = host()) {
      var factoryCalls = new AtomicInteger();
      var projections = new AtomicInteger();
      var value = new AtomicReference<UiLocal<String>>();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                factoryCalls.incrementAndGet();
                var local = scope.local(textKey("query"), "first");
                value.set(local);
                return Views.text(
                    "caption",
                    UiText.of(Component.literal("Search")),
                    UiText.from(
                        local,
                        s -> {
                          projections.incrementAndGet();
                          return Component.literal(s);
                        }));
              },
              "immutable");
      assertEquals("first", tree.snapshot().getFirst().body().getString());
      tree.snapshot();
      tree.refresh(false);
      assertEquals(1, factoryCalls.get());
      assertEquals(1, projections.get());
      value.get().replace("current");
      assertTrue(tree.refresh(false));
      assertEquals("current", tree.snapshot().getFirst().body().getString());
      assertEquals(1, factoryCalls.get());
      assertEquals(2, projections.get());
      tree.close();
      assertTrue(owner.isOpen());
      assertEquals(0, tree.scope().usage().scopes());
    }
  }

  @Test
  void actualRetainedViewStateCanBeBorrowedAndExplicitlyRefreshed() {
    try (var owner = host()) {
      var context = ClientViewContext.borrow(owner);
      var key = textKey("view_state");
      var state = new ClientViewState<>(key.capture("first"), context, () -> {});
      var calls = new AtomicInteger();
      var tree =
          MountedUiTree.open(
              context,
              UiLimits.STANDARD,
              (scope, props) -> {
                var source = scope.observe(key, state);
                return Views.text(
                    "text",
                    UiText.of(Component.empty()),
                    UiText.from(
                        source,
                        value -> {
                          calls.incrementAndGet();
                          return Component.literal(value);
                        }));
              },
              "fixed");
      state.replace("second");
      tree.refresh(false);
      assertEquals("second", tree.snapshot().getFirst().body().getString());
      state.refresh();
      tree.refresh(false);
      assertEquals(3, calls.get());
      tree.close();
    }
  }

  @Test
  void conditionalRemovalDisposesBranchCellsAndKeepsAncestorState() {
    try (var owner = host()) {
      var enabled = new AtomicReference<UiLocal<Boolean>>();
      var opened = new AtomicInteger();
      var closed = new AtomicInteger();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var flag =
                    scope.local(
                        new ViewStateKey<>(DocumentId.parse("example:enabled"), ValueTypes.bool()),
                        true);
                enabled.set(flag);
                return Views.show(
                    "detail",
                    flag,
                    branch -> {
                      opened.incrementAndGet();
                      branch.onRetire(closed::incrementAndGet);
                      var local = branch.local(textKey("branch"), "yes");
                      return Views.text(
                          "text",
                          UiText.of(Component.empty()),
                          UiText.from(local, Component::literal));
                    },
                    branch -> Views.text("text", Component.empty(), Component.literal("no")));
              },
              "fixed");
      enabled.get().replace(false);
      tree.refresh(false);
      assertEquals(1, closed.get());
      assertEquals("no", tree.snapshot().getFirst().body().getString());
      enabled.get().replace(true);
      tree.refresh(false);
      assertEquals(2, opened.get());
      assertEquals("yes", tree.snapshot().getFirst().body().getString());
      tree.close();
      assertEquals(2, closed.get());
    }
  }

  @Test
  void factoryFailureAttemptsPartialCleanupAndDoesNotLeakTheBorrowedHostHook() {
    Thread actual = Thread.currentThread();
    try (var owner =
        new OwnerContext(
            Runnable::run,
            Runnable::run,
            () -> {
              if (Thread.currentThread() != actual) throw new IllegalStateException("wrong thread");
            },
            new OwnerContext.Limits(4, 4, 1))) {
      var captured = new AtomicReference<UiScope>();
      var closes = new AtomicInteger();
      var failure = new IllegalStateException("partial factory failure");
      assertSame(
          failure,
          assertThrows(
              IllegalStateException.class,
              () ->
                  MountedUiTree.open(
                      ClientViewContext.borrow(owner),
                      UiLimits.STANDARD,
                      (scope, props) -> {
                        captured.set(scope);
                        scope.onRetire(closes::incrementAndGet);
                        scope.local(textKey("partial"), "owned");
                        throw failure;
                      },
                      "fixed")));
      assertEquals(1, closes.get());
      assertEquals(0, captured.get().usage().stateBytes());
      assertTrue(owner.isOpen());
      try (var fresh =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> Views.text("text", Component.empty(), Component.literal("fresh")),
              "fixed")) {
        assertEquals("fresh", fresh.snapshot().getFirst().body().getString());
      }
    }
  }

  @Test
  void pureTextProjectionCannotEditStateAndFailedReplacementKeepsPriorRows() {
    try (var owner = host()) {
      var state = new AtomicReference<UiLocal<String>>();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var input = scope.local(textKey("input"), "valid");
                state.set(input);
                return Views.text(
                    "text",
                    UiText.of(Component.empty()),
                    UiText.from(
                        input,
                        value -> {
                          if (value.equals("invalid")) input.replace("must not happen");
                          return Component.literal(value);
                        }));
              },
              "fixed");
      state.get().replace("invalid");
      tree.refresh(false);
      var failure = assertInstanceOf(PolicyRefusal.class, tree.failure().orElseThrow());
      assertEquals("ui.write_in_pure_phase", failure.report().issues().getFirst().code());
      assertEquals("invalid", state.get().snapshot().value());
      assertEquals("valid", tree.snapshot().getFirst().body().getString());
      state.get().replace("repaired");
      tree.refresh(false);
      assertTrue(tree.failure().isEmpty());
      assertEquals("repaired", tree.snapshot().getFirst().body().getString());
      tree.close();
    }
  }

  @Test
  void unavailableCollectionRetiresCopiedPrivateRowsBeforeSameSourceRecovery() {
    try (var owner = host()) {
      var allowed = new boolean[] {true};
      var access = owner.access(() -> allowed[0], () -> false);
      var type = ValueTypes.text(128);
      var key =
          new ViewStateKey<>(DocumentId.parse("example:private_rows"), ValueTypes.list(type, 4));
      var saved =
          new design.inherent.reform.presentation.ui.UiObservation.Available<>(
              key.capture(List.of("private")), 1);
      design.inherent.reform.presentation.ui.UiRead<List<String>> source =
          () -> {
            access.require(OwnerContext.Right.READ);
            return saved;
          };
      var rowScopes = new java.util.ArrayList<UiScope>();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) ->
                  Views.forEach(
                      "private",
                      scope.observe(key, source),
                      type,
                      4,
                      s -> s,
                      (row, rowKey, item, index) -> {
                        rowScopes.add(row);
                        return Views.text(
                            "value",
                            UiText.of(Component.empty()),
                            UiText.from(item, Component::literal));
                      }),
              "fixed")) {
        allowed[0] = false;
        tree.refresh(false);
        assertEquals(1, tree.snapshot().size());
        assertFalse(tree.snapshot().getFirst().body().getString().contains("private"));
        assertFalse(
            rowScopes.getFirst().isOpen(),
            "Copied item values must be retired when their admitted source becomes unavailable");
        allowed[0] = true;
        tree.refresh(false);
        assertEquals("private", tree.snapshot().getFirst().body().getString());
        assertEquals(2, rowScopes.size());
        assertTrue(rowScopes.getLast().isOpen());
      }
    }
  }

  @Test
  void switchBranchesFollowAuthoredKeysAndRejectExclusiveAmbiguityBeforeChangingBranch() {
    try (var owner = host()) {
      var first = new AtomicReference<UiLocal<Boolean>>();
      var second = new AtomicReference<UiLocal<Boolean>>();
      var opened = new HashMap<String, Integer>();
      var closed = new HashMap<String, Integer>();
      java.util.function.Function<String, ViewSpec.Branch> branch =
          key ->
              scope -> {
                opened.merge(key, 1, Integer::sum);
                scope.onRetire(() -> closed.merge(key, 1, Integer::sum));
                return Views.text("body", Component.empty(), Component.literal(key));
              };
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                first.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:first_case"), ValueTypes.bool()),
                        false));
                second.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:second_case"), ValueTypes.bool()),
                        false));
                return Views.switchOn(
                    "case",
                    List.of(
                        new ViewSpec.Case("first", first.get(), branch.apply("first")),
                        new ViewSpec.Case("second", second.get(), branch.apply("second"))),
                    branch.apply("fallback"),
                    true);
              },
              "fixed")) {
        assertEquals("fallback", tree.snapshot().getFirst().body().getString());
        first.get().replace(true);
        tree.refresh(false);
        var same = tree.snapshot().getFirst().node();
        second.get().replace(true);
        tree.refresh(false);
        assertEquals(
            "ui.ambiguous_case",
            ((PolicyRefusal) tree.failure().orElseThrow()).report().issues().getFirst().code());
        assertSame(same, tree.snapshot().getFirst().node());
        assertEquals(java.util.Map.of("fallback", 1, "first", 1), opened);
        first.get().replace(false);
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertFalse(same.scope.isOpen());
        assertEquals("second", tree.snapshot().getFirst().body().getString());
        second.get().replace(false);
        tree.refresh(false);
        assertEquals("fallback", tree.snapshot().getFirst().body().getString());
      }
      assertEquals(opened, closed);
    }
  }

  @Test
  void orderedSwitchChoosesFirstMatchingCaseAndRejectsDuplicateCaseIdentity() {
    try (var owner = host()) {
      var secondCalls = new AtomicInteger();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var yes =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:ordered_case"), ValueTypes.bool()),
                        true);
                var first =
                    new ViewSpec.Case(
                        "first",
                        yes,
                        row -> Views.text("text", Component.empty(), Component.literal("first")));
                assertThrows(
                    IllegalArgumentException.class,
                    () ->
                        Views.switchOn("duplicate", List.of(first, first), first.content(), false));
                return Views.switchOn(
                    "ordered",
                    List.of(
                        first,
                        new ViewSpec.Case(
                            "second",
                            yes,
                            row -> {
                              secondCalls.incrementAndGet();
                              return Views.text(
                                  "text", Component.empty(), Component.literal("second"));
                            })),
                    first.content(),
                    false);
              },
              "fixed")) {
        assertEquals("first", tree.snapshot().getFirst().body().getString());
        assertEquals(0, secondCalls.get());
      }
    }
  }

  @Test
  void repeatUsesOnlyDeclaredPositionalSlotsAndRetiresRemovedScopes() {
    try (var owner = host()) {
      var count = new AtomicReference<UiLocal<Integer>>();
      var creates = new HashMap<Integer, Integer>();
      var closes = new AtomicInteger();
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                count.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:slot_count"), ValueTypes.integer(-1, 8)),
                        2));
                return Views.repeat(
                    "decoration",
                    count.get(),
                    5,
                    3,
                    (row, slot) -> {
                      creates.merge(slot, 1, Integer::sum);
                      row.onRetire(closes::incrementAndGet);
                      return Views.text(
                          "slot", Component.empty(), Component.literal("Slot " + slot));
                    });
              },
              "fixed")) {
        var stable = tree.snapshot().getFirst().node();
        count.get().replace(1);
        tree.refresh(false);
        assertEquals(1, closes.get());
        assertSame(stable, tree.snapshot().getFirst().node());
        count.get().replace(3);
        tree.refresh(false);
        assertEquals(
            List.of("Slot 5", "Slot 6", "Slot 7"),
            tree.snapshot().stream().map(r -> r.body().getString()).toList());
        assertEquals(java.util.Map.of(5, 1, 6, 2, 7, 1), creates);
        count.get().replace(4);
        tree.refresh(false);
        assertTrue(tree.failure().isPresent());
        assertEquals(1, tree.snapshot().size());
        assertEquals("This list could not update.", tree.snapshot().getFirst().label().getString());
        assertEquals(4, closes.get());
        count.get().replace(0);
        tree.refresh(false);
        assertTrue(tree.failure().isEmpty());
        assertTrue(tree.snapshot().isEmpty());
      }
      assertEquals(4, closes.get());
    }
  }

  @Test
  void failedKeyVectorBlocksOnlyItsRowsAndKeepsARealRepairCommandAvailable() {
    try (var owner = host()) {
      var items = new AtomicReference<UiLocal<List<String>>>();
      var type = ValueTypes.text(128);
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                var source =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("example:repair_rows"), ValueTypes.list(type, 4)),
                        List.of("a"));
                items.set(source);
                var repair =
                    new design.inherent.reform.presentation.ui.UiCommand<Void>() {
                      public design.inherent.reform.presentation.ui.UiAvailability availability() {
                        return design.inherent.reform.presentation.ui.UiAvailability.READY;
                      }

                      public design.inherent.reform.presentation.ui.UiActionResult invoke(
                          Void ignored) {
                        source.replace(List.of("a"));
                        return new design.inherent.reform.presentation.ui.UiActionResult.Applied();
                      }
                    };
                return Views.column(
                    "view",
                    List.of(
                        Views.action(
                            "repair",
                            UiText.of(Component.literal("Repair")),
                            UiText.of(Component.empty()),
                            repair),
                        Views.forEach(
                            "items",
                            source,
                            type,
                            4,
                            s -> s,
                            (row, key, item, index) ->
                                Views.action(
                                    "row",
                                    UiText.from(item, Component::literal),
                                    UiText.of(Component.empty()),
                                    repair))));
              },
              "fixed")) {
        items.get().replace(List.of("a", "a"));
        tree.refresh(false);
        var actions =
            tree.snapshot().stream().filter(r -> r.kind() == MountedUiTree.Kind.ACTION).toList();
        assertTrue(
            actions.getFirst().availability().available(),
            "A list failure must not disable unrelated repair controls");
        assertFalse(actions.getLast().availability().available());
      }
    }
  }

  @Test
  void permissionLossClearsPreviouslyDisclosedRowsBeforeRecovery() {
    try (var owner = host()) {
      var allowed = new boolean[] {true};
      var access = owner.access(() -> allowed[0], () -> false);
      var key = textKey("private_title");
      var saved =
          new design.inherent.reform.presentation.ui.UiObservation.Available<>(
              key.capture("Private title"), 1);
      design.inherent.reform.presentation.ui.UiRead<String> source =
          () -> {
            access.require(OwnerContext.Right.READ);
            return saved;
          };
      var creates = new AtomicInteger();
      var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, props) -> {
                creates.incrementAndGet();
                var observed = scope.observe(key, source);
                return Views.text(
                    "private",
                    UiText.of(Component.empty()),
                    UiText.from(observed, Component::literal));
              },
              "fixed");
      assertEquals("Private title", tree.snapshot().getFirst().body().getString());
      assertTrue(tree.readingContent().narrationMessage().getString().contains("Private title"));
      allowed[0] = false;
      tree.refresh(false);
      assertTrue(
          tree.snapshot().isEmpty(),
          "Earlier private text must not remain displayed after READ loss");
      assertTrue(tree.failure().isPresent());
      assertFalse(tree.readingContent().narrationMessage().getString().contains("Private title"));
      assertTrue(tree.viewFailure().isEmpty(), "READ loss is not an unexpected view failure");
      allowed[0] = true;
      tree.refresh(false);
      assertEquals("Private title", tree.snapshot().getFirst().body().getString());
      assertTrue(tree.readingContent().narrationMessage().getString().contains("Private title"));
      assertEquals(1, creates.get());
      tree.close();
    }
  }
}
