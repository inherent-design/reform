package example.reform.platform;

import design.inherent.reform.definition.DocumentDefinition;
import design.inherent.reform.definition.FieldPath;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.UiText;
import design.inherent.reform.minecraft.client.ui.Views;
import design.inherent.reform.presentation.FormPresentation;
import design.inherent.reform.presentation.ui.*;
import design.inherent.reform.value.ValueType;
import design.inherent.reform.value.ValueTypes;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;

/** Independently compiled addon example: a typed field factory over one real file owner. */
public final class PlatformTypedEditorExample {
  public static final FieldPath DISTANCE = FieldPath.ROOT.field("distance");
  public static final FieldPath LABEL = FieldPath.ROOT.field("label");
  public static final ValueType<Integer> DISTANCE_TYPE = ValueTypes.integer(1, 64);
  public static final DocumentDefinition<PlatformData.Values> DEFINITION = definition();
  static ClientFileSettings<PlatformData.Values> settings;

  private static DocumentDefinition<PlatformData.Values> definition() {
    var original = PlatformData.definition("typed_editor", DISTANCE_TYPE);
    return new DocumentDefinition<>(
        original.id(),
        original.schemaVersion(),
        original.type(),
        original::defaults,
        value ->
            value.label().contains("blocked")
                ? new design.inherent.reform.validation.ValidationReport(
                    List.of(
                        design.inherent.reform.validation.Issue.error(
                            "example.blocked_label",
                            LABEL,
                            "Remove the blocked marker before saving.")),
                    true)
                : design.inherent.reform.validation.ValidationReport.VALID);
  }

  public static void register(ClientRegistration registration) {
    settings = ClientFileSettings.clientJson(registration, DEFINITION);
  }

  public static final design.inherent.reform.presentation.FormTarget.Section SECTION =
      new design.inherent.reform.presentation.FormTarget.Section("group:distance");

  public static ClientForm form() {
    var options =
        options(FormPresentation.EMPTY)
            .withFieldEditor(DISTANCE, DISTANCE_TYPE, (scope, field) -> distance(field));
    return settings.form(Component.literal("Typed field editor"), options);
  }

  /** The same file owner and fields, composed as a retained generated-form section. */
  public static ClientForm sectionForm() {
    var presentation =
        FormPresentation.EMPTY.withLayout(
            new design.inherent.reform.presentation.FormLayout(
                List.of(),
                List.of(
                    new design.inherent.reform.presentation.FormLayout.Group(
                        "distance",
                        "example.distance_controls",
                        "Distance controls",
                        "",
                        List.of(DISTANCE)))));
    return settings.form(
        Component.literal("Section field editor"),
        options(presentation)
            .withSection(
                SECTION, (scope, parts) -> distance(parts.field(DISTANCE, DISTANCE_TYPE))));
  }

  private static ClientFormOptions<PlatformData.Values> options(FormPresentation presentation) {
    return new ClientFormOptions<PlatformData.Values>(presentation, Map.of())
        .withControl(
            LABEL,
            binding -> {
              var nativeControl = ClientControlAdapter.multiline(4).create(binding);
              return new ClientControlAdapter.Control(
                  nativeControl.widget(),
                  new design.inherent.reform.presentation.FormGeometry.Size(
                      320, nativeControl.preferred().height()),
                  nativeControl.synchronize(),
                  nativeControl.selection(),
                  nativeControl.dispose(),
                  nativeControl.textInput());
            });
  }

  private static design.inherent.reform.minecraft.client.ui.ViewSpec distance(
      ClientFieldParts<Integer> field) {
    return Views.column(
        "typed-distance",
        List.of(
            field.label("label"),
            field.description("description"),
            field.control("exact-input"),
            Views.actions(
                "presets",
                List.of(
                    Views.action("sixteen", text("Set to 16"), text(""), set(field, 16)),
                    Views.action("thirty-two", text("Set to 32"), text(""), set(field, 32)))),
            field.feedback("feedback")));
  }

  private static UiText text(String value) {
    return UiText.of(Component.literal(value));
  }

  private static UiCommand<Void> set(ClientFieldParts<Integer> field, int value) {
    return new UiCommand<>() {
      public List<UiRead<?>> dependencies() {
        return List.of(field.state());
      }

      public UiAvailability availability() {
        return field.state().snapshot().value().editing();
      }

      public UiActionResult invoke(Void ignored) {
        return field.binding().edits().invoke(new FieldEdit.Typed<>(value));
      }
    };
  }

  private PlatformTypedEditorExample() {}
}
