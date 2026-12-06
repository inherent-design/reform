package design.inherent.reform.definition;

import com.google.gson.JsonElement;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.edit.DraftTypes;
import design.inherent.reform.serialization.JsonInput;
import design.inherent.reform.validation.DecodedValue;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Type;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Pure complete-value rules. Context-dependent authority and application remain owner services. */
public final class Schema<T> {
  private final DocumentId id;
  private final int schemaVersion;
  private final ValueType<T> type;
  private final T defaults;
  private final Function<T, ValidationReport> validator;

  private Schema(
      DocumentId id,
      int schemaVersion,
      ValueType<T> type,
      Supplier<T> defaults,
      Function<T, ValidationReport> validator) {
    this.id = Objects.requireNonNull(id);
    if (schemaVersion < 1)
      throw new SchemaException("schema.invalid_version", "Schema version must be positive");
    this.schemaVersion = schemaVersion;
    this.type = Objects.requireNonNull(type);
    this.validator = Objects.requireNonNull(validator);
    var initial = validate(Objects.requireNonNull(defaults).get());
    if (!initial.report().valid())
      throw new SchemaException(
          new ValidationReport(
              java.util.stream.Stream.concat(
                      java.util.stream.Stream.of(
                          Issue.error(
                              "schema.invalid_defaults",
                              FieldPath.ROOT,
                              "Schema defaults do not satisfy the complete value rules.")),
                      initial.report().issues().stream())
                  .toList(),
              initial.report().complete()));
    this.defaults = initial.value().orElseThrow();
  }

  private Schema(DocumentId id, int schemaVersion, ValueType<T> type, Supplier<T> defaults) {
    this(id, schemaVersion, type, defaults, value -> ValidationReport.VALID);
  }

  public static <T> Schema<T> of(
      DocumentId id,
      int schemaVersion,
      ValueType<T> type,
      Supplier<T> defaults,
      Function<T, ValidationReport> validator) {
    try {
      return new Schema<>(id, schemaVersion, type, defaults, validator);
    } catch (SchemaException invalid) {
      throw invalid.withDocument(id);
    }
  }

  public static <T> Schema<T> of(
      DocumentId id, int schemaVersion, ValueType<T> type, Supplier<T> defaults) {
    return of(id, schemaVersion, type, defaults, value -> ValidationReport.VALID);
  }

  public static <T extends Record> RecordBuilder<T> record(String id, Class<T> record) {
    return record(DocumentId.parse(id), record);
  }

  public static <T extends Record> RecordBuilder<T> record(DocumentId id, Class<T> record) {
    return record(MethodHandles.publicLookup(), id, record);
  }

  public static <T extends Record> RecordBuilder<T> record(
      MethodHandles.Lookup lookup, DocumentId id, Class<T> record) {
    return new RecordBuilder<>(lookup, id, record);
  }

  public <V> FieldRef<T, V> field(String storedRootId, Class<V> carrier) {
    return field(FieldPath.ROOT.field(storedRootId), TypeRef.of(carrier));
  }

  public <V> FieldRef<T, V> field(FieldPath path, TypeRef<V> carrier) {
    Objects.requireNonNull(path);
    Objects.requireNonNull(carrier);
    if (path.segments().stream()
        .anyMatch(segment -> segment instanceof FieldPath.Row || segment == FieldPath.Part.KEY))
      throw new SchemaException(
          "schema.static_path_required",
          "Use an actual editor target for dynamic rows and discriminants.");
    final ValueType<?> declared;
    try {
      declared = DraftTypes.declaredAt(type, path);
    } catch (IllegalArgumentException missing) {
      throw new SchemaException("schema.unknown_field", "This path is not declared by the schema.");
    }
    Optional<Type> actual = declared.javaType();
    if (!path.segments().isEmpty() && path.segments().getLast() instanceof FieldPath.Field field) {
      var parentPath = new FieldPath(path.segments().subList(0, path.segments().size() - 1));
      var parent = DraftTypes.declaredAt(type, parentPath);
      if (parent instanceof RecordType<?> record
          && parent.shape() instanceof ValueShape.ObjectValue object) {
        var key =
            object.fields().stream()
                .filter(k -> k.id().equals(field.id()))
                .findFirst()
                .orElseThrow();
        actual = record.fieldCarrier(key).or(() -> declared.javaType());
      }
    }
    if (actual.isEmpty())
      throw new SchemaException(
          "schema.carrier_unknown",
          "Bind an opaque field with its actual FieldKey or an explicit carrier declaration.");
    if (!TypeRef.same(actual.orElseThrow(), carrier.javaType()))
      throw new SchemaException(
          "schema.carrier_mismatch", "The requested Java carrier does not match this field.");
    return typedField(path, declared);
  }

  public <V> FieldRef<T, V> field(FieldKey<V> key) {
    Objects.requireNonNull(key);
    if (!(type.shape() instanceof ValueShape.ObjectValue object)
        || object.fields().stream().noneMatch(actual -> actual == key))
      throw new SchemaException(
          "schema.foreign_field", "Use the actual root FieldKey declared by this schema.");
    return new FieldRef<>(this, FieldPath.ROOT.field(key.id()), key.type());
  }

  @SuppressWarnings("unchecked") // Carrier and structural identity were checked immediately above.
  private <V> FieldRef<T, V> typedField(FieldPath path, ValueType<?> declared) {
    return new FieldRef<>(this, path, (ValueType<V>) declared);
  }

  /**
   * Authoring only: each build compiles an independent immutable schema over the original codec.
   */
  public static final class RecordBuilder<T extends Record> {
    private final MethodHandles.Lookup lookup;
    private final DocumentId id;
    private final Class<T> record;
    private final Map<String, FieldOverride<?>> fields = new LinkedHashMap<>();
    private final Map<Type, Registered<?>> registered = new LinkedHashMap<>();
    private final List<Function<ValueType<T>, Function<T, ValidationReport>>> validators =
        new ArrayList<>();
    private DerivationLimits limits = DerivationLimits.CONFIGURATION;
    private int version;
    private boolean suppliedDefaults;
    private T defaults;

    private RecordBuilder(MethodHandles.Lookup lookup, DocumentId id, Class<T> record) {
      this.lookup = Objects.requireNonNull(lookup);
      this.id = Objects.requireNonNull(id);
      this.record = Objects.requireNonNull(record);
      if (!record.isRecord())
        throw new SchemaException(
            "schema.unsupported_type", "Select an explicitly declared record.");
    }

    public RecordBuilder<T> schemaVersion(int version) {
      if (version < 1)
        throw new SchemaException("schema.invalid_version", "Schema version must be positive.");
      this.version = version;
      return this;
    }

    public RecordBuilder<T> defaults(T value) {
      this.defaults = value;
      suppliedDefaults = true;
      return this;
    }

    public RecordBuilder<T> field(String component, ValueType<?> type) {
      return field(component, FieldKey.of(component, type));
    }

    public RecordBuilder<T> field(String component, FieldKey<?> key) {
      return add(component, key, Optional.empty());
    }

    public <V> RecordBuilder<T> field(String component, FieldKey<V> key, TypeRef<V> carrier) {
      return add(component, key, Optional.of(Objects.requireNonNull(carrier)));
    }

    private <V> RecordBuilder<T> add(
        String component, FieldKey<V> key, Optional<TypeRef<V>> carrier) {
      Objects.requireNonNull(component);
      Objects.requireNonNull(key);
      if (Arrays.stream(record.getRecordComponents()).noneMatch(c -> c.getName().equals(component)))
        throw new SchemaException(
            "schema.unknown_component",
            "No such record component: " + component,
            Map.of("document", id.toString(), "component", component));
      if (fields.putIfAbsent(component, new FieldOverride<>(key, carrier)) != null)
        throw new SchemaException(
            "schema.duplicate_component",
            "A record component is bound more than once.",
            Map.of("document", id.toString(), "component", component));
      return this;
    }

    public <V> RecordBuilder<T> register(Class<V> carrier, ValueType<V> type) {
      return register(TypeRef.of(carrier), type);
    }

    public <V> RecordBuilder<T> register(TypeRef<V> carrier, ValueType<V> type) {
      Objects.requireNonNull(carrier);
      Objects.requireNonNull(type);
      type.javaType()
          .ifPresent(
              actual -> {
                if (!TypeRef.same(actual, carrier.javaType()))
                  throw new SchemaException(
                      "schema.carrier_mismatch",
                      "The registered declaration has a different carrier.");
              });
      if (registered.putIfAbsent(carrier.javaType(), new Registered<>(carrier, type)) != null)
        throw new SchemaException("schema.duplicate_carrier", "Java carrier already registered.");
      return this;
    }

    public RecordBuilder<T> limits(DerivationLimits limits) {
      this.limits = Objects.requireNonNull(limits);
      return this;
    }

    public RecordBuilder<T> validate(Function<T, ValidationReport> validator) {
      Objects.requireNonNull(validator);
      if (validators.size() >= limits.maximumFields())
        throw new SchemaException(
            "schema.validator_budget", "Too many complete validators were declared.");
      validators.add(ignored -> validator);
      return this;
    }

    public RecordBuilder<T> validate(BiConsumer<T, Problems> validator) {
      Objects.requireNonNull(validator);
      if (validators.size() >= limits.maximumFields())
        throw new SchemaException(
            "schema.validator_budget", "Too many complete validators were declared.");
      validators.add(
          type ->
              value -> {
                var problems = new Problems(type);
                validator.accept(value, problems);
                return problems.report();
              });
      return this;
    }

    public Schema<T> build() {
      if (version < 1 || !suppliedDefaults)
        throw new SchemaException(
            "schema.incomplete_declaration",
            "Supply the schema version and explicit defaults before build.");
      try {
        var builder =
            RecordTypes.record(lookup, record).limits(limits.original()).checkedCarriers();
        for (var entry : registered.values()) entry.apply(builder);
        for (var entry : fields.entrySet()) entry.getValue().apply(builder, entry.getKey());
        var compiled = builder.build();
        var checks = validators.stream().map(factory -> factory.apply(compiled)).toList();
        return Schema.of(
            id,
            version,
            compiled,
            () -> defaults,
            value -> {
              var report = ValidationReport.VALID;
              for (var check : checks)
                report = report.and(Objects.requireNonNull(check.apply(value)));
              return report;
            });
      } catch (SchemaException invalid) {
        throw invalid.withDocument(id);
      }
    }

    private record FieldOverride<V>(FieldKey<V> key, Optional<TypeRef<V>> carrier) {
      private <R extends Record> void apply(RecordTypes.Builder<R> builder, String component) {
        if (carrier.isPresent()) builder.field(component, key, carrier.orElseThrow());
        else builder.field(component, key);
      }
    }

    private record Registered<V>(TypeRef<V> carrier, ValueType<V> type) {
      private <R extends Record> void apply(RecordTypes.Builder<R> builder) {
        builder.register(carrier, type);
      }
    }
  }

  public DocumentId id() {
    return id;
  }

  public int schemaVersion() {
    return schemaVersion;
  }

  public ValueType<T> type() {
    return type;
  }

  public T defaults() {
    return type.freeze(defaults);
  }

  public DecodedValue<T> decode(JsonInput.Parsed input) {
    var decoded = input.decode(type);
    return decoded.value().isEmpty() ? decoded : validate(decoded.value().orElseThrow());
  }

  public DecodedValue<T> validate(T candidate) {
    return check(candidate).decoded();
  }

  private record Checked<T>(DecodedValue<T> decoded, DataResult<JsonElement> encoded) {}

  private Checked<T> check(T candidate) {
    final T frozen;
    try {
      frozen = type.freeze(candidate);
    } catch (RuntimeException invalid) {
      return new Checked<>(
          DecodedValue.failure(
              new Issue(
                  "value.snapshot",
                  Issue.Severity.ERROR,
                  FieldPath.ROOT,
                  List.of(),
                  Map.of("cause", invalid.getClass().getName()),
                  "Cannot snapshot value")),
          null);
    }
    try {
      var encoded = type.codec().encodeStart(JsonOps.INSTANCE, frozen);
      if (encoded.error().isPresent()) {
        return new Checked<>(
            DecodedValue.failure(
                Issue.error(
                    "value.encode", FieldPath.ROOT, encoded.error().orElseThrow().message())),
            null);
      }
      var report = Objects.requireNonNull(validator.apply(frozen));
      return report.valid()
          ? new Checked<>(new DecodedValue<>(java.util.Optional.of(frozen), report), encoded)
          : new Checked<>(DecodedValue.failure(report), null);
    } catch (RuntimeException failure) {
      return new Checked<>(
          DecodedValue.failure(
              new ValidationReport(
                  java.util.List.of(
                      Issue.error(
                          "validation.unavailable",
                          FieldPath.ROOT,
                          "Required validation could not complete")),
                  false)),
          null);
    }
  }

  public DataResult<JsonElement> encode(T candidate) {
    var checked = check(candidate);
    if (checked.decoded().value().isEmpty())
      return DataResult.error(() -> "Complete candidate validation failed");
    return checked.encoded();
  }
}
