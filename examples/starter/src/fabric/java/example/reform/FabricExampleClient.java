package example.reform;

import design.inherent.reform.fabric.client.FabricClientRegistration;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public final class FabricExampleClient implements ClientModInitializer {
  public void onInitializeClient() {
    ExampleClient.register(
        FabricClientRegistration.of(
            FabricLoader.getInstance().getModContainer("reform_example").orElseThrow()));
  }
}
