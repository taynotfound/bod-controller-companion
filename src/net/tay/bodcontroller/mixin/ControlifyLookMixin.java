package net.tay.bodcontroller.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.tay.bodcontroller.LookGlue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Controlify applies stick look with {@code player.turn(dx, dy)} in
 * {@code InGameInputHandler.processPlayerLook}. While riding a FAUNA creature that call is held
 * back and replayed inside {@code MouseHandler.turnPlayer} (see {@link MouseTurnMixin}), where FAUNA
 * expects look to happen. Only applied when Controlify is installed (see {@link MixinPlugin}).
 */
@Pseudo
@Mixin(targets = "dev.isxander.controlify.ingame.InGameInputHandler", remap = false)
public abstract class ControlifyLookMixin {
    @Redirect(method = "processPlayerLook",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
            require = 0, remap = false)
    private void bod$routeLook(LocalPlayer player, double dx, double dy) {
        if (!LookGlue.offer(player, dx, dy)) {
            player.turn(dx, dy);
        }
    }
}
