package net.tay.bodcontroller.test;

import net.tay.bodcontroller.logic.LookRouter;

import java.util.ArrayList;
import java.util.List;

import static net.tay.bodcontroller.test.T.check;
import static net.tay.bodcontroller.test.T.eq;

/** Unit tests for {@link LookRouter}: no Minecraft needed. */
public final class LookRouterTest {
    private LookRouterTest() {
    }

    /** Records what the router asked the game to do. */
    static final class FakeHost implements LookRouter.Host {
        boolean enabled = true;
        boolean routes = true;
        boolean airborne = true;
        double strength = 1.0D;
        boolean invert = false;
        final List<double[]> turns = new ArrayList<>();
        final List<double[]> directs = new ArrayList<>();

        public boolean enabled() { return enabled; }
        public boolean routes() { return routes; }
        public boolean airborne() { return airborne; }
        public double airborneStrength() { return strength; }
        public boolean invertAirbornePitch() { return invert; }
        public void turn(double dx, double dy) { turns.add(new double[]{dx, dy}); }
        public void direct(double dx, double dy, double dt) { directs.add(new double[]{dx, dy, dt}); }
    }

    public static void testOnFootControlifyTurnsNormally() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        h.routes = false;
        check(!r.offer(h, 5, 3), "not riding: Controlify must turn the player itself");
        check(!r.hasPending(), "nothing stashed on foot");
        r.insideTurn(h);
        r.afterMovement(h, 1_000_000L);
        check(h.turns.isEmpty() && h.directs.isEmpty(), "router must not turn anything on foot");
    }

    public static void testDisabledInConfig() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        h.enabled = false;
        check(!r.offer(h, 5, 3), "disabled: plain Controlify look");
        check(!r.hasPending(), "nothing stashed when disabled");
    }

    public static void testRidingReplaysInsideTurnPlayerExactlyOnce() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        check(r.offer(h, 4, -2), "riding: router takes the look");
        r.insideTurn(h);
        r.afterMovement(h, 1_000_000L);
        eq(1, h.turns.size(), "one replay inside turnPlayer");
        eq(4, h.turns.get(0)[0], 0, "dx unchanged");
        eq(-2, h.turns.get(0)[1], 0, "dy unchanged");
        check(h.directs.isEmpty(), "no fallback when turnPlayer ran");
    }

    public static void testFallbackWhenTurnPlayerDidNotRun() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        r.afterMovement(h, 1_000_000_000L);
        r.offer(h, 3, 1);
        r.afterMovement(h, 1_016_000_000L); // 16 ms later, turnPlayer never ran
        eq(1, h.directs.size(), "look handed straight to FAUNA");
        eq(3, h.directs.get(0)[0], 0, "dx");
        eq(1, h.directs.get(0)[1], 0, "dy");
        eq(0.016, h.directs.get(0)[2], 1e-9, "dt is the real frame time");
        check(h.turns.isEmpty(), "never also turned the player");
    }

    public static void testDismountWhilePendingTurnsPlayerInstead() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        r.offer(h, 3, 1);
        h.routes = false; // got off between Controlify and the mouse handler
        r.afterMovement(h, 5L);
        eq(1, h.turns.size(), "look not lost after dismount");
        check(h.directs.isEmpty(), "not sent to a dragon we no longer ride");
    }

    public static void testSeveralOffersAccumulate() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        r.offer(h, 1, 1);
        r.offer(h, 2, -3);
        r.insideTurn(h);
        eq(1, h.turns.size(), "one combined replay");
        eq(3, h.turns.get(0)[0], 1e-12, "dx summed");
        eq(-2, h.turns.get(0)[1], 1e-12, "dy summed");
    }

    public static void testStrengthAndInvertOnlyWhileAirborne() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        h.strength = 2.0D;
        h.invert = true;
        h.airborne = false; // riding on the ground / free camera
        r.offer(h, 1, 1);
        r.insideTurn(h);
        eq(1, h.turns.get(0)[0], 0, "ground: no scaling");
        eq(1, h.turns.get(0)[1], 0, "ground: no invert");
        h.airborne = true;
        r.offer(h, 1, 1);
        r.insideTurn(h);
        eq(2, h.turns.get(1)[0], 0, "air: yaw scaled");
        eq(-2, h.turns.get(1)[1], 0, "air: pitch scaled and inverted");
    }

    public static void testDefaultPitchIsNotInverted() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        r.offer(h, 0, -10); // stick up = look up = negative dy in vanilla
        r.insideTurn(h);
        check(h.turns.get(0)[1] < 0, "stick up stays 'look up' (nose up) by default");
    }

    public static void testGarbageIsSwallowed() {
        LookRouter r = new LookRouter();
        FakeHost h = new FakeHost();
        check(r.offer(h, Double.NaN, 1), "NaN taken");
        check(r.offer(h, 1, Double.POSITIVE_INFINITY), "Inf taken");
        check(!r.hasPending(), "but never applied");
    }

    public static void testFrameDtMatchesFauna() {
        eq(LookRouter.FALLBACK_DT, LookRouter.frameDt(0L, 123L), 0, "first frame");
        eq(0.02, LookRouter.frameDt(1_000_000_000L, 1_020_000_000L), 1e-12, "normal frame");
        eq(LookRouter.FALLBACK_DT, LookRouter.frameDt(0x10L, 0x10L + 200_000_000L), 0, "long hitch -> 0.01 like FAUNA");
        eq(LookRouter.FALLBACK_DT, LookRouter.frameDt(500L, 400L), 0, "clock went backwards");
    }
}
