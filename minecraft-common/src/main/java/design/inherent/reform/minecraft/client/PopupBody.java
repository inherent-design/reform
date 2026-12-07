package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.presentation.ui.UiRead;
import design.inherent.reform.presentation.ui.UiScope;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/** Author once in the original presentation root, independently of placement and native reflow. */
@FunctionalInterface
public interface PopupBody {
  ViewSpec build(PopupContext context);

  /** Inputs copied during construction; dynamic controls still declare their own reads. */
  default List<UiRead<?>> dependencies() {
    return List.of();
  }

  /** Optional originating branch; the host still owns only its new child presentation. */
  default Optional<UiScope> lifetime() {
    return Optional.empty();
  }

  static PopupBody scoped(UiScope lifetime, PopupBody body) {
    Objects.requireNonNull(lifetime);
    Objects.requireNonNull(body);
    return new PopupBody() {
      public ViewSpec build(PopupContext context) {
        return body.build(context);
      }

      public List<UiRead<?>> dependencies() {
        return body.dependencies();
      }

      public Optional<UiScope> lifetime() {
        return Optional.of(lifetime);
      }
    };
  }

  static PopupBody withInputs(
      List<? extends UiRead<?>> inputs, Function<PopupContext, ViewSpec> body) {
    var captured = List.<UiRead<?>>copyOf(inputs);
    Objects.requireNonNull(body);
    return new PopupBody() {
      public ViewSpec build(PopupContext context) {
        return body.apply(context);
      }

      public List<UiRead<?>> dependencies() {
        return captured;
      }
    };
  }
}
