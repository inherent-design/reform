package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.authoring.ExactTime;
import design.inherent.reform.authoring.TimeLane;
import design.inherent.reform.presentation.ui.UiCommand;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import design.inherent.reform.presentation.ui.UiTimeTransport;
import design.inherent.reform.validation.DecodedValue;
import java.util.Objects;

/** A native ruler over original transport observations and interactive seek commands. */
public record TimeTransportParts<S>(
    UiText label,
    UiText help,
    ExactTime.Domain domain,
    UiRead<UiTimeTransport.Source<S>> source,
    UiCommand<UiTimeTransport.Seek<S>> requests,
    UiRead<Window> window,
    TargetMapping mapping,
    ExactTime keyStep,
    ExactTime fineStep) {
  /**
   * Explicit conversion from displayed time in this domain's units to the original accepted target.
   * The owner declares quantization and range policy. Called only during update/input, never paint.
   */
  @FunctionalInterface
  public interface TargetMapping {
    DecodedValue<ExactTime> target(double displayedTime);
  }

  /** Display bounds in the declared original units; they are not accepted seek bounds. */
  public record Window(ExactTime.Domain domain, double first, double last, int height) {
    public Window {
      Objects.requireNonNull(domain);
      new TimeLane.Viewport(domain.identity(), first, last, 1);
      if (height < 64 || height > 512)
        throw new IllegalArgumentException("A ruler height must be between 64 and 512 GUI units");
    }

    public TimeLane.Viewport viewport(double width) {
      return new TimeLane.Viewport(domain.identity(), first, last, width);
    }
  }

  public TimeTransportParts {
    Objects.requireNonNull(label);
    Objects.requireNonNull(help);
    Objects.requireNonNull(domain);
    Objects.requireNonNull(source);
    Objects.requireNonNull(requests);
    Objects.requireNonNull(window);
    Objects.requireNonNull(mapping);
    requireStep(domain, keyStep);
    requireStep(domain, fineStep);
    if (fineStep.compareTo(keyStep) > 0)
      throw new IllegalArgumentException("The fine seek step must not exceed the ordinary step");
  }

  public UiTimeTransport<S> attach(UiScope scope) {
    return new UiTimeTransport<>(scope, domain, source, requests);
  }

  private static void requireStep(ExactTime.Domain domain, ExactTime step) {
    Objects.requireNonNull(step);
    if (!domain.equals(step.domain()) || step.numerator().signum() <= 0)
      throw new IllegalArgumentException("Seek steps require positive exact original-domain units");
  }
}
