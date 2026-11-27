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

@SuppressWarnings("try")
class UiDisclosureTest {
  @Test
  void denialWithdrawsTransitiveAndBorrowedCachedDataWithoutPollingOrRecomputing() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD);
        var mirror = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var polls = new AtomicInteger();
      var computes = new AtomicInteger();
      var key = text("private");
      class Source implements UiRead<String> {
        UiDisclosure lease = lease(allowed);

        public UiObservation<String> snapshot() {
          polls.incrementAndGet();
          return new UiObservation.Available<>(key.capture("Private title"), 1);
        }

        public UiDisclosure disclosure() {
          return lease;
        }
      }
      var source = new Source();
      var input = scope.observe(key, source);
      var projected =
          scope.derive(
              text("title"),
              List.of(input),
              values -> {
                computes.incrementAndGet();
                return values.value(input) + " details";
              });
      var independent = scope.local(text("independent"), "Public help");
      var borrowed = mirror.observe(text("borrowed"), projected);
      var oldPublication = projected.disclosure();
      assertEquals("Private title details", borrowed.snapshot().value());
      long publishedRevision = projected.snapshot().revision();
      int before = polls.get(), computed = computes.get();
      long charged = scope.usage().stateBytes();
      allowed.set(false);
      assertFalse(oldPublication.allowed());
      assertInstanceOf(UiObservation.Unavailable.class, projected.snapshot());
      assertTrue(
          projected.snapshot().revision() > publishedRevision,
          "A newly unavailable observation must not reuse the available observation's revision");
      assertSame(projected.snapshot(), projected.snapshot(), "One denial latches one observation");
      assertInstanceOf(UiObservation.Unavailable.class, borrowed.snapshot());
      assertEquals(before, polls.get());
      assertEquals(computed, computes.get());
      assertEquals(
          charged, scope.usage().stateBytes(), "Exposure denial cannot refund retained data");
      assertEquals("Public help", independent.snapshot().value());
      allowed.set(true);
      assertFalse(oldPublication.allowed(), "Access restoration cannot revive an old publication");
      scope.refreshObservations();
      assertInstanceOf(UiObservation.Unavailable.class, projected.snapshot());
      // An explicitly readmitted publication can have identical data and source revision.
      source.lease = lease(allowed);
      scope.refreshObservations();
      mirror.refreshObservations();
      assertEquals("Private title details", borrowed.snapshot().value());
      assertTrue(projected.disclosure().allowed());
      assertFalse(oldPublication.allowed());
      var currentPublication = projected.disclosure();
      scope.close();
      assertFalse(currentPublication.allowed(), "Captured content cannot outlive its scope");
    }
  }

  @Test
  void scopedAuthorityCheckCannotWritePresentationOrReviveAfterScopeClosure() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var local = scope.local(text("local"), "unchanged");
      var illegal = scope.captureDisclosure(() -> local.replace("changed"));
      assertFalse(illegal.allowed());
      assertEquals(
          "ui.write_in_pure_phase",
          illegal.refusal().orElseThrow().report().issues().getFirst().code());
      assertEquals("unchanged", local.snapshot().value());
      var retained = scope.captureDisclosure(List.of(local));
      assertTrue(retained.allowed());
      scope.close();
      assertFalse(retained.allowed());
    }
  }

  @Test
  void recoveryFromProjectionFailureKeepsItsInputAuthorityAndUnavailableBorrowDoesNotChurn() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD);
        var mirror = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var access = new AtomicBoolean(true);
      var gate = lease(access);
      var key = text("guarded");
      var input =
          scope.observe(
              key,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(key.capture("Private"), 1);
                }

                public UiDisclosure disclosure() {
                  return gate;
                }
              });
      var valid = scope.local(text("valid"), "yes");
      var output =
          scope.derive(
              text("output"),
              List.of(input, valid),
              values -> {
                if (values.value(valid).equals("no"))
                  throw new IllegalArgumentException("Exact failure");
                return values.value(input);
              });
      valid.replace("no");
      var borrowed = mirror.observe(text("failed"), output);
      long revision = borrowed.snapshot().revision();
      mirror.refreshObservations();
      assertEquals(revision, borrowed.snapshot().revision());
      valid.replace("yes");
      assertEquals("Private", output.snapshot().value());
      var publication = output.disclosure();
      access.set(false);
      assertFalse(publication.allowed());
      assertInstanceOf(UiObservation.Unavailable.class, output.snapshot());
      assertThrows(PolicyRefusal.class, () -> scope.project(List.of(valid), output::disclosure));
    }
  }

  @Test
  void aFailedPrivateProjectionAndItsBorrowedDiagnosticsKeepReadAuthority() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD);
        var mirror = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var access = new AtomicBoolean(true);
      var lease = lease(access);
      var key = text("diagnostic_input");
      var input =
          scope.observe(
              key,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(key.capture("Private title"), 1);
                }

                public UiDisclosure disclosure() {
                  return lease;
                }
              });
      var cause = new IllegalArgumentException("Private title failed to parse");
      var output =
          scope.derive(
              text("private_failure"),
              List.of(input),
              values -> {
                values.value(input);
                throw cause;
              });
      var borrowed = mirror.observe(text("borrowed_diagnostic"), output);
      assertSame(cause, output.evaluationFailure().orElseThrow().cause());
      assertSame(cause, borrowed.evaluationFailure().orElseThrow().cause());
      var publication = output.disclosure();
      access.set(false);
      assertFalse(
          publication.allowed(), "Failure reports and causes are also private publications");
      assertTrue(output.evaluationFailure().isEmpty());
      assertTrue(borrowed.evaluationFailure().isEmpty());
      assertEquals(
          "test.read_denied",
          ((UiObservation.Unavailable<?>) output.snapshot()).report().issues().getFirst().code());
    }
  }

  @Test
  void aRetiredDependencyIsUnavailableWithoutBecomingARetryableEvaluationFailure() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var child = scope.child();
      var input = child.local(text("retired"), "Private");
      var derived =
          scope.derive(text("retired_projection"), List.of(input), values -> values.value(input));
      child.close();
      assertInstanceOf(UiObservation.Unavailable.class, derived.snapshot());
      assertTrue(derived.evaluationFailure().isEmpty());
    }
  }

  @Test
  void observationExceptionsAndBrokenAdmissionMetadataCannotDisclosePrivateCauses() {
    try (var owner = host();
        var scope = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var access = new AtomicBoolean(true);
      var lease = lease(access);
      var cause = new IllegalArgumentException("Private observation failure");
      var metadataBroken = new AtomicBoolean();
      UiRead<String> source =
          new UiRead<>() {
            public UiObservation<String> snapshot() {
              throw cause;
            }

            public UiDisclosure disclosure() {
              if (metadataBroken.get()) throw new IllegalStateException("Private metadata failure");
              return lease;
            }
          };
      var read = scope.observe(text("observation_failure"), source);
      assertSame(cause, read.evaluationFailure().orElseThrow().cause());
      access.set(false);
      assertTrue(read.evaluationFailure().isEmpty());
      assertEquals(
          "test.read_denied",
          ((UiObservation.Unavailable<?>) read.snapshot()).report().issues().getFirst().code());
      metadataBroken.set(true);
      var unknown = scope.observe(text("metadata_failure"), source);
      assertTrue(unknown.evaluationFailure().isEmpty());
      assertNotSame(
          cause, ((UiObservation.Unavailable<?>) unknown.snapshot()).cause().orElseThrow());
    }
  }

  @Test
  void excessSourceGuardsRefuseBeforeRunningChecksAndKeepTheBudgetReason() {
    var limits = new UiLimits(4, 4, 1, 1, 1, 4, 128);
    try (var owner = host();
        var scope = UiScope.borrow(owner, limits)) {
      var calls = new AtomicInteger();
      var guards =
          java.util.stream.IntStream.range(0, 7)
              .mapToObj(i -> UiDisclosure.capture(calls::incrementAndGet))
              .toList();
      var lease = UiDisclosure.all(guards, 7);
      var key = text("too_many_guards");
      var read =
          scope.observe(
              key,
              new UiRead<String>() {
                public UiObservation<String> snapshot() {
                  return new UiObservation.Available<>(key.capture("Private"), 1);
                }

                public UiDisclosure disclosure() {
                  return lease;
                }
              });
      assertEquals(
          "ui.budget_exceeded",
          ((UiObservation.Unavailable<?>) read.snapshot()).report().issues().getFirst().code());
      assertEquals(0, calls.get());
      assertEquals(0, scope.usage().stateBytes());
    }
  }

  @Test
  void wrongThreadCannotCheckOrPoisonAStillAdmittedLease() throws Exception {
    var gate = UiDisclosure.capture(() -> {});
    var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
    var other =
        new Thread(
            () -> {
              try {
                gate.allowed();
              } catch (RuntimeException refused) {
                failure.set(refused);
              }
            });
    other.start();
    other.join();
    assertInstanceOf(IllegalStateException.class, failure.get());
    assertTrue(gate.allowed());
  }

  @Test
  void combinedChecksAreDeduplicatedBoundedAndLatchWithoutExposingPrivateCauses() {
    var calls = new AtomicInteger();
    var fail = new AtomicBoolean();
    var cause = new IllegalStateException("Exact cached authority failure");
    var gate =
        UiDisclosure.capture(
            () -> {
              calls.incrementAndGet();
              if (fail.get()) throw cause;
            });
    var combined = UiDisclosure.all(List.of(gate, UiDisclosure.all(List.of(gate), 1)), 1);
    assertTrue(combined.allowed());
    assertEquals(1, calls.get());
    fail.set(true);
    assertFalse(combined.allowed());
    // Unexpected authority failures may contain private data. The public refusal is generic;
    // retaining the guard's internal cause must not make it available through Throwable chaining.
    var refused = combined.refusal().orElseThrow();
    assertEquals("ui.disclosure_unavailable", refused.report().issues().getFirst().code());
    assertNull(refused.getCause());
    assertFalse(gate.allowed());
    assertEquals(2, calls.get(), "Denied checks latch without another callback");
    assertThrows(
        PolicyRefusal.class,
        () -> UiDisclosure.all(List.of(gate, UiDisclosure.capture(() -> {})), 1));
  }

  private static UiDisclosure lease(AtomicBoolean allowed) {
    return UiDisclosure.capture(
        () -> {
          if (!allowed.get()) throw new PolicyRefusal("test.read_denied", "Read access ended.");
        });
  }

  private static ViewStateKey<String> text(String id) {
    return new ViewStateKey<>(DocumentId.parse("test:" + id), ValueTypes.text(1024));
  }

  private static OwnerContext host() {
    return new OwnerContext(
        Runnable::run, Runnable::run, () -> {}, new OwnerContext.Limits(4, 4, 4));
  }
}
