package design.inherent.reform.presentation.graphics;

import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.validation.ValidationReport;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.BooleanSupplier;

/**
 * One installed pose and one latest pending replacement, charged under the original output ledger.
 */
public final class GraphicFrameQueue implements AutoCloseable {
  public enum Admission {
    ADMITTED,
    DEFERRED,
    REFUSED
  }

  public record Outcome(Admission admission, long revision, ValidationReport report) {}

  public record State(
      long admitted,
      long installed,
      long submitted,
      OptionalLong pending,
      OptionalLong superseded,
      boolean closed,
      ValidationReport report) {}

  public interface Sink {
    /** True only after actual prior native uses have retired. Never a timer heuristic. */
    boolean idle();

    /** Installation changes retained immutable geometry only, after complete admission. */
    void install(GraphicFrame frame);
  }

  public final class Offer implements AutoCloseable {
    private final GraphicFrame frame;
    private GraphicLedger.Allocation allocation;
    private boolean staged;

    private Offer(GraphicFrame frame, GraphicLedger.Allocation allocation) {
      this.frame = frame;
      this.allocation = allocation;
    }

    private GraphicFrameQueue owner() {
      return GraphicFrameQueue.this;
    }

    public void close() {
      requireThread.run();
      if (!staged && allocation != null) {
        allocation.close();
        allocation = null;
      }
    }
  }

  private GraphicMotionData data;
  private final GraphicLedger ledger;
  private BooleanSupplier current;
  private final Runnable requireThread;
  private Sink sink;
  private Offer pending;
  private GraphicLedger.Allocation installedAllocation;
  private long admitted, installed, submitted = -1, superseded = -1;
  private boolean closed;
  private ValidationReport report = ValidationReport.VALID;

  public GraphicFrameQueue(
      GraphicMotionData data,
      GraphicLedger ledger,
      BooleanSupplier current,
      Runnable requireThread,
      Sink sink) {
    this.data = Objects.requireNonNull(data);
    this.ledger = Objects.requireNonNull(ledger);
    this.current = Objects.requireNonNull(current);
    this.requireThread = Objects.requireNonNull(requireThread);
    this.sink = Objects.requireNonNull(sink);
    requireThread.run();
  }

  public State state() {
    requireThread.run();
    return new State(
        admitted,
        installed,
        submitted,
        pending == null ? OptionalLong.empty() : OptionalLong.of(pending.frame.revision()),
        superseded < 0 ? OptionalLong.empty() : OptionalLong.of(superseded),
        closed,
        report);
  }

  /** Reserve every member of a grouped phase before staging any member. */
  public Offer reserve(GraphicFrame frame) {
    requireThread.run();
    requireCurrent();
    Objects.requireNonNull(frame);
    if (!data.stamp().equals(frame.stamp()))
      throw new PolicyRefusal("preview.frame_identity", "The frame belongs to another preparation");
    if (frame.revision() <= admitted)
      throw new PolicyRefusal(
          "preview.frame_revision", "The frame revision is duplicate or out of order");
    GraphicProjection.requireSupported(data.scene(frame.mesh()));
    return new Offer(frame, ledger.reserve(frame.mesh().geometryBytes(), 1));
  }

  public void stage(Offer next) {
    validate(next);
    stageValidated(next);
  }

  private void validate(Offer next) {
    requireThread.run();
    requireCurrent();
    if (next == null || next.staged || next.allocation == null)
      throw new IllegalArgumentException("Use an unconsumed reservation from this frame queue");
    // An inner Offer retains its original queue; cross-queue staging must never transfer its
    // charge.
    if (next.owner() != this) throw new IllegalArgumentException("Foreign frame reservation");
    if (next.frame.revision() <= admitted)
      throw new PolicyRefusal(
          "preview.frame_revision", "The reserved frame was superseded before staging");
  }

  private void stageValidated(Offer next) {
    var old = pending;
    pending = next;
    next.staged = true;
    admitted = next.frame.revision();
    report = ValidationReport.VALID;
    if (old != null) {
      superseded = old.frame.revision();
      old.allocation.close();
      old.allocation = null;
    }
  }

  /** Validate the complete finite phase before transferring any pending ownership. */
  public static void stageAll(java.util.Map<GraphicFrameQueue, Offer> offers) {
    if (offers.isEmpty() || offers.size() > 2)
      throw new IllegalArgumentException("A phase needs one or two distinct queues");
    offers.forEach(GraphicFrameQueue::validate);
    offers.forEach(GraphicFrameQueue::stageValidated);
  }

  public void discardPending() {
    requireThread.run();
    if (pending != null) {
      superseded = pending.frame.revision();
      pending.allocation.close();
      pending = null;
    }
  }

  public boolean ready() {
    requireThread.run();
    requireCurrent();
    return pending != null && sink.idle();
  }

  /** All members must pass ready() first for a grouped installation on the same owner thread. */
  public void install() {
    requireThread.run();
    if (!ready()) return;
    var next = pending;
    sink.install(next.frame);
    var old = installedAllocation;
    installedAllocation = next.allocation;
    next.allocation = null;
    installed = next.frame.revision();
    pending = null;
    if (old != null) old.close();
  }

  public Outcome offer(GraphicFrame frame) {
    try (var next = reserve(frame)) {
      stage(next);
      if (ready()) install();
      return new Outcome(
          pending == null ? Admission.ADMITTED : Admission.DEFERRED,
          frame.revision(),
          ValidationReport.VALID);
    } catch (PolicyRefusal refused) {
      report = refused.report();
      return new Outcome(Admission.REFUSED, frame.revision(), report);
    }
  }

  public void submitted() {
    requireThread.run();
    requireCurrent();
    submitted = installed;
  }

  private void requireCurrent() {
    if (closed) throw new PolicyRefusal("preview.closed", "The changing preview has ended");
    if (!current.getAsBoolean())
      throw new PolicyRefusal("preview.stale", "The changing preview source is no longer current");
  }

  /** Pending demand was never submitted. Installed payload remains charged until native release. */
  public void close() {
    requireThread.run();
    if (closed) return;
    closed = true;
    data = null;
    current = null;
    sink = null;
    if (pending != null) {
      pending.allocation.close();
      pending = null;
    }
  }

  public void released() {
    requireThread.run();
    close();
    if (installedAllocation != null) {
      installedAllocation.close();
      installedAllocation = null;
    }
  }
}
