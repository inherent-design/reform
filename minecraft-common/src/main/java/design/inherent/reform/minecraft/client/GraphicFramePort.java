package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.internal.ClientSettingsRuntime;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.graphics.*;
import java.util.Objects;

/** Actual-ready preparation capability; construction is confined to the owning native host. */
public final class GraphicFramePort {
  private final GraphicSourceStamp stamp;
  private final GraphicGeometryCapacity capacity;
  final GraphicFrameQueue queue;
  private Object batch, coordinator;

  GraphicFramePort(GraphicMotionData data, GraphicFrameQueue queue) {
    stamp = data.stamp();
    capacity = data.capacity();
    this.queue = Objects.requireNonNull(queue);
  }

  public GraphicSourceStamp stamp() {
    return stamp;
  }

  public GraphicGeometryCapacity capacity() {
    return capacity;
  }

  public GraphicFrameQueue.State state() {
    return queue.state();
  }

  public GraphicFrameQueue.Outcome offer(GraphicFrame frame) {
    ClientSettingsRuntime.requireClientThread();
    if (batch != null || coordinator != null)
      return new GraphicFrameQueue.Outcome(
          GraphicFrameQueue.Admission.REFUSED,
          frame.revision(),
          new PolicyRefusal("preview.frame_batch", "This preview has an admitted grouped phase")
              .report());
    return queue.offer(frame);
  }

  void pump() {
    if (batch == null && coordinator == null && queue.ready()) queue.install();
  }

  void coordinate(Object owner) {
    if (coordinator != null && coordinator != owner)
      throw new PolicyRefusal("preview.frame_owner", "This port belongs to another composition");
    coordinator = owner;
  }

  void revoke() {
    batch = null;
    coordinator = null;
    queue.close();
  }

  boolean grouped(Object owner) {
    return batch == owner;
  }

  void group(Object owner) {
    if (batch != null && batch != owner)
      throw new PolicyRefusal("preview.frame_batch", "Another composition owns this grouped phase");
    batch = owner;
  }

  void ungroup(Object owner) {
    if (batch == owner) batch = null;
  }
}
