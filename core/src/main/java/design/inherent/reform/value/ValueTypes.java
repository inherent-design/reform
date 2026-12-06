package design.inherent.reform.value;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import design.inherent.reform.serialization.ExactCodecs;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Common codec/snapshot/editor definitions. No consumer implements a writer or snapshot for these.
 */
public final class ValueTypes {
  /**
   * Whether a complete value retains all migration-relevant state for these known declarations.
   * Opaque codecs and presence-sensitive wrappers require a draft-aware migration instead.
   */
  public static boolean supportsValueOnlyMigration(ValueType<?> type) {
    return supportsValueOnlyMigration(
        Objects.requireNonNull(type), new java.util.IdentityHashMap<>(), new int[] {0}, 0);
  }

  private static boolean supportsValueOnlyMigration(
      ValueType<?> type,
      java.util.IdentityHashMap<ValueType<?>, Boolean> active,
      int[] visited,
      int depth) {
    if (depth > 128 || ++visited[0] > 65_536 || active.put(type, true) != null) return false;
    try {
      if (type instanceof NumericType<?> number)
        return supportsValueOnlyMigration(number.element(), active, visited, depth + 1);
      if (type instanceof ChoiceType<?> choice)
        return supportsValueOnlyMigration(choice.element(), active, visited, depth + 1);
      if (!(type instanceof DeclaredValueType<?>
          || type instanceof SetType<?>
          || type instanceof MappingType<?, ?>
          || type instanceof ReferenceType<?>
          || type instanceof design.inherent.reform.definition.RecordType<?>)) return false;
      return switch (type.shape()) {
        case ValueShape.Scalar ignored -> true;
        case ValueShape.Sequence sequence ->
            supportsValueOnlyMigration(sequence.element(), active, visited, depth + 1);
        case ValueShape.Mapping mapping ->
            supportsValueOnlyMigration(mapping.key(), active, visited, depth + 1)
                && supportsValueOnlyMigration(mapping.value(), active, visited, depth + 1);
        case ValueShape.ObjectValue object ->
            object.fields().stream()
                .allMatch(
                    field -> supportsValueOnlyMigration(field.type(), active, visited, depth + 1));
        case ValueShape.Reference<?> reference ->
            supportsValueOnlyMigration(reference.element(), active, visited, depth + 1);
        default -> false;
      };
    } finally {
      active.remove(type);
    }
  }

  /** Exact UUID text, suitable for owned identities rather than abbreviated native parsing. */
  public static ValueType<UUID> uuid() {
    return new DeclaredValueType<>(
        ValueType.of(
            ExactCodecs.STRING.flatXmap(
                text -> {
                  try {
                    var id = UUID.fromString(text);
                    return text.length() == 36 && text.equalsIgnoreCase(id.toString())
                        ? DataResult.success(id)
                        : DataResult.error(() -> "Expected a complete UUID");
                  } catch (IllegalArgumentException invalid) {
                    return DataResult.error(() -> "Expected a complete UUID");
                  }
                },
                id -> DataResult.success(id.toString())),
            text(36).shape(),
            SnapshotPolicy.immutable()),
        Optional.of(UUID.class));
  }

  public static ValueType<Boolean> bool() {
    return scalar(
        ExactCodecs.BOOL, ValueShape.ScalarKind.BOOLEAN, null, null, -1, List.of(), Boolean.class);
  }

  public static ValueType<Byte> byteInteger(byte minimum, byte maximum) {
    return number(
        ExactCodecs.BYTE,
        ValueShape.ScalarKind.BYTE,
        BigDecimal.valueOf(minimum),
        BigDecimal.valueOf(maximum));
  }

  public static ValueType<Byte> byteInteger(NumericDomain domain) {
    return number(ExactCodecs.BYTE, ValueShape.ScalarKind.BYTE, domain);
  }

  public static ValueType<Short> shortInteger(short minimum, short maximum) {
    return number(
        ExactCodecs.SHORT,
        ValueShape.ScalarKind.SHORT,
        BigDecimal.valueOf(minimum),
        BigDecimal.valueOf(maximum));
  }

  public static ValueType<Short> shortInteger(NumericDomain domain) {
    return number(ExactCodecs.SHORT, ValueShape.ScalarKind.SHORT, domain);
  }

  public static ValueType<Float> floating(float minimum, float maximum) {
    return number(
        ExactCodecs.FLOAT,
        ValueShape.ScalarKind.FLOAT,
        new BigDecimal(Float.toString(minimum)),
        new BigDecimal(Float.toString(maximum)));
  }

  public static ValueType<Float> floating(NumericDomain domain) {
    return number(ExactCodecs.FLOAT, ValueShape.ScalarKind.FLOAT, domain);
  }

  public static ValueType<Integer> integer(int minimum, int maximum) {
    return number(
        ExactCodecs.INT,
        ValueShape.ScalarKind.INTEGER,
        BigDecimal.valueOf(minimum),
        BigDecimal.valueOf(maximum));
  }

  public static ValueType<Integer> integer(NumericDomain domain) {
    return number(ExactCodecs.INT, ValueShape.ScalarKind.INTEGER, domain);
  }

  public static ValueType<Long> longInteger(long minimum, long maximum) {
    return number(
        ExactCodecs.LONG,
        ValueShape.ScalarKind.LONG,
        BigDecimal.valueOf(minimum),
        BigDecimal.valueOf(maximum));
  }

  public static ValueType<Long> longInteger(NumericDomain domain) {
    return number(ExactCodecs.LONG, ValueShape.ScalarKind.LONG, domain);
  }

  public static ValueType<Double> decimal(BigDecimal minimum, BigDecimal maximum) {
    return number(ExactCodecs.DOUBLE, ValueShape.ScalarKind.DOUBLE, minimum, maximum);
  }

  public static ValueType<Double> decimal(NumericDomain domain) {
    return number(ExactCodecs.DOUBLE, ValueShape.ScalarKind.DOUBLE, domain);
  }

  public static ValueType<Double> decimal(double minimum, double maximum) {
    return decimal(BigDecimal.valueOf(minimum), BigDecimal.valueOf(maximum));
  }

  public static ValueType<String> text(int maximumLength) {
    if (maximumLength < 0) throw new IllegalArgumentException("Negative text bound");
    return scalar(
        ExactCodecs.STRING.validate(
            value ->
                value.length() <= maximumLength
                    ? DataResult.success(value)
                    : DataResult.error(() -> "Text exceeds its declared length")),
        ValueShape.ScalarKind.TEXT,
        null,
        null,
        maximumLength,
        List.of(),
        String.class);
  }

  public static <E extends Enum<E>> ValueType<E> enumeration(Class<E> type) {
    var choices = Arrays.stream(type.getEnumConstants()).map(Enum::name).toList();
    var codec =
        ExactCodecs.STRING.flatXmap(
            text -> {
              try {
                return DataResult.success(Enum.valueOf(type, text));
              } catch (IllegalArgumentException invalid) {
                return DataResult.error(() -> "Unknown declared choice");
              }
            },
            value -> DataResult.success(value.name()));
    return scalar(codec, ValueShape.ScalarKind.CHOICE, null, null, -1, choices, type);
  }

  public static <E> ValueType<List<E>> list(ValueType<E> element, int maximumSize) {
    Objects.requireNonNull(element);
    if (maximumSize < 0) throw new IllegalArgumentException("Negative list bound");
    var codec =
        element
            .codec()
            .listOf(0, maximumSize)
            .validate(
                values ->
                    values.size() <= maximumSize
                        ? DataResult.success(values)
                        : DataResult.error(() -> "List exceeds its declared size"));
    return new DeclaredValueType<>(
        ValueType.of(
            codec,
            new ValueShape.Sequence(element, maximumSize, false),
            new SnapshotPolicy<>() {
              @Override
              public List<E> freeze(List<E> values, SnapshotContext context) {
                if (values.size() > maximumSize)
                  throw new IllegalArgumentException("List exceeds its declared size");
                var copy = new ArrayList<E>(values.size());
                for (E value : values) copy.add(element.freeze(value, context));
                return List.copyOf(copy);
              }

              @Override
              public boolean equivalent(List<E> first, List<E> second) {
                if (first.size() != second.size()) return false;
                for (int i = 0; i < first.size(); i++) {
                  if (!element.equivalent(first.get(i), second.get(i))) return false;
                }
                return true;
              }
            }),
        CarrierTypes.parameterized(List.class, element));
  }

  public static <K, V> ValueType<Map<K, V>> objectMap(
      ValueType<K> key, ValueType<V> value, int maximumSize) {
    return MappingType.object(key, value, maximumSize);
  }

  public static <K, V> ValueType<Map<K, V>> entryMap(
      ValueType<K> key, ValueType<V> value, int maximumSize) {
    return MappingType.entries(key, value, maximumSize);
  }

  public static <E> ValueType<Set<E>> set(ValueType<E> element, int maximumSize) {
    return new SetType<>(element, maximumSize);
  }

  public static <T> DefaultedType<T> defaultedField(ValueType<T> element, T fallback) {
    return new DefaultedType<>(element, fallback);
  }

  public static <T> ValueType<Optional<T>> optional(
      ValueType<T> element, ValueShape.OptionalEncoding encoding) {
    return new OptionalType<>(element, encoding);
  }

  public static <T> ValueType<T> reference(
      ValueType<T> element, design.inherent.reform.definition.DocumentId source) {
    return new ReferenceType<>(element, source);
  }

  /** One owner-declared choice label mapping; codecs and snapshots stay unchanged. */
  public static <T> ValueType<T> choiceDisplay(
      ValueType<T> element, design.inherent.reform.presentation.ChoiceDisplay display) {
    return new ChoiceType<>(element, display);
  }

  public static <N extends Number> ValueType<N> numericDisplay(
      ValueType<N> element, design.inherent.reform.presentation.NumericDisplay display) {
    return new NumericType<>(element, display);
  }

  private static <N extends Number> ValueType<N> number(
      Codec<N> codec, ValueShape.ScalarKind kind, BigDecimal minimum, BigDecimal maximum) {
    return number(codec, kind, NumericDomain.closed(minimum, maximum));
  }

  private static <N extends Number> ValueType<N> number(
      Codec<N> codec, ValueShape.ScalarKind kind, NumericDomain domain) {
    Objects.requireNonNull(domain);
    return new DeclaredValueType<>(
        ValueType.of(
            ExactCodecs.bounded(codec, domain),
            new ValueShape.Scalar(kind, domain, -1, List.of(), Optional.empty()),
            SnapshotPolicy.immutable()),
        Optional.of(
            switch (kind) {
              case BYTE -> Byte.class;
              case SHORT -> Short.class;
              case INTEGER -> Integer.class;
              case LONG -> Long.class;
              case FLOAT -> Float.class;
              case DOUBLE -> Double.class;
              default -> throw new IllegalArgumentException("Use a numeric carrier");
            }));
  }

  private static <T> ValueType<T> scalar(
      Codec<T> codec,
      ValueShape.ScalarKind kind,
      BigDecimal minimum,
      BigDecimal maximum,
      int maximumLength,
      List<String> choices,
      Class<T> carrier) {
    return new DeclaredValueType<>(
        ValueType.of(
            codec,
            new ValueShape.Scalar(kind, minimum, maximum, maximumLength, choices),
            SnapshotPolicy.immutable()),
        Optional.of(carrier));
  }

  private ValueTypes() {}
}
