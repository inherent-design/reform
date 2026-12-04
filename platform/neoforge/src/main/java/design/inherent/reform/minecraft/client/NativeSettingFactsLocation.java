package design.inherent.reform.minecraft.client;

import java.nio.file.Path;
import net.neoforged.fml.loading.FMLPaths;

final class NativeSettingFactsLocation {
  static Path directory() {
    return FMLPaths.CONFIGDIR.get().toAbsolutePath();
  }

  private NativeSettingFactsLocation() {}
}
