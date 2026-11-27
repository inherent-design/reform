package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.ViewSpec;
import design.inherent.reform.presentation.ui.UiScope;

/** Semantic field composition over the form's actual control, owner, and retained input. */
@FunctionalInterface
public interface ClientFieldComponent {
  ViewSpec build(UiScope scope, ClientFieldParts<?> parts);

  /**
   * One field contribution with an adapted native control below its ordinary parts. Register the
   * returned component with {@link ClientFormOptions#withComponent}; its label, control, and
   * feedback still belong to the original field. This cannot also replace the control surface.
   * Neither factory runs while declaring the contribution.
   */
  static ClientFieldComponent withNativeControl(
      ClientControlAdapter adapter, ClientFieldComponent content) {
    java.util.Objects.requireNonNull(adapter);
    java.util.Objects.requireNonNull(content);
    if (content instanceof NativeControlFieldComponent)
      throw new IllegalArgumentException("A field contribution may adapt its native control once");
    return new NativeControlFieldComponent(adapter, content);
  }
}
