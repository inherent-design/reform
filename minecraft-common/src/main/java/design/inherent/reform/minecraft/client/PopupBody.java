package design.inherent.reform.minecraft.client;

import design.inherent.reform.minecraft.client.ui.ViewSpec;

/** Author once in the original presentation root, independently of placement and native reflow. */
@FunctionalInterface
public interface PopupBody {
  ViewSpec build(PopupContext context);
}
