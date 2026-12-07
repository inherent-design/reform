package example.reform;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import design.inherent.reform.minecraft.client.*;
import design.inherent.reform.minecraft.client.ui.Views;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Register before client setup; defer one native command handoff past chat closure. */
public final class ExampleClient {
  public static void register(ClientRegistration registration) {
    var reform = ClientReform.using(registration);
    var preferences = SettingsExample.register(reform);
    var pending = new Runnable[1];
    command(
        registration,
        pending,
        "examplesettings",
        () ->
            NativeScreens.open(
                Minecraft.getInstance(), preferences.screen(null, SettingsExample.layout(false))));
    command(
        registration,
        pending,
        "examplechoices",
        () ->
            NativeScreens.open(
                Minecraft.getInstance(), preferences.screen(null, SettingsExample.layout(true))));
    registration.onSetup(
        () ->
            registration.onTick(
                () -> {
                  var next = pending[0];
                  pending[0] = null;
                  if (next != null) next.run();
                }));
    command(
        registration, pending, "examplescreen", () -> ScreenExample.create(reform, null).open());
    command(
        registration,
        pending,
        "examplesubject",
        () ->
            reform
                .screens()
                .create(
                    null,
                    Component.translatable("example.subject.options"),
                    scope -> SubjectControls.build(scope, true).content())
                .open());
    command(
        registration,
        pending,
        "examplevalue",
        () -> {
          // Capture at this explicit feature-opening boundary, not on every frame.
          var active = preferences.active();
          var text =
              active
                  .value()
                  .map(value -> Component.translatable("example.value.ready", value.distance()))
                  .orElseGet(() -> Component.translatable("example.value.unavailable"));
          reform
              .screens()
              .create(
                  null,
                  Component.translatable("example.value.title"),
                  scope ->
                      Views.text("active", Component.translatable("example.value.title"), text))
              .open();
        });
  }

  private static void command(
      ClientRegistration registration, Runnable[] pending, String literal, Runnable open) {
    registration.registerCommands(
        literal,
        new ClientRegistration.CommandTree() {
          public <S> LiteralArgumentBuilder<S> bind(ClientRegistration.CommandSource<S> sources) {
            return LiteralArgumentBuilder.<S>literal(literal)
                .executes(
                    command -> {
                      var source = command.getSource();
                      sources.requireLocalInvocation(source);
                      if (!sources.current(source)) return 0;
                      pending[0] =
                          () -> {
                            var client = Minecraft.getInstance();
                            if (sources.current(source) && NativeScreens.current(client) == null)
                              open.run();
                          };
                      return 1;
                    });
          }
        });
  }

  private ExampleClient() {}
}
