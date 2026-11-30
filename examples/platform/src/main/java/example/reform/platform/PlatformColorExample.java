package example.reform.platform;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.presentation.ColorDisplay;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.presentation.NumericDisplay;
import design.inherent.reform.serialization.DecimalText;
import design.inherent.reform.validation.*;
import design.inherent.reform.value.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Explicit native color declarations; no channel meaning is inferred from property names. */
final class PlatformColorExample {
  record Color(double red, double green, double blue, double alpha, String note) {}

  record Palette(Color color, int packed, String hex) {}

  private static final NumericDisplay CHANNEL_DISPLAY =
      new NumericDisplay(
              "channel",
              List.of(new NumericDisplay.Unit("channel", "channel", BigDecimal.ONE)),
              new BigDecimal("0.01"),
              Optional.empty(),
              DecimalText.Limits.CONFIGURATION)
          .withSlider();
  static final ValueType<Double> CHANNEL =
      ValueTypes.numericDisplay(ValueTypes.decimal(-2, 4), CHANNEL_DISPLAY);
  static final FieldKey<Double> R = FieldKey.of("r", CHANNEL),
      G = FieldKey.of("g", CHANNEL),
      B = FieldKey.of("b", CHANNEL),
      A = FieldKey.of("a", ValueTypes.numericDisplay(ValueTypes.decimal(0, 1), CHANNEL_DISPLAY));
  static final FieldKey<String> NOTE = FieldKey.of("note", ValueTypes.text(64));
  static final ValueType<Color> COLOR_TYPE =
      RecordType.<Color>builder(v -> new Color(v.get(R), v.get(G), v.get(B), v.get(A), v.get(NOTE)))
          .field(R, Color::red)
          .field(G, Color::green)
          .field(B, Color::blue)
          .field(A, Color::alpha)
          .field(NOTE, Color::note)
          .build();
  static final FieldKey<Color> COLOR = FieldKey.of("color", COLOR_TYPE);
  static final FieldKey<Integer> PACKED =
      FieldKey.of("packed", ValueTypes.integer(Integer.MIN_VALUE, Integer.MAX_VALUE));
  static final FieldKey<String> HEX = FieldKey.of("hex", ValueTypes.text(64));
  static final ValueType<Palette> TYPE =
      RecordType.<Palette>builder(v -> new Palette(v.get(COLOR), v.get(PACKED), v.get(HEX)))
          .field(COLOR, Palette::color)
          .field(PACKED, Palette::packed)
          .field(HEX, Palette::hex)
          .build();
  static final DocumentDefinition<Palette> DEFINITION =
      new DocumentDefinition<>(
          DocumentId.parse("reform_platform_example:colors"),
          1,
          TYPE,
          () ->
              new Palette(
                  new Color(.1, .2, .3, .5, "retain this metadata"), 0x123456, "0x8012ab34"),
          v ->
              v.color.red + v.color.green + v.color.blue <= 1
                  ? ValidationReport.VALID
                  : new ValidationReport(
                      List.of(
                          Issue.error(
                              "example.color_total",
                              FieldPath.ROOT.field("color"),
                              "Reduce the channel total before saving.")),
                      true));
  static ClientFileSettings<Palette> settings;
  private static boolean refuseNextInitialization;
  static boolean refusedInitializationEntered, refusedInitializationRemoved;

  static void refuseNextAuxiliaryInitialization() {
    refuseNextInitialization = true;
    refusedInitializationEntered = refusedInitializationRemoved = false;
  }

  private static Screen packedEditor(FieldEditors.Request<Palette> request) {
    if (refuseNextInitialization) {
      refuseNextInitialization = false;
      return new Screen(Component.literal("Controlled auxiliary initialization")) {
        @Override
        protected void init() {
          refusedInitializationEntered = true;
          throw new design.inherent.reform.owner.PolicyRefusal(
              "fixture.color_initialization",
              "Color editor initialization was refused. Reopen the field to try again.");
        }

        @Override
        public void removed() {
          super.removed();
          refusedInitializationRemoved = true;
          request.abandon();
        }
      };
    }
    return ColorEditors.<Palette, Integer>editor(
            ColorDisplay.packed(PACKED.type(), ColorDisplay.Packing.RGB, ColorDisplay.Space.SRGB))
        .open(request);
  }

  static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  static ClientForm form() {
    var record =
        ColorDisplay.record(
            COLOR_TYPE,
            ColorDisplay.Space.LINEAR_SRGB,
            Map.of(
                ColorDisplay.Channel.RED,
                new ColorDisplay.FieldChannel(R, ColorDisplay.Range.UNIT),
                ColorDisplay.Channel.GREEN,
                new ColorDisplay.FieldChannel(G, ColorDisplay.Range.UNIT),
                ColorDisplay.Channel.BLUE,
                new ColorDisplay.FieldChannel(B, ColorDisplay.Range.UNIT),
                ColorDisplay.Channel.ALPHA,
                new ColorDisplay.FieldChannel(A, ColorDisplay.Range.UNIT)));
    var options =
        new ClientFormOptions<Palette>(
            FormPresentation.EMPTY,
            Map.of(),
            definition ->
                FieldEditors.builder(definition)
                    .type(COLOR_TYPE, ColorEditors.editor(record))
                    .type(PACKED.type(), PlatformColorExample::packedEditor)
                    .type(
                        HEX.type(),
                        ColorEditors.editor(
                            ColorDisplay.hex(
                                HEX.type(),
                                new ColorDisplay.HexFormat(ColorDisplay.Packing.ARGB, "0x", true),
                                ColorDisplay.Space.SRGB)))
                    .build(),
            definition -> java.util.Optional.empty());
    return settings.form(Component.literal("Native color declarations"), options);
  }

  private PlatformColorExample() {}
}
