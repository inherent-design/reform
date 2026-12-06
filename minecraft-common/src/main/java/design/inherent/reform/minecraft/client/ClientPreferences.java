package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.ValueObservation;

/** Local preferences whose original owner publishes qualified active values. */
public interface ClientPreferences<T> extends EditableSettings<T> {
  ValueObservation<T> active();
}
