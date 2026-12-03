package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.authoring.Parameter;
import design.inherent.reform.authoring.TimeCurve;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.presentation.ui.UiTimeLane;
import java.util.Objects;

/** Native drawing and explicit selection over the original non-settings lane owner. */
public record TimeLaneParts<S>(
    UiText label,
    UiText help,
    Parameter<Double> parameter,
    UiRead<UiTimeLane.Source<S>> source,
    UiCommand<UiTimeLane.Selection<S>> selection,
    UiRead<Window> window) {
  /** Authored display bounds; these do not constrain accepted keys or define another time axis. */
  public record Window(
      TimeCurve.Domain domain,
      double first,
      double last,
      double minimumValue,
      double maximumValue,
      int height) {
    public Window {
      Objects.requireNonNull(domain);
      new TimeLane.Plane(
          new TimeLane.Viewport(domain, first, last, 1), minimumValue, maximumValue, 1);
      if (height < 64 || height > 512)
        throw new IllegalArgumentException("A lane height must be between 64 and 512 GUI units");
    }

    public TimeLane.Plane plane(double width, double height) {
      return new TimeLane.Plane(
          new TimeLane.Viewport(domain, first, last, width), minimumValue, maximumValue, height);
    }
  }

  /** One view-only request; its owner still checks the original stamp and expected window. */
  public record WindowChange<S>(S stamp, Window expected, Window proposed) {
    public WindowChange {
      Objects.requireNonNull(stamp);
      Objects.requireNonNull(expected);
      Objects.requireNonNull(proposed);
      if (!expected.domain().equals(proposed.domain()) || expected.height() != proposed.height())
        throw new IllegalArgumentException(
            "Window navigation cannot replace its domain or layout height");
    }
  }

  /** Borrow the existing window owner; this creates no accepted window, key, or history writer. */
  public TimeLaneNavigation<S> navigation(UiScope scope, UiCommand<WindowChange<S>> requests) {
    return new TimeLaneNavigation<>(scope, this, requests);
  }

  /** Reportable view-navigation gains, independent of authored time/value units. */
  public record NavigationTuning(
      double keyPanFraction, double keyZoomScale, double wheelPanUnits, double wheelZoomScale) {
    public static final NavigationTuning DEFAULT = new NavigationTuning(.25, .5, 48, .8);

    public NavigationTuning {
      if (!Double.isFinite(keyPanFraction)
          || keyPanFraction <= 0
          || keyPanFraction > 1
          || !zoomScale(keyZoomScale)
          || !Double.isFinite(wheelPanUnits)
          || wheelPanUnits <= 0
          || !zoomScale(wheelZoomScale))
        throw new IllegalArgumentException(
            "Navigation requires finite positive gains and zoom scales between zero and one");
    }

    private static boolean zoomScale(double value) {
      return value > 0 && value < 1 && Double.isFinite(1 / value);
    }
  }

  /** Explicit increments in the original time/value units; these never round or snap an owner. */
  public record PointSteps(double time, double value, double fineGain) {
    public PointSteps {
      if (!Double.isFinite(time)
          || time <= 0
          || !Double.isFinite(value)
          || value <= 0
          || !Double.isFinite(fineGain)
          || fineGain <= 0
          || fineGain > 1)
        throw new IllegalArgumentException(
            "Point steps require positive finite units and a fine gain at most one");
    }
  }

  public TimeLaneParts {
    Objects.requireNonNull(label);
    Objects.requireNonNull(help);
    Objects.requireNonNull(parameter);
    Objects.requireNonNull(source);
    Objects.requireNonNull(selection);
    Objects.requireNonNull(window);
  }

  public UiTimeLane<S> attach(UiScope scope) {
    return new UiTimeLane<>(scope, parameter, source, selection);
  }

  /** One scope-owned original lane and point controller, borrowable by text and native leaves. */
  public static final class Editor<S, P> implements AutoCloseable {
    private final UiScope scope;
    private final TimeLaneParts<S> parts;
    private final UiTimeLane<S> lane;
    private final design.inherent.reform.presentation.ui.UiTimeLanePoint<S, P> point;
    private final PointSteps steps;

    private Editor(
        UiScope parent,
        TimeLaneParts<S> parts,
        design.inherent.reform.presentation.ui.UiTimeLanePoint.Binding<S, P> binding,
        PointSteps steps) {
      this.parts = parts;
      this.steps = Objects.requireNonNull(steps);
      scope = parent.child();
      try {
        lane = parts.attach(scope);
        point = lane.editPoints(binding);
      } catch (RuntimeException | Error failed) {
        try {
          scope.close();
        } catch (RuntimeException | Error cleanup) {
          if (cleanup != failed) failed.addSuppressed(cleanup);
        }
        throw failed;
      }
    }

    public TimeLaneParts<S> parts() {
      scope.requireCurrent();
      return parts;
    }

    public UiTimeLane<S> lane() {
      scope.requireCurrent();
      return lane;
    }

    public design.inherent.reform.presentation.ui.UiTimeLanePoint<S, P> point() {
      scope.requireCurrent();
      return point;
    }

    public PointSteps steps() {
      scope.requireCurrent();
      return steps;
    }

    @Override
    public void close() {
      scope.close();
    }
  }

  public <P> Editor<S, P> editor(
      UiScope scope,
      design.inherent.reform.presentation.ui.UiTimeLanePoint.Binding<S, P> binding,
      PointSteps steps) {
    return new Editor<>(scope, this, binding, steps);
  }

  /** Actual original units and input purpose; no inferred tick/seconds or display rounding. */
  public record EntryLabels(UiText time, UiText timeHelp, UiText value, UiText valueHelp) {
    public EntryLabels {
      Objects.requireNonNull(time);
      Objects.requireNonNull(timeHelp);
      Objects.requireNonNull(value);
      Objects.requireNonNull(valueHelp);
    }
  }
}
