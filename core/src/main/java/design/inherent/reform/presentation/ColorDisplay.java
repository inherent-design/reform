package design.inherent.reform.presentation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.owner.PolicyRefusal;
import design.inherent.reform.serialization.DecimalText;
import design.inherent.reform.validation.Issue;
import design.inherent.reform.validation.ValidationReport;
import design.inherent.reform.value.ValueShape;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Explicit color meaning over an unchanged exact owner type. Pure conversions are performed when
 * input changes, never by a paint callback. Swatch bytes are display data, not a replacement value.
 */
public final class ColorDisplay<V> {
  public enum Space {
    SRGB,
    LINEAR_SRGB
  }

  public enum Channel {
    RED,
    GREEN,
    BLUE,
    ALPHA
  }

  public enum Encoding {
    PACKED_INTEGER,
    HEX_STRING,
    RECORD_CHANNELS
  }

  public enum Packing {
    RGB(List.of(Channel.RED, Channel.GREEN, Channel.BLUE)),
    RGBA(List.of(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA)),
    ARGB(List.of(Channel.ALPHA, Channel.RED, Channel.GREEN, Channel.BLUE)),
    ABGR(List.of(Channel.ALPHA, Channel.BLUE, Channel.GREEN, Channel.RED));

    private final List<Channel> order;

    Packing(List<Channel> order) {
      this.order = order;
    }

    public List<Channel> order() {
      return order;
    }

    public boolean alpha() {
      return order.contains(Channel.ALPHA);
    }
  }

  /** Native channel values for visual black and white, not new validation bounds. */
  public record Range(BigDecimal black, BigDecimal white, boolean unsignedByte) {
    public static final Range BYTES = new Range(BigDecimal.ZERO, BigDecimal.valueOf(255), false);
    public static final Range UNIT = new Range(BigDecimal.ZERO, BigDecimal.ONE, false);
    public static final Range UNSIGNED_BYTE =
        new Range(BigDecimal.ZERO, BigDecimal.valueOf(255), true);

    public Range {
      DecimalText.Limits.CONFIGURATION.check(Objects.requireNonNull(black));
      DecimalText.Limits.CONFIGURATION.check(Objects.requireNonNull(white));
      if (black.compareTo(white) >= 0
          || unsignedByte && (black.signum() != 0 || white.compareTo(BigDecimal.valueOf(255)) != 0))
        throw new IllegalArgumentException(
            "Declare increasing black/white values and an explicit byte range");
    }
  }

  public record FieldChannel(FieldKey<? extends Number> field, Range range) {
    public FieldChannel {
      Objects.requireNonNull(field);
      Objects.requireNonNull(range);
    }
  }

  /** Storage format only; the editor's explicit hex entry uses RGB or RGBA channel order. */
  public record HexFormat(Packing packing, String prefix, boolean uppercase) {
    public HexFormat {
      Objects.requireNonNull(packing);
      Objects.requireNonNull(prefix);
      if (prefix.length() > 8 || prefix.chars().anyMatch(Character::isISOControl))
        throw new IllegalArgumentException("Use a bounded literal hex prefix");
    }
  }

  public record Channels(
      BigDecimal red, BigDecimal green, BigDecimal blue, Optional<BigDecimal> alpha) {
    public Channels {
      for (var value : List.of(red, green, blue))
        DecimalText.Limits.CONFIGURATION.check(Objects.requireNonNull(value));
      Objects.requireNonNull(alpha).ifPresent(DecimalText.Limits.CONFIGURATION::check);
    }

    public BigDecimal get(Channel channel) {
      return switch (channel) {
        case RED -> red;
        case GREEN -> green;
        case BLUE -> blue;
        case ALPHA ->
            alpha.orElseThrow(
                () -> new IllegalArgumentException("This color has no alpha channel"));
      };
    }

    public Channels with(Channel channel, BigDecimal value) {
      return switch (channel) {
        case RED -> new Channels(value, green, blue, alpha);
        case GREEN -> new Channels(red, value, blue, alpha);
        case BLUE -> new Channels(red, green, value, alpha);
        case ALPHA -> {
          if (alpha.isEmpty())
            throw new IllegalArgumentException("This color has no alpha channel");
          yield new Channels(red, green, blue, Optional.of(value));
        }
      };
    }
  }

  /** Lossless hex is verified against the original type's equivalence, not rounded swatch bytes. */
  public record Projection(
      Channels channels, int swatchArgb, boolean displayClipped, Optional<String> losslessHex) {}

  public record Result<T>(Optional<T> value, ValidationReport report) {
    public Result {
      Objects.requireNonNull(value);
      Objects.requireNonNull(report);
      if (value.isPresent() != report.valid())
        throw new IllegalArgumentException("A conversion value must agree with its report");
    }

    public boolean accepted() {
      return value.isPresent();
    }
  }

  private static final BigDecimal MAX_BYTE = BigDecimal.valueOf(255);
  private static final ValueType<Integer> BYTE_VALUE = ValueTypes.integer(0, 255);
  private static final List<Channel> RGB = List.of(Channel.RED, Channel.GREEN, Channel.BLUE);
  private static final List<Channel> RGBA =
      List.of(Channel.RED, Channel.GREEN, Channel.BLUE, Channel.ALPHA);
  private final ValueType<V> type;
  private final Space space;
  private final Encoding encoding;
  private final Packing packing;
  private final HexFormat hex;
  private final Map<Channel, FieldChannel> fields;
  private final List<Channel> channels;

  private ColorDisplay(
      ValueType<V> type,
      Space space,
      Encoding encoding,
      Packing packing,
      HexFormat hex,
      Map<Channel, FieldChannel> fields,
      boolean alpha) {
    this.type = Objects.requireNonNull(type);
    this.space = Objects.requireNonNull(space);
    this.encoding = encoding;
    this.packing = packing;
    this.hex = hex;
    this.fields = Map.copyOf(fields);
    channels = alpha ? RGBA : RGB;
  }

  public static ColorDisplay<Integer> packed(
      ValueType<Integer> type, Packing packing, Space space) {
    requireScalar(type, ValueShape.ScalarKind.INTEGER);
    Objects.requireNonNull(packing);
    return new ColorDisplay<>(
        type, space, Encoding.PACKED_INTEGER, packing, null, Map.of(), packing.alpha());
  }

  public static ColorDisplay<String> hex(ValueType<String> type, HexFormat format, Space space) {
    requireScalar(type, ValueShape.ScalarKind.TEXT);
    Objects.requireNonNull(format);
    return new ColorDisplay<>(
        type,
        space,
        Encoding.HEX_STRING,
        format.packing(),
        format,
        Map.of(),
        format.packing().alpha());
  }

  /** Explicit keys/types; channel roles never come from property names or reflection. */
  public static <V> ColorDisplay<V> record(
      ValueType<V> type, Space space, Map<Channel, FieldChannel> fields) {
    Objects.requireNonNull(fields);
    if (!(type.shape() instanceof ValueShape.ObjectValue shape)
        || !fields.keySet().containsAll(RGB)
        || fields.size() < 3
        || fields.size() > 4)
      throw new IllegalArgumentException(
          "Declare three RGB fields and optional alpha on the actual record");
    var ids = new HashSet<String>();
    for (var entry : fields.entrySet()) {
      Objects.requireNonNull(entry.getKey());
      var field = Objects.requireNonNull(entry.getValue());
      if (!ids.add(field.field().id())
          || shape.fields().stream()
              .noneMatch(
                  actual ->
                      actual.id().equals(field.field().id())
                          && actual.type() == field.field().type()))
        throw new IllegalArgumentException("Use distinct exact declared record field types");
      if (!(field.field().type().shape() instanceof ValueShape.Scalar scalar)
          || !Set.of(
                  ValueShape.ScalarKind.BYTE,
                  ValueShape.ScalarKind.SHORT,
                  ValueShape.ScalarKind.INTEGER,
                  ValueShape.ScalarKind.LONG,
                  ValueShape.ScalarKind.FLOAT,
                  ValueShape.ScalarKind.DOUBLE)
              .contains(scalar.kind()))
        throw new IllegalArgumentException("Color channels need declared numeric scalar types");
      if (field.range().unsignedByte()
          && (scalar.kind() != ValueShape.ScalarKind.BYTE
              || scalar.domain().minimum() == null
              || scalar.domain().minimum().compareTo(BigDecimal.valueOf(-128)) != 0
              || scalar.domain().maximum() == null
              || scalar.domain().maximum().compareTo(BigDecimal.valueOf(127)) != 0
              || !scalar.domain().minimumInclusive()
              || !scalar.domain().maximumInclusive()))
        throw new IllegalArgumentException(
            "Unsigned byte color channels require the complete native byte domain");
    }
    return new ColorDisplay<>(
        type,
        space,
        Encoding.RECORD_CHANNELS,
        null,
        null,
        fields,
        fields.containsKey(Channel.ALPHA));
  }

  private static void requireScalar(ValueType<?> type, ValueShape.ScalarKind kind) {
    Objects.requireNonNull(type);
    if (!(type.shape() instanceof ValueShape.Scalar scalar) || scalar.kind() != kind)
      throw new IllegalArgumentException("Use the exact declared scalar encoding");
  }

  public ValueType<V> type() {
    return type;
  }

  public Space space() {
    return space;
  }

  public Encoding encoding() {
    return encoding;
  }

  public Optional<Packing> packing() {
    return Optional.ofNullable(packing);
  }

  public Optional<HexFormat> hexFormat() {
    return Optional.ofNullable(hex);
  }

  public boolean alpha() {
    return channels.size() == 4;
  }

  public List<Channel> channels() {
    return channels;
  }

  public List<FieldKey<?>> recordFields() {
    return channels.stream()
        .map(fields::get)
        .filter(Objects::nonNull)
        .<FieldKey<?>>map(FieldChannel::field)
        .toList();
  }

  public Range range(Channel channel) {
    requireChannel(channel);
    return encoding == Encoding.RECORD_CHANNELS ? fields.get(channel).range() : Range.BYTES;
  }

  public ValueType<? extends Number> channelType(Channel channel) {
    requireChannel(channel);
    return encoding == Encoding.RECORD_CHANNELS && !range(channel).unsignedByte()
        ? fields.get(channel).field().type()
        : BYTE_VALUE;
  }

  private FieldPath path(Channel channel) {
    return encoding == Encoding.RECORD_CHANNELS
        ? FieldPath.ROOT.field(fields.get(channel).field().id())
        : FieldPath.ROOT;
  }

  private void requireChannel(Channel channel) {
    if (!channels.contains(Objects.requireNonNull(channel)))
      throw fail("color.alpha_absent", FieldPath.ROOT, "This color has no alpha channel.");
  }

  private static PolicyRefusal fail(String code, FieldPath path, String message) {
    return new PolicyRefusal(new ValidationReport(List.of(Issue.error(code, path, message)), true));
  }

  private static <T> Result<T> accepted(T value) {
    return new Result<>(Optional.of(value), ValidationReport.VALID);
  }

  private static <T> Result<T> refused(ValidationReport report) {
    return new Result<>(Optional.empty(), report);
  }

  private JsonElement encode(V value) {
    var result = type.codec().encodeStart(JsonOps.INSTANCE, type.freeze(value));
    if (result.error().isPresent() || result.result().isEmpty())
      throw fail(
          "color.encoding_unavailable",
          FieldPath.ROOT,
          "Use the stored-value input for this value.");
    return result.result().orElseThrow();
  }

  private Result<V> decode(JsonElement input) {
    var decoded = type.decode(JsonOps.INSTANCE, input, FieldPath.ROOT);
    return decoded.value().isPresent() && decoded.report().valid()
        ? accepted(type.freeze(decoded.value().orElseThrow()))
        : refused(decoded.report());
  }

  private Channels read(V value) {
    var encoded = encode(value);
    if (encoding == Encoding.RECORD_CHANNELS) {
      if (!encoded.isJsonObject())
        throw fail(
            "color.encoding_unavailable", FieldPath.ROOT, "Use the declared record encoding.");
      var values = new EnumMap<Channel, BigDecimal>(Channel.class);
      for (var channel : channels) {
        var raw = encoded.getAsJsonObject().get(fields.get(channel).field().id());
        if (raw == null || !raw.isJsonPrimitive() || !raw.getAsJsonPrimitive().isNumber())
          throw fail(
              "color.encoding_unavailable", path(channel), "Use a declared numeric channel.");
        var number = new BigDecimal(raw.getAsString());
        if (range(channel).unsignedByte() && number.signum() < 0)
          number = number.add(BigDecimal.valueOf(256));
        values.put(channel, number);
      }
      return fromMap(values);
    }
    if (!encoded.isJsonPrimitive())
      throw fail("color.encoding_unavailable", FieldPath.ROOT, "Use the declared scalar encoding.");
    int bits;
    if (encoding == Encoding.PACKED_INTEGER) {
      if (!encoded.getAsJsonPrimitive().isNumber())
        throw fail(
            "color.encoding_unavailable", FieldPath.ROOT, "Use the declared integer encoding.");
      bits = new BigDecimal(encoded.getAsString()).intValueExact();
      if (!alpha() && (bits & 0xff000000) != 0)
        throw fail(
            "color.packed_range",
            FieldPath.ROOT,
            "This stored value is outside the declared RGB encoding.");
    } else {
      if (!encoded.getAsJsonPrimitive().isString())
        throw fail(
            "color.encoding_unavailable", FieldPath.ROOT, "Use the declared string encoding.");
      try {
        bits = parseBits(encoded.getAsString(), hex.prefix(), packing);
      } catch (PolicyRefusal mismatch) {
        throw fail(
            "color.encoding_unavailable",
            FieldPath.ROOT,
            "Use the stored-value input for this value.");
      }
    }
    var values = new EnumMap<Channel, BigDecimal>(Channel.class);
    for (int index = 0; index < packing.order().size(); index++)
      values.put(
          packing.order().get(index),
          BigDecimal.valueOf(bits >>> ((packing.order().size() - 1 - index) * 8) & 255));
    return fromMap(values);
  }

  private Channels fromMap(Map<Channel, BigDecimal> values) {
    return new Channels(
        values.get(Channel.RED),
        values.get(Channel.GREEN),
        values.get(Channel.BLUE),
        Optional.ofNullable(values.get(Channel.ALPHA)));
  }

  private int parseBits(String raw, String prefix, Packing format) {
    int count = format.order().size() * 2;
    if (!raw.startsWith(prefix) || raw.length() != prefix.length() + count)
      throw fail(
          "color.hex_input", FieldPath.ROOT, "Enter the complete declared RGB or RGBA hex value.");
    var digits = raw.substring(prefix.length());
    if (!digits.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}"))
      throw fail("color.hex_input", FieldPath.ROOT, "Use ASCII hexadecimal digits.");
    return (int) Long.parseLong(digits, 16);
  }

  private static String hexBits(int bits, Packing format, String prefix, boolean uppercase) {
    var digits = String.format(Locale.ROOT, format.alpha() ? "%08x" : "%06x", bits);
    return prefix + (uppercase ? digits.toUpperCase(Locale.ROOT) : digits);
  }

  private Result<V> write(V base, Channels next, Set<Channel> selected) {
    if (alpha() != next.alpha().isPresent())
      throw fail("color.alpha_absent", FieldPath.ROOT, "Preserve the declared alpha presence.");
    if (encoding == Encoding.RECORD_CHANNELS) {
      var raw = encode(base);
      if (!raw.isJsonObject())
        throw fail(
            "color.encoding_unavailable", FieldPath.ROOT, "Use the declared record encoding.");
      JsonObject object = raw.getAsJsonObject().deepCopy();
      for (var channel : selected) {
        var number = next.get(channel);
        DecimalText.Limits.CONFIGURATION.check(number);
        if (range(channel).unsignedByte()) {
          int unsigned = number.intValueExact();
          if (unsigned < 0 || unsigned > 255)
            throw fail("color.channel_range", path(channel), "Use a channel value from 0 to 255.");
          number = BigDecimal.valueOf(unsigned > 127 ? unsigned - 256 : unsigned);
        }
        object.add(fields.get(channel).field().id(), new JsonPrimitive(number));
      }
      return decode(object);
    }
    int bits = 0;
    for (var channel : packing.order()) {
      int number = next.get(channel).intValueExact();
      if (number < 0 || number > 255)
        throw fail("color.channel_range", path(channel), "Use a channel value from 0 to 255.");
      bits = bits << 8 | number;
    }
    if (encoding == Encoding.PACKED_INTEGER) return decode(new JsonPrimitive(bits));
    // No color change needlessly rewrites an owner's existing prefix/case spelling.
    var prior = encode(base);
    if (prior.isJsonPrimitive() && prior.getAsJsonPrimitive().isString()) {
      try {
        if (parseBits(prior.getAsString(), hex.prefix(), packing) == bits)
          return accepted(type.freeze(base));
      } catch (PolicyRefusal unavailable) {
        /* Explicit replacement can repair an unsupported stored value. */
      }
    }
    return decode(new JsonPrimitive(hexBits(bits, packing, hex.prefix(), hex.uppercase())));
  }

  public Result<V> withChannel(V base, Channel channel, String raw) {
    try {
      requireChannel(channel);
      var number = DecimalText.Limits.CONFIGURATION.parse(raw);
      var admitted =
          channelType(channel).decode(JsonOps.INSTANCE, new JsonPrimitive(number), path(channel));
      if (!admitted.report().valid()) return refused(admitted.report());
      return write(base, read(base).with(channel, number), Set.of(channel));
    } catch (PolicyRefusal unavailable) {
      return refused(unavailable.report());
    } catch (IllegalArgumentException | ArithmeticException invalid) {
      return refused(
          new ValidationReport(
              List.of(
                  Issue.error(
                      "color.channel_input",
                      path(channel),
                      "Enter a channel value accepted by its declared numeric type.")),
              true));
    }
  }

  private BigDecimal unit(Channel channel, BigDecimal value) {
    var range = range(channel);
    return value
        .subtract(range.black())
        .divide(range.white().subtract(range.black()), MathContext.DECIMAL128);
  }

  private Channels codeValues(int bits) {
    var values = new EnumMap<Channel, BigDecimal>(Channel.class);
    for (int i = 0; i < channels.size(); i++) {
      var channel = channels.get(i);
      var range = range(channel);
      int code = bits >>> ((channels.size() - 1 - i) * 8) & 255;
      values.put(
          channel,
          range
              .black()
              .add(
                  range
                      .white()
                      .subtract(range.black())
                      .multiply(BigDecimal.valueOf(code))
                      .divide(MAX_BYTE, MathContext.DECIMAL128)));
    }
    return fromMap(values);
  }

  /** An explicit new 8-bit value in the DECLARED channel space, not a CSS color parser. */
  public Result<V> fromHex(V base, String raw) {
    try {
      int bits = parseBits(raw, "#", alpha() ? Packing.RGBA : Packing.RGB);
      var intended = codeValues(bits);
      var result = write(base, intended, Set.copyOf(channels));
      if (!result.accepted()) return result;
      var actual = read(result.value().orElseThrow());
      boolean rounded =
          channels.stream().anyMatch(c -> actual.get(c).compareTo(intended.get(c)) != 0);
      return rounded
          ? new Result<>(
              result.value(),
              new ValidationReport(
                  List.of(
                      new Issue(
                          "color.hex_native_precision",
                          Issue.Severity.WARNING,
                          FieldPath.ROOT,
                          List.of(),
                          Map.of(),
                          "The hex choice is stored at the declared numeric precision. Exact channel input remains available.")),
                  true))
          : result;
    } catch (PolicyRefusal unavailable) {
      return refused(unavailable.report());
    } catch (IllegalArgumentException | ArithmeticException invalid) {
      return refused(
          new ValidationReport(
              List.of(
                  Issue.error(
                      "color.hex_input",
                      FieldPath.ROOT,
                      "Enter the complete declared RGB or RGBA hex value.")),
              true));
    }
  }

  private static double clamp(double value) {
    return Math.max(0, Math.min(1, value));
  }

  private int swatchChannel(Channel channel, BigDecimal value) {
    double normalized = clamp(unit(channel, value).doubleValue());
    // sRGB transfer, presentation only. Owner values never travel through these display bytes.
    if (channel != Channel.ALPHA && space == Space.LINEAR_SRGB)
      normalized =
          normalized <= .0031308
              ? 12.92 * normalized
              : 1.055 * Math.pow(normalized, 1 / 2.4) - .055;
    return (int) Math.round(clamp(normalized) * 255);
  }

  public Result<Projection> project(V value) {
    try {
      var nativeValue = type.freeze(value);
      var data = read(nativeValue);
      boolean clipped =
          channels.stream()
              .anyMatch(
                  c ->
                      data.get(c).compareTo(range(c).black()) < 0
                          || data.get(c).compareTo(range(c).white()) > 0);
      int argb =
          (alpha() ? swatchChannel(Channel.ALPHA, data.get(Channel.ALPHA)) : 255) << 24
              | swatchChannel(Channel.RED, data.red()) << 16
              | swatchChannel(Channel.GREEN, data.green()) << 8
              | swatchChannel(Channel.BLUE, data.blue());
      Optional<String> lossless = Optional.empty();
      if (!clipped) {
        int bits = 0;
        for (var channel : channels)
          bits =
              bits << 8
                  | (int) Math.round(clamp(unit(channel, data.get(channel)).doubleValue()) * 255);
        var candidate = write(nativeValue, codeValues(bits), Set.copyOf(channels));
        if (candidate.accepted() && type.equivalent(nativeValue, candidate.value().orElseThrow()))
          lossless = Optional.of(hexBits(bits, alpha() ? Packing.RGBA : Packing.RGB, "#", true));
      }
      return accepted(new Projection(data, argb, clipped, lossless));
    } catch (PolicyRefusal unavailable) {
      return refused(unavailable.report());
    } catch (IllegalArgumentException | ArithmeticException invalid) {
      return refused(
          new ValidationReport(
              List.of(
                  Issue.error(
                      "color.encoding_unavailable",
                      FieldPath.ROOT,
                      "Use the stored-value input for this value.")),
              true));
    }
  }
}
