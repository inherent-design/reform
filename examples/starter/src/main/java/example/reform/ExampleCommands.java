package example.reform;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import design.inherent.reform.minecraft.client.ClientRegistration;
import design.inherent.reform.minecraft.client.NativeScreens;
import net.minecraft.client.Minecraft;

/** Starter entry adapter: actual next tick, captured native source, and one guarded handoff. */
final class ExampleCommands {
  private final ClientRegistration registration;
  private Runnable pending;

  ExampleCommands(ClientRegistration registration) {
    this.registration = registration;
    registration.onSetup(
        () ->
            registration.onTick(
                () -> {
                  var next = pending;
                  pending = null;
                  if (next != null) next.run();
                }));
  }

  void add(String literal, Runnable open) {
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
                      pending =
                          () -> {
                            if (sources.current(source)
                                && NativeScreens.current(Minecraft.getInstance()) == null)
                              open.run();
                          };
                      return 1;
                    });
          }
        });
  }
}
