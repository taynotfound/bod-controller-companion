package net.tay.bodcontroller.mixin;

import net.minecraft.client.MouseHandler;
import net.tay.bodcontroller.LookGlue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replays held-back controller look inside FAUNA's capture window.
 *
 * FAUNA's own mixin snapshots the rotation at HEAD of turnPlayer and reads the change at RETURN.
 * Injecting at vanilla's {@code player.turn} call sits strictly between the two no matter how the
 * mixins are ordered, so FAUNA sees the stick exactly like a mouse movement.
 *
 * The TAIL hook on handleAccumulatedMovement catches frames where turnPlayer did not run.
 */
@Mixin(value = MouseHandler.class, remap = false)
public abstract class MouseTurnMixin {
    @Inject(method = "turnPlayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
            require = 0, remap = false)
    private void bod$replayControllerLook(double movementTime, CallbackInfo ci) {
        LookGlue.insideTurn();
    }

    @Inject(method = "handleAccumulatedMovement", at = @At("TAIL"), require = 0, remap = false)
    private void bod$flushControllerLook(CallbackInfo ci) {
        LookGlue.afterMovement();
    }
}
