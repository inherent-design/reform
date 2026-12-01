package design.inherent.reform.authoring;

import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.value.ValueType;
import java.util.Objects;
import java.util.Set;

/**
 * Shared typed declaration, independent of a settings field or live owner. Matching IDs grant
 * neither value access nor command authority; share the declaration itself between views.
 */
public final class Parameter<T> {
  private final String id;
  private final ValueType<T> type;
  private final T defaultValue;
  private final Set<TimeCurve.Interpolation> interpolation;

  /**
   * Declare outside painting. The complete original type validates and owns the default. An empty
   * interpolation set means automation is not admitted; modes never imply an evaluator for T.
   */
  public Parameter(
      String id, ValueType<T> type, T defaultValue, Set<TimeCurve.Interpolation> interpolation) {
    if (!Objects.requireNonNull(id).matches("[A-Za-z0-9][A-Za-z0-9_.:/-]{0,254}"))
      throw new IllegalArgumentException("Expected a bounded parameter identity");
    this.id = id;
    this.type = Objects.requireNonNull(type);
    this.interpolation = Set.copyOf(interpolation);
    var owned = type.freeze(Objects.requireNonNull(defaultValue));
    var encoded = type.codec().encodeStart(JsonOps.INSTANCE, owned);
    if (encoded.error().isPresent() || encoded.result().isEmpty())
      throw new IllegalArgumentException("Parameter default cannot encode completely");
    var decoded = type.decode(JsonOps.INSTANCE, encoded.result().orElseThrow(), FieldPath.ROOT);
    if (!decoded.report().valid()
        || decoded.value().isEmpty()
        || !type.equivalent(owned, decoded.value().orElseThrow()))
      throw new IllegalArgumentException(
          "Parameter default must roundtrip as a complete admissible value");
    this.defaultValue = owned;
  }

  /** Exact owner-supplied logical identity; case and serialized meaning are never normalized. */
  public String id() {
    return id;
  }

  /** Original codec, structural domain, units, precision, display mapping, and snapshot policy. */
  public ValueType<T> type() {
    return type;
  }

  /** Fresh owned snapshot; neither a current authored value nor observed effective output. */
  public T defaultValue() {
    return type.freeze(defaultValue);
  }

  /** Owner-declared capabilities, not a request to convert values or compile a curve. */
  public Set<TimeCurve.Interpolation> interpolation() {
    return interpolation;
  }
}
