package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.magister.liberanimalium.body.locomotion.ClimbEngine;
import net.magister.liberanimalium.chassis.FaunaBase;
import net.magister.liberanimalium.chassis.component.FaunaFlightRotationComponent;
import net.magister.liberanimalium.ride.client.RideCamera;
import net.magister.liberanimalium.ride.touch.HandHold;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.tay.bodcontroller.logic.LookRouter;
import org.slf4j.Logger;

/**
 * Minecraft / FAUNA side of {@link LookRouter}. Called from the two mixins only.
 *
 * Every entry point is wrapped: if FAUNA changes and something here throws, the look goes back to
 * plain Controlify behaviour (turning the player) instead of being lost or crashing the frame.
 */
public final class LookGlue {
    private static final Logger LOG = LogUtils.getLogger();
    /** {@code Entity.turn} multiplies its arguments by this to get degrees. */
    private static final double TURN_TO_DEGREES = 0.15D;

    private static final LookRouter ROUTER = new LookRouter();
    private static final GameHost HOST = new GameHost();
    private static boolean warned;

    // Counters for FlightProbe (render thread only, read and reset once per probe line).
    static int offersSeen;
    static int offersTaken;
    static double takenX;
    static double takenY;
    static int replayedInTurn;
    static int replayedDirect;
    /** Pitch (degrees) the stick asked for vs what LocalPlayer.turn actually applied. */
    static double askedPitchDeg;
    static double appliedPitchDeg;

    private LookGlue() {
    }

    /** From the Controlify redirect. @return true if the look was taken (do not turn). */
    public static boolean offer(LocalPlayer player, double dx, double dy) {
        try {
            HOST.player = player;
            offersSeen++;
            boolean taken = ROUTER.offer(HOST, dx, dy);
            if (taken) {
                offersTaken++;
                takenX += dx;
                takenY += dy;
            }
            return taken;
        } catch (Throwable t) {
            warn(t);
            ROUTER.clear();
            return false;
        }
    }

    /** From MouseHandler.turnPlayer, just before vanilla's player.turn. */
    public static void insideTurn() {
        try {
            HOST.player = Minecraft.getInstance().player;
            if (HOST.player == null) {
                ROUTER.clear();
                return;
            }
            if (ROUTER.hasPending()) {
                replayedInTurn++;
            }
            ROUTER.insideTurn(HOST);
        } catch (Throwable t) {
            warn(t);
            ROUTER.clear();
        }
    }

    /** From the end of MouseHandler.handleAccumulatedMovement. */
    public static void afterMovement() {
        try {
            HOST.player = Minecraft.getInstance().player;
            if (HOST.player == null) {
                ROUTER.clear();
                return;
            }
            if (ROUTER.hasPending()) {
                replayedDirect++;
            }
            ROUTER.afterMovement(HOST, System.nanoTime());
        } catch (Throwable t) {
            warn(t);
            ROUTER.clear();
        }
    }

    private static void warn(Throwable t) {
        if (!warned) {
            warned = true;
            LOG.warn("Book of Dragons controller companion: controller look routing failed, "
                    + "falling back to plain Controlify look", t);
        }
    }

    private static final class GameHost implements LookRouter.Host {
        private LocalPlayer player;

        @Override
        public boolean enabled() {
            return BodConfig.get().controllerFlightLook;
        }

        @Override
        public boolean routes() {
            return player != null && (player.getVehicle() instanceof FaunaBase || HandHold.locks());
        }

        @Override
        public boolean airborne() {
            Entity vehicle = player == null ? null : player.getVehicle();
            if (!(vehicle instanceof FaunaBase body) || RideCamera.turnsView(body)) {
                return false; // free camera: the stick moves the camera, never invert/scale it
            }
            if (ClimbEngine.lookOf(body) != null) {
                return true;
            }
            FaunaFlightRotationComponent rotation = body.componentRegistry.get(FaunaFlightRotationComponent.class);
            return rotation != null && rotation.isRolling();
        }

        @Override
        public double airborneStrength() {
            return BodConfig.get().flightStrength();
        }

        @Override
        public boolean invertAirbornePitch() {
            return BodConfig.get().invertFlightPitch;
        }

        @Override
        public void turn(double dx, double dy) {
            float before = player.getXRot();
            player.turn(dx, dy);
            askedPitchDeg += dy * TURN_TO_DEGREES;
            appliedPitchDeg += player.getXRot() - before;
        }

        /**
         * Mirrors the branches of FAUNA's MouseHandlerMixin for a frame where turnPlayer never ran:
         * hand-hold lock drops the look, free camera turns the ride camera, climbing turns the
         * climb look, flight goes to changeFlightLook, anything else just turns the player.
         */
        @Override
        public void direct(double dx, double dy, double dt) {
            if (HandHold.locks()) {
                return;
            }
            float yawDegrees = (float) (dx * TURN_TO_DEGREES);
            float pitchDegrees = (float) (dy * TURN_TO_DEGREES);
            if (player.getVehicle() instanceof FaunaBase body) {
                if (RideCamera.turnsView(body)) {
                    RideCamera.turn(yawDegrees, pitchDegrees);
                    return;
                }
                ClimbEngine climb = ClimbEngine.lookOf(body);
                if (climb != null) {
                    climb.turnLook(yawDegrees, pitchDegrees);
                    return;
                }
                FaunaFlightRotationComponent rotation =
                        body.componentRegistry.get(FaunaFlightRotationComponent.class);
                if (rotation != null && rotation.isRolling()) {
                    // FAUNA: changeFlightLook(pitchDeg / 0.15, yawDeg / 0.15, 0, dt) == (dy, dx).
                    rotation.changeFlightLook(dy, dx, 0.0D, dt);
                    return;
                }
            }
            player.turn(dx, dy);
        }
    }
}
