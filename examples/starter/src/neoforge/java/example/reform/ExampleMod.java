package example.reform;

import design.inherent.reform.neoforge.client.NeoForgeClientRegistration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

@Mod("reform_example")
public final class ExampleMod {
  public ExampleMod(IEventBus bus, ModContainer container) {
    if (ExampleSide.isClient())
      ExampleClient.register(NeoForgeClientRegistration.of(bus, container));
  }
}
