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

class UiInspectionTest {
  private static OwnerContext host() {
    var thread = Thread.currentThread();
    return new OwnerContext(
        Runnable::run,
        Runnable::run,
        () -> {
          if (thread != Thread.currentThread()) throw new IllegalStateException("Wrong thread");
        },
        OwnerContext.Limits.STANDARD);
  }

  private static ViewStateKey<String> key(String id) {
    return new ViewStateKey<>(DocumentId.parse("secret:" + id), ValueTypes.text(128));
  }

  @Test
  void originUsesActualAncestryNotKernelLocalIdsAndSurvivesTraversalTruncation() {
    try (var owner = host();
        var otherRoot = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var target = UiScope.borrow(owner, UiLimits.STANDARD);
      var child = target.child();
      var sibling = target.child();
      assertEquals(target.inspectionIdentity(), otherRoot.inspectionIdentity());
      var packet = target.inspect(new UiInspectionSnapshot.Limits(1, 1, 1));
      assertTrue(packet.metadata().truncated());
      assertTrue(packet.originContains(target));
      assertTrue(packet.originContains(child));
      assertFalse(packet.originContains(otherRoot));
      var nested = child.inspect(UiInspectionSnapshot.Limits.STANDARD);
      assertTrue(nested.originContains(child));
      assertFalse(nested.originContains(target));
      assertFalse(nested.originContains(sibling));
      target.close();
      assertThrows(PolicyRefusal.class, () -> packet.originContains(otherRoot));
    }
  }

  @Test
  void earlierMetadataConstructorPreservesUnknownChargesInsteadOfInventingZero() {
    var authored =
        new UiInspectionSnapshot.Metadata(
            1, List.of(new UiInspectionSnapshot.Scope(1, 0)), List.of(), List.of(), false, 0);
    assertEquals(UiInspectionSnapshot.FORMAT_VERSION, authored.formatVersion());
    assertTrue(authored.includedStateBytes().isEmpty());
    assertTrue(authored.operations().isEmpty());
  }

  @Test
  void capturesOnlyCommittedRedactedMetadataWithoutPollingOrEvaluating() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var polls = new AtomicInteger();
      var computes = new AtomicInteger();
      var child = root.child("private-child-name");
      var local = child.local(key("private_local"), "password-contents");
      var sourceKey = key("private_source");
      var source =
          root.observe(
              sourceKey,
              () -> {
                polls.incrementAndGet();
                return new UiObservation.Available<>(sourceKey.capture("private-source-data"), 1);
              });
      root.derive(
          key("private_derived"),
          List.of(local, source),
          values -> {
            computes.incrementAndGet();
            return values.value(local) + values.value(source);
          });
      long revision = root.revision();
      var usage = root.usage();
      var first = root.inspect(UiInspectionSnapshot.Limits.STANDARD).metadata();
      var second = root.inspect(UiInspectionSnapshot.Limits.STANDARD).metadata();
      assertEquals(first, second);
      assertEquals(2, first.scopes().size());
      assertEquals(3, first.nodes().size());
      assertEquals(2, first.dependencies().size());
      assertEquals(1, polls.get());
      assertEquals(1, computes.get());
      assertEquals(revision, root.revision());
      assertEquals(usage, root.usage());
      assertEquals(UiInspectionSnapshot.FORMAT_VERSION, first.formatVersion());
      assertEquals(usage.stateBytes(), first.includedStateBytes().orElseThrow());
      assertTrue(first.operations().isEmpty());
      assertFalse(first.toString().contains("private"));
      assertFalse(first.toString().contains("password"));
      assertFalse(first.truncated());
      assertThrows(UnsupportedOperationException.class, () -> first.nodes().clear());
      local.replace("changed");
      var next = root.inspect(UiInspectionSnapshot.Limits.STANDARD).metadata();
      assertEquals(
          first.nodes().stream().map(UiInspectionSnapshot.Node::identity).toList(),
          next.nodes().stream().map(UiInspectionSnapshot.Node::identity).toList());
      assertNotEquals(first.revision(), next.revision());
    }
  }

  @Test
  void readWithdrawalRedactsNewSnapshotsAndRevokesOldAccessWithoutChangingRevision() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var allowed = new AtomicBoolean(true);
      var admission =
          root.captureDisclosure(
              () -> {
                if (!allowed.get())
                  throw new PolicyRefusal("test.read_withdrawn", "Read withdrawn");
              });
      var type = key("guarded");
      root.observe(
          type,
          new UiRead<String>() {
            public UiObservation<String> snapshot() {
              return new UiObservation.Available<>(type.capture("secret"), 1);
            }

            public UiDisclosure disclosure() {
              return admission;
            }
          });
      var old = root.inspect(UiInspectionSnapshot.Limits.STANDARD);
      assertEquals(1, old.metadata().nodes().size());
      long revision = root.revision();
      allowed.set(false);
      var redacted = root.inspect(UiInspectionSnapshot.Limits.STANDARD).metadata();
      assertTrue(redacted.nodes().isEmpty());
      assertEquals(1, redacted.redactedNodes());
      assertEquals(0, redacted.includedStateBytes().orElseThrow());
      assertTrue(root.usage().stateBytes() > 0, "Redacted bytes remain charged, not disclosed");
      assertEquals(revision, root.revision(), "Inspection must not create denied value packets");
      assertThrows(PolicyRefusal.class, old::metadata);
      allowed.set(true);
      assertThrows(PolicyRefusal.class, old::metadata, "Old admission denial latches");
    }
  }

  @Test
  void finiteTraversalIncludesNoDanglingDependenciesAndRefusesPureOrWrongThreadUse()
      throws Exception {
    try (var owner = host()) {
      var root = UiScope.borrow(owner, UiLimits.STANDARD);
      var a = root.local(key("a"), "a");
      var b = root.derive(key("b"), List.of(a), v -> v.value(a));
      root.derive(key("c"), List.of(a, b), v -> v.value(a));
      root.child("child").local(key("d"), "d");
      var clipped = root.inspect(new UiInspectionSnapshot.Limits(1, 2, 1)).metadata();
      assertTrue(clipped.truncated());
      assertEquals(2, clipped.nodes().size());
      assertTrue(clipped.includedStateBytes().orElseThrow() < root.usage().stateBytes());
      var identities = clipped.nodes().stream().map(UiInspectionSnapshot.Node::identity).toList();
      assertTrue(
          clipped.dependencies().stream()
              .allMatch(e -> identities.contains(e.input()) && identities.contains(e.dependent())));
      var edges = root.inspect(new UiInspectionSnapshot.Limits(4, 4, 1)).metadata();
      assertTrue(edges.truncated());
      assertEquals(1, edges.dependencies().size());
      assertThrows(
          PolicyRefusal.class,
          () -> root.project(List.of(), () -> root.inspect(UiInspectionSnapshot.Limits.STANDARD)));
      var snapshot = root.inspect(UiInspectionSnapshot.Limits.STANDARD);
      var denied = new AtomicBoolean();
      var other =
          new Thread(
              () -> {
                try {
                  snapshot.metadata();
                } catch (IllegalStateException expected) {
                  denied.set(true);
                }
              });
      other.start();
      other.join();
      assertTrue(denied.get());
      root.close();
      assertThrows(PolicyRefusal.class, snapshot::metadata);
    }
  }

  @Test
  void hostileDisclosureCannotMutateLocalStateDuringInspection() {
    try (var owner = host();
        var root = UiScope.borrow(owner, UiLimits.STANDARD)) {
      var local = root.local(key("local"), "original");
      var hostile = new AtomicBoolean();
      var admission =
          root.captureDisclosure(
              () -> {
                if (hostile.get()) local.replace("wrong");
              });
      var type = key("hostile");
      root.observe(
          type,
          new UiRead<String>() {
            public UiObservation<String> snapshot() {
              return new UiObservation.Available<>(type.capture("data"), 1);
            }

            public UiDisclosure disclosure() {
              return admission;
            }
          });
      hostile.set(true);
      var snapshot = root.inspect(UiInspectionSnapshot.Limits.STANDARD).metadata();
      assertEquals(1, snapshot.redactedNodes());
      assertEquals("original", local.snapshot().value());
    }
  }
}
