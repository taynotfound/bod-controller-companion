package net.tay.bodcontroller;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Runs either side of the mod's own CLIENT_TICK_END handlers:
 * HIGHEST runs before them (so they see our synthesized key states),
 * LOWEST runs after them (so we can poll key-only handlers and then restore vanilla keys).
 */
public final class ClientEvents {
    private ClientEvents() {
    }

    public static void onClientTickStart(ClientTickEvent.Post event) {
        try {
            ControllerInput.beforeTick(Minecraft.getInstance());
        } catch (Throwable ignored) {
            // Never let optional controller support break the client tick.
        }
    }

    public static void onClientTickEnd(ClientTickEvent.Post event) {
        try {
            ControllerInput.afterTick(Minecraft.getInstance());
        } catch (Throwable ignored) {
            // Never let optional controller support break the client tick.
        }
        try {
            LookBridge.tick();
        } catch (Throwable ignored) {
            // Fallback path only; the turnPlayer hook is the primary one.
        }
    }
}
