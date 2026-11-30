package example.reform.platform;

import design.inherent.reform.definition.*;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import design.inherent.reform.presentation.*;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.*;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

/** The same finite control over an original file field and an independent caller-local ruler. */
public final class PlatformGestureExample {
  public static final ValueType<Integer> DISTANCE_TYPE =
      ValueTypes.numericDisplay(ValueTypes.integer(1, 64), NumericDisplay.blocks().withSlider());
  public static final DocumentDefinition<PlatformData.Values> DEFINITION =
      PlatformData.definition("gesture_editor", DISTANCE_TYPE);
  private static final ValueType<ScalarSliderParts.Tuning> TUNING =
      RecordTypes.record(ScalarSliderParts.Tuning.class).build();
  private static ClientFileSettings<PlatformData.Values> settings;

  public static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  public static ClientForm generatedForm() {
    return settings.form(
        Component.literal("Generated captured numeric edits"),
        new ClientFormOptions<PlatformData.Values>(FormPresentation.EMPTY, Map.of()));
  }

  public static ClientForm form() {
    var options =
        new ClientFormOptions<PlatformData.Values>(FormPresentation.EMPTY, Map.of())
            .withFieldEditor(
                FieldPath.ROOT.field("distance"),
                DISTANCE_TYPE,
                (scope, field) -> {
                  var tune = tuning(scope);
                  var expanded =
                      scope.local(
                          new ViewStateKey<>(
                              DocumentId.parse("example:standard_numeric_input"),
                              ValueTypes.bool()),
                          false);
                  return Views.column(
                      "gesture-distance",
                      List.of(
                          field.label("label"),
                          field.description("description"),
                          field.controlSurface(
                              "control",
                              Views.scalarSlider(
                                  "slider",
                                  ScalarSliderParts.field(
                                      text("Distance"), text(""), field.binding(), tune)),
                              UiBindings.local(expanded),
                              text("Standard input")),
                          field.feedback("feedback"),
                          tuningControls(tune)));
                });
    return settings.form(Component.literal("Captured numeric edits"), options);
  }

  /** Mount in a real caller-owned ClientUiMount. No dummy settings document or persisted option. */
  public static ViewSpec callerTool(UiScope scope) {
    var ruler =
        scope.local(new ViewStateKey<>(DocumentId.parse("example:ruler_scale"), DISTANCE_TYPE), 7);
    var tune = tuning(scope);
    return Views.column(
        "local-ruler",
        List.of(
            Views.text(
                "purpose",
                Component.literal("Local ruler scale"),
                Component.literal("This changes only this tool's view state.")),
            Views.scalarSlider(
                "scale",
                ScalarSliderParts.local(text("Scale"), text(""), DISTANCE_TYPE, ruler, tune)),
            Views.text(
                "committed",
                text("Current tool scale"),
                UiText.from(ruler, value -> Component.literal(Integer.toString(value)))),
            tuningControls(tune)));
  }

  private static UiLocal<ScalarSliderParts.Tuning> tuning(UiScope scope) {
    return scope.local(
        new ViewStateKey<>(DocumentId.parse("example:gesture_tuning"), TUNING),
        ScalarSliderParts.Tuning.DEFAULT);
  }

  private static ViewSpec tuningControls(UiLocal<ScalarSliderParts.Tuning> tune) {
    return Views.column(
        "review",
        List.of(
            Views.text(
                "chosen",
                text("Interaction review"),
                UiText.from(
                    tune,
                    value ->
                        Component.literal(
                            "Drag gain "
                                + value.dragGain()
                                + ", fine gain "
                                + value.fineGain()
                                + ", threshold "
                                + value.dragThreshold()
                                + " GUI units, wheel quiet "
                                + value.wheelQuietMillis()
                                + " ms. Changes apply to the next gesture."))),
            Views.actions(
                "fine",
                List.of(
                    choice(
                        "fine-05",
                        "Fine 0.05",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), .05, old.dragThreshold(), old.wheelQuietMillis())),
                    choice(
                        "fine-10",
                        "Fine 0.1",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), .1, old.dragThreshold(), old.wheelQuietMillis())),
                    choice(
                        "fine-20",
                        "Fine 0.2",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), .2, old.dragThreshold(), old.wheelQuietMillis())))),
            Views.actions(
                "gain",
                List.of(
                    choice(
                        "gain-half",
                        "Drag 0.5",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                .5, old.fineGain(), old.dragThreshold(), old.wheelQuietMillis())),
                    choice(
                        "gain-one",
                        "Drag 1",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                1, old.fineGain(), old.dragThreshold(), old.wheelQuietMillis())),
                    choice(
                        "gain-two",
                        "Drag 2",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                2, old.fineGain(), old.dragThreshold(), old.wheelQuietMillis())))),
            Views.actions(
                "wheel",
                List.of(
                    choice(
                        "wheel-150",
                        "Wheel 150 ms",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), old.fineGain(), old.dragThreshold(), 150)),
                    choice(
                        "wheel-250",
                        "Wheel 250 ms",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), old.fineGain(), old.dragThreshold(), 250)),
                    choice(
                        "wheel-400",
                        "Wheel 400 ms",
                        tune,
                        old ->
                            new ScalarSliderParts.Tuning(
                                old.dragGain(), old.fineGain(), old.dragThreshold(), 400))))));
  }

  private static ViewSpec choice(
      String key,
      String label,
      UiLocal<ScalarSliderParts.Tuning> tuning,
      java.util.function.UnaryOperator<ScalarSliderParts.Tuning> change) {
    return Views.action(
        key,
        text(label),
        text(""),
        new UiCommand<Void>() {
          public List<UiRead<?>> dependencies() {
            return List.of(tuning);
          }

          public UiAvailability availability() {
            return UiAvailability.READY;
          }

          public UiActionResult invoke(Void ignored) {
            tuning.replace(change.apply(tuning.snapshot().value()));
            return new UiActionResult.Applied();
          }
        });
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private PlatformGestureExample() {}
}
