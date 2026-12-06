package design.inherent.reform.minecraft.client;

import design.inherent.reform.owner.SavedObservation;

/** Saved inputs for future worlds; this role never applies to an existing world. */
public interface WorldDefaults<T> extends EditableSettings<T> {
  SavedObservation<T> savedDefaults();
}
