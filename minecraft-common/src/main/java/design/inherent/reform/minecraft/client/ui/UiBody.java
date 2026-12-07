package design.inherent.reform.minecraft.client.ui;

import design.inherent.reform.presentation.ui.UiScope;

/** A no-props component body, built once under its admitted mount identity. */
@FunctionalInterface
public interface UiBody {
  ViewSpec build(UiScope scope);
}
