package net.talisman.talismanjackiechan.mixin;

import net.minecraft.world.entity.ai.behavior.declarative.MemoryAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MemoryAccessor.class)
public abstract class MixinMemoryAccessorGuard {

    @Inject(method = "set", at = @At("HEAD"), cancellable = true)
    private void hou$guardNullSet(Object value, CallbackInfo ci) {
        if (value == null) {
            ci.cancel();
        }
    }
}