package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.magister.liberanimalium.body.locomotion.ClimbEngine;
import net.magister.liberanimalium.chassis.FaunaBase;
import net.magister.liberanimalium.chassis.component.FaunaFlightRotationComponent;
import net.magister.liberanimalium.ride.client.RideCamera;
import net.magister.liberanimalium.ride.touch.HandHold;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Flight steering for controller look.
 *
 * FAUNA Engine already hooks {@code MouseHandler.turnPlayer}: at HEAD it snapshots the rider's
 * rotation, at RETURN it turns the difference into flight look and puts the rotation back. That
 * only ever sees the mouse, because Controlify turns the player with {@code LocalPlayer.turn}
 * from its own input handler - never inside {@code turnPlayer}.
 *
 * So this bridge owns exactly the other half: the rotation change that happens *between* frames,
 * which is the controller's. It only reads that change and hands it to the same two entry points
 * FAUNA uses, with the same units ({@code ClimbEngine.turnLook(yaw, pitch)} and
 * {@code changeFlightLook(pitch / 0.15, yaw / 0.15, 0, dt)}).
 *
 * It deliberately never writes the player's rotation. An earlier version reverted the rotation to
 * FAUNA's last synced orientation, which meant both hooks rewrote rotation every frame from
 * different baselines - the camera and the dragon fought each other, and look could snap back to a
 * stale angle.
 *
 * If the {@code turnPlayer} hook never runs (FAUNA or Minecraft changed, or the mixin was not
 * applied), {@link #tick()} takes over at tick rate so steering still works and logs why.
 */
public final class LookBridge {
    private static final float EPSILON = 1.0E-3F;
    private static final float DIVISOR = 0.15F;
    /** FAUNA's own frame-time clamps, kept identical so the two paths feel the same. */
    private static final double MIN_DT = 0.01D;
    private static final double MAX_DT = 0.05D;
    /** After a failure, stay out of the way for a while instead of giving up for the session. */
    private static final long RETRY_NANOS = 10_000_000_000L;
    /** No turnPlayer for this long means the hook is gone and the tick fallback should steer. */
    private static final long FALLBACK_AFTER_NANOS = 250_000_000L;

    private static final Logger LOG = LogUtils.getLogger();
    private static boolean warned;
    private static long retryAt;
    private static boolean controlifyResolved;
    private static Object controlify;
    private static Method inputModeMethod;

    private static long lastHookNanos;
    private static long lastStepNanos;
    private static double dt = 0.0167D;
    private static boolean haveBaseline;
    private static float lastYaw;
    private static float lastPitch;
    private static boolean fallbackLogged;

    private LookBridge() {
    }

    /** HEAD of MouseHandler.turnPlayer. */
    public static void head() {
        lastHookNanos = System.nanoTime();
        apply();
    }

    /**
     * Client tick. Only does anything when the {@code turnPlayer} hook has not been seen recently,
     * so it can never double-apply look with {@link #head()}: both share one baseline.
     */
    public static void tick() {
        if (System.nanoTime() - lastHookNanos < FALLBACK_AFTER_NANOS) {
            return;
        }
        if (apply() && !fallbackLogged) {
            fallbackLogged = true;
            LOG.info("Book of Dragons controller companion: steering flight from the client tick "
                    + "(the turnPlayer hook did not run; controller flight look still works)");
        }
    }

    /** @return true when a controller look delta was handed to FAUNA this call */
    private static boolean apply() {
        BodConfig config = BodConfig.get();
        if (!config.controllerFlightLook || System.nanoTime() - retryAt < 0L || !usingController()) {
            reset();
            return false;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.screen != null || !mc.mouseHandler.isMouseGrabbed()
                    || !mc.isWindowActive() || HandHold.locks()) {
                reset();
                return false;
            }

            long now = System.nanoTime();
            if (lastStepNanos != 0L) {
                dt = Math.min(MAX_DT, Math.max(MIN_DT, (now - lastStepNanos) / 1.0E9D));
            }
            lastStepNanos = now;

            float yaw = player.getYRot();
            float pitch = player.getXRot();

            Entity vehicle = player.getVehicle();
            if (!(vehicle instanceof FaunaBase ridden) || ridden.getControllingPassenger() != player
                    || RideCamera.turnsView(ridden)) {
                reset();
                return false;
            }

            FaunaFlightRotationComponent rotation =
                    ridden.componentRegistry.get(FaunaFlightRotationComponent.class);
            ClimbEngine climb = ClimbEngine.lookOf(ridden);
            if (climb == null && (rotation == null || !rotation.isRolling())) {
                reset();
                return false;
            }

            boolean applied = false;
            if (haveBaseline) {
                float yawStep = Mth.wrapDegrees(yaw - lastYaw);
                float pitchStep = pitch - lastPitch;
                float maxStep = config.flightMaxStepDegrees;
                boolean moving = Math.abs(yawStep) > EPSILON || Math.abs(pitchStep) > EPSILON;
                boolean sane = Math.abs(yawStep) <= maxStep && Math.abs(pitchStep) <= maxStep;
                if (moving && sane) {
                    float strength = config.flightStrength();
                    if (climb != null) {
                        climb.turnLook(yawStep * strength, pitchStep * strength);
                    } else {
                        rotation.changeFlightLook(pitchStep * strength / DIVISOR,
                                yawStep * strength / DIVISOR, 0.0D, dt);
                    }
                    applied = true;
                }
            }

            lastYaw = yaw;
            lastPitch = pitch;
            haveBaseline = true;
            return applied;
        } catch (Throwable t) {
            // A signature change pauses controller flight steering rather than touching the
            // render loop; the dragon still flies on keyboard/mouse.
            fail(t);
            return false;
        }
    }

    /** Forget the baseline so the next frame cannot count a jump (draw, mount, respawn) as look. */
    private static void reset() {
        haveBaseline = false;
    }

    /**
     * Only steer while Controlify is the active input. Mouse look is FAUNA's own business, and
     * taking it over here used to fight the mouse whenever the two were mixed.
     */
    private static boolean usingController() {
        if (!controlifyResolved) {
            controlifyResolved = true;
            try {
                Class<?> cls = Class.forName("dev.isxander.controlify.Controlify");
                Object instance = cls.getMethod("instance").invoke(null);
                if (instance != null) {
                    controlify = instance;
                    inputModeMethod = cls.getMethod("currentInputMode");
                }
            } catch (Throwable ignored) {
                // Controlify not installed: nothing to steer.
                controlify = null;
                inputModeMethod = null;
            }
        }
        if (controlify == null || inputModeMethod == null) {
            return false;
        }
        try {
            Object mode = inputModeMethod.invoke(controlify);
            if (mode instanceof Enum<?> value) {
                return !"KEYBOARD_MOUSE".equals(value.name());
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static void fail(Throwable t) {
        reset();
        retryAt = System.nanoTime() + RETRY_NANOS;
        if (!warned) {
            warned = true;
            LOG.warn("Book of Dragons controller companion: controller flight steering paused - retrying", t);
        }
    }
}
