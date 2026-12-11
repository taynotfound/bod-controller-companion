package net.tay.bodcontroller;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings shared by the scroll filter, the flight bridge and the controller bindings.
 *
 * Plain JSON at {@code config/bod_controller_companion.json}; the in-game screen (Cloth Config)
 * edits this same instance, so a change applies on the next tick without a restart. Values are
 * clamped on load so a hand-edited file cannot produce a dead stick or a runaway scroll.
 *
 * The file is also watched: if its timestamp changes, it is read back within a second. That reload
 * copies into the existing instance rather than replacing it, because the settings screen holds a
 * reference to it - swapping the object would send the user's edits into a discarded copy.
 */
public final class BodConfig {
    private static final String FILE_NAME = "bod_controller_companion.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** Do not stat the file on every scroll event. */
    private static final long CHECK_INTERVAL_MS = 1000L;

    private static BodConfig instance;
    private static long knownModified;
    private static long lastCheck;

    // --- Book scrolling -------------------------------------------------------------------
    public boolean smoothScroll = true;
    /** Minimum time between synthesised wheel notches, in milliseconds. */
    public int notchIntervalMs = 90;
    /** Stick travel below this is treated as resting drift. Tenths of a unit per second. */
    public int deadZonePerSecondTenths = 20;
    /** How much scroll may bank up while a notch is on cooldown. Tenths of a notch. */
    public int maxBacklogTenths = 20;

    // --- Controller flight steering -------------------------------------------------------
    public boolean controllerFlightLook = true;
    /** Percentage applied to the controller look fed into FAUNA's flight steering. */
    public int flightStrengthPercent = 100;
    /** Largest rotation change accepted from one frame, in degrees. */
    public int flightMaxStepDegrees = 15;

    // --- Default controller buttons (Controlify input ids) --------------------------------
    // Only used the first time Controlify sets up a controller; after that Controlify's own
    // settings own the binding. Changing these needs a restart.
    public String bindGrab = "controlify:button/east";
    public String bindSecondaryAbility = "controlify:button/misc_1";
    public String bindFreeCamera = "controlify:button/misc_2";
    public String bindTargetLock = "controlify:button/misc_3";
    public String bindDragonInventory = "controlify:button/misc_4";

    private BodConfig() {
    }

    public static synchronized BodConfig get() {
        if (instance == null) {
            load();
        } else {
            reloadIfChanged();
        }
        return instance;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    /** Startup load: a missing or unreadable file becomes defaults, and the file is rewritten. */
    public static synchronized void load() {
        Path path = file();
        BodConfig loaded = null;
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                loaded = GSON.fromJson(reader, BodConfig.class);
            } catch (Throwable ignored) {
                // A corrupt file just means defaults; save() rewrites it below.
            }
        }
        if (instance == null) {
            instance = new BodConfig();
        }
        if (loaded != null) {
            instance.copyFrom(loaded);
        } else {
            instance.clamp();
        }
        save();
    }

    /**
     * Picks up edits made in a text editor. Skipped while the settings screen is open in the
     * sense that matters: that screen only writes on save, so the timestamp does not move until it
     * does. An unreadable file (an editor mid-save) leaves the running settings alone.
     */
    private static void reloadIfChanged() {
        long now = System.currentTimeMillis();
        if (now - lastCheck < CHECK_INTERVAL_MS) {
            return;
        }
        lastCheck = now;
        Path path = file();
        try {
            if (!Files.isRegularFile(path)) {
                return;
            }
            long modified = Files.getLastModifiedTime(path).toMillis();
            if (modified == knownModified) {
                return;
            }
            BodConfig parsed;
            try (Reader reader = Files.newBufferedReader(path)) {
                parsed = GSON.fromJson(reader, BodConfig.class);
            }
            if (parsed != null) {
                instance.copyFrom(parsed);
                knownModified = modified;
            }
        } catch (Throwable ignored) {
            // Keep running on what we have and try again on the next check.
        }
    }

    public static synchronized void save() {
        if (instance == null) {
            return;
        }
        instance.clamp();
        try {
            Path path = file();
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path)) {
                GSON.toJson(instance, writer);
            }
            knownModified = Files.getLastModifiedTime(path).toMillis();
            lastCheck = System.currentTimeMillis();
        } catch (Throwable ignored) {
            // Never let a read-only config directory break gameplay.
        }
    }

    /** Used by the "Reset to defaults" button; deliberately keeps the same instance. */
    public static synchronized void resetToDefaults() {
        if (instance == null) {
            load();
            return;
        }
        instance.copyFrom(new BodConfig());
        save();
    }

    private void copyFrom(BodConfig other) {
        smoothScroll = other.smoothScroll;
        notchIntervalMs = other.notchIntervalMs;
        deadZonePerSecondTenths = other.deadZonePerSecondTenths;
        maxBacklogTenths = other.maxBacklogTenths;
        controllerFlightLook = other.controllerFlightLook;
        flightStrengthPercent = other.flightStrengthPercent;
        flightMaxStepDegrees = other.flightMaxStepDegrees;
        bindGrab = other.bindGrab;
        bindSecondaryAbility = other.bindSecondaryAbility;
        bindFreeCamera = other.bindFreeCamera;
        bindTargetLock = other.bindTargetLock;
        bindDragonInventory = other.bindDragonInventory;
        clamp();
    }

    private void clamp() {
        notchIntervalMs = clamp(notchIntervalMs, 40, 400, 90);
        deadZonePerSecondTenths = clamp(deadZonePerSecondTenths, 0, 100, 20);
        maxBacklogTenths = clamp(maxBacklogTenths, 10, 40, 20);
        flightStrengthPercent = clamp(flightStrengthPercent, 25, 300, 100);
        flightMaxStepDegrees = clamp(flightMaxStepDegrees, 5, 45, 15);
        bindGrab = sanitise(bindGrab, "controlify:button/east");
        bindSecondaryAbility = sanitise(bindSecondaryAbility, "controlify:button/misc_1");
        bindFreeCamera = sanitise(bindFreeCamera, "controlify:button/misc_2");
        bindTargetLock = sanitise(bindTargetLock, "controlify:button/misc_3");
        bindDragonInventory = sanitise(bindDragonInventory, "controlify:button/misc_4");
    }

    private static int clamp(int value, int min, int max, int fallback) {
        if (value < min || value > max) {
            return value == 0 && fallback >= min ? fallback : Math.max(min, Math.min(max, value));
        }
        return value;
    }

    private static String sanitise(String value, String fallback) {
        return value != null && value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? value : fallback;
    }

    public float deadZonePerSecond() {
        return deadZonePerSecondTenths / 10.0F;
    }

    public double maxBacklog() {
        return maxBacklogTenths / 10.0D;
    }

    public float flightStrength() {
        return flightStrengthPercent / 100.0F;
    }
}
