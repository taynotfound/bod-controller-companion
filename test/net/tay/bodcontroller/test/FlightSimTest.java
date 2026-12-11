package net.tay.bodcontroller.test;

import net.tay.bodcontroller.logic.LookRouter;

import static net.tay.bodcontroller.test.T.check;
import static net.tay.bodcontroller.test.T.eq;

/**
 * Frame-by-frame model of the real pipeline, built from the bytecode of the installed jars:
 *
 * <pre>
 * every frame (Minecraft.runTick):
 *   Controlify  InGameInputHandler.processPlayerLook  -> player.turn(dx, dy)      [our redirect]
 *   vanilla     MouseHandler.handleAccumulatedMovement -> turnPlayer():
 *     FAUNA HEAD     remember rider rotation (only while flying)
 *     ours           replay held-back controller look                            [our inject]
 *     vanilla        player.turn(mouseDx, mouseDy)
 *     FAUNA RETURN   delta = rotation - remembered; restore rotation;
 *                    changeFlightLook(dPitch / 0.15, dYaw / 0.15, 0, dt)
 *   ours        handleAccumulatedMovement TAIL: fallback flush                    [our inject]
 * every 3rd frame (client tick, 20 Hz at 60 fps):
 *   FAUNA       dragon applies queued flight look, physics (here: a stall nudging the nose down),
 *               then syncs the rider's rotation to the dragon (camera follows the dragon)
 * </pre>
 *
 * The old DeepSeek companion is modelled as well (its LookBridge at turnPlayer HEAD: "rotation
 * changed since last frame = controller input"), to show the bug it caused and that it is gone.
 */
public final class FlightSimTest {
    private FlightSimTest() {
    }

    enum Mode { NEW, OLD_COMPANION, MOUSE }

    static final class World {
        // Rider (LocalPlayer) rotation, degrees.
        float yaw;
        float pitch;
        // Dragon orientation, degrees. Positive pitch = nose down (Minecraft convention).
        float dragonYaw;
        float dragonPitch;
        // Flight look queued by FAUNA's changeFlightLook (same units FAUNA receives).
        double queuedPitch;
        double queuedYaw;
        /** Everything ever passed to changeFlightLook, pitch part. */
        double totalPitchInput;
        double totalYawInput;
        boolean mouseGrabbed = true;
        float stallPerTick;

        // Old companion state (LookBridge).
        boolean oldHaveBaseline;
        float oldLastYaw;
        float oldLastPitch;

        final LookRouter router = new LookRouter();
        final World self = this;
        final LookRouter.Host host = new LookRouter.Host() {
            public boolean enabled() { return true; }
            public boolean routes() { return true; }
            public boolean airborne() { return true; }
            public double airborneStrength() { return 1.0D; }
            public boolean invertAirbornePitch() { return false; }
            public void turn(double dx, double dy) { self.turn(dx, dy); }
            public void direct(double dx, double dy, double dt) { self.changeFlightLook(dy, dx); }
        };

        /** Entity.turn. */
        void turn(double dx, double dy) {
            pitch = Math.max(-90F, Math.min(90F, pitch + (float) (dy * 0.15D)));
            yaw = yaw + (float) (dx * 0.15D);
        }

        void changeFlightLook(double pitchInput, double yawInput) {
            queuedPitch += pitchInput;
            queuedYaw += yawInput;
            totalPitchInput += pitchInput;
            totalYawInput += yawInput;
        }

        void frame(Mode mode, double stickDx, double stickDy, double mouseDx, double mouseDy) {
            // 1. Controlify look.
            if (stickDx != 0 || stickDy != 0) {
                if (mode == Mode.NEW) {
                    if (!router.offer(host, stickDx, stickDy)) {
                        turn(stickDx, stickDy);
                    }
                } else {
                    turn(stickDx, stickDy);
                }
            }
            // 2. handleAccumulatedMovement -> turnPlayer (only while the mouse is grabbed).
            if (mouseGrabbed) {
                if (mode == Mode.OLD_COMPANION) {
                    oldLookBridgeHead();
                }
                float preYaw = yaw;          // FAUNA HEAD
                float prePitch = pitch;
                if (mode == Mode.NEW) {
                    router.insideTurn(host); // our INVOKE inject, before vanilla's turn
                }
                turn(mouseDx, mouseDy);      // vanilla player.turn(mouse)
                float dPitch = pitch - prePitch;          // FAUNA RETURN
                float dYaw = wrap(yaw - preYaw);
                yaw = preYaw;
                pitch = prePitch;
                if (dPitch != 0 || dYaw != 0) {
                    changeFlightLook(dPitch / 0.15D, dYaw / 0.15D);
                }
            }
            // 3. TAIL fallback.
            if (mode == Mode.NEW) {
                router.afterMovement(host, System.nanoTime());
            }
        }

        /** The old LookBridge.apply(): any rotation change since last frame counted as stick. */
        void oldLookBridgeHead() {
            if (oldHaveBaseline) {
                float yawStep = wrap(yaw - oldLastYaw);
                float pitchStep = pitch - oldLastPitch;
                boolean moving = Math.abs(yawStep) > 1.0E-3F || Math.abs(pitchStep) > 1.0E-3F;
                boolean sane = Math.abs(yawStep) <= 15 && Math.abs(pitchStep) <= 15;
                if (moving && sane) {
                    changeFlightLook(pitchStep / 0.15D, yawStep / 0.15D);
                }
            }
            oldLastYaw = yaw;
            oldLastPitch = pitch;
            oldHaveBaseline = true;
        }

        /** FAUNA client tick: apply look, physics, then sync the camera to the dragon. */
        void tick() {
            dragonPitch += (float) (queuedPitch * 0.15D);
            dragonYaw += (float) (queuedYaw * 0.15D);
            queuedPitch = 0;
            queuedYaw = 0;
            dragonPitch += stallPerTick;
            dragonPitch = Math.max(-90F, Math.min(90F, dragonPitch));
            pitch = dragonPitch; // syncEntityFromOrientation
            yaw = dragonYaw;
        }

        void run(Mode mode, int frames, double stickDx, double stickDy) {
            for (int i = 0; i < frames; i++) {
                frame(mode, stickDx, stickDy, 0, 0);
                if (i % 3 == 2) {
                    tick();
                }
            }
        }
    }

    private static float wrap(float degrees) {
        float d = degrees % 360.0F;
        if (d >= 180.0F) d -= 360.0F;
        if (d < -180.0F) d += 360.0F;
        return d;
    }

    /** The reported bug: dragon constantly diving. Reproduce it with the old companion. */
    public static void testOldCompanionTurnsASmallSagIntoANosedive() {
        World w = new World();
        w.stallPerTick = 0.2F; // a slow dragon sags 0.2 degrees per tick (4 deg/s)
        w.run(Mode.OLD_COMPANION, 60 * 2, 0, 0); // 2 s, stick untouched
        // Without feedback the sag alone is 40 ticks * 0.2 = 8 degrees.
        check(w.dragonPitch >= 89.0F, "old companion should reproduce the vertical dive, pitch was " + w.dragonPitch);
        check(w.totalPitchInput > 500, "old companion invented 'stick' input from FAUNA's camera sync: "
                + w.totalPitchInput);

        World fixed = new World();
        fixed.stallPerTick = 0.2F;
        fixed.run(Mode.NEW, 60 * 2, 0, 0);
        eq(8.0D, fixed.dragonPitch, 1e-3, "same 2 s with the new routing: just the 8 degree sag");
    }

    public static void testNewRoutingNeverInventsStickInput() {
        World w = new World();
        w.stallPerTick = 0.2F;
        w.run(Mode.NEW, 60 * 10, 0, 0);
        eq(0.0D, w.totalPitchInput, 0, "no stick = no steering");
        eq(0.0D, w.totalYawInput, 0, "no stick = no yaw");
        eq(40.0D, w.dragonPitch, 1e-3, "only the dragon's own sag remains (pullable with the stick)");
    }

    public static void testStickReachesFlightExactlyLikeTheMouse() {
        World pad = new World();
        World mouse = new World();
        for (int i = 0; i < 120; i++) {
            pad.frame(Mode.NEW, 6.0, -4.0, 0, 0);
            mouse.frame(Mode.MOUSE, 0, 0, 6.0, -4.0);
            if (i % 3 == 2) {
                pad.tick();
                mouse.tick();
            }
        }
        eq(mouse.totalPitchInput, pad.totalPitchInput, 1e-6, "pitch input identical to mouse");
        eq(mouse.totalYawInput, pad.totalYawInput, 1e-6, "yaw input identical to mouse");
        check(pad.dragonPitch < -10, "stick up pulls the nose UP (not inverted), pitch " + pad.dragonPitch);
        check(pad.dragonYaw > 10, "stick right turns right, yaw " + pad.dragonYaw);
        eq(120 * -4.0, pad.totalPitchInput, 1e-3, "every frame of stick arrives once");
    }

    public static void testHoldingStickUpRecoversFromTheSag() {
        World w = new World();
        w.stallPerTick = 0.2F;
        w.run(Mode.NEW, 60 * 3, 0, 0);
        float sagged = w.dragonPitch;
        w.run(Mode.NEW, 60 * 2, 0, -3.0); // pull up for 2 s
        check(w.dragonPitch < sagged - 20, "pulling up must lift the nose: " + sagged + " -> " + w.dragonPitch);
    }

    public static void testCameraIsNotFoughtWhileRiding() {
        // After every FAUNA tick the rider's rotation equals the dragon's: nothing of ours
        // writes the rotation outside FAUNA's own window.
        World w = new World();
        for (int i = 0; i < 90; i++) {
            w.frame(Mode.NEW, 2.0, 1.0, 0, 0);
            if (i % 3 == 2) {
                w.tick();
                eq(w.dragonPitch, w.pitch, 0, "camera pitch follows the dragon");
                eq(w.dragonYaw, w.yaw, 0, "camera yaw follows the dragon");
            }
        }
    }

    public static void testFallbackSteersWhenMouseIsNotGrabbed() {
        World w = new World();
        w.mouseGrabbed = false; // turnPlayer never runs
        w.run(Mode.NEW, 60, 0, -2.0);
        eq(60 * -2.0, w.totalPitchInput, 1e-6, "fallback delivers every frame once");
        check(w.dragonPitch < 0, "and the nose comes up");
    }
}
