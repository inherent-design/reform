package example;

import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import java.util.List;
import java.util.Set;

/** Packaged finite lane geometry without a settings document, native screen, or history writer. */
final class TimeLanes {
  static void verify() {
    var domain = new TimeCurve.Domain("example:replay_ticks");
    var lane =
        TimeLane.prepare(
            domain,
            List.of(
                new TimeLane.Entry(
                    "track:a/key:10", new TimeCurve.Key(10, 0, TimeCurve.Interpolation.LINEAR)),
                new TimeLane.Entry(
                    "track:a/key:11", new TimeCurve.Key(11, 10, TimeCurve.Interpolation.STEP)),
                new TimeLane.Entry(
                    "track:a/key:100", new TimeCurve.Key(100, 20, TimeCurve.Interpolation.STEP))),
            Set.of(TimeCurve.Interpolation.STEP, TimeCurve.Interpolation.LINEAR));
    var viewport = new TimeLane.Viewport(domain, 0, 20, 100);
    var overlapping = lane.hit(viewport, 52.5, 3, 1);
    if (overlapping.total() != 2 || overlapping.candidates().size() != 1)
      throw new AssertionError("Dense hits lost their full count or candidate bound");
    if (!lane.neighbor("track:a/key:10", TimeLane.Direction.NEXT)
        .orElseThrow()
        .id()
        .equals("track:a/key:11"))
      throw new AssertionError("Lane traversal replaced original key identity");
    var revealed = lane.reveal("track:a/key:100", viewport);
    if (revealed.first() != 80 || revealed.last() != 100 || revealed.width() != 100)
      throw new AssertionError("Reveal changed the measured scale or failed to expose the key");
    if (lane.curve().sample(new TimeCurve.Sample(domain, 10.5)).orElseThrow() != 5)
      throw new AssertionError("Lane preparation changed original curve evaluation");
    if (lane.find("missing").isPresent())
      throw new AssertionError("A missing selection silently chose a replacement");
  }

  private TimeLanes() {}
}
