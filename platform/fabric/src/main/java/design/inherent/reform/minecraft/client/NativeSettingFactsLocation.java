package design.inherent.reform.minecraft.client;

import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

final class NativeSettingFactsLocation {
  static Path directory() {
    return FabricLoader.getInstance().getConfigDir().toAbsolutePath();
  }

  private NativeSettingFactsLocation() {}
}
