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
}
