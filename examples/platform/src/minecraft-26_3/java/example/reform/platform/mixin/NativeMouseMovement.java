package example.reform.platform.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Controlled original event-consumer dispatch; does not qualify backend event delivery. */
@Mixin(MouseHandler.class)
public interface NativeMouseMovement {
  @Invoker("onMove")
  void reform$move(long window, double x, double y, double dx, double dy);
}
