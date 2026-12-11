package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.magister.bookofdragons.client.event.ClientForgeEvents;
import net.magister.liberanimalium.body.grip.Grip;
import net.magister.liberanimalium.chassis.FaunaBase;
import net.magister.liberanimalium.ride.client.RideClientEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import org.slf4j.Logger;

import java.lang.reflect.Field;

/**
 * Feeds controller state into the key mappings Book of Dragons / FAUNA Engine read.
 *
 * Why this works: Controlify drives the player's {@link Input} and a few vanilla key mappings, but
 * it never touches the mod's own key bindings, and the mod only reads movement keys with
 * {@code KeyMapping.isDown()}. We therefore mirror the live controller state onto those mappings
 * for the duration of one client tick. The original jars stay untouched.
 */
public final class ControllerInput {
    private static final Logger LOG = LogUtils.getLogger();
    private static final float AXIS = 0.5F;

    private static boolean active;
    /** True while the player is riding or held, i.e. while the mods' key handlers need polling. */
    private static boolean polling;
    private static KeyMapping[] moveKeys;
    private static boolean[] moveWasDown;
    private static boolean sprintSynthetic;
    private static boolean sprintPhysical;
    private static boolean primarySynthetic;
    private static boolean primaryPhysical;
    private static boolean grabSynthetic;
    private static boolean grabPhysical;
    private static boolean freeCameraSynthetic;
    private static boolean freeCameraPhysical;
    private static boolean secondaryWasDown;
    private static boolean targetLockWasDown;
    private static boolean inventoryWasDown;
    private static boolean sneakWasDown;
    /** After a failure, pause instead of giving up for the rest of the session. */
    private static final long RETRY_NANOS = 10_000_000_000L;
    private static long retryAt;

    private static Field clickCountField;
    private static boolean warned;

    private static boolean keysResolved;
    private static KeyMapping sprintKey;
    private static KeyMapping primaryKey;
    private static KeyMapping dismountKey;
    private static KeyMapping grabKey;
    private static KeyMapping secondaryKey;
    private static KeyMapping freeCameraKey;
    private static KeyMapping targetLockKey;
    private static KeyMapping inventoryKey;

    private ControllerInput() {
    }

    /** Called before the mod's own end-of-tick handlers. */
    public static void beforeTick(Minecraft mc) {
        if (System.nanoTime() - retryAt < 0L) {
            return;
        }
        try {
            doBeforeTick(mc);
        } catch (Throwable t) {
            fail("controller input could not be applied", t);
        }
    }

    /** Called after the mod's own end-of-tick handlers. */
    public static void afterTick(Minecraft mc) {
        if (System.nanoTime() - retryAt < 0L) {
            return;
        }
        try {
            doAfterTick(mc);
        } catch (Throwable t) {
            fail("controller input could not be completed", t);
        }
    }

    private static void fail(String message, Throwable t) {
        retryAt = System.nanoTime() + RETRY_NANOS;
        warnOnce(message, t);
        restore();
    }

    private static void doBeforeTick(Minecraft mc) {
        if (mc.player == null || mc.screen != null || mc.options == null) {
            stop();
            polling = false;
            return;
        }
        Input in = mc.player.input;
        if (in == null) {
            stop();
            return;
        }

        boolean mounted = mc.player.getVehicle() instanceof FaunaBase;
        boolean grabbed = false;
        if (!mounted) {
            try {
                grabbed = Grip.held(mc.player);
            } catch (Throwable ignored) {
            }
        }
        if (!mounted && !grabbed) {
            stop();
            return;
        }

        boolean firstTick = !active;
        active = true;
        polling = true;
        resolveKeys();

        // The mod reads vanilla movement mappings directly during the taming rodeo and for boost.
        KeyMapping[] keys = moveKeys;
        if (keys == null) {
            keys = moveKeys = new KeyMapping[]{
                    mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft,
                    mc.options.keyRight, mc.options.keyJump
            };
        }
        moveWasDown = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            moveWasDown[i] = keys[i].isDown();
        }
        keys[0].setDown(in.up || in.forwardImpulse > AXIS);
        keys[1].setDown(in.down || in.forwardImpulse < -AXIS);
        keys[2].setDown(in.left || in.leftImpulse > AXIS);
        keys[3].setDown(in.right || in.leftImpulse < -AXIS);
        keys[4].setDown(in.jumping);

        if (!mounted) {
            // Grabbed by a dragon: only the rodeo movement matters, never dismount/sprint/attack.
            clearSynthetic();
            sneakWasDown = in.shiftKeyDown;
            return;
        }

        // Dragon sprint uses a separate key binding. The player's sprint button is the controller
        // sprint binding (Controlify emulates keySprint) and vanilla sprint state.
        boolean sprintInput = mc.options.keySprint.isDown();
        sprintPhysical = sprintKey != null && sprintKey.isDown() && !sprintSynthetic;
        sprintSynthetic = setSynthetic(sprintKey, sprintInput, sprintSynthetic);

        // Primary dragon ability defaults to left click; Controlify emulates keyAttack.
        boolean attackInput = mc.options.keyAttack.isDown();
        primaryPhysical = primaryKey != null && primaryKey.isDown() && !primarySynthetic;
        primarySynthetic = setSynthetic(primaryKey, attackInput, primarySynthetic);

        // Grab / pet and the free camera are read with isDown(), so they mirror like sprint.
        boolean grabInput = ActionBridge.grab();
        grabPhysical = grabKey != null && grabKey.isDown() && !grabSynthetic;
        grabSynthetic = setSynthetic(grabKey, grabInput, grabSynthetic);

        boolean freeCameraInput = ActionBridge.freeCamera();
        freeCameraPhysical = freeCameraKey != null && freeCameraKey.isDown() && !freeCameraSynthetic;
        freeCameraSynthetic = setSynthetic(freeCameraKey, freeCameraInput, freeCameraSynthetic);

        // These two are read with consumeClick() by the mods, so they need a real click.
        boolean secondaryInput = ActionBridge.secondaryAbility();
        if (secondaryInput && !secondaryWasDown) {
            injectClick(secondaryKey);
        }
        secondaryWasDown = secondaryInput;

        boolean lockInput = ActionBridge.targetLock();
        if (lockInput && !targetLockWasDown) {
            injectClick(targetLockKey);
        }
        targetLockWasDown = lockInput;

        boolean inventoryInput = ActionBridge.dragonInventory();
        if (inventoryInput && !inventoryWasDown) {
            injectClick(inventoryKey);
        }
        inventoryWasDown = inventoryInput;

        // Dismount shares the player's sneak button. Ignore a sneak that was already held when
        // the player mounted, otherwise climbing on while crouched would dismount immediately.
        boolean sneak = in.shiftKeyDown || mc.options.keyShift.isDown();
        if (firstTick) {
            sneakWasDown = sneak;
        } else {
            if (sneak && !sneakWasDown) {
                injectClick(dismountKey);
            }
            sneakWasDown = sneak;
        }
    }

    private static void doAfterTick(Minecraft mc) {
        // Both mods only react to raw keyboard events, so a controller press would never be seen.
        // Poll their key handlers once per tick - but only while riding or held, because their
        // handlers also drain the click counters of every other ride binding (grab/pet among
        // them), which ate genuine key presses while walking around.
        if (polling && mc.player != null && mc.screen == null) {
            try {
                RideClientEvents.onKeyInput(0, 0, 0, 0);
            } catch (Throwable t) {
                warnOnce("FAUNA ride key polling failed", t);
            }
            try {
                ClientForgeEvents.onKeyInput(0, 0, 0, 0);
            } catch (Throwable t) {
                warnOnce("Book of Dragons key polling failed", t);
            }
        }

        restoreMoveKeys();
    }

    private static boolean setSynthetic(KeyMapping key, boolean input, boolean wasSynthetic) {
        if (key == null) {
            return false;
        }
        // Preserve a real keyboard press; only ignore the value we ourselves wrote last tick.
        boolean physical = key.isDown() && !wasSynthetic;
        boolean want = input || physical;
        key.setDown(want);
        return want;
    }

    private static void injectClick(KeyMapping key) {
        if (key == null) {
            return;
        }
        try {
            if (clickCountField == null) {
                Field f = KeyMapping.class.getDeclaredField("clickCount");
                f.setAccessible(true);
                clickCountField = f;
            }
            clickCountField.setInt(key, clickCountField.getInt(key) + 1);
        } catch (Throwable t) {
            warnOnce("could not inject a key click", t);
        }
    }

    private static void stop() {
        if (!active) {
            polling = false;
            return;
        }
        active = false;
        polling = false;
        restoreMoveKeys();
        clearSynthetic();
    }

    /** Best-effort cleanup used both normally and when something has gone wrong. */
    private static void restore() {
        restoreMoveKeys();
        clearSynthetic();
        active = false;
        polling = false;
    }

    private static void restoreMoveKeys() {
        if (moveWasDown == null || moveKeys == null) {
            return;
        }
        try {
            for (int i = 0; i < moveKeys.length && i < moveWasDown.length; i++) {
                moveKeys[i].setDown(moveWasDown[i]);
            }
        } catch (Throwable ignored) {
        }
        moveWasDown = null;
    }

    private static void clearSynthetic() {
        try {
            // Put back whatever the player was physically holding; only clear what we added.
            if (sprintSynthetic && sprintKey != null) {
                sprintKey.setDown(sprintPhysical);
            }
            if (primarySynthetic && primaryKey != null) {
                primaryKey.setDown(primaryPhysical);
            }
            if (grabSynthetic && grabKey != null) {
                grabKey.setDown(grabPhysical);
            }
            if (freeCameraSynthetic && freeCameraKey != null) {
                freeCameraKey.setDown(freeCameraPhysical);
            }
        } catch (Throwable ignored) {
        }
        sprintSynthetic = false;
        sprintPhysical = false;
        primarySynthetic = false;
        primaryPhysical = false;
        grabSynthetic = false;
        grabPhysical = false;
        freeCameraSynthetic = false;
        freeCameraPhysical = false;
        sneakWasDown = false;
    }

    /**
     * Look the mod's bindings up by name once. Doing it reflectively means a renamed field only
     * disables that one mirror instead of throwing a linkage error out of the client tick.
     */
    private static void resolveKeys() {
        if (keysResolved) {
            return;
        }
        keysResolved = true;
        try {
            Class<?> bindings = Class.forName("net.magister.bookofdragons.client.KeyBindings");
            sprintKey = (KeyMapping) bindings.getField("DRAGON_SPRINT_KEY").get(null);
            primaryKey = (KeyMapping) bindings.getField("DRAGON_PRIMARY_ABILITY_KEY").get(null);
            dismountKey = (KeyMapping) bindings.getField("DRAGON_DISMOUNT_KEY").get(null);
            grabKey = (KeyMapping) bindings.getField("DRAGON_GRAB_KEY").get(null);
            secondaryKey = (KeyMapping) bindings.getField("DRAGON_SECONDARY_ABILITY_KEY").get(null);
            freeCameraKey = (KeyMapping) bindings.getField("DRAGON_FREE_CAMERA_KEY").get(null);
            targetLockKey = (KeyMapping) bindings.getField("TARGET_LOCK_KEY").get(null);
            inventoryKey = (KeyMapping) bindings.getField("OPEN_DRAGON_INVENTORY_KEY").get(null);
        } catch (Throwable t) {
            warnOnce("dragon key bindings not found", t);
        }
    }

    private static void warnOnce(String message, Throwable t) {
        if (!warned) {
            warned = true;
            LOG.warn("Book of Dragons controller companion: {} - continuing without it", message, t);
        }
    }
}
