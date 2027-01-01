package dev.peanuts.app;

public final class TouchLookJvmTest {
    private static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void near(float a, float b, float eps, String msg) {
        if (Math.abs(a - b) > eps) throw new AssertionError(msg + ": got " + a + ", expected " + b);
    }

    public static void main(String[] args) {
        float refPx = 60f;
        float dt60 = TouchLook.FRAME_MS;
        float moveRad = 120f;

        // 1. Sensitivity scale 1..10 (default 5 -> 1.0x)
        near(TouchLook.sensitivityScale(1), 0.2f, 1e-5f, "sens 1");
        near(TouchLook.sensitivityScale(5), 1.0f, 1e-5f, "sens 5");
        near(TouchLook.sensitivityScale(10), 2.0f, 1e-5f, "sens 10");
        near(TouchLook.sensitivityScale(0), 0.2f, 1e-5f, "sens clamped low");
        near(TouchLook.sensitivityScale(99), 2.0f, 1e-5f, "sens clamped high");

        // 2. Left-half relative drag movement: dead zone, rescaling, directions, clamping
        float[] mDead = TouchLook.mapMove(10f, 0f, moveRad);
        check(mDead[0] == 0f && mDead[1] == 0f, "inside move deadzone -> 0");
        float[] mFwd = TouchLook.mapMove(0f, -moveRad, moveRad);
        near(mFwd[0], 0f, 1e-4f, "drag up -> x=0");
        near(mFwd[1], 1f, 1e-4f, "drag up -> forward (+1)");
        float[] mBack = TouchLook.mapMove(0f, moveRad, moveRad);
        near(mBack[1], -1f, 1e-4f, "drag down -> back (-1)");
        float[] mDiag = TouchLook.mapMove(moveRad * 3f, -moveRad * 3f, moveRad);
        near((float) Math.hypot(mDiag[0], mDiag[1]), 1f, 1e-4f, "move diagonal clamped to unit circle");

        // 3. Right-half look delta mapping: zero, full, clamp, response curve, invert Y, 120 Hz, sensitivity
        float[] z = TouchLook.mapLookDelta(0f, 0f, dt60, refPx, 5, false);
        check(z[0] == 0f && z[1] == 0f, "zero delta -> 0");
        float[] right = TouchLook.mapLookDelta(refPx, 0f, dt60, refPx, 5, false);
        near(right[0], 1f, 1e-4f, "full right at sens 5");
        float[] over = TouchLook.mapLookDelta(refPx * 5f, -refPx * 5f, dt60, refPx, 10, false);
        near((float) Math.hypot(over[0], over[1]), 1f, 1e-4f, "look diagonal clamped to unit circle");
        float[] half = TouchLook.mapLookDelta(refPx * 0.5f, 0f, dt60, refPx, 5, false);
        near(half[0], (float) Math.pow(0.5, TouchLook.CURVE_GAMMA), 1e-4f, "response curve at 0.5");
        float[] upNorm = TouchLook.mapLookDelta(0f, -30f, dt60, refPx, 5, false);
        float[] upInv = TouchLook.mapLookDelta(0f, -30f, dt60, refPx, 5, true);
        check(upNorm[1] > 0f && upInv[1] < 0f, "invertY flips sign");
        near(upNorm[1], -upInv[1], 1e-5f, "invertY preserves magnitude");
        float[] hz120 = TouchLook.mapLookDelta(refPx * 0.25f, 0f, dt60 * 0.5f, refPx, 5, false);
        near(hz120[0], half[0], 1e-4f, "120 Hz matches 60 Hz");
        float[] sens10 = TouchLook.mapLookDelta(refPx * 0.25f, 0f, dt60, refPx, 10, false);
        near(sens10[0], half[0], 1e-4f, "sens 10 (2x) on 0.25x matches sens 5 (1x) on 0.5x");

        // 4. Multi-touch state machine: move pointer + look pointer simultaneously, independent pointer IDs, decay to exact 0
        TouchLook fps = new TouchLook();
        check(fps.moveDown(1, 200f, 500f), "move claims pointer 1");
        check(!fps.moveDown(2, 250f, 500f), "second move pointer rejected");
        check(!fps.lookDown(1, 800f, 500f), "move pointer cannot also claim look");
        check(fps.lookDown(3, 800f, 500f), "look claims pointer 3 while move active");
        check(!fps.lookDown(4, 850f, 500f), "second look pointer rejected");
        check(fps.moveDrag(1, 200f, 380f, moveRad), "move drags forward");
        near(fps.ly, 1f, 1e-4f, "left stick forward");
        check(fps.lookDrag(3, 860f, 500f), "look drags right");
        check(fps.stepLook(dt60, refPx, 5, false), "look step active");
        near(fps.rx, 1f, 1e-4f, "right stick deflected");
        near(fps.ly, 1f, 1e-4f, "left stick unaffected by look step");

        // Hold decay to exact 0 (no drift)
        float prev = fps.rx;
        for (int i = 0; i < 15; i++) {
            fps.stepLook(dt60, refPx, 5, false);
            check(fps.rx <= prev, "monotonic hold decay");
            prev = fps.rx;
        }
        check(fps.rx == 0f && fps.ry == 0f, "look decays to exact 0 while held");

        // Lift look -> fast decay to exact 0 and stops; lift move -> immediate exact 0
        check(fps.lookDrag(3, 920f, 470f), "look drag before lift");
        fps.stepLook(dt60, refPx, 5, false);
        check(fps.rx > 0.5f, "deflected before lift");
        check(fps.lookUp(3), "look pointer 3 lifts");
        boolean still = true;
        for (int i = 0; i < 10 && still; i++) still = fps.stepLook(dt60, refPx, 5, false);
        check(!still && fps.rx == 0f && fps.ry == 0f && !fps.lookActive(), "look stops cleanly at 0");
        check(fps.moveUp(1) && fps.lx == 0f && fps.ly == 0f, "move releases cleanly to 0");

        // 5. Zone gating: buttons & D-pad win; hidden sticks do NOT block move/look zones
        int[] kind = {0, StickFloat.STICK, StickFloat.STICK, StickFloat.DPAD};
        float[] cx = {900f, 200f, 750f, 150f};
        float[] cy = {300f, 600f, 800f, 800f};
        float[] r = {50f, 80f, 80f, 60f};
        check(TouchLook.inMoveZone(4, kind, cx, cy, r, 200f, 600f, 1000f, false), "left half over hidden left stick -> move zone");
        check(TouchLook.inLookZone(4, kind, cx, cy, r, 750f, 800f, 1000f, false), "right half over hidden right stick -> look zone");
        check(!TouchLook.inMoveZone(4, kind, cx, cy, r, 150f, 800f, 1000f, false), "D-pad touch excluded from move zone");
        check(!TouchLook.inLookZone(4, kind, cx, cy, r, 900f, 300f, 1000f, false), "button touch excluded from look zone");
        check(!TouchLook.inMoveZone(4, kind, cx, cy, r, 650f, 400f, 1000f, false), "right half not move zone");
        check(!TouchLook.inLookZone(4, kind, cx, cy, r, 350f, 400f, 1000f, false), "left half not look zone");
        check(!TouchLook.inLookZone(4, kind, cx, cy, r, 650f, 400f, 1000f, true), "portrait onPicture excluded");

        System.out.println("ok");
    }
}
