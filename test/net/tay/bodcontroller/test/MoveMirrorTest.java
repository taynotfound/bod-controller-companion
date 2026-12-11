package net.tay.bodcontroller.test;

import net.tay.bodcontroller.logic.MoveMirror;

import static net.tay.bodcontroller.test.T.check;

public final class MoveMirrorTest {
    private MoveMirrorTest() {
    }

    public static void testStickLeftIsLeftNotRight() {
        // Vanilla: leftImpulse > 0 means LEFT.
        boolean[] k = MoveMirror.keys(false, false, false, false, 0F, 1F, false);
        check(k[MoveMirror.LEFT] && !k[MoveMirror.RIGHT], "stick left must press LEFT");
        k = MoveMirror.keys(false, false, false, false, 0F, -1F, false);
        check(k[MoveMirror.RIGHT] && !k[MoveMirror.LEFT], "stick right must press RIGHT");
    }

    public static void testStickForwardIsUp() {
        boolean[] k = MoveMirror.keys(false, false, false, false, 1F, 0F, false);
        check(k[MoveMirror.UP] && !k[MoveMirror.DOWN], "stick forward = UP");
        k = MoveMirror.keys(false, false, false, false, -1F, 0F, false);
        check(k[MoveMirror.DOWN] && !k[MoveMirror.UP], "stick back = DOWN");
    }

    public static void testRestingStickPressesNothing() {
        boolean[] k = MoveMirror.keys(false, false, false, false, 0.3F, -0.3F, false);
        for (boolean b : k) {
            check(!b, "small drift must not press keys");
        }
    }

    public static void testJumpMirrorsBoost() {
        check(MoveMirror.keys(false, false, false, false, 0F, 0F, true)[MoveMirror.JUMP], "jump -> boost key");
        check(!MoveMirror.keys(false, false, false, false, 0F, 0F, false)[MoveMirror.JUMP], "no jump");
    }

    public static void testKeyboardFlagsStillWork() {
        boolean[] k = MoveMirror.keys(true, false, true, false, 0F, 0F, false);
        check(k[MoveMirror.UP] && k[MoveMirror.LEFT], "keyboard input passes through");
    }
}
