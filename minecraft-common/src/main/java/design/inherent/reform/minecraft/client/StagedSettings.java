package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.SavedObservation;

/** A source applied by a separate declared owner, without fabricated active values. */
public interface StagedSettings<T> extends EditableSettings<T> {
  SavedObservation<T> saved();
}
