package design.inherent.reform.definition;

import design.inherent.reform.value.ValueType;
import java.util.Objects;

/** An exact schema-bound static field description, not a row target or an authority token. */
public final class FieldRef<T, V> {
  private final Schema<T> schema;
  private final FieldPath path;
  private final ValueType<V> type;

  FieldRef(Schema<T> schema, FieldPath path, ValueType<V> type) {
    this.schema = Objects.requireNonNull(schema);
    this.path = Objects.requireNonNull(path);
    this.type = Objects.requireNonNull(type);
  }

  public Schema<T> schema() {
    return schema;
  }

  public FieldPath path() {
    return path;
  }

  public ValueType<V> type() {
    return type;
  }
}
