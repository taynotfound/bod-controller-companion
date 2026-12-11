package net.tay.bodcontroller.logic;

/**
 * Routes controller look into FAUNA Engine the same way the mouse reaches it.
 *
 * <h2>Why</h2>
 * FAUNA steers flight (and climbing, and the free-look camera) from a mixin on
 * {@code MouseHandler.turnPlayer}: at HEAD it remembers the rider's rotation, at RETURN it turns
 * whatever rotation changed in between into dragon steering and puts the rotation back.
 * Controlify turns the player with {@code LocalPlayer.turn} in its own hook that runs just before
 * {@code handleAccumulatedMovement}, i.e. outside that window, so FAUNA never sees the stick.
 *
 * <h2>How</h2>
 * <ol>
 *   <li>{@link #offer}: Controlify is about to call {@code player.turn(dx, dy)}. While riding a
 *       FAUNA creature we keep the values instead of turning.</li>
 *   <li>{@link #insideTurn}: inside {@code turnPlayer}, right before vanilla's own
 *       {@code player.turn}, we replay them. That is after FAUNA's HEAD snapshot and before its
 *       RETURN, so FAUNA handles the stick with exactly the code, units and limits it uses for the
 *       mouse - flight, climbing, free camera and hand-hold lock all included.</li>
 *   <li>{@link #afterMovement}: if {@code turnPlayer} did not run this frame (mouse not grabbed,
 *       window unfocused, or the hook failed to apply), nothing is lost: the host dispatches the
 *       values straight to FAUNA's steering API.</li>
 * </ol>
 *
 * It never reads the rider's rotation to guess what the stick did. The previous companion did,
 * and FAUNA's own per-tick camera sync (player rotation follows the dragon) was fed back as stick
 * input: the dragon dipped, the camera followed, that was read as "pitch down", and the dragon
 * dived further. Here only values Controlify actually produced can ever steer.
 */
public final class LookRouter {
    /** FAUNA's {@code MouseHandlerMixin} frame-time rules: outside (0, 0.05] seconds it uses 0.01. */
    public static final double MAX_DT = 0.05D;
    public static final double FALLBACK_DT = 0.01D;

    /** What the router needs from the game. Implemented by the mod against Minecraft + FAUNA. */
    public interface Host {
        /** Feature switch from the config. */
        boolean enabled();

        /** True while FAUNA's turnPlayer hook owns the rider's look (riding a FAUNA body, hand-hold). */
        boolean routes();

        /** True while flying or climbing, where pitch steers the dragon instead of the camera. */
        boolean airborne();

        /** Multiplier for look while airborne (1 = same as the controller on foot). */
        double airborneStrength();

        /** Invert controller pitch while airborne (flight-sim style). */
        boolean invertAirbornePitch();

        /** {@code LocalPlayer.turn(dx, dy)}. */
        void turn(double dx, double dy);

        /** Hand the look straight to FAUNA (used only when turnPlayer did not run this frame). */
        void direct(double dx, double dy, double dt);
    }

    private double pendingX;
    private double pendingY;
    private boolean pending;
    private long lastAfterNanos;

    /**
     * Controlify wants to turn the player by (dx, dy) in {@code LocalPlayer.turn} units.
     *
     * @return true when the router took the look (the caller must NOT turn the player),
     *         false when the caller should turn the player as usual
     */
    public boolean offer(Host host, double dx, double dy) {
        if (!host.enabled() || !host.routes()) {
            // Not riding (anymore): forget anything stale and let Controlify behave normally.
            clear();
            return false;
        }
        if (!Double.isFinite(dx) || !Double.isFinite(dy)) {
            return true; // swallow garbage rather than spin the dragon
        }
        if (host.airborne()) {
            double strength = host.airborneStrength();
            dx *= strength;
            dy *= host.invertAirbornePitch() ? -strength : strength;
        }
        pendingX += dx;
        pendingY += dy;
        pending = true;
        return true;
    }

    /** Inside {@code MouseHandler.turnPlayer}, before vanilla's {@code player.turn}. */
    public void insideTurn(Host host) {
        if (!pending) {
            return;
        }
        double x = pendingX;
        double y = pendingY;
        clear();
        host.turn(x, y);
    }

    /** At the end of {@code MouseHandler.handleAccumulatedMovement}, every frame. */
    public void afterMovement(Host host, long nowNanos) {
        double dt = frameDt(lastAfterNanos, nowNanos);
        lastAfterNanos = nowNanos;
        if (!pending) {
            return;
        }
        double x = pendingX;
        double y = pendingY;
        clear();
        if (host.routes()) {
            host.direct(x, y, dt);
        } else {
            host.turn(x, y);
        }
    }

    public boolean hasPending() {
        return pending;
    }

    public void clear() {
        pendingX = 0.0D;
        pendingY = 0.0D;
        pending = false;
    }

    /** Same clamp FAUNA applies to its own mouse frame time. */
    public static double frameDt(long previousNanos, long nowNanos) {
        if (previousNanos == 0L) {
            return FALLBACK_DT;
        }
        double dt = (nowNanos - previousNanos) / 1.0E9D;
        return dt > MAX_DT || dt <= 0.0D ? FALLBACK_DT : dt;
    }
}
