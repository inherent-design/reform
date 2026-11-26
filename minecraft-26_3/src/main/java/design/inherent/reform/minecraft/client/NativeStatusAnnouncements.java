package design.inherent.reform.minecraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Native system-narration policy and non-interrupting queue; no narrator/option replacement. */
final class NativeStatusAnnouncements {
  static void request(Component message) {
    Minecraft.getInstance().getNarrator().saySystemQueued(message);
  }

  private NativeStatusAnnouncements() {}
}
