package design.inherent.reform.presentation.graphics;

import static org.junit.jupiter.api.Assertions.*;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.reference.ReferenceStamp;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GraphicFrameQueueTest {
  private static final GraphicLimits LIMITS = new GraphicLimits(65536, 65536, 1024, 32, 65536);
  private static final DocumentId MATERIAL = DocumentId.parse("test:material"),
      ALTERNATE = DocumentId.parse("test:alternate"),
      TEXTURE = DocumentId.parse("test:texture");

  private static GraphicSourceStamp stamp() {
    var context = UUID.randomUUID();
    return new LoadedGraphicRequest.Stamp(
        DocumentId.parse("test:provider"),
        UUID.randomUUID(),
        UUID.randomUUID(),
        context,
        new ReferenceStamp(context, DocumentId.parse("test:resources"), UUID.randomUUID(), "0"));
  }

  private static GraphicMesh mesh(float x, DocumentId material) {
    return new GraphicMesh(
        LIMITS,
        List.of(
            new GraphicMesh.Vertex(x, 0, 0, 0, 0, -1, 0, 0, 1),
            new GraphicMesh.Vertex(x + 1, 0, 0, 1, 0, -1, 0, 0, 1),
            new GraphicMesh.Vertex(x, 1, 0, 0, 1, -1, 0, 0, 1)),
        List.of(new GraphicMesh.Triangle(0, 1, 2, material)));
  }

  private static GraphicMotionData data() {
    var material =
        new GraphicMaterial(
            TEXTURE,
            GraphicMaterial.Alpha.OPAQUE,
            0,
            GraphicMaterial.Cull.NONE,
            GraphicMaterial.Filter.NEAREST,
            GraphicMaterial.Wrap.CLAMP);
    return new GraphicMotionData(
        stamp(),
        mesh(0, MATERIAL),
        Map.of(MATERIAL, material, ALTERNATE, material),
        Map.of(TEXTURE, new GraphicPixels(LIMITS, TEXTURE, 1, 1, new int[] {-1})),
        new GraphicGeometryCapacity(3, 1, 1024),
        GraphicCamera.STANDARD,
        List.of());
  }

  @Test
  void changingDataSupportsPreparedMaterialSubsetsWithoutWeakeningFixedScenes() {
    var motion = data();
    motion.requireBudget(LIMITS);
    assertEquals(Set.of(ALTERNATE), motion.scene(mesh(1, ALTERNATE)).materials().keySet());
    assertSame(
        motion.textures().get(TEXTURE), motion.scene(mesh(1, ALTERNATE)).textures().get(TEXTURE));
    assertThrows(
        IllegalArgumentException.class,
        () -> new GraphicScene(motion.initialMesh(), motion.materials(), motion.textures()));
    assertTrue(motion.scene(new GraphicMesh(LIMITS, List.of(), List.of())).mesh().isEmpty());
    assertThrows(
        PolicyRefusal.class, () -> motion.scene(mesh(0, DocumentId.parse("test:foreign"))));
    assertThrows(
        PolicyRefusal.class,
        () -> new GraphicGeometryCapacity(2, 1, 1024).require(motion.initialMesh()));
    assertThrows(
        PolicyRefusal.class,
        () -> new GraphicGeometryCapacity(3, 1, 1).require(motion.initialMesh()));
  }

  @Test
  void heldNativeUseDefersAndCoalescesThenReleasesOnlyAfterRealRetirement() {
    var data = data();
    var ledger = new GraphicLedger(LIMITS);
    var actual = new AtomicReference<GraphicFrame>();
    var lifetime = new RenderLifetime(8, () -> {}, () -> {});
    var use = lifetime.acquire();
    var queue =
        new GraphicFrameQueue(
            data,
            ledger,
            () -> true,
            () -> {},
            new GraphicFrameQueue.Sink() {
              public boolean idle() {
                return lifetime.state().outstandingUses() == 0;
              }

              public void install(GraphicFrame frame) {
                actual.set(frame);
              }
            });
    for (int i = 1; i <= 100; i++) {
      assertEquals(
          GraphicFrameQueue.Admission.DEFERRED,
          queue.offer(new GraphicFrame(data.stamp(), i, mesh(i, MATERIAL))).admission());
      assertEquals(1, ledger.state().resources());
    }
    assertNull(actual.get());
    assertEquals(99, queue.state().superseded().orElseThrow());
    assertTrue(
        ledger.state().peakResources() <= 2, "Reserve replacement before dropping old demand");
    use.retire();
    assertTrue(queue.ready());
    queue.install();
    queue.submitted();
    assertEquals(100, actual.get().revision());
    assertEquals(100, queue.state().submitted());
    queue.close();
    assertEquals(1, ledger.state().resources(), "Close is not native release");
    lifetime.close();
    assertTrue(lifetime.state().released());
    queue.released();
    assertEquals(0, ledger.state().resources());
    assertEquals(0, ledger.state().bytes());
  }

  @Test
  void refusalsPreserveInstalledAndPendingAndEnforceEpochRevisionAndFinitePeaks() {
    var data = data();
    var ledger = new GraphicLedger(LIMITS);
    var idle = new boolean[] {true};
    var current = new boolean[] {true};
    var actual = new AtomicReference<GraphicFrame>();
    var queue =
        new GraphicFrameQueue(
            data,
            ledger,
            () -> current[0],
            () -> {},
            new GraphicFrameQueue.Sink() {
              public boolean idle() {
                return idle[0];
              }

              public void install(GraphicFrame frame) {
                actual.set(frame);
              }
            });
    var first = new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL));
    assertEquals(GraphicFrameQueue.Admission.ADMITTED, queue.offer(first).admission());
    idle[0] = false;
    assertEquals(
        GraphicFrameQueue.Admission.DEFERRED,
        queue.offer(new GraphicFrame(data.stamp(), 2, mesh(2, MATERIAL))).admission());
    var oversizedVertices = new ArrayList<>(data.initialMesh().vertices());
    oversizedVertices.add(data.initialMesh().vertices().getFirst());
    var oversized = new GraphicMesh(LIMITS, oversizedVertices, data.initialMesh().triangles());
    for (var wrong :
        List.of(
            first,
            new GraphicFrame(stamp(), 3, mesh(3, MATERIAL)),
            new GraphicFrame(data.stamp(), 3, oversized),
            new GraphicFrame(data.stamp(), 3, mesh(3, DocumentId.parse("test:foreign")))))
      assertEquals(GraphicFrameQueue.Admission.REFUSED, queue.offer(wrong).admission());
    assertSame(first, actual.get());
    assertEquals(2, queue.state().pending().orElseThrow());
    current[0] = false;
    assertEquals(
        GraphicFrameQueue.Admission.REFUSED,
        queue.offer(new GraphicFrame(data.stamp(), 4, mesh(4, MATERIAL))).admission());
    queue.close();
    assertEquals(1, ledger.state().resources());
    queue.released();
    assertEquals(
        GraphicFrameQueue.Admission.REFUSED,
        queue.offer(new GraphicFrame(data.stamp(), 5, mesh(5, MATERIAL))).admission());
    assertEquals(0, ledger.state().resources());
  }

  @Test
  void budgetRefusalDoesNotDropThePreviouslyRetainedPendingFrame() {
    var data = data();
    var bytes = data.initialMesh().geometryBytes();
    var ledger = new GraphicLedger(new GraphicLimits(65536, 65536, 1024, 1, bytes));
    var queue =
        new GraphicFrameQueue(
            data,
            ledger,
            () -> true,
            () -> {},
            new GraphicFrameQueue.Sink() {
              public boolean idle() {
                return false;
              }

              public void install(GraphicFrame frame) {
                fail("No native retirement was observed");
              }
            });
    assertEquals(
        GraphicFrameQueue.Admission.DEFERRED,
        queue.offer(new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL))).admission());
    assertEquals(
        GraphicFrameQueue.Admission.REFUSED,
        queue.offer(new GraphicFrame(data.stamp(), 2, mesh(2, MATERIAL))).admission());
    assertEquals(1, queue.state().pending().orElseThrow());
    assertEquals(1, queue.state().admitted());
    assertEquals(bytes, ledger.state().bytes());
    queue.close();
    assertEquals(0, ledger.state().bytes());
  }

  @Test
  void foreignReservationAndStaleBatchReservationsCannotTransferOwnership() {
    var data = data();
    var ledger = new GraphicLedger(LIMITS);
    var sink =
        new GraphicFrameQueue.Sink() {
          public boolean idle() {
            return false;
          }

          public void install(GraphicFrame frame) {
            fail("Not idle");
          }
        };
    var a = new GraphicFrameQueue(data, ledger, () -> true, () -> {}, sink);
    var b = new GraphicFrameQueue(data, ledger, () -> true, () -> {}, sink);
    try (var offer = a.reserve(new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL)))) {
      assertThrows(IllegalArgumentException.class, () -> b.stage(offer));
      a.offer(new GraphicFrame(data.stamp(), 2, mesh(2, MATERIAL)));
      assertThrows(PolicyRefusal.class, () -> a.stage(offer));
    }
    a.close();
    b.close();
    assertEquals(0, ledger.state().resources());
  }

  @Test
  void pendingAndInstalledChargesRemainDistinctFromFailedNativeRelease() {
    var data = data();
    var ledger = new GraphicLedger(LIMITS);
    var lifetime =
        new RenderLifetime(
            1,
            () -> {},
            () -> {
              throw new IllegalStateException("release failed");
            });
    var queue =
        new GraphicFrameQueue(
            data,
            ledger,
            () -> true,
            () -> {},
            new GraphicFrameQueue.Sink() {
              public boolean idle() {
                return true;
              }

              public void install(GraphicFrame frame) {}
            });
    queue.offer(new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL)));
    queue.close();
    assertThrows(IllegalStateException.class, lifetime::close);
    assertFalse(lifetime.state().released());
    assertEquals(1, ledger.state().resources(), "No release success means no payload refund");
  }

  @Test
  void allPhaseReservationsValidateBeforeAnyQueueStages() {
    var data = data();
    var ledger = new GraphicLedger(LIMITS);
    var sink =
        new GraphicFrameQueue.Sink() {
          public boolean idle() {
            return false;
          }

          public void install(GraphicFrame frame) {
            fail("Still consuming");
          }
        };
    var a = new GraphicFrameQueue(data, ledger, () -> true, () -> {}, sink);
    var bCurrent = new boolean[] {true};
    var b = new GraphicFrameQueue(data, ledger, () -> bCurrent[0], () -> {}, sink);
    try (var first = a.reserve(new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL)));
        var second = b.reserve(new GraphicFrame(data.stamp(), 1, mesh(1, MATERIAL)))) {
      bCurrent[0] = false;
      assertThrows(
          PolicyRefusal.class, () -> GraphicFrameQueue.stageAll(Map.of(a, first, b, second)));
      assertEquals(0, a.state().admitted());
      assertTrue(a.state().pending().isEmpty());
      bCurrent[0] = true;
      GraphicFrameQueue.stageAll(Map.of(a, first, b, second));
      assertEquals(1, a.state().admitted());
      assertEquals(1, b.state().admitted());
    }
    a.close();
    b.close();
    assertEquals(0, ledger.state().resources());
  }
}
