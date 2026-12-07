package design.inherent.reform.minecraft.client;

import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.presentation.graphics.GraphicLimits;
import design.inherent.reform.reference.ReferenceStamp;
import design.inherent.reform.value.ValueType;

/** Cached identity, bounded subject, and budgets shared by draft and loaded-resource providers. */
public interface ClientGraphicSource<S> {
  DocumentId id();

  ValueType<S> subjectType();

  GraphicLimits limits();

  /**
   * Current cached resource identity and READ admission. Return the exact stamp without IO,
   * compilation, preparation, or cleanup; throw a nonprivate PolicyRefusal when inspection is not
   * admitted. Hosts also check this during exposure to withhold an old publication immediately.
   */
  ReferenceStamp resourceStamp();
}
