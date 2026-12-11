package net.tay.bodcontroller.mixin;

import net.tay.bodcontroller.LookBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reads the rider's rotation at the start of vanilla mouse turning.
 *
 * FAUNA Engine mixes into the same method (HEAD captures the rotation, RETURN forwards the mouse
 * delta to flight look and restores the rotation). We inject at HEAD only and never write the
 * rotation, so the two hooks cover different rotation changes instead of both claiming the same
 * one: FAUNA owns what the mouse does inside this method, we own what Controlify did between
 * frames.
 */
@Mixin(targets = "net.minecraft.client.MouseHandler", remap = false)
public abstract class MouseHandlerMixin {
    @Inject(method = "turnPlayer", at = @At("HEAD"), require = 0, remap = false)
    private void bod$beforeTurn(CallbackInfo ci) {
        try {
            LookBridge.head();
        } catch (Throwable ignored) {
        }
    }
}
