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

  @Test
  void unrelatedProjectionFailureStillDrainsLatchedReadWithdrawalOutsideProjection() {
    withdrawalBesideProjectionFailure(false);
  }

  @Test
  void failedWithdrawalStillAttemptsSiblingCleanupAndRetainsBothFailures() {
    withdrawalBesideProjectionFailure(true);
  }

  private void withdrawalBesideProjectionFailure(boolean cleanupFails) {
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var sourceKey =
          new ViewStateKey<>(DocumentId.parse("test:withdraw_private"), ValueTypes.text(128));
      var source =
          new UiRead<String>() {
            final UiDisclosure admission =
                UiDisclosure.capture(
                    () -> {
                      if (!allowed.get())
                        throw new PolicyRefusal("test.read_denied", "Read access ended.");
                    });

            public UiObservation<String> snapshot() {
              return new UiObservation.Available<>(sourceKey.capture("Private section"), 1);
            }

            public UiDisclosure disclosure() {
              return admission;
            }
          };
      var step = new java.util.concurrent.atomic.AtomicReference<UiLocal<Integer>>();
      var witness = new java.util.concurrent.atomic.AtomicReference<UiLocal<Integer>>();
      int[] updates = new int[3], suspends = new int[3];
      var projectionFailure = new IllegalArgumentException("Unrelated presentation failed");
      var cleanupFailure = new IllegalStateException("First interest did not release");
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                step.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("test:withdraw_step"), ValueTypes.integer(0, 1)),
                        0));
                witness.set(
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("test:withdraw_cleanup"), ValueTypes.integer(0, 10)),
                        0));
                var read = scope.observe(sourceKey, source);
                var interests =
                    new java.util.ArrayList<design.inherent.reform.minecraft.client.ui.ViewSpec>();
                for (int i = 0; i < 3; i++) {
                  int index = i;
                  interests.add(
                      Views.managed(
                          "interest" + i,
                          new design.inherent.reform.minecraft.client.ui.UiMountLifecycle() {
                            public void update() {
                              updates[index]++;
                            }

                            public void suspend() {
                              // A real scope write distinguishes normal cleanup from a pure
                              // callback.
                              witness.get().replace(witness.get().snapshot().value() + 1);
                              suspends[index]++;
                              if (cleanupFails && index == 0) throw cleanupFailure;
                            }
                          },
                          Views.text(
                              "body",
                              net.minecraft.network.chat.Component.literal("Interest " + i),
                              net.minecraft.network.chat.Component.empty())));
                }
                return Views.column(
                    "all",
                    List.of(
                        Views.text(
                            "transition",
                            UiText.of(net.minecraft.network.chat.Component.empty()),
                            UiText.from(
                                step.get(),
                                value -> {
                                  if (value == 1) allowed.set(false);
                                  return net.minecraft.network.chat.Component.literal(
                                      "Independent context");
                                })),
                        Views.section(
                            "first",
                            UiText.from(read, net.minecraft.network.chat.Component::literal),
                            List.copyOf(interests.subList(0, 2))),
                        Views.section(
                            "second",
                            UiText.from(read, net.minecraft.network.chat.Component::literal),
                            List.of(interests.get(2))),
                        Views.text(
                            "unrelated",
                            UiText.of(net.minecraft.network.chat.Component.empty()),
                            UiText.from(
                                step.get(),
                                value -> {
                                  if (value == 1) throw projectionFailure;
                                  return net.minecraft.network.chat.Component.literal(
                                      "Healthy before transition");
                                }))));
              },
              "fixed")) {
        // Drive the actual managed-update entry on both admitted sections; no native attachment is
        // claimed.
        var admittedSections =
            tree.snapshot().stream()
                .filter(row -> row.kind() == MountedUiTree.Kind.OPEN)
                .map(MountedUiTree.Row::node)
                .toList();
        admittedSections.forEach(MountedUiTree.Node::beforeObserve);
        assertArrayEquals(new int[] {1, 1, 1}, updates);
        step.get().replace(1);
        tree.refresh(false);
        assertArrayEquals(
            new int[] {1, 1, 1},
            suspends,
            "Every entered interest must receive cleanup even after another projection or cleanup fails");
        assertEquals(
            3, witness.get().snapshot().value(), "Cleanup must run outside pure projection");
        assertFalse(
            tree.readingContent().narrationMessage().getString().contains("Private section"));
        admittedSections.forEach(MountedUiTree.Node::beforeObserve);
        allowed.set(true);
        admittedSections.forEach(MountedUiTree.Node::beforeObserve);
        assertArrayEquals(
            new int[] {1, 1, 1},
            updates,
            "Denied interests cannot update again or revive when the old READ predicate returns");
        if (cleanupFails) {
          var failure = tree.viewFailure().orElseThrow();
          assertEquals("ui.cleanup_failed", failure.summary().issues().getFirst().code());
          assertFalse(failure.disclosure().allowed());
          assertThrows(PolicyRefusal.class, failure::cause);
          assertThrows(PolicyRefusal.class, failure::report);
          assertTrue(
              java.util.Arrays.asList(cleanupFailure.getSuppressed()).contains(projectionFailure));
          tree.refresh(true);
          assertArrayEquals(
              new int[] {1, 1, 1}, updates, "Failed cleanup cannot resume managed work");
          for (int turn = 0; turn < 3; turn++) {
            tree.refresh(true);
            var retainedFailure = tree.viewFailure().orElseThrow();
            assertFalse(
                retainedFailure.disclosure().allowed(),
                "Later poisoned-host updates must retain the actual failed-cleanup admission");
            assertThrows(PolicyRefusal.class, retainedFailure::cause);
            assertThrows(PolicyRefusal.class, retainedFailure::report);
            assertEquals("ui.cleanup_failed", retainedFailure.summary().issues().getFirst().code());
          }
        } else {
          assertSame(projectionFailure, tree.viewFailure().orElseThrow().cause());
        }
      }
    }
  }

  @Test
  void fallbackLiteralRetainsDirectProjectionDiagnosticAdmission() {
    privateFallback(false);
  }

  @Test
  void fallbackLiteralRetainsDerivedDiagnosticAdmissionAfterChildRetirement() {
    privateFallback(true);
  }

  @Test
  void declaredFactoryInputsGuardConstructionDiagnostics() {
    privateFallback(2);
  }

  private void privateFallback(boolean derived) {
    privateFallback(derived ? 1 : 0);
  }

  private void privateFallback(int mode) {
    boolean derived = mode == 1;
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var key =
          new ViewStateKey<>(DocumentId.parse("test:private_failure_input"), ValueTypes.text(128));
      class Source implements UiRead<String> {
        String value = "Secret source value";
        long revision = 1;
        UiDisclosure admission = fresh();

        UiDisclosure fresh() {
          return UiDisclosure.capture(
              () -> {
                if (!allowed.get())
                  throw new PolicyRefusal("test.read_denied", "Read access ended.");
              });
        }

        public UiObservation<String> snapshot() {
          return new UiObservation.Available<>(key.capture(value), revision);
        }

        public UiDisclosure disclosure() {
          return admission;
        }
      }
      var source = new Source();
      var observed =
          new java.util.concurrent.atomic.AtomicReference<
              design.inherent.reform.minecraft.client.ui.UiViewFailure>();
      var reset = new java.util.concurrent.atomic.AtomicReference<UiCommand<Void>>();
      var builds = new AtomicInteger();
      var closes = new AtomicInteger();
      var cause = new IllegalArgumentException("Private diagnostic: Secret source value");
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                var read = scope.observe(key, source);
                return Views.column(
                    "all",
                    List.of(
                        Views.text(
                            "public",
                            net.minecraft.network.chat.Component.literal(
                                "Independent public context"),
                            net.minecraft.network.chat.Component.empty()),
                        Views.errored(
                            "boundary",
                            mode == 2 ? List.of(read) : List.of(),
                            child -> {
                              builds.incrementAndGet();
                              child.onRetire(closes::incrementAndGet);
                              if (mode == 2 && read.snapshot().value().startsWith("Secret"))
                                throw cause;
                              UiRead<String> value =
                                  derived
                                      ? child.derive(
                                          new ViewStateKey<>(
                                              DocumentId.parse("test:private_failure_derived"),
                                              ValueTypes.text(128)),
                                          List.of(read),
                                          inputs -> {
                                            if (inputs.value(read).startsWith("Secret"))
                                              throw cause;
                                            return inputs.value(read);
                                          })
                                      : read;
                              return Views.text(
                                  "value",
                                  UiText.of(net.minecraft.network.chat.Component.empty()),
                                  UiText.from(
                                      value,
                                      current -> {
                                        if (current.startsWith("Secret")) throw cause;
                                        return net.minecraft.network.chat.Component.literal(
                                            current);
                                      }));
                            },
                            (child, failure, retry) -> {
                              observed.set(failure);
                              reset.set(retry);
                              return Views.column(
                                  "fallback",
                                  List.of(
                                      Views.text(
                                          "diagnostic",
                                          net.minecraft.network.chat.Component.literal(
                                              "View failed"),
                                          net.minecraft.network.chat.Component.literal(
                                              failure.cause().getMessage())),
                                      Views.action(
                                          "reset",
                                          UiText.of(
                                              net.minecraft.network.chat.Component.literal(
                                                  "Reset view")),
                                          UiText.of(net.minecraft.network.chat.Component.empty()),
                                          retry)));
                            })));
              },
              "fixed")) {
        assertEquals(1, builds.get());
        assertEquals(1, closes.get());
        assertSame(cause, observed.get().cause());
        assertTrue(
            tree.readingContent().narrationMessage().getString().contains("Secret source value"),
            "An admitted failure must remain useful after failed child retirement");
        allowed.set(false);
        assertAll(
            () ->
                assertFalse(
                    tree.readingContent()
                        .narrationMessage()
                        .getString()
                        .contains("Secret source value"),
                    "Copied fallback literals must retain the failed input's admission"),
            () ->
                assertThrows(
                    PolicyRefusal.class,
                    () -> observed.get().cause(),
                    "Current diagnostic access is guarded too"));
        assertTrue(
            tree.readingContent()
                .narrationMessage()
                .getString()
                .contains("Independent public context"));
        tree.refresh(false);
        allowed.set(true);
        tree.refresh(false);
        assertFalse(
            tree.readingContent().narrationMessage().getString().contains("Secret source value"),
            "Restoring a predicate cannot revive the old diagnostic");
        assertEquals(1, builds.get(), "Recovery does not silently rerun the failed factory");
        source.value = "Recovered";
        source.revision++;
        source.admission = source.fresh();
        tree.refresh(false);
        var oldReset = reset.get();
        assertInstanceOf(
            UiActionResult.Applied.class,
            oldReset.invoke(null),
            "Explicit view-only reset remains available independently of private diagnostic content");
        tree.refresh(false);
        assertEquals("Recovered", tree.snapshot().getLast().body().getString());
        assertEquals(2, builds.get());
        assertEquals(1, closes.get());
        assertInstanceOf(UiActionResult.Refused.class, oldReset.invoke(null));
        assertTrue(owner.isOpen());
      }
      assertEquals(2, closes.get());
    }
  }

  @Test
  void topLevelDiagnosticAndCopiedPolicyFeedbackRetainInputAdmission() {
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var key = new ViewStateKey<>(DocumentId.parse("test:top_diagnostic"), ValueTypes.text(64));
      class Source implements UiRead<String> {
        String value = "Ready";
        long revision = 1;
        UiDisclosure admission =
            UiDisclosure.capture(
                () -> {
                  if (!allowed.get()) throw new PolicyRefusal("test.denied", "Read access ended.");
                });

        public UiObservation<String> snapshot() {
          return new UiObservation.Available<>(key.capture(value), revision);
        }

        public UiDisclosure disclosure() {
          return admission;
        }
      }
      var source = new Source();
      var cause = new PolicyRefusal("test.private", "Private top-level diagnostic");
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                var read = scope.observe(key, source);
                return Views.column(
                    "all",
                    List.of(
                        Views.text(
                            "public",
                            net.minecraft.network.chat.Component.literal("Independent context"),
                            net.minecraft.network.chat.Component.empty()),
                        Views.text(
                            "private",
                            UiText.of(net.minecraft.network.chat.Component.empty()),
                            UiText.from(
                                read,
                                value -> {
                                  if (value.equals("bad")) throw cause;
                                  return net.minecraft.network.chat.Component.literal(value);
                                }))));
              },
              "fixed")) {
        source.value = "bad";
        source.revision++;
        tree.refresh(false);
        var failed = tree.viewFailure().orElseThrow();
        assertSame(cause, failed.cause());
        assertTrue(
            tree.readingContent()
                .narrationMessage()
                .getString()
                .contains("Private top-level diagnostic"));
        allowed.set(false);
        assertAll(
            () -> assertThrows(PolicyRefusal.class, failed::cause),
            () -> assertThrows(PolicyRefusal.class, failed::report),
            () -> assertFalse(failed.toString().contains("Private top-level diagnostic")),
            () ->
                assertFalse(
                    tree.readingContent()
                        .narrationMessage()
                        .getString()
                        .contains("Private top-level diagnostic")));
        assertEquals("ui.projection_failed", failed.summary().issues().getFirst().code());
        assertTrue(
            tree.readingContent().narrationMessage().getString().contains("Independent context"));
      }
    }
  }

  @Test
  void outerFallbackRetainsAdmissionCopiedThroughAFailingInnerFallback() {
    try (var owner = host()) {
      var allowed = new AtomicBoolean(true);
      var key = new ViewStateKey<>(DocumentId.parse("test:nested_diagnostic"), ValueTypes.text(64));
      var admission =
          UiDisclosure.capture(
              () -> {
                if (!allowed.get()) throw new PolicyRefusal("test.denied", "Read access ended.");
              });
      var observed =
          new java.util.concurrent.atomic.AtomicReference<
              design.inherent.reform.minecraft.client.ui.UiViewFailure>();
      var outerCause = new IllegalStateException("Private outer fallback");
      try (var tree =
          MountedUiTree.open(
              ClientViewContext.borrow(owner),
              UiLimits.STANDARD,
              (scope, ignored) -> {
                var read =
                    scope.observe(
                        key,
                        new UiRead<String>() {
                          public UiObservation<String> snapshot() {
                            return new UiObservation.Available<>(key.capture("Secret"), 1);
                          }

                          public UiDisclosure disclosure() {
                            return admission;
                          }
                        });
                var trigger =
                    scope.local(
                        new ViewStateKey<>(
                            DocumentId.parse("test:nested_trigger"), ValueTypes.bool()),
                        true);
                return Views.errored(
                    "outer",
                    outer ->
                        Views.errored(
                            "inner",
                            inner ->
                                Views.text(
                                    "value",
                                    UiText.of(net.minecraft.network.chat.Component.empty()),
                                    UiText.from(
                                        read,
                                        value -> {
                                          throw new IllegalArgumentException(value);
                                        })),
                            (inner, failure, reset) -> {
                              assertEquals("Secret", failure.cause().getMessage());
                              return Views.text(
                                  "failed-again",
                                  UiText.of(net.minecraft.network.chat.Component.empty()),
                                  UiText.from(
                                      trigger,
                                      value -> {
                                        throw outerCause;
                                      }));
                            }),
                    (outer, failure, reset) -> {
                      observed.set(failure);
                      return Views.text(
                          "outer-diagnostic",
                          net.minecraft.network.chat.Component.empty(),
                          net.minecraft.network.chat.Component.literal(
                              failure.cause().getMessage()));
                    });
              },
              "fixed")) {
        assertSame(outerCause, observed.get().cause());
        assertTrue(
            tree.readingContent()
                .narrationMessage()
                .getString()
                .contains("Private outer fallback"));
        allowed.set(false);
        assertFalse(
            tree.readingContent()
                .narrationMessage()
                .getString()
                .contains("Private outer fallback"));
        assertThrows(PolicyRefusal.class, observed.get()::cause);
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
