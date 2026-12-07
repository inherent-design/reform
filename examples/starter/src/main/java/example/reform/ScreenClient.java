package example.reform;

import design.inherent.reform.minecraft.client.ClientReform;
import design.inherent.reform.minecraft.client.ClientRegistration;
import net.minecraft.network.chat.Component;

/** Complete screen-only registration: no schema, settings owner, or file. */
public final class ScreenClient {
  public static void register(ClientRegistration registration) {
    register(registration, true);
  }

  static void register(ClientRegistration registration, boolean menu) {
    var reform = ClientReform.using(registration);
    var commands = new ExampleCommands(registration);
    if (menu) registration.registerMenu(parent -> ScreenExample.create(reform, parent).screen());
    commands.add("examplescreen", () -> ScreenExample.create(reform, null).open());
    commands.add(
        "examplesubject",
        () ->
            reform
                .screens()
                .create(
                    null,
                    Component.translatable("example.subject.options"),
                    scope -> SubjectControls.build(scope, true).content())
                .open());
  }

  private ScreenClient() {}
}
