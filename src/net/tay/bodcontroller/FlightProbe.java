package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.magister.liberanimalium.body.locomotion.FlightEngine;
import net.magister.liberanimalium.chassis.FaunaBase;
import net.magister.liberanimalium.chassis.component.FaunaFlightRotationComponent;
import net.magister.liberanimalium.chassis.component.RiderInputComponent;
import net.magister.liberanimalium.config.RideSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import org.slf4j.Logger;

import java.util.Locale;

/**
 * Test-build diagnostics: while riding a FAUNA creature in the air (or during a takeoff/landing
 * transition), writes one "[BoD flight]" line to latest.log every 10 ticks, plus one whenever the
 * flight state changes. It only reads state; it never changes anything. Turned off with
 * {@code flightDiagnostics: false} in the config.
 *
 * Fields: fly=isFlying, tr=active transition, 3d=inThreeDMedium, roll=isRolling (FAUNA's 3D look
 * steering), fold/stall=FlightEngine states that discard or limit steering, thr=throttle,
 * pitch/yaw=dragon rotation, pX/pY=rider rotation, in=forward/strafe/jump/shift from the rider's
 * input, keyJump=vanilla jump mapping, boost/brake/cruise=rider input component, look=Controlify
 * frames seen/taken, sum of taken look, replays inside turnPlayer vs direct fallback,
 * pitchAsk/pitchGot=degrees asked by the stick vs applied by LocalPlayer.turn (clamp check),
 * grab/active=mouse grabbed and window active (FAUNA's capture needs both).
 */
public final class FlightProbe {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int EVERY_TICKS = 10;
    private static final int MAX_LINES = 20000;

    private static int tick;
    private static int lines;
    private static String lastState = "";
    private static boolean failed;

    private FlightProbe() {
    }

    public static void tick(Minecraft mc) {
        if (failed || lines >= MAX_LINES) {
            return;
        }
        try {
            doTick(mc);
        } catch (Throwable t) {
            failed = true;
            LOG.warn("[BoD flight] diagnostics stopped", t);
        }
    }

    private static void doTick(Minecraft mc) {
        if (!BodConfig.get().flightDiagnostics) {
            return;
        }
        LocalPlayer player = mc.player;
        if (player == null || !(player.getVehicle() instanceof FaunaBase body)) {
            if (!lastState.isEmpty()) {
                LOG.info("[BoD flight] not riding");
                lastState = "";
            }
            resetCounters();
            return;
        }
        String transition = String.valueOf(body.getLocomotionOrchestrator().activeTransitionName());
        boolean flying = body.isFlying();
        if (!flying && ("null".equals(transition) || "none".equals(transition))) {
            if (!"ground".equals(lastState)) {
                LOG.info("[BoD flight] on ground");
                lastState = "ground";
            }
            resetCounters();
            return;
        }

        FaunaFlightRotationComponent rotation = body.componentRegistry.get(FaunaFlightRotationComponent.class);
        FlightEngine engine = body.componentRegistry.get(FlightEngine.class);
        RiderInputComponent rider = body.componentRegistry.get(RiderInputComponent.class);
        boolean rolling = rotation != null && rotation.isRolling();
        boolean folded = engine != null && engine.isFolded();
        boolean stalled = engine != null && engine.isStalled();
        boolean threeD = body.inThreeDMedium();

        String state = flying + "|" + transition + "|" + threeD + "|" + rolling + "|" + folded + "|" + stalled;
        tick++;
        if (state.equals(lastState) && tick % EVERY_TICKS != 0) {
            return;
        }
        lastState = state;

        Input in = player.input;
        String line = String.format(Locale.ROOT,
                "[BoD flight] fly=%b tr=%s 3d=%b roll=%b fold=%b stall=%b barrelRoll=%b steeredByRider=%b local=%b"
                        + " thr=%.2f pitch=%.1f yaw=%.1f pX=%.1f pY=%.1f"
                        + " in=(f%.2f s%.2f j%b sh%b) keyJump=%b boost=%s brake=%s cruise=%s sprint=%b"
                        + " look=%d/%d sum=(%.1f,%.1f) turn=%d direct=%d pitchAsk=%.1f pitchGot=%.1f"
                        + " grab=%b active=%b",
                flying, transition, threeD, rolling, folded, stalled, RideSettings.isBarrelRollEnabled(),
                body.steeredByRider(), body.isControlledByLocalInstance(),
                body.getThrottleLevel(), body.getXRot(), body.getYRot(), player.getXRot(), player.getYRot(),
                in == null ? 0F : in.forwardImpulse, in == null ? 0F : in.leftImpulse,
                in != null && in.jumping, in != null && in.shiftKeyDown,
                mc.options.keyJump.isDown(),
                rider == null ? "?" : String.valueOf(rider.isBoosting()),
                rider == null ? "?" : String.valueOf(rider.isBraking()),
                rider == null ? "?" : String.valueOf(rider.isCruiseRequested()),
                player.isSprinting(),
                LookGlue.offersSeen, LookGlue.offersTaken, LookGlue.takenX, LookGlue.takenY,
                LookGlue.replayedInTurn, LookGlue.replayedDirect,
                LookGlue.askedPitchDeg, LookGlue.appliedPitchDeg,
                mc.mouseHandler.isMouseGrabbed(), mc.isWindowActive());
        LOG.info(line);
        lines++;
        resetCounters();
    }

    private static void resetCounters() {
        LookGlue.offersSeen = 0;
        LookGlue.offersTaken = 0;
        LookGlue.takenX = 0.0D;
        LookGlue.takenY = 0.0D;
        LookGlue.replayedInTurn = 0;
        LookGlue.replayedDirect = 0;
        LookGlue.askedPitchDeg = 0.0D;
        LookGlue.appliedPitchDeg = 0.0D;
    }
}
