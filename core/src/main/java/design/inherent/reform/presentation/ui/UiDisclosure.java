package design.inherent.reform.presentation.ui;

import design.inherent.reform.owner.PolicyRefusal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Captured, owner-thread authority for one published presentation value. Checks may inspect only
 * cached authority/currentness. They must not read a source, evaluate data, submit work, or clean
 * up. A denial latches: restoring access cannot authorize this old publication again. A typed
 * authority refusal supplies a nonprivate policy reason; private value/evaluation diagnostics must
 * not be put in that reason. Unexpected causes are retained internally behind a generic refusal.
 */
public final class UiDisclosure {
  public static final UiDisclosure OPEN = new UiDisclosure(List.of());

  private static final class Gate {
    final Thread thread = Thread.currentThread();
    final Runnable check;
    final UiScope lifetimeOwner;
    PolicyRefusal denied;
    RuntimeException unexpectedCause;

    Gate(Runnable check) {
      this(check, null);
    }

    Gate(Runnable check, UiScope lifetimeOwner) {
      this.check = check;
      this.lifetimeOwner = lifetimeOwner;
    }

    boolean allowed() {
      if (Thread.currentThread() != thread)
        throw new IllegalStateException("Check presentation disclosure on its actual owner thread");
      if (denied != null) return false;
      try {
        check.run();
        return true;
      } catch (PolicyRefusal refused) {
        denied = refused;
      } catch (RuntimeException failed) {
        unexpectedCause = failed;
        denied = new PolicyRefusal("ui.disclosure_unavailable", "This content is unavailable.");
      }
      return false;
    }
  }

  private final List<Gate> gates;

  private UiDisclosure(List<Gate> gates) {
    this.gates = gates;
  }

  /** Capture the actual admitted source/input identity, never a mutable current-source pointer. */
  public static UiDisclosure capture(Runnable requireCurrent) {
    return new UiDisclosure(List.of(new Gate(Objects.requireNonNull(requireCurrent))));
  }

  static UiDisclosure scopeLifetime(UiScope scope) {
    return new UiDisclosure(List.of(new Gate(scope::requireCurrent, scope)));
  }

  UiDisclosure withoutLifetimesWithin(UiScope retired) {
    var retained =
        gates.stream()
            .filter(gate -> gate.lifetimeOwner == null || !gate.lifetimeOwner.within(retired))
            .toList();
    return retained.isEmpty() ? OPEN : new UiDisclosure(retained);
  }

  /** Flatten and deduplicate once at publication; exposure never walks a dependency graph. */
  public static UiDisclosure all(List<UiDisclosure> inputs, int maximumChecks) {
    if (maximumChecks < 0)
      throw new IllegalArgumentException("Finite disclosure allowance required");
    var seen = Collections.newSetFromMap(new IdentityHashMap<Gate, Boolean>());
    var combined = new ArrayList<Gate>();
    for (var input : inputs) {
      for (var gate : Objects.requireNonNull(input).gates) {
        if (!seen.add(gate)) continue;
        if (combined.size() == maximumChecks)
          throw new PolicyRefusal(
              "ui.budget_exceeded", "Presentation disclosure admission is full");
        combined.add(gate);
      }
    }
    return combined.isEmpty() ? OPEN : new UiDisclosure(List.copyOf(combined));
  }

  /** Bounded cached checks only. Latching denial performs no lifecycle or owner operation. */
  public boolean allowed() {
    for (var gate : gates) if (!gate.allowed()) return false;
    return true;
  }

  public Optional<PolicyRefusal> refusal() {
    if (allowed()) return Optional.empty();
    for (var gate : gates) if (gate.denied != null) return Optional.of(gate.denied);
    throw new IllegalStateException("A denied disclosure must retain its cause");
  }

  /** Opaque captured-check identity, not current authorization or equality of predicate results. */
  public boolean sameAdmission(UiDisclosure other) {
    return other != null && gates.equals(other.gates);
  }
}
