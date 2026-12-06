package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.ValueObservation;

/** Saved next-start choices, separate from the actual immutable bootstrap selection. */
public interface StartupChoices<T> extends EditableSettings<T> {
  ValueObservation<T> selectedAtStartup();
}
