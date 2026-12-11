package net.tay.bodcontroller;

/**
 * Indirection between the always-loaded input code and the Controlify-only binding code.
 *
 * {@link ControllerInput} runs on every client tick whether or not Controlify is installed.
 * Calling a class whose signatures mention Controlify types would make the JVM resolve those types
 * and throw {@link NoClassDefFoundError} for someone playing without Controlify, so nothing here
 * refers to Controlify at all. The Controlify side installs itself through this interface.
 */
public final class ActionBridge {
    /** Dragon actions that only exist when Controlify is present. */
    public interface Actions {
        boolean grab();

        boolean secondaryAbility();

        boolean freeCamera();

        boolean targetLock();

        boolean dragonInventory();
    }

    private static Actions actions;

    private ActionBridge() {
    }

    public static void install(Actions implementation) {
        actions = implementation;
    }

    public static boolean grab() {
        return actions != null && actions.grab();
    }

    public static boolean secondaryAbility() {
        return actions != null && actions.secondaryAbility();
    }

    public static boolean freeCamera() {
        return actions != null && actions.freeCamera();
    }

    public static boolean targetLock() {
        return actions != null && actions.targetLock();
    }

    public static boolean dragonInventory() {
        return actions != null && actions.dragonInventory();
    }
}
