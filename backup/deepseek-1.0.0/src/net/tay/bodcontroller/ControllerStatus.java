package net.tay.bodcontroller;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.controller.ControllerEntity;
import net.neoforged.fml.ModList;

/**
 * "Is Controlify here, and what is it holding?" for the settings screen.
 *
 * Split from the screen on purpose: the mod list check comes first, so on a client without
 * Controlify nothing below it runs and no Controlify class is ever resolved.
 */
final class ControllerStatus {
    private ControllerStatus() {
    }

    static boolean available() {
        try {
            return ModList.get().isLoaded("controlify") && probe();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Name of the connected controller, or null. */
    static String name() {
        if (!available()) {
            return null;
        }
        try {
            return ControlifyApi.get().getCurrentController().map(ControllerEntity::name).orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean probe() {
        try {
            return ControlifyApi.get().getCurrentController().isPresent();
        } catch (Throwable t) {
            return false;
        }
    }
}
