package design.inherent.reform.value;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** Immutable metadata assembled only from the original component declarations. */
final class CarrierTypes {
  static Optional<Type> parameterized(Class<?> raw, ValueType<?>... components) {
    var arguments = Arrays.stream(components).map(ValueType::javaType).toList();
    if (arguments.stream().anyMatch(Optional::isEmpty)) return Optional.empty();
    return Optional.of(new Applied(raw, arguments.stream().map(Optional::orElseThrow).toList()));
  }

  private record Applied(Class<?> raw, List<Type> arguments) implements ParameterizedType {
    private Applied {
      arguments = List.copyOf(arguments);
    }

    @Override
    public Type getRawType() {
      return raw;
    }

    @Override
    public Type getOwnerType() {
      return null;
    }

    @Override
    public Type[] getActualTypeArguments() {
      return arguments.toArray(Type[]::new);
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof ParameterizedType p
          && raw.equals(p.getRawType())
          && p.getOwnerType() == null
          && Arrays.equals(getActualTypeArguments(), p.getActualTypeArguments());
    }

    @Override
    public int hashCode() {
      return raw.hashCode() ^ Arrays.hashCode(getActualTypeArguments());
    }

    @Override
    public String getTypeName() {
      return raw.getTypeName()
          + "<"
          + String.join(", ", arguments.stream().map(Type::getTypeName).toList())
          + ">";
    }
  }

  private CarrierTypes() {}
}
