package net.tay.bodcontroller;

/**
 * Turns Controlify's continuous analogue scroll into discrete mouse-wheel notches.
 *
 * The virtual mouse dispatches a scroll event every rendered frame with a fractional value
 * ({@code stick * framesElapsedInTicks}, so ~0.33 at 60 fps and ~0.08 at 240 fps while the stick
 * is held). Book of Dragons treats every event as one wheel notch -
 * {@code DragonRelationsSpread} moves the list by {@code 3 * signum(delta)} - so a held stick
 * produced ~60 notches per second and threw the list straight to the end, and Controlify's 0.01
 * threshold meant a resting stick slowly scrolled on its own.
 *
 * This filter keeps the physical mouse wheel untouched and replaces the analogue stream with whole
 * notches spaced by {@link BodConfig#notchIntervalMs}. The dead zone is measured in units per
 * second, not per event, so it behaves the same at 30 fps and at 240 fps. Both are editable in the
 * in-game screen.
 */
public final class ScrollSmoother {
    /** A wheel notch. Physical wheel events arrive as whole notches and pass through. */
    private static final double WHEEL = 0.99D;
    /** Stop holding on to input once the stick has been idle this long. */
    private static final long IDLE_MS = 250L;

    private double pending;
    private long lastEvent;
    private long lastStep;

    /**
     * @param delta the scroll delta of one event
     * @return the delta to apply, or 0 when this event should be swallowed
     */
    public double accept(double delta) {
        BodConfig config = BodConfig.get();
        if (!config.smoothScroll) {
            return delta;
        }

        long now = System.currentTimeMillis();
        boolean idle = lastEvent == 0L || now - lastEvent > IDLE_MS;
        double elapsed = idle ? 0.0D : Math.min(0.2D, Math.max(0.001D, (now - lastEvent) / 1000.0D));
        if (idle) {
            pending = 0.0D;
        }
        lastEvent = now;

        // A real mouse wheel sends whole notches; never get in its way.
        if (Math.abs(delta) >= WHEEL) {
            pending = 0.0D;
            return delta;
        }
        if (delta == 0.0D) {
            return 0.0D;
        }
        // The same stick tilt arrives as smaller numbers at higher frame rates, so judge the
        // dead zone by how fast the stick is asking us to scroll, not by the raw value.
        if (elapsed > 0.0D && Math.abs(delta) / elapsed < config.deadZonePerSecond()) {
            return 0.0D;
        }

        if ((delta > 0.0D) != (pending > 0.0D)) {
            pending = 0.0D;
        }
        double cap = config.maxBacklog();
        pending = Math.max(-cap, Math.min(cap, pending + delta));

        if (Math.abs(pending) < 1.0D || now - lastStep < config.notchIntervalMs) {
            return 0.0D;
        }

        double notch = pending > 0.0D ? 1.0D : -1.0D;
        pending -= notch;
        lastStep = now;
        return notch;
    }
}
