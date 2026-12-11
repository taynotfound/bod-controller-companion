package net.tay.bodcontroller;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Runs either side of FAUNA's / Book of Dragons' own ClientTickEvent.Post handlers:
 * HIGHEST before them (so they see the mirrored movement keys), LOWEST after them (poll the
 * key-only handlers, then put the vanilla keys back).
 */
public final class ClientEvents {
    private ClientEvents() {
    }

    public static void onClientTickStart(ClientTickEvent.Post event) {
        try {
            ControllerInput.beforeTick(Minecraft.getInstance());
        } catch (Throwable ignored) {
        }
    }

    public static void onClientTickEnd(ClientTickEvent.Post event) {
        try {
            ControllerInput.afterTick(Minecraft.getInstance());
        } catch (Throwable ignored) {
        }
        FlightProbe.tick(Minecraft.getInstance());
    }
}
