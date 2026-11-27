package design.inherent.reform.presentation.ui;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.OwnerContext;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ViewStateKey;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class UiProjectionAttemptTest {
  private static ViewStateKey<String> key(String name) {
    return new ViewStateKey<>(DocumentId.parse("test:" + name), ValueTypes.text(128));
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

  @Test
  void nestedAttemptsNarrowDeclaredReadsWithoutAdmittingWrites() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var a = root.local(key("a"), "A");
      var b = root.local(key("b"), "B");
      root.project(
          List.of(a),
          () -> {
            var value =
                assertInstanceOf(
                    UiProjectionAttempt.Value.class,
                    root.attemptProjection(List.of(a), () -> a.snapshot().value()));
            assertEquals("A", value.value());
            assertThrows(
                PolicyRefusal.class,
                () -> root.attemptProjection(List.of(b), () -> b.snapshot().value()));
            var failed =
                assertInstanceOf(
                    UiProjectionAttempt.Failed.class,
                    root.attemptProjection(
                        List.of(a),
                        () -> {
                          a.replace("changed");
                          return "bad";
                        }));
            assertEquals(
                "ui.write_in_pure_phase",
                ((PolicyRefusal) failed.cause()).report().issues().getFirst().code());
            return null;
          });
      assertEquals("A", a.snapshot().value());
    }
  }

  @Test
  void transferredDiagnosticRetiresUiStateAndKeepsActualSourceAdmission() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var sourceKey = key("source");
      var admission =
          UiDisclosure.capture(
              () -> {
                if (!allowed.get()) throw new PolicyRefusal("test.denied", "Read access ended.");
              });
      var source =
          root.observe(
              sourceKey,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(sourceKey.capture("Secret"), 1);
                }

                public UiDisclosure disclosure() {
                  return admission;
                }
              });
      var child = root.child();
      var closes = new AtomicInteger();
      child.onRetire(closes::incrementAndGet);
      var local = child.derive(key("derived"), List.of(source), inputs -> inputs.value(source));
      var cause = new IllegalStateException("Private failure Secret");
      var failed =
          assertInstanceOf(
              UiProjectionAttempt.Failed.class,
              root.attemptProjection(
                  List.of(local),
                  () -> {
                    throw cause;
                  }));
      assertSame(cause, failed.cause());
      var transferred = root.retireForFailure(child, failed.disclosure());
      assertFalse(child.isOpen());
      assertEquals(1, closes.get());
      assertTrue(owner.isOpen());
      assertThrows(
          PolicyRefusal.class, failed::cause, "The old publication still owns its old lifetime");
      var copy = new UiProjectionAttempt.Failed<>(cause, transferred);
      assertSame(cause, copy.cause());
      allowed.set(false);
      assertFalse(transferred.allowed());
      assertThrows(PolicyRefusal.class, copy::cause);
      allowed.set(true);
      assertFalse(transferred.allowed(), "The transferred source admission still latches denial");
      assertFalse(copy.toString().contains("Secret"));
    }
  }

  @SuppressWarnings(
      "try") // Deliberate early retirement; try-with-resources still guarantees cleanup.
  @Test
  void transferCannotRetireForeignOrAncestorScopesOrRunInProjection() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD);
        var other = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = root.child();
      var closes = new AtomicInteger();
      child.onRetire(closes::incrementAndGet);
      assertThrows(PolicyRefusal.class, () -> root.retireForFailure(other, UiDisclosure.OPEN));
      assertThrows(PolicyRefusal.class, () -> child.retireForFailure(root, UiDisclosure.OPEN));
      assertThrows(PolicyRefusal.class, () -> root.retireForFailure(root, UiDisclosure.OPEN));
      var failed =
          assertInstanceOf(
              UiProjectionAttempt.Failed.class,
              root.attemptProjection(
                  List.of(), () -> root.retireForFailure(child, UiDisclosure.OPEN)));
      assertInstanceOf(PolicyRefusal.class, failed.cause());
      assertEquals(0, closes.get());
      assertTrue(child.isOpen());
      assertTrue(other.isOpen());
      var live = root.retireForFailure(child, UiDisclosure.OPEN);
      assertTrue(live.allowed());
      assertEquals(1, closes.get());
      root.close();
      assertFalse(live.allowed());
      assertTrue(owner.isOpen());
    }
  }

  @Test
  void cleanupFailureCannotReturnASuccessfulDiagnosticTransfer() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = root.child();
      var failure = new IllegalArgumentException("Release failed");
      child.onRetire(
          () -> {
            throw failure;
          });
      assertSame(
          failure,
          assertThrows(
              IllegalArgumentException.class,
              () -> root.retireForFailure(child, UiDisclosure.OPEN)));
      assertFalse(child.isOpen());
      assertSame(failure, child.releaseFailure().orElseThrow());
      assertTrue(root.isOpen());
    }
  }

  @Test
  void opaqueServiceChecksCannotBeStrippedAsUiLifetimes() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = root.child();
      var sourceKey = key("opaque");
      var calls = new AtomicInteger();
      var opaque = child.captureDisclosure(() -> {});
      var source =
          child.observe(
              sourceKey,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  calls.incrementAndGet();
                  return new UiObservation.Available<>(sourceKey.capture("Secret"), 1);
                }

                public UiDisclosure disclosure() {
                  return opaque;
                }
              });
      var value = root.attemptProjection(List.of(source), () -> source.snapshot().value());
      int before = calls.get();
      var transferred = root.retireForFailure(child, value.disclosure());
      assertFalse(
          transferred.allowed(), "An opaque check still belongs to its actual service lifetime");
      assertEquals(before, calls.get(), "Transfer and exposure cannot poll observation suppliers");
    }
  }

  @SuppressWarnings("try") // Observe the borrowed source ending before this reporting root.
  @Test
  void foreignSourceLifetimeRemainsRequiredAfterOwnedUiRetires() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD);
        var sourceOwner = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = root.child();
      var sourceKey = key("borrowed");
      var borrowed = sourceOwner.captureDisclosure(List.of());
      var source =
          child.observe(
              sourceKey,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(sourceKey.capture("Secret"), 1);
                }

                public UiDisclosure disclosure() {
                  return borrowed;
                }
              });
      var value = root.attemptProjection(List.of(source), () -> source.snapshot().value());
      var transferred = root.retireForFailure(child, value.disclosure());
      assertTrue(sourceOwner.isOpen());
      assertTrue(transferred.allowed());
      sourceOwner.close();
      assertFalse(transferred.allowed());
      assertTrue(root.isOpen());
    }
  }

  @Test
  void oversizedProjectionAdmissionRefusesBeforeInvokingCallback() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var read = root.local(key("limit"), "A");
      var invoked = new AtomicBoolean();
      assertThrows(
          PolicyRefusal.class,
          () ->
              root.attemptProjection(
                  java.util.Collections.nCopies(UiLimits.STANDARD.maximumDependencies() + 1, read),
                  () -> {
                    invoked.set(true);
                    return "bad";
                  }));
      assertFalse(invoked.get());
      assertEquals("A", read.snapshot().value());
    }
  }

  @Test
  void unexpectedGuardCauseStaysBehindThePublicUnavailableReason() {
    var calls = new AtomicInteger();
    var secret = new IllegalArgumentException("Private guard value");
    var guard =
        UiDisclosure.capture(
            () -> {
              calls.incrementAndGet();
              throw secret;
            });
    assertFalse(guard.allowed());
    var publicRefusal = guard.refusal().orElseThrow();
    assertEquals("ui.disclosure_unavailable", publicRefusal.report().issues().getFirst().code());
    assertNull(
        publicRefusal.getCause(),
        "A generic public refusal cannot expose an unexpected private guard cause");
    assertFalse(publicRefusal.toString().contains("Private guard value"));
    assertFalse(guard.allowed());
    assertEquals(1, calls.get());
  }

  @Test
  void deniedProjectionCannotInvokeItsCallback() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var invoked = new AtomicBoolean();
      var sourceKey = key("denied_attempt");
      var guard =
          UiDisclosure.capture(
              () -> {
                if (!allowed.get()) throw new PolicyRefusal("test.denied", "Read access ended.");
              });
      var source =
          root.observe(
              sourceKey,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(sourceKey.capture("Secret"), 1);
                }

                public UiDisclosure disclosure() {
                  return guard;
                }
              });
      allowed.set(false);
      var attempted =
          root.attemptProjection(
              List.of(source),
              () -> {
                invoked.set(true);
                return "Secret";
              });
      assertFalse(invoked.get(), "Denied inputs cannot invoke presentation callbacks");
      assertInstanceOf(UiProjectionAttempt.Failed.class, attempted);
      assertFalse(attempted.disclosure().allowed());
    }
  }

  @Test
  void diagnosticBudgetRefusalStillRetiresItsOwnedFailedSubtree() {
    try (var owner = owner();
        var root = UiScope.borrow(owner, new UiLimits(4, 4, 4, 4, 4, 4, 4096))) {
      var child = root.child();
      var closed = new AtomicInteger();
      child.onRetire(closed::incrementAndGet);
      var calls = new AtomicInteger();
      var guards = new java.util.ArrayList<UiDisclosure>();
      for (int i = 0; i < root.disclosureLimit(); i++)
        guards.add(UiDisclosure.capture(calls::incrementAndGet));
      var full = UiDisclosure.all(guards, root.disclosureLimit());
      var transferred = root.retireForFailure(child, full);
      assertFalse(child.isOpen());
      assertEquals(1, closed.get());
      assertTrue(root.isOpen());
      assertFalse(transferred.allowed());
      assertEquals(
          "ui.budget_exceeded",
          transferred.refusal().orElseThrow().report().issues().getFirst().code());
      assertEquals(0, calls.get(), "Refused metadata admission cannot call source guards");
    }
  }
}
