package design.inherent.reform.definition;

import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** A captured concrete Java carrier description; it neither derives a codec nor grants access. */
public abstract class TypeRef<T> {
  private final Type javaType;

  protected TypeRef() {
    var parent = getClass().getGenericSuperclass();
    if (!(parent instanceof ParameterizedType parameterized)
        || parameterized.getRawType() != TypeRef.class) throw unsupported();
    javaType = normalize(parameterized.getActualTypeArguments()[0]);
  }

  private TypeRef(Type type) {
    javaType = normalize(type);
  }

  public static <V> TypeRef<V> of(Class<V> carrier) {
    return new Direct<>(Objects.requireNonNull(carrier));
  }

  public final Type javaType() {
    return javaType;
  }

  @Override
  public final boolean equals(Object other) {
    return other instanceof TypeRef<?> reference && javaType.equals(reference.javaType);
  }

  @Override
  public final int hashCode() {
    return javaType.hashCode();
  }

  @Override
  public final String toString() {
    return javaType.getTypeName();
  }

  static Type normalize(Type type) {
    return normalize(
        type,
        0,
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()),
        new int[] {65536});
  }

  private static Type normalize(Type type, int depth, java.util.Set<Type> active, int[] remaining) {
    Objects.requireNonNull(type);
    if (depth > 128 || --remaining[0] < 0) throw unsupported();
    if (type instanceof Class<?> carrier) {
      if (carrier == void.class || carrier == Void.class || carrier.getTypeParameters().length != 0)
        throw unsupported();
      if (carrier.isArray()) normalize(carrier.getComponentType(), depth + 1, active, remaining);
      if (!carrier.isPrimitive()) return carrier;
      if (carrier == boolean.class) return Boolean.class;
      if (carrier == byte.class) return Byte.class;
      if (carrier == short.class) return Short.class;
      if (carrier == int.class) return Integer.class;
      if (carrier == long.class) return Long.class;
      if (carrier == float.class) return Float.class;
      if (carrier == double.class) return Double.class;
      if (carrier == char.class) return Character.class;
      throw unsupported();
    }
    if (!(type instanceof ParameterizedType parameterized)
        || !(parameterized.getRawType() instanceof Class<?> raw)) throw unsupported();
    if (!active.add(type)) throw unsupported();
    try {
      var arguments = parameterized.getActualTypeArguments().clone();
      if (arguments.length == 0 || arguments.length != raw.getTypeParameters().length)
        throw unsupported();
      var owner = parameterized.getOwnerType();
      var capturedOwner =
          owner == null
              ? null
              : Modifier.isStatic(raw.getModifiers()) && owner instanceof Class<?>
                  ? owner
                  : normalize(owner, depth + 1, active, remaining);
      return new Applied(
          raw,
          capturedOwner,
          Arrays.stream(arguments)
              .map(value -> normalize(value, depth + 1, active, remaining))
              .toList());
    } finally {
      active.remove(type);
    }
  }

  static boolean same(Type first, Type second) {
    return normalize(first).equals(normalize(second));
  }

  private static SchemaException unsupported() {
    return new SchemaException(
        "schema.unsupported_type",
        "Use a concrete carrier without raw, wildcard, or unresolved type arguments.");
  }

  private static final class Direct<T> extends TypeRef<T> {
    private Direct(Class<T> type) {
      super(type);
    }
  }

  private record Applied(Class<?> raw, Type owner, List<Type> arguments)
      implements ParameterizedType {
    private Applied {
      arguments = List.copyOf(arguments);
    }

    @Override
    public Type[] getActualTypeArguments() {
      return arguments.toArray(Type[]::new);
    }

    @Override
    public Type getRawType() {
      return raw;
    }

    @Override
    public Type getOwnerType() {
      return owner;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof ParameterizedType parameterized
          && raw.equals(parameterized.getRawType())
          && Objects.equals(owner, parameterized.getOwnerType())
          && Arrays.equals(getActualTypeArguments(), parameterized.getActualTypeArguments());
    }

    @Override
    public int hashCode() {
      return raw.hashCode() ^ Objects.hashCode(owner) ^ Arrays.hashCode(getActualTypeArguments());
    }

    @Override
    public String getTypeName() {
      return raw.getTypeName()
          + "<"
          + String.join(", ", arguments.stream().map(Type::getTypeName).toList())
          + ">";
    }
  }
}
