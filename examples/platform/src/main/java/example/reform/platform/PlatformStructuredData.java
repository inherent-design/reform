package example.reform.platform;

import com.mojang.datafixers.util.Pair;
import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.DocumentId;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.value.SnapshotPolicy;
import design.inherent.reform.value.TaggedType;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Portable recursive profile from the existing native baseline. */
public final class PlatformStructuredData {
  public interface Mode {}

  public record Counter(int amount) implements Mode {}

  public record Named(String label) implements Mode {}

  public record Measure(double value) {}

  public interface Bundle {}

  public record Measured(Pair<Measure, Optional<Optional<String>>> payload) implements Bundle {}

  public record TextBundle(String label) implements Bundle {}

  public record Profile(
      List<Integer> numbers,
      Map<String, Integer> roles,
      Set<String> tags,
      Optional<String> note,
      int retries,
      Mode mode,
      List<Optional<Bundle>> bundles) {}

  private static final ValueType<Measure> MEASURE =
      ValueType.of(
          ValueTypes.decimal(0, 100).codec().xmap(Measure::new, Measure::value),
          ValueTypes.decimal(0, 100).shape(),
          SnapshotPolicy.immutable());
  private static final FieldKey<Measure> PAIR_FIRST = FieldKey.of("first", MEASURE);
  private static final FieldKey<Optional<Optional<String>>> PAIR_SECOND =
      FieldKey.of(
          "second",
          ValueTypes.optional(
              ValueTypes.optional(ValueTypes.text(64), ValueShape.OptionalEncoding.NULL_OR_VALUE),
              ValueShape.OptionalEncoding.SINGLETON_LIST));
  private static final RecordType<Pair<Measure, Optional<Optional<String>>>> PAIR =
      RecordType.<Pair<Measure, Optional<Optional<String>>>>builder(
              v -> Pair.of(v.get(PAIR_FIRST), v.get(PAIR_SECOND)))
          .field(PAIR_FIRST, Pair::getFirst)
          .field(PAIR_SECOND, Pair::getSecond)
          .build();
  public static final Pair<Measure, Optional<Optional<String>>> PAIR_FALLBACK =
      Pair.of(new Measure(1.25), Optional.of(Optional.empty()));
  private static final FieldKey<Pair<Measure, Optional<Optional<String>>>> PAYLOAD =
      FieldKey.of("payload", ValueTypes.defaultedField(PAIR, PAIR_FALLBACK));
  private static final FieldKey<String> BUNDLE_LABEL = FieldKey.of("label", ValueTypes.text(32));
  private static final ValueType<Bundle> BUNDLE =
      TaggedType.<Bundle>builder("kind", "settings")
          .variant(
              "measured",
              Measured.class,
              RecordType.<Measured>builder(v -> new Measured(v.get(PAYLOAD)))
                  .field(PAYLOAD, Measured::payload)
                  .build())
          .variant(
              "text",
              TextBundle.class,
              RecordType.<TextBundle>builder(v -> new TextBundle(v.get(BUNDLE_LABEL)))
                  .field(BUNDLE_LABEL, TextBundle::label)
                  .build())
          .build();
  private static final FieldKey<List<Optional<Bundle>>> BUNDLES =
      FieldKey.of(
          "bundles",
          ValueTypes.defaultedField(
              ValueTypes.list(
                  ValueTypes.optional(BUNDLE, ValueShape.OptionalEncoding.NULL_OR_VALUE), 4),
              List.of()));

  private static final FieldKey<Integer> AMOUNT = FieldKey.of("amount", ValueTypes.integer(0, 100));
  private static final FieldKey<String> LABEL = FieldKey.of("label", ValueTypes.text(64));
  private static final ValueType<Mode> MODE =
      TaggedType.<Mode>builder("kind", "settings")
          .variant(
              "counter",
              Counter.class,
              RecordType.<Counter>builder(v -> new Counter(v.get(AMOUNT)))
                  .field(AMOUNT, Counter::amount)
                  .build())
          .variant(
              "named",
              Named.class,
              RecordType.<Named>builder(v -> new Named(v.get(LABEL)))
                  .field(LABEL, Named::label)
                  .build())
          .build();
  private static final FieldKey<List<Integer>> NUMBERS =
      FieldKey.of("numbers", ValueTypes.list(ValueTypes.integer(0, 100), 4));
  private static final FieldKey<Map<String, Integer>> ROLES =
      FieldKey.of(
          "roles", ValueTypes.objectMap(ValueTypes.text(32), ValueTypes.integer(0, 100), 4));
  private static final FieldKey<Set<String>> TAGS =
      FieldKey.of("tags", ValueTypes.set(ValueTypes.text(32), 4));
  private static final FieldKey<Optional<String>> NOTE =
      FieldKey.of(
          "note",
          ValueTypes.optional(ValueTypes.text(64), ValueShape.OptionalEncoding.SINGLETON_LIST));
  private static final FieldKey<Integer> RETRIES =
      FieldKey.of("retries", ValueTypes.defaultedField(ValueTypes.integer(0, 100), 7));
  private static final FieldKey<Mode> MODE_FIELD = FieldKey.of("mode", MODE);
  public static final DocumentDefinition<Profile> DEFINITION =
      new DocumentDefinition<>(
          DocumentId.parse("reform_platform_example:structured"),
          1,
          RecordType.<Profile>builder(
                  v ->
                      new Profile(
                          v.get(NUMBERS),
                          v.get(ROLES),
                          v.get(TAGS),
                          v.get(NOTE),
                          v.get(RETRIES),
                          v.get(MODE_FIELD),
                          v.get(BUNDLES)))
              .field(NUMBERS, Profile::numbers)
              .field(ROLES, Profile::roles)
              .field(TAGS, Profile::tags)
              .field(NOTE, Profile::note)
              .field(RETRIES, Profile::retries)
              .field(MODE_FIELD, Profile::mode)
              .field(BUNDLES, Profile::bundles)
              .build(),
          () ->
              new Profile(
                  List.of(1, 2),
                  Map.of("anchor", 3),
                  Set.of("base"),
                  Optional.empty(),
                  7,
                  new Counter(4),
                  List.of(
                      Optional.of(
                          new Measured(
                              Pair.of(new Measure(2.75), Optional.of(Optional.of("remember"))))),
                      Optional.empty())));

  private PlatformStructuredData() {}
}
