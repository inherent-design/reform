package design.inherent.reform.minecraft.client;

import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.presentation.ui.UiActionResult;
import design.inherent.reform.presentation.ui.UiTimeLane;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** One bounded view of an original captured hit group; never another selection owner. */
final class TimeLanePicker implements AutoCloseable {
  enum Move {
    PREVIOUS,
    NEXT,
    PREVIOUS_PAGE,
    NEXT_PAGE,
    FIRST,
    LAST
  }

  enum Stage {
    READY,
    REQUESTED,
    UNKNOWN
  }

  /** Exact displayed offer, invalidated when its page changes or this picker retires. */
  static final class Choice {
    private final TimeLanePicker owner;
    private final long page;
    private final String key;

    private Choice(TimeLanePicker owner, long page, String key) {
      this.owner = owner;
      this.page = page;
      this.key = key;
    }
  }

  record Row(TimeLane.Point point, Choice choice) {}

  private UiTimeLane<?>.Frame frame;
  private final double x, y, radius;
  private int size, cursor, start, total;
  private long page;
  private List<Row> rows = List.of();
  private Stage stage = Stage.READY;

  TimeLanePicker(UiTimeLane<?>.Frame frame, double x, double y, double radius, int size) {
    this.frame = Objects.requireNonNull(frame);
    this.x = x;
    this.y = y;
    this.radius = radius;
    requireSize(size);
    this.size = size;
    load();
    if (total < 2) {
      close();
      throw new IllegalArgumentException("An overlap picker needs at least two actual hits");
    }
  }

  private static void requireSize(int size) {
    if (size < 1 || size > 8)
      throw new IllegalArgumentException("A hit page has one to eight rows");
  }

  boolean readable() {
    return frame != null && frame.disclosure().allowed();
  }

  private void requireReadable() {
    if (frame == null)
      throw new PolicyRefusal("lane.picker_closed", "This point picker is closed.");
    frame
        .disclosure()
        .refusal()
        .ifPresent(
            refused -> {
              throw refused;
            });
  }

  private void load() {
    requireReadable();
    start = cursor / size * size;
    var hits = frame.hit(x, y, radius, start, size);
    total = hits.total();
    long revision = ++page;
    rows =
        hits.candidates().stream()
            .map(point -> new Row(point, new Choice(this, revision, point.entry().id())))
            .toList();
  }

  List<Row> rows() {
    requireReadable();
    return rows;
  }

  int total() {
    requireReadable();
    return total;
  }

  int start() {
    requireReadable();
    return start;
  }

  int cursor() {
    requireReadable();
    return cursor;
  }

  Stage stage() {
    requireReadable();
    return stage;
  }

  void resize(int size) {
    requireReadable();
    requireSize(size);
    if (this.size != size) {
      this.size = size;
      load();
    }
  }

  void move(Move direction) {
    requireReadable();
    int next =
        switch (Objects.requireNonNull(direction)) {
          case PREVIOUS -> Math.max(0, cursor - 1);
          case NEXT -> Math.min(total - 1, cursor + 1);
          case PREVIOUS_PAGE -> Math.max(0, cursor - size);
          case NEXT_PAGE -> Math.min(total - 1, cursor + size);
          case FIRST -> 0;
          case LAST -> total - 1;
        };
    cursor = next;
    if (cursor < start || cursor >= start + rows.size()) load();
  }

  Choice inspected() {
    requireReadable();
    return rows.get(cursor - start).choice();
  }

  UiActionResult choose(Choice choice) {
    if (frame == null || choice == null || choice.owner != this || choice.page != page)
      return refused("lane.picker_stale", "This displayed point choice is no longer current.");
    if (stage != Stage.READY)
      return refused(
          "lane.selection_requested",
          "Check the original selection outcome before choosing again.");
    // A thrown entered command has an unconfirmed outcome; never automatically repeat it.
    stage = Stage.UNKNOWN;
    var result = frame.select(choice.key);
    stage = result instanceof UiActionResult.Refused ? Stage.READY : Stage.REQUESTED;
    return result;
  }

  private static UiActionResult refused(String code, String message) {
    var failure = new PolicyRefusal(code, message);
    return new UiActionResult.Refused(failure.report(), Optional.of(failure));
  }

  @Override
  public void close() {
    frame = null;
    rows = List.of();
    total = cursor = start = 0;
    page++;
  }
}
