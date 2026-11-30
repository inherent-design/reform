package design.inherent.reform.presentation;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import design.inherent.reform.definition.FieldKey;
import design.inherent.reform.definition.RecordType;
import design.inherent.reform.presentation.ColorDisplay.*;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ColorDisplayTest {
  private static final ValueType<Integer> INTEGER =
      ValueTypes.integer(Integer.MIN_VALUE, Integer.MAX_VALUE);
  private static final ValueType<Double> NUMBER = ValueTypes.decimal(-2, 4);
  private static final ValueType<Double> ALPHA_TYPE = ValueTypes.decimal(0, 1);
  private static final FieldKey<Double> RED = FieldKey.of("red_level", NUMBER),
      GREEN = FieldKey.of("green_level", NUMBER),
      BLUE = FieldKey.of("blue_level", NUMBER),
      ALPHA = FieldKey.of("opacity", ALPHA_TYPE);
  private static final FieldKey<String> NAME = FieldKey.of("name", ValueTypes.text(64));

  record Color(double red, double green, double blue, double alpha, String name) {}

  private static final ValueType<Color> TYPE =
      RecordType.<Color>builder(
              v -> new Color(v.get(RED), v.get(GREEN), v.get(BLUE), v.get(ALPHA), v.get(NAME)))
          .field(RED, Color::red)
          .field(GREEN, Color::green)
          .field(BLUE, Color::blue)
          .field(ALPHA, Color::alpha)
          .field(NAME, Color::name)
          .build();

  private static ColorDisplay<Color> record(Space space, boolean alpha) {
    var fields = new java.util.EnumMap<Channel, FieldChannel>(Channel.class);
    fields.put(Channel.RED, new FieldChannel(RED, Range.UNIT));
    fields.put(Channel.GREEN, new FieldChannel(GREEN, Range.UNIT));
    fields.put(Channel.BLUE, new FieldChannel(BLUE, Range.UNIT));
    if (alpha) fields.put(Channel.ALPHA, new FieldChannel(ALPHA, Range.UNIT));
    return ColorDisplay.record(TYPE, space, fields);
  }

  private static <T> T value(Result<T> result) {
    assertTrue(result.accepted(), () -> result.report().toString());
    return result.value().orElseThrow();
  }

  private static String code(Result<?> result) {
    assertFalse(result.accepted());
    return result.report().issues().getFirst().code();
  }

  @Test
  void packedOrdersAndAlphaAreExplicit() {
    var rgb = ColorDisplay.packed(INTEGER, Packing.RGB, Space.SRGB);
    var p = value(rgb.project(0x123456));
    assertEquals(0xff123456, p.swatchArgb());
    assertTrue(p.channels().alpha().isEmpty());
    assertEquals("#123456", p.losslessHex().orElseThrow());
    assertEquals(0x120056, value(rgb.withChannel(0x123456, Channel.GREEN, "0")));
    for (var entry :
        Map.of(Packing.RGBA, 0x12345680, Packing.ARGB, 0x80123456, Packing.ABGR, 0x80563412)
            .entrySet()) {
      var model = ColorDisplay.packed(INTEGER, entry.getKey(), Space.SRGB);
      var projection = value(model.project(entry.getValue()));
      assertEquals(0x80123456, projection.swatchArgb());
      assertEquals("#12345680", projection.losslessHex().orElseThrow());
    }
    var argb = ColorDisplay.packed(INTEGER, Packing.ARGB, Space.SRGB);
    assertEquals(0x44abcdef, value(argb.fromHex(0, "#ABCDEF44")));
  }

  @Test
  void unsupportedCurrentValuesKeepTheirOwnerDomainAndNeverInventAlpha() {
    var rgb = ColorDisplay.packed(INTEGER, Packing.RGB, Space.SRGB);
    assertEquals("color.packed_range", code(rgb.project(0x01000000)));
    assertTrue(
        INTEGER
            .decode(
                JsonOps.INSTANCE,
                new com.google.gson.JsonPrimitive(0x01000000),
                design.inherent.reform.definition.FieldPath.ROOT)
            .report()
            .valid());
    assertEquals("color.alpha_absent", code(rgb.withChannel(0x123456, Channel.ALPHA, "128")));
    assertEquals("color.hex_input", code(rgb.fromHex(0, "#12345678")));
    assertEquals(0xabcdef, value(rgb.fromHex(0x01000000, "#ABCDEF")));
  }

  @Test
  void stringStorageSpellingIsPreservedWhenColorDoesNotChange() {
    var model =
        ColorDisplay.hex(ValueTypes.text(32), new HexFormat(Packing.ARGB, "0x", true), Space.SRGB);
    String original = "0x8012ab34";
    var p = value(model.project(original));
    assertEquals(0x8012ab34, p.swatchArgb());
    assertEquals("#12AB3480", p.losslessHex().orElseThrow());
    assertEquals(original, value(model.fromHex(original, "#12AB3480")));
    assertEquals("0x80123456", value(model.fromHex(original, "#12345680")));
    assertEquals("color.encoding_unavailable", code(model.project("automatic")));
    assertEquals("0xFF112233", value(model.fromHex("automatic", "#112233FF")));
  }

  @Test
  void numericEditsPreserveUnchangedFloatingBitsAndUnrelatedFields() {
    var model = record(Space.SRGB, true);
    var original = new Color(.1, -0.0, Math.PI / 10, .5, "keep this");
    var source = TYPE.codec().encodeStart(JsonOps.INSTANCE, original).getOrThrow().toString();
    var p = value(model.project(original));
    assertTrue(p.losslessHex().isEmpty());
    assertEquals(
        source, TYPE.codec().encodeStart(JsonOps.INSTANCE, original).getOrThrow().toString());
    var changed = value(model.withChannel(original, Channel.RED, "0.125"));
    assertEquals(.125, changed.red());
    assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(changed.green()));
    assertEquals(
        Double.doubleToRawLongBits(original.blue()), Double.doubleToRawLongBits(changed.blue()));
    assertEquals(original.alpha(), changed.alpha());
    assertEquals(original.name(), changed.name());
    assertEquals(.1, original.red());
  }

  @Test
  void tinyAcceptedValuesStayNonzeroAndUnderflowIsARefusal() {
    var model = record(Space.SRGB, true);
    var original = new Color(1e-300, 0, 0, 1, "tiny");
    assertTrue(value(model.project(original)).losslessHex().isEmpty());
    var changed = value(model.withChannel(original, Channel.GREEN, "1e-300"));
    assertEquals(1e-300, changed.red());
    assertEquals(1e-300, changed.green());
    assertFalse(model.withChannel(original, Channel.GREEN, "1e-999").accepted());
    assertEquals(0, original.green());
  }

  @Test
  void explicitHexEntryUsesNativeSpaceAndReportsNativePrecision() {
    var model = record(Space.SRGB, true);
    var original = new Color(.1, .2, .3, .4, "metadata");
    var edited = model.fromHex(original, "#11223380");
    var changed = value(edited);
    assertEquals(17 / 255.0, changed.red());
    assertEquals(128 / 255.0, changed.alpha());
    assertEquals("metadata", changed.name());
    assertTrue(
        edited.report().issues().stream()
            .anyMatch(i -> i.code().equals("color.hex_native_precision")));
    assertEquals("#11223380", value(model.project(changed)).losslessHex().orElseThrow());
    assertEquals(.1, original.red());
  }

  @Test
  void displayTransferAndClippingNeverBecomeStoredValues() {
    var linear = record(Space.LINEAR_SRGB, true);
    var original = new Color(.5, .5, .5, 1, "linear");
    assertEquals(0xffbcbcbc, value(linear.project(original)).swatchArgb());
    assertEquals(.5, original.red());
    var srgb = record(Space.SRGB, true);
    assertEquals(0xff808080, value(srgb.project(original)).swatchArgb());
    var hdr = new Color(2, -1, .1, 1, "hdr");
    var projection = value(srgb.project(hdr));
    assertTrue(projection.displayClipped());
    assertTrue(projection.losslessHex().isEmpty());
    assertEquals(255, projection.swatchArgb() >>> 16 & 255);
    assertEquals(0, projection.swatchArgb() >>> 8 & 255);
    assertEquals(2, hdr.red());
    assertEquals(-1, hdr.green());
    var refused = srgb.withChannel(hdr, Channel.RED, "5");
    assertFalse(refused.accepted());
    assertEquals(
        design.inherent.reform.definition.FieldPath.ROOT.field("red_level"),
        refused.report().issues().getFirst().path());
  }

  @Test
  void undeclaredAlphaIsAnUnselectedOwnerFieldNotAnInventedChannel() {
    var rgb = record(Space.SRGB, false);
    var original = new Color(0, 0, 0, .125, "keep");
    assertFalse(rgb.alpha());
    assertTrue(value(rgb.project(original)).channels().alpha().isEmpty());
    var changed = value(rgb.fromHex(original, "#FFFFFF"));
    assertEquals(.125, changed.alpha());
    assertEquals("keep", changed.name());
    assertEquals("color.alpha_absent", code(rgb.withChannel(original, Channel.ALPHA, "1")));
  }

  @Test
  void unsignedNativeByteEncodingRemainsTheOwnersSignedByteRepresentation() {
    var bytes = ValueTypes.byteInteger(Byte.MIN_VALUE, Byte.MAX_VALUE);
    var x = FieldKey.of("x", bytes);
    var y = FieldKey.of("y", bytes);
    var z = FieldKey.of("z", bytes);
    record ByteColor(byte x, byte y, byte z) {}
    var type =
        RecordType.<ByteColor>builder(v -> new ByteColor(v.get(x), v.get(y), v.get(z)))
            .field(x, ByteColor::x)
            .field(y, ByteColor::y)
            .field(z, ByteColor::z)
            .build();
    var model =
        ColorDisplay.record(
            type,
            Space.SRGB,
            Map.of(
                Channel.RED,
                new FieldChannel(x, Range.UNSIGNED_BYTE),
                Channel.GREEN,
                new FieldChannel(y, Range.UNSIGNED_BYTE),
                Channel.BLUE,
                new FieldChannel(z, Range.UNSIGNED_BYTE)));
    var original = new ByteColor((byte) 255, (byte) 128, (byte) 0);
    assertEquals(0xffff8000, value(model.project(original)).swatchArgb());
    var changed = value(model.withChannel(original, Channel.GREEN, "255"));
    assertEquals((byte) -1, changed.y());
    assertTrue(
        type.codec()
            .encodeStart(JsonOps.INSTANCE, changed)
            .getOrThrow()
            .toString()
            .contains("\"y\":-1"));
    assertFalse(model.withChannel(original, Channel.GREEN, "256").accepted());
    assertEquals((byte) -128, original.y());
  }

  @Test
  void unsignedByteUsesMathematicalBoundsAndRefusesNarrowOrExclusiveDomains() {
    record Bytes(byte x, byte y, byte z) {}
    java.util.function.Function<design.inherent.reform.value.NumericDomain, ColorDisplay<Bytes>>
        declare =
            domain -> {
              var number = ValueTypes.byteInteger(domain);
              var x = FieldKey.of("x", number);
              var y = FieldKey.of("y", number);
              var z = FieldKey.of("z", number);
              var type =
                  RecordType.<Bytes>builder(v -> new Bytes(v.get(x), v.get(y), v.get(z)))
                      .field(x, Bytes::x)
                      .field(y, Bytes::y)
                      .field(z, Bytes::z)
                      .build();
              return ColorDisplay.record(
                  type,
                  Space.SRGB,
                  Map.of(
                      Channel.RED,
                      new FieldChannel(x, Range.UNSIGNED_BYTE),
                      Channel.GREEN,
                      new FieldChannel(y, Range.UNSIGNED_BYTE),
                      Channel.BLUE,
                      new FieldChannel(z, Range.UNSIGNED_BYTE)));
            };
    var minimum = new BigDecimal("-128.0");
    var maximum = new BigDecimal("127.00");
    var complete =
        assertDoesNotThrow(
            () ->
                declare.apply(design.inherent.reform.value.NumericDomain.closed(minimum, maximum)));
    assertEquals(
        0xffff8000,
        value(complete.project(new Bytes((byte) -1, (byte) -128, (byte) 0))).swatchArgb());
    assertThrows(
        IllegalArgumentException.class,
        () -> declare.apply(design.inherent.reform.value.NumericDomain.open(minimum, maximum)));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            declare.apply(
                design.inherent.reform.value.NumericDomain.closed(
                    BigDecimal.valueOf(-127), maximum)));
  }

  @Test
  void malformedOrIncompleteInputIsReturnedAsFeedbackWithoutACandidate() {
    var model = ColorDisplay.packed(INTEGER, Packing.RGB, Space.SRGB);
    for (String raw :
        new String[] {"", "#", "#f00", "#GG1122", "#１２３４５６", "#1234567", "#123456789", " #123456"})
      assertEquals("color.hex_input", code(model.fromHex(0x123456, raw)));
    for (String raw : new String[] {"", "-", "1e", "256", "1.5", "1e9999"})
      assertFalse(model.withChannel(0x123456, Channel.RED, raw).accepted(), raw);
  }

  @Test
  void declarationChecksUseExactTypesDistinctFieldsAndActualNumericDomains() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ColorDisplay.record(
                TYPE,
                Space.SRGB,
                Map.of(
                    Channel.RED,
                    new FieldChannel(
                        FieldKey.of("red_level", ValueTypes.decimal(-2, 4)), Range.UNIT),
                    Channel.GREEN,
                    new FieldChannel(GREEN, Range.UNIT),
                    Channel.BLUE,
                    new FieldChannel(BLUE, Range.UNIT))));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            ColorDisplay.record(
                TYPE,
                Space.SRGB,
                Map.of(
                    Channel.RED,
                    new FieldChannel(RED, Range.UNIT),
                    Channel.GREEN,
                    new FieldChannel(RED, Range.UNIT),
                    Channel.BLUE,
                    new FieldChannel(BLUE, Range.UNIT))));
    assertThrows(
        IllegalArgumentException.class, () -> new Range(BigDecimal.ONE, BigDecimal.ONE, false));
    assertThrows(IllegalArgumentException.class, () -> new HexFormat(Packing.RGB, "\n", false));
    assertSame(TYPE, record(Space.SRGB, true).type());
    assertEquals(
        java.util.List.of(RED, GREEN, BLUE, ALPHA), record(Space.SRGB, true).recordFields());
    assertTrue(ColorDisplay.packed(INTEGER, Packing.RGB, Space.SRGB).recordFields().isEmpty());
  }
}
