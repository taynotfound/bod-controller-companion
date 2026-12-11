package net.tay.bodcontroller.logic;

/**
 * Which vanilla movement keys FAUNA should see as held, given the player's live input.
 *
 * FAUNA reads ride movement from the rider's {@code zza/xxa} (Controlify drives those already),
 * but two things still read raw {@code KeyMapping.isDown()}:
 * <ul>
 *   <li>the taming / grab struggle QTE ({@code RideClientEvents.struggle}: up, down, left, right)</li>
 *   <li>flight boost ({@code RideClientEvents.heldKeys}: jump)</li>
 * </ul>
 * Controlify never presses those mappings, so the mod mirrors the input onto them for one tick.
 *
 * Vanilla sign conventions: {@code forwardImpulse > 0} is forward, {@code leftImpulse > 0} is LEFT.
 */
public final class MoveMirror {
    public static final int UP = 0;
    public static final int DOWN = 1;
    public static final int LEFT = 2;
    public static final int RIGHT = 3;
    public static final int JUMP = 4;
    public static final int COUNT = 5;

    /** Stick travel needed before a direction counts as a pressed arrow key. */
    public static final float THRESHOLD = 0.5F;

    private MoveMirror() {
    }

    public static boolean[] keys(boolean up, boolean down, boolean left, boolean right,
                                 float forwardImpulse, float leftImpulse, boolean jumping) {
        boolean[] out = new boolean[COUNT];
        out[UP] = up || forwardImpulse > THRESHOLD;
        out[DOWN] = down || forwardImpulse < -THRESHOLD;
        out[LEFT] = left || leftImpulse > THRESHOLD;
        out[RIGHT] = right || leftImpulse < -THRESHOLD;
        out[JUMP] = jumping;
        return out;
    }
}
