package example.reform;

import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.*;
import java.util.List;
import net.minecraft.network.chat.Component;

/** One preferences owner, extended in place with its schema's actual field references. */
public final class SettingsExample {
  public static ClientPreferences<ExampleSchema.Preferences> register(ClientReform client) {
    var preferences = client.preferences(ExampleSchema.PREFERENCES);
    preferences.registerMenu(layout(false));
    preferences.registerCommands("exampleprefs"); // Typed CLI operations; this does not open a GUI.
    return preferences;
  }

  public static FormSpec<ExampleSchema.Preferences> layout(boolean distanceChoices) {
    var schema = ExampleSchema.PREFERENCES;
    var enabled = schema.field("enabled", Boolean.class);
    var distance = schema.field("distance", Integer.class);
    var distanceView =
        distanceChoices
            ? FieldViews.choice(
                distance,
                List.of(
                    new ControlChoice<>(
                        "near", UiText.of(Component.translatable("example.settings.near")), 64),
                    new ControlChoice<>(
                        "far", UiText.of(Component.translatable("example.settings.far")), 128)))
            : FieldViews.number(distance);
    return FormSpec.forSchema(schema)
        .title(Component.translatable("example.settings.title"))
        .section(
            "general",
            Component.translatable("example.settings.general"),
            FieldViews.toggle(enabled).label(Component.translatable("example.settings.enabled")),
            distanceView
                .label(Component.translatable("example.settings.distance"))
                .help(Component.translatable("example.settings.distance.help")),
            FieldViews.text(schema.field("label", String.class))
                .label(Component.translatable("example.settings.label"))
                .when(FieldConditions.equalTo(enabled, true)))
        .build();
  }

  private SettingsExample() {}
}
