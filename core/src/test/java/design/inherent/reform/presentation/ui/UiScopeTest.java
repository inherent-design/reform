package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.value.ValueTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class UiScopeTest {
  @Test
  void containmentUsesExactRootAndAncestryWithoutClaimingChildLiveness() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD);
        var foreign = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = root.child();
      var grandchild = child.child();
      assertTrue(root.contains(root));
      assertTrue(root.contains(grandchild));
      assertTrue(child.contains(grandchild));
      assertFalse(child.contains(root));
      assertFalse(root.contains(foreign));
      assertFalse(root.contains(null));
      child.close();
      assertTrue(root.contains(child), "Lineage does not certify a live child");
      assertFalse(child.isOpen());
      assertThrows(PolicyRefusal.class, () -> child.contains(grandchild));
    }
  }

  @Test
  void literalLocalReusesExactTypeAndCellWithoutResetOrExtraAdmission() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.text(16);
      var first = root.local("selection", type, "first");
      first.replace("kept");
      var usage = root.usage();
      assertSame(first, root.local("selection", type, "initial is ignored even if too long"));
      assertEquals("kept", first.snapshot().value());
      assertEquals(usage, root.usage());
      assertThrows(
          PolicyRefusal.class, () -> root.local("selection", ValueTypes.text(16), "other"));
      assertEquals(usage, root.usage());
      try (var child = root.child()) {
        var independent = child.local("selection", type, "child");
        assertNotSame(first, independent);
        assertEquals("child", independent.snapshot().value());
      }
      assertEquals(usage, root.usage());
      assertEquals("kept", first.snapshot().value());
    }
  }

  @Test
  void literalLocalRejectsExplicitKeyCollisionAndInvalidKeysWithoutAllocation() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var type = ValueTypes.text(16);
      root.local(new ViewStateKey<>(DocumentId.parse("reform:local/same"), type), "explicit");
      var usage = root.usage();
      assertThrows(PolicyRefusal.class, () -> root.local("same", type, "new"));
      for (var key : List.of("", "space key", "a".repeat(129), "foreign:name"))
        assertThrows(IllegalArgumentException.class, () -> root.local(key, type, "new"));
      assertEquals(usage, root.usage());
    }
  }

  @Test
  void pureProjectionCannotHideForeignKernelSnapshotOrDisclosureReads() {
    try (var owner = host();
        var first = UiScope.borrow(owner, UiLimits.STANDARD);
        var second = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var foreign = second.local(text("foreign"), "private");
      code(
          "ui.undeclared_dependency",
          () -> first.project(List.of(), () -> foreign.snapshot().value()));
      code("ui.undeclared_dependency", () -> first.project(List.of(), foreign::disclosure));
      assertEquals("private", foreign.snapshot().value(), "The guard must restore after refusal");
    }
  }

  @Test
  void pureProjectionCannotMintAnotherRootAndItsLifetimeHook() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      code(
          "ui.write_in_pure_phase",
          () -> scope.project(List.of(), () -> UiScope.borrow(owner, UiLimits.STANDARD)));
      try (var outside = UiScope.borrow(owner, UiLimits.STANDARD)) {
        assertTrue(outside.isOpen(), "The pure guard is released after the refusal");
      }
    }
  }

  @Test
  void pureProjectionCannotWriteThroughAnotherKernel() {
    try (var owner = host();
        var first = UiScope.borrow(owner, UiLimits.STANDARD);
        var second = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var foreign = second.local(text("foreign"), "kept");
      code(
          "ui.write_in_pure_phase",
          () ->
              first.project(
                  List.of(),
                  () -> {
                    foreign.replace("wrong");
                    return null;
                  }));
      assertEquals("kept", foreign.snapshot().value());
      foreign.replace("outside projection");
      assertEquals("outside projection", foreign.snapshot().value());
    }
  }

  @Test
  void nestedForeignProjectionCannotExpandTheEnclosingReadAdmission() {
    try (var owner = host();
        var first = UiScope.borrow(owner, UiLimits.STANDARD);
        var second = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = first.local(text("allowed"), "kept");
      var foreign = second.local(text("foreign"), "private");
      code(
          "ui.undeclared_dependency",
          () ->
              first.project(
                  List.of(allowed),
                  () ->
                      second.attemptProjection(
                          List.of(foreign), () -> foreign.snapshot().value())));
      assertEquals(
          "kept",
          first.project(
              List.of(allowed),
              () -> {
                var narrowed =
                    first.attemptProjection(List.of(allowed), () -> allowed.snapshot().value());
                return ((UiProjectionAttempt.Value<String>) narrowed).value();
              }));
      assertEquals("private", foreign.snapshot().value());
    }
  }

  @Test
  void equalDiagnosticTextCannotKeepTheWrongEvaluationFailureClassification() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var policy = new AtomicReference<PolicyRefusal>();
      var unexpected = new IllegalArgumentException("Unexpected callback failure");
      var read =
          scope.observe(
              text("changing_failure_kind"),
              () -> {
                if (policy.get() != null) throw policy.get();
                throw unexpected;
              });
      var first = read.evaluationFailure().orElseThrow();
      policy.set(new PolicyRefusal(first.report()));
      scope.refreshObservation(read);
      assertTrue(
          read.evaluationFailure().isEmpty(),
          "The current source refusal is expected, even with identical wording");
      assertSame(
          policy.get(),
          ((UiObservation.Unavailable<String>) read.snapshot()).cause().orElseThrow());
      policy.set(null);
      scope.refreshObservation(read);
      assertSame(unexpected, read.evaluationFailure().orElseThrow().cause());
    }
  }

  @Test
  void evaluationFailurePropagatesWithoutChangingOriginalCauseOrUnavailableContract() {
    try (var owner = host()) {
      var scope = UiScope.borrow(owner, UiLimits.STANDARD);
      var input = scope.local(text("failure_input"), "ready");
      var cause = new IllegalStateException("Exact projection cause");
      var computed =
          scope.derive(
              text("computed"),
              List.of(input),
              values -> {
                if (values.value(input).equals("bad")) throw cause;
                return values.value(input);
              });
      var downstream =
          scope.derive(text("downstream"), List.of(computed), values -> values.value(computed));
      var mirror = UiScope.borrow(owner, UiLimits.STANDARD);
      var borrowed = mirror.observe(text("borrowed_failure"), downstream);
      assertTrue(computed.evaluationFailure().isEmpty());
      input.replace("bad");
      mirror.refreshObservation(borrowed);
      var failure = computed.evaluationFailure().orElseThrow();
      assertSame(cause, failure.cause());
      assertSame(failure, downstream.evaluationFailure().orElseThrow());
      assertSame(failure, borrowed.evaluationFailure().orElseThrow());
      assertSame(
          cause, ((UiObservation.Unavailable<String>) borrowed.snapshot()).cause().orElseThrow());
      code(
          "ui.undeclared_dependency",
          () -> scope.project(List.of(input), computed::evaluationFailure));
      input.replace("recovered");
      mirror.refreshObservation(borrowed);
      assertEquals("recovered", borrowed.snapshot().value());
      assertTrue(computed.evaluationFailure().isEmpty());
      assertTrue(borrowed.evaluationFailure().isEmpty());
      scope.close();
      code("ui.scope_closed", computed::evaluationFailure);
    }
  }

  @Test
  void expectedSourceUnavailableIsNotAnEvaluationFailureEvenWithACause() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var key = text("source_failure");
      var cause = new IllegalStateException("Actual service failure");
      var unavailable =
          new UiObservation.Unavailable<String>(
              new PolicyRefusal("service.unavailable", "The source cannot be read.").report(),
              java.util.Optional.of(cause),
              1);
      var source = scope.observe(key, () -> unavailable);
      assertTrue(source.evaluationFailure().isEmpty());
      assertSame(
          cause, ((UiObservation.Unavailable<String>) source.snapshot()).cause().orElseThrow());
      var derived =
          scope.derive(text("source_dependent"), List.of(source), values -> values.value(source));
      assertTrue(derived.evaluationFailure().isEmpty());
      var broken =
          scope.observe(
              text("broken_callback"),
              () -> {
                throw cause;
              });
      assertSame(cause, broken.evaluationFailure().orElseThrow().cause());
    }
  }

  private static OwnerContext host() {
    Thread owner = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (Thread.currentThread() != owner) throw new IllegalStateException("Wrong host thread");
        },
        new OwnerContext.Limits(4, 4, 4));
  }

  private static ViewStateKey<String> text(String id) {
    return new ViewStateKey<>(DocumentId.parse("test:" + id), ValueTypes.text(1024));
  }

  private static void code(String code, Runnable refused) {
    assertEquals(
        code, assertThrows(PolicyRefusal.class, refused::run).report().issues().getFirst().code());
  }

  @Test
  void targetedObservationRefreshPollsOnlyItsSourceAndRejectsForeignOrPureUse() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD);
        var other = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var first = new AtomicInteger();
      var second = new AtomicInteger();
      var key = text("targeted");
      UiRead<String> input =
          () -> {
            int revision = first.incrementAndGet();
            return new UiObservation.Available<>(key.capture("value" + revision), revision);
          };
      var selected = scope.observe(key, input);
      var otherKey = text("unselected");
      var unselected =
          scope.observe(
              otherKey,
              () -> {
                int revision = second.incrementAndGet();
                return new UiObservation.Available<>(otherKey.capture("other"), revision);
              });
      assertEquals(1, first.get());
      assertEquals(1, second.get());
      scope.refreshObservation(selected);
      assertEquals("value2", selected.snapshot().value());
      assertEquals(2, first.get());
      assertEquals(1, second.get());
      assertEquals("other", unselected.snapshot().value());
      code("ui.binding_mismatch", () -> other.refreshObservation(selected));
      var local = scope.local(text("local"), "local");
      code("ui.binding_mismatch", () -> scope.refreshObservation(local));
      assertThrows(
          PolicyRefusal.class,
          () ->
              scope.project(
                  List.of(selected),
                  () -> {
                    scope.refreshObservation(selected);
                    return "unreachable";
                  }));
      assertEquals(2, first.get());
    }
  }

  @Test
  void nonportableReadsPreserveAcceptedInputBeyondBookmarkEnvelope() {
    try (var owner = host()) {
      var scope = UiScope.borrow(owner, UiLimits.STANDARD);
      String accepted = "x".repeat(32768);
      var type = ValueTypes.text(32768);
      var key =
          new UiReadKey<>(
              DocumentId.parse("test:field_observation"),
              type.snapshotPolicy(),
              design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
              65536,
              value -> value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
      assertThrows(
          IllegalArgumentException.class,
          () -> new ViewStateKey<>(DocumentId.parse("test:bookmark"), type).capture(accepted));
      var source =
          new AtomicReference<UiObservation<String>>(
              new UiObservation.Available<>(key.capture(accepted), 1));
      UiRead<String> reader = source::get;
      var observed = scope.observe(key, reader);
      var derived =
          scope.derive(
              new UiReadKey<>(
                  DocumentId.parse("test:field_derived"),
                  type.snapshotPolicy(),
                  design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
                  65536,
                  value -> value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length),
              List.of(observed),
              in -> in.value(observed));
      assertEquals(accepted, derived.snapshot().value());
      assertEquals(65536, scope.usage().stateBytes());
      assertSame(observed, scope.observe(key, reader));
      scope.close();
      assertEquals(0, scope.usage().stateBytes());
      code("ui.scope_closed", derived::snapshot);
    }
  }

  @Test
  void nonportableReadCopiesMutableDataAndSharesTheActualAggregateAllowance() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, new UiLimits(16, 8, 16, 16, 16, 16, 32))) {
      var key =
          new UiReadKey<byte[]>(
              DocumentId.parse("test:owned_bytes"),
              (value, context) -> value.clone(),
              design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
              64,
              value -> value.length);
      byte[] bytes = new byte[24];
      bytes[0] = 7;
      var frozen = key.capture(bytes);
      bytes[0] = 8;
      assertEquals(7, frozen.value()[0]);
      frozen.value()[0] = 9;
      assertEquals(7, frozen.value()[0]);
      var first = scope.child();
      first.observe(key, () -> new UiObservation.Available<>(frozen, 1));
      var second = scope.child();
      var pending = second.observe(key, () -> new UiObservation.Available<>(frozen, 1));
      assertInstanceOf(UiObservation.Unavailable.class, pending.snapshot());
      assertEquals(24, scope.usage().stateBytes());
      first.close();
      scope.refreshObservations();
      assertEquals(7, pending.snapshot().value()[0]);
      assertEquals(24, scope.usage().stateBytes());
      assertThrows(IllegalArgumentException.class, () -> key.capture(new byte[65]));
    }
  }

  @Test
  void nonportableCaptureAndEqualityPoliciesCannotWriteDuringProjection() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var local = scope.local(text("guarded_capture"), "unchanged");
      var key =
          new UiReadKey<String>(
              DocumentId.parse("test:impure_source"),
              new design.inherent.reform.value.SnapshotPolicy<>() {
                public String freeze(
                    String value, design.inherent.reform.value.SnapshotContext context) {
                  return value;
                }

                public boolean equivalent(String first, String second) {
                  local.replace("illegal");
                  return false;
                }
              },
              design.inherent.reform.value.SnapshotContext.Limits.CONFIGURATION,
              64,
              String::length);
      var source =
          new AtomicReference<UiObservation<String>>(
              new UiObservation.Available<>(key.capture("first"), 1));
      var observed = scope.observe(key, source::get);
      source.set(new UiObservation.Available<>(key.capture("second"), 2));
      scope.refreshObservations();
      assertInstanceOf(UiObservation.Unavailable.class, observed.snapshot());
      assertEquals("unchanged", local.snapshot().value());
    }
  }

  @Test
  void selectiveUseRequiresOnlyBorrowedLifetimeAndNeverClosesItsHost() {
    try (var owner = host()) {
      var scope = UiScope.borrow(owner, UiLimits.STANDARD);
      var local = scope.local(text("query"), "first");
      local.replace("second");
      assertEquals("second", local.snapshot().value());
      scope.close();
      scope.close();
      assertTrue(owner.isOpen());
      assertFalse(scope.isOpen());
      assertEquals(new UiScope.Usage(0, 0, 0, 0, 0, 0), scope.usage());
      code("ui.scope_closed", () -> local.replace("stale"));
      code("ui.scope_closed", local::snapshot);
    }
  }

  @Test
  void stateInitializesOncePerExactKeyAndCannotChangeItsDataContract() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var key = text("query");
      var first = scope.local(key, "first");
      first.replace("retained");
      assertSame(first, scope.local(key, "x".repeat(2048)));
      assertEquals("retained", first.snapshot().value());
      code("ui.binding_mismatch", () -> scope.local(text("query"), "other"));
      assertEquals(1, scope.usage().states());
    }
  }

  @Test
  void cachedDerivationsBatchInDependencyOrderAndDoNotRunOnReads() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "a");
      var calls = new AtomicInteger();
      var upper =
          scope.derive(
              text("upper"),
              List.of(input),
              in -> {
                calls.incrementAndGet();
                return in.value(input).toUpperCase(java.util.Locale.ROOT);
              });
      var caption =
          scope.derive(text("caption"), List.of(upper), in -> "Result: " + in.value(upper));
      assertEquals("Result: A", caption.snapshot().value());
      assertEquals("Result: A", caption.snapshot().value());
      assertEquals(1, calls.get());
      scope.update(
          () -> {
            input.replace("b");
            input.replace("c");
          });
      assertEquals("Result: C", caption.snapshot().value());
      assertEquals(2, calls.get());
      assertEquals(2, scope.usage().dependencies());
    }
  }

  @Test
  void failedUpdateKeepsActualAcceptedLocalChangesAndRefreshesDependents() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "a");
      var result = scope.derive(text("result"), List.of(input), in -> in.value(input));
      assertThrows(
          IllegalStateException.class,
          () ->
              scope.update(
                  () -> {
                    input.replace("accepted");
                    throw new IllegalStateException("later event failed");
                  }));
      assertEquals("accepted", result.snapshot().value());
    }
  }

  @Test
  void projectionCannotWriteOrReadAnUndeclaredDependencyAndRetainsActualCause() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "kept");
      var badWrite =
          scope.derive(
              text("write"),
              List.of(input),
              in -> {
                input.replace("must not happen");
                return "wrong";
              });
      code("ui.write_in_pure_phase", () -> badWrite.snapshot().value());
      assertEquals("kept", input.snapshot().value());
      var badRead = scope.derive(text("read"), List.of(), in -> input.snapshot().value());
      code("ui.undeclared_dependency", () -> badRead.snapshot().value());
      var cause = new IllegalStateException("actual projection failure");
      var failed =
          scope.derive(
              text("failed"),
              List.of(input),
              in -> {
                throw cause;
              });
      var unavailable = assertInstanceOf(UiObservation.Unavailable.class, failed.snapshot());
      assertSame(cause, unavailable.cause().orElseThrow());
    }
  }

  @Test
  void dependencyFailurePropagatesWithoutRunningDownstreamAndCanRecover() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "bad");
      var first =
          scope.derive(
              text("first"),
              List.of(input),
              in -> {
                if (in.value(input).equals("bad"))
                  throw new PolicyRefusal("test.invalid", "Repair input");
                return in.value(input);
              });
      var calls = new AtomicInteger();
      var next =
          scope.derive(
              text("next"),
              List.of(first),
              in -> {
                calls.incrementAndGet();
                return in.value(first);
              });
      code("test.invalid", () -> next.snapshot().value());
      assertEquals(0, calls.get());
      input.replace("repaired");
      assertEquals("repaired", next.snapshot().value());
      assertEquals(1, calls.get());
    }
  }

  @Test
  void byteRefusalPreservesPriorLocalValueAndProjectionBudgetFailureCanRecover() {
    var limits = new UiLimits(8, 4, 8, 8, 8, 8, 40);
    try (var owner = host();
        var scope = UiScope.borrow(owner, limits)) {
      var input = scope.local(text("input"), "a");
      var result = scope.derive(text("result"), List.of(input), in -> in.value(input).repeat(10));
      assertEquals("a".repeat(10), result.snapshot().value());
      code("ui.budget_exceeded", () -> input.replace("x".repeat(100)));
      assertEquals("a", input.snapshot().value());
      input.replace("long");
      code("ui.budget_exceeded", () -> result.snapshot().value());
      assertEquals(6, scope.usage().stateBytes());
      input.replace("b");
      assertEquals("b".repeat(10), result.snapshot().value());
      assertEquals(15, scope.usage().stateBytes());
    }
  }

  @Test
  void childDisposalEndsItsCellsButNotAncestorStateOrOtherChildren() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var retained = scope.local(text("retained"), "query");
      var child = scope.child("detail");
      assertSame(child, scope.child("detail"));
      var local = child.local(text("input"), "detail");
      var calls = new AtomicInteger();
      var dependent =
          scope.derive(
              text("dependency"),
              List.of(local),
              in -> {
                calls.incrementAndGet();
                return in.value(local);
              });
      child.close();
      code("ui.scope_closed", () -> dependent.snapshot().value());
      assertEquals(1, calls.get());
      assertEquals("query", retained.snapshot().value());
      var fresh = scope.child("detail");
      assertNotSame(child, fresh);
      assertEquals("new", fresh.local(text("input"), "new").snapshot().value());
      code("ui.scope_closed", () -> local.replace("stale"));
    }
  }

  @Test
  void differentRootsClosedInputsAndDuplicateDependenciesRefuseBeforeAdmission() {
    try (var owner = host();
        var a = UiScope.borrow(owner, UiLimits.STANDARD);
        var b = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = a.local(text("input"), "a");
      code("ui.binding_mismatch", () -> b.derive(text("result"), List.of(input), in -> "bad"));
      code(
          "ui.binding_mismatch",
          () -> a.derive(text("result"), List.of(input, input), in -> "bad"));
      assertEquals(0, a.usage().projections());
      assertEquals(0, b.usage().dependencies());
    }
  }

  @Test
  void childFirstReverseCleanupAttemptsEverythingAndRetainsFailureWithoutClosingHost() {
    try (var owner = host()) {
      var events = new ArrayList<String>();
      var root = UiScope.borrow(owner, UiLimits.STANDARD);
      var child = root.child("child");
      var first = new IllegalStateException("child failure");
      var second = new IllegalStateException("root failure");
      root.onRetire(
          () -> {
            events.add("root1");
            throw second;
          });
      root.onRetire(() -> events.add("root2"));
      child.onRetire(() -> events.add("child1"));
      child.onRetire(
          () -> {
            assertFalse(root.isOpen());
            events.add("child2");
            throw first;
          });
      assertSame(first, assertThrows(IllegalStateException.class, root::close));
      assertEquals(List.of("child2", "child1", "root2", "root1"), events);
      assertSame(second, first.getSuppressed()[0]);
      assertSame(first, root.releaseFailure().orElseThrow());
      assertEquals(new UiScope.Usage(0, 0, 0, 0, 0, 0), root.usage());
      root.close();
      assertEquals(4, events.size());
      assertTrue(owner.isOpen());
    }
  }

  @Test
  void hostKeepsItsOwnHookOrderAndClosesScopeWithNoResurrection() {
    var owner = host();
    var events = new ArrayList<String>();
    owner.onClose(() -> events.add("before"));
    var root = UiScope.borrow(owner, UiLimits.STANDARD);
    root.child("child").onRetire(() -> events.add("child"));
    root.onRetire(() -> events.add("root"));
    owner.onClose(() -> events.add("after"));
    var input = root.local(text("input"), "kept");
    owner.close();
    assertEquals(List.of("before", "child", "root", "after"), events);
    assertFalse(root.isOpen());
    assertEquals(0, root.usage().stateBytes());
    code("owner.closed", () -> input.replace("late"));
  }

  @Test
  void hostClosureInsideTrustedComputationCannotPublishOrLeakCachedState() {
    var owner = host();
    var root = UiScope.borrow(owner, UiLimits.STANDARD);
    root.derive(
        text("close"),
        List.of(),
        in -> {
          owner.close();
          return "late";
        });
    assertFalse(root.isOpen());
    assertEquals(new UiScope.Usage(0, 0, 0, 0, 0, 0), root.usage());
  }

  @Test
  void wrongThreadCannotReadWriteOrDisposeLiveScope() throws InterruptedException {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "kept");
      var failure = new AtomicReference<Throwable>();
      var thread =
          Thread.startVirtualThread(
              () -> {
                try {
                  assertThrows(IllegalStateException.class, input::snapshot);
                  assertThrows(IllegalStateException.class, () -> input.replace("bad"));
                  assertThrows(IllegalStateException.class, scope::close);
                } catch (Throwable failed) {
                  failure.set(failed);
                }
              });
      thread.join(1000);
      assertFalse(thread.isAlive());
      if (failure.get() != null) fail(failure.get());
      assertEquals("kept", input.snapshot().value());
    }
  }

  @Test
  void failedConstructionRefundsOnlyItsAdmissionAndDoesNotCloseOtherState() {
    var limits = new UiLimits(4, 4, 1, 1, 1, 4, 128);
    try (var owner = host();
        var scope = UiScope.borrow(owner, limits)) {
      var input = scope.local(text("input"), "kept");
      code("ui.budget_exceeded", () -> scope.local(text("extra"), "bad"));
      var failure = new AssertionError("factory failure");
      assertSame(
          failure,
          assertThrows(
              AssertionError.class,
              () ->
                  scope.derive(
                      text("result"),
                      List.of(input),
                      in -> {
                        throw failure;
                      })));
      assertEquals(0, scope.usage().projections());
      assertEquals(0, scope.usage().dependencies());
      assertEquals(6, scope.usage().stateBytes());
      var result = scope.derive(text("result"), List.of(input), in -> in.value(input));
      assertEquals("kept", result.snapshot().value());
      code("ui.budget_exceeded", () -> scope.derive(text("extra"), List.of(), in -> "bad"));
      assertEquals(1, scope.usage().projections());
      assertEquals(1, scope.usage().dependencies());
    }
  }

  @Test
  void forcedHostRetirementCanUnregisterHooksEvenInsideAPureComputation() {
    var owner = host();
    var root = UiScope.borrow(owner, UiLimits.STANDARD);
    var events = new ArrayList<String>();
    var removed = root.onRetire(() -> events.add("unregistered"));
    root.onRetire(removed::close);
    root.derive(
        text("close"),
        List.of(),
        inputs -> {
          owner.close();
          return "late";
        });
    assertFalse(root.isOpen());
    assertTrue(root.releaseFailure().isEmpty());
    assertEquals(List.of(), events);
    assertEquals(new UiScope.Usage(0, 0, 0, 0, 0, 0), root.usage());
  }

  @Test
  void liveProjectionStillCannotUnregisterLifecycleHooks() {
    try (var owner = host()) {
      var root = UiScope.borrow(owner, UiLimits.STANDARD);
      var calls = new AtomicInteger();
      var hook = root.onRetire(calls::incrementAndGet);
      var result =
          root.derive(
              text("bad_cleanup"),
              List.of(),
              inputs -> {
                hook.close();
                return "bad";
              });
      code("ui.write_in_pure_phase", () -> result.snapshot().value());
      assertEquals(1, root.usage().closeHooks());
      root.close();
      assertEquals(1, calls.get());
    }
  }

  @Test
  void scopeAndCleanupLimitsRefuseWithoutAllocatingAndHooksCanBeUnregistered() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, new UiLimits(2, 1, 1, 1, 1, 1, 32))) {
      var child = scope.child("child");
      code("ui.budget_exceeded", () -> child.child("too-deep"));
      code("ui.budget_exceeded", () -> scope.child("too-many"));
      var calls = new AtomicInteger();
      var hook = child.onRetire(calls::incrementAndGet);
      code("ui.budget_exceeded", () -> scope.onRetire(calls::incrementAndGet));
      hook.close();
      scope.onRetire(calls::incrementAndGet);
      child.close();
      assertEquals(0, calls.get());
      assertEquals(1, scope.usage().scopes());
    }
  }

  @Test
  void equalEncodedLocalDataDoesNotRecomputeOrAdvanceTheHostRevision() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "kept");
      var calls = new AtomicInteger();
      scope.derive(
          text("projection"),
          List.of(input),
          in -> {
            calls.incrementAndGet();
            return in.value(input);
          });
      long before = scope.revision();
      input.replace("kept");
      assertEquals(before, scope.revision());
      assertEquals(1, calls.get());
    }
  }

  @Test
  void equalDerivedDataRetainsItsRevisionOnlyWithTheExactCapturedGuards() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var input = scope.local(text("input"), "first");
      var sibling = scope.derive(text("sibling"), List.of(input), in -> in.value(input));
      var action = scope.derive(text("action"), List.of(sibling), in -> "ready");
      var before = action.snapshot();
      var admission = action.disclosure();
      input.replace("second");
      assertSame(before, action.snapshot());
      assertSame(admission, action.disclosure());

      var key = text("guarded_source");
      var guard = new AtomicReference<>(UiDisclosure.capture(() -> {}));
      var source =
          scope.observe(
              text("borrowed_guarded"),
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(key.capture("same"), 1);
                }

                public UiDisclosure disclosure() {
                  return guard.get();
                }
              });
      var guarded = scope.derive(text("guarded_action"), List.of(source), in -> "ready");
      var old = guarded.snapshot();
      var oldAdmission = guarded.disclosure();
      guard.set(UiDisclosure.capture(() -> {}));
      scope.refreshObservations();
      assertNotEquals(old.revision(), guarded.snapshot().revision());
      assertFalse(oldAdmission.sameAdmission(guarded.disclosure()));
    }
  }

  @Test
  void explicitCachedSourcesRefreshWithoutAddingAChangeCapability() {
    try (var owner = host();
        var presentation = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var sourceRoot = UiScope.borrow(owner, UiLimits.STANDARD);
      var original = sourceRoot.local(text("original"), "first");
      var borrowed = presentation.observe(text("borrowed"), original);
      assertFalse(borrowed instanceof UiLocal<?>);
      original.replace("second");
      assertEquals("first", borrowed.snapshot().value());
      presentation.refreshObservations();
      assertEquals("second", borrowed.snapshot().value());
      long before = presentation.revision();
      presentation.refreshObservations();
      assertEquals(before, presentation.revision());
      sourceRoot.close();
      presentation.refreshObservations();
      code("ui.scope_closed", () -> borrowed.snapshot().value());
      assertEquals(0, presentation.usage().stateBytes());
    }
  }

  @Test
  void sourceRefreshIdentityIsPreservedEvenWhenItsDataIsEqual() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var key = text("source");
      var current =
          new AtomicReference<UiObservation<String>>(
              new UiObservation.Available<>(key.capture("same"), 1));
      var read = scope.observe(text("borrowed"), current::get);
      long prior = scope.revision();
      current.set(new UiObservation.Available<>(key.capture("same"), 2));
      scope.refreshObservations();
      assertTrue(scope.revision() > prior);
      assertEquals("same", read.snapshot().value());
    }
  }

  @Test
  void hostProjectionUsesOnlyDeclaredReadsAndCannotWriteOrReturnAfterHostClosure() {
    var owner = host();
    var scope = UiScope.borrow(owner, UiLimits.STANDARD);
    var input = scope.local(text("input"), "kept");
    assertEquals("kept", scope.project(List.of(input, input), () -> input.snapshot().value()));
    code(
        "ui.undeclared_dependency", () -> scope.project(List.of(), () -> input.snapshot().value()));
    code(
        "ui.write_in_pure_phase",
        () ->
            scope.project(
                List.of(input),
                () -> {
                  input.replace("wrong");
                  return "wrong";
                }));
    assertEquals("kept", input.snapshot().value());
    code(
        "owner.closed",
        () ->
            scope.project(
                List.of(input),
                () -> {
                  owner.close();
                  return "late";
                }));
    assertEquals(0, scope.usage().states());
  }

  @Test
  void failedObservationConstructionRemovesItsOwnAdmission() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var fatal = new AssertionError("source construction failed");
      UiRead<String> source =
          () -> {
            throw fatal;
          };
      assertSame(
          fatal, assertThrows(AssertionError.class, () -> scope.observe(text("source"), source)));
      assertEquals(0, scope.usage().states());
      assertEquals(0, scope.usage().stateBytes());
      assertEquals("usable", scope.local(text("source"), "usable").snapshot().value());
    }
  }
}
