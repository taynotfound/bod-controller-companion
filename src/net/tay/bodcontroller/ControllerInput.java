package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.magister.bookofdragons.client.event.ClientForgeEvents;
import net.magister.liberanimalium.body.grip.Grip;
import net.magister.liberanimalium.chassis.FaunaBase;
import net.magister.liberanimalium.ride.client.RideClientEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.tay.bodcontroller.logic.MoveMirror;
import org.slf4j.Logger;

/**
 * Tick-side controller support. Deliberately small:
 *
 * <ul>
 *   <li>While riding a FAUNA creature or being held by one, the player's live movement input is
 *       mirrored onto the vanilla arrow/jump mappings for the duration of the tick, because the
 *       taming QTE and flight boost read those with {@code isDown()} (see {@link MoveMirror}).</li>
 *   <li>FAUNA and Book of Dragons only run their ride-key handlers from raw keyboard events, which
 *       a controller never produces, so those handlers are polled once per tick while riding.</li>
 * </ul>
 *
 * Everything else - dragon sprint/brake, primary and secondary ability, grab, free camera,
 * dismount, target lock, dragon inventory - is pressed by Controlify itself through its own
 * bindings for those key mappings ("Book of Dragons" section in Controlify's controls). This mod no
 * longer fakes any of them: the old companion copied the player's sprint onto the dragon sprint
 * key, which FAUNA uses as the flight BRAKE, so Controlify's toggle-sprint left the brake held and
 * the dragon stalled into a dive; and it injected an extra dismount click on sneak, on top of
 * Controlify's own dismount button, which could skip FAUNA's "press again" mid-air check.
 */
public final class ControllerInput {
    private static final Logger LOG = LogUtils.getLogger();
    private static final long RETRY_NANOS = 10_000_000_000L;

    private static long retryAt;
    private static boolean polling;
    private static KeyMapping[] moveKeys;
    private static boolean[] moveWasDown;
    private static boolean warned;

    private ControllerInput() {
    }

    /** HIGHEST priority ClientTickEvent.Post: before FAUNA's own tick handler. */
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

    /** LOWEST priority ClientTickEvent.Post: after FAUNA's and Book of Dragons' tick handlers. */
    public static void afterTick(Minecraft mc) {
        try {
            if (polling && mc.player != null && mc.screen == null && System.nanoTime() - retryAt >= 0L) {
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
        } finally {
            restoreMoveKeys();
        }
    }

    private static void doBeforeTick(Minecraft mc) {
        polling = false;
        restoreMoveKeys();
        if (mc.player == null || mc.screen != null || mc.options == null) {
            return;
        }
        Input in = mc.player.input;
        if (in == null) {
            return;
        }
        boolean mounted = mc.player.getVehicle() instanceof FaunaBase;
        boolean held = false;
        if (!mounted) {
            try {
                held = Grip.held(mc.player);
            } catch (Throwable ignored) {
            }
        }
        if (!mounted && !held) {
            return;
        }
        polling = true;

        KeyMapping[] keys = moveKeys;
        if (keys == null) {
            keys = moveKeys = new KeyMapping[]{
                    mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft,
                    mc.options.keyRight, mc.options.keyJump
            };
        }
        boolean[] want = MoveMirror.keys(in.up, in.down, in.left, in.right,
                in.forwardImpulse, in.leftImpulse, in.jumping);
        boolean[] was = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            was[i] = keys[i].isDown();
        }
        moveWasDown = was;
        for (int i = 0; i < keys.length; i++) {
            keys[i].setDown(want[i] || was[i]);
        }
    }

    private static void restoreMoveKeys() {
        boolean[] was = moveWasDown;
        moveWasDown = null;
        if (was == null || moveKeys == null) {
            return;
        }
        try {
            for (int i = 0; i < moveKeys.length && i < was.length; i++) {
                moveKeys[i].setDown(was[i]);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void fail(String message, Throwable t) {
        retryAt = System.nanoTime() + RETRY_NANOS;
        polling = false;
        restoreMoveKeys();
        warnOnce(message, t);
    }

    private static void warnOnce(String message, Throwable t) {
        if (!warned) {
            warned = true;
            LOG.warn("Book of Dragons controller companion: {} - continuing without it", message, t);
        }
    }
}
