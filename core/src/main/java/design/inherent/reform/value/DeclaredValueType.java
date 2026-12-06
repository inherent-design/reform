package design.inherent.reform.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.validation.DecodedValue;
import java.lang.reflect.Type;
import java.util.Objects;
import java.util.Optional;

/** A built-in declaration's actual Java carrier, without changing its original value machinery. */
final class DeclaredValueType<T> implements ValueType<T> {
  private final ValueType<T> original;
  private final Optional<Type> carrier;

  DeclaredValueType(ValueType<T> original, Optional<Type> carrier) {
    this.original = Objects.requireNonNull(original);
    this.carrier = Objects.requireNonNull(carrier);
  }

  @Override
  public Optional<Type> javaType() {
    return carrier;
  }

  @Override
  public Codec<T> codec() {
    return original.codec();
  }

  @Override
  public ValueShape shape() {
    return original.shape();
  }

  @Override
  public SnapshotPolicy<T> snapshotPolicy() {
    return original.snapshotPolicy();
  }

  @Override
  public T freeze(T value) {
    return original.freeze(value);
  }

  @Override
  public T freeze(T value, SnapshotContext context) {
    return original.freeze(value, context);
  }

  @Override
  public boolean equivalent(T first, T second) {
    return original.equivalent(first, second);
  }

  @Override
  public <O> DecodedValue<T> decode(DynamicOps<O> ops, O input, FieldPath path) {
    return original.decode(ops, input, path);
  }
}
