package design.inherent.reform.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import design.inherent.reform.minecraft.internal.ManagedHostTransitions;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;

/** Observe the original native call and its actual outcome, including throws after entry. */
@Mixin(net.minecraft.client.Minecraft.class)
abstract class ManagedScreenTransitionMixin {
  @WrapMethod(method = "setScreen")
  private void reform$managedTransition(Screen requested, Operation<Void> original) {
    ManagedHostTransitions.around(requested, () -> original.call(requested));
  }
}
