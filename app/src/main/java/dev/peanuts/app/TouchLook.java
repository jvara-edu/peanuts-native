package dev.peanuts.app;

/**
 * FPS touch mode (TouchControls): when enabled, hides both on-screen joysticks and turns
 * open space (outside buttons/D-pad) into two multi-touch zones:
 * - Left half: floating/relative drag movement (finger-down point = center) mapped to left stick
 *   (analog with dead zone and comfortable full-deflection radius; up=forward, down=back, left/right=strafe).
 * - Right half: FPS-style touch look (per-frame drag deltas -> right stick with response curve,
 *   sensitivity 1..10, optional invert-Y, and exponential decay to exact zero when stopped/lifted).
 * Plain Java, no Android: packer/tests/test_android_touchlook.py runs TouchLookJvmTest on it.
 */
final class TouchLook {
    // ---- Right-half touch look ----
    /** Reference movement in a 60 Hz frame for full right-stick deflection at sensitivity 5 (1.0x), as fraction of screen height. */
    static final float FULL_PX_FRAC = 0.055f;
    static final float FRAME_MS = 1000f / 60f;
    static final float MIN_DT_MS = 4f;
    static final float MAX_DT_MS = 50f;
    /** Gentle response curve (> 1: finer slow aim, full turn on fast swipes). */
    static final float CURVE_GAMMA = 1.25f;
    /** Exponential decay time constants (ms) while finger pauses vs after lifting. */
    static final float HOLD_DECAY_MS = 28f;
    static final float LIFT_DECAY_MS = 14f;
    /** Snap to exact zero below this magnitude (no drift). */
    static final float DECAY_EPS = 0.01f;
    /** Sensitivity slider bounds (integer 1..10, default 5 -> 1.0x). */
    static final int SENS_MIN = 1;
    static final int SENS_MAX = 10;
    static final int SENS_DEFAULT = 5;

    // ---- Left-half relative movement ----
    /** Full left-stick deflection radius as a fraction of screen height (~118 px on 1080p landscape). */
    static final float MOVE_RADIUS_FRAC = 0.11f;
    /** Radial dead zone fraction (0..1) inside the movement radius; outside is rescaled smoothly to 0..1. */
    static final float MOVE_DEAD = 0.12f;

    // Left-half move pointer state
    int movePointerId = -1;
    float moveOriginX, moveOriginY;
    float lx, ly;
    boolean moveHostDown;

    // Right-half look pointer state
    int lookPointerId = -1;
    float lookLastX, lookLastY;
    float accDx, accDy;
    float rx, ry;
    boolean lookHostDown;

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : v > hi ? hi : v; }

    /** Convert integer sensitivity setting (1..10, default 5) to multiplier (0.2x..2.0x, 5 -> 1.0x). */
    static float sensitivityScale(int level) {
        int clamped = level < SENS_MIN ? SENS_MIN : Math.min(level, SENS_MAX);
        return clamped / 5f;
    }

    /** Whether (x, y) hits any non-stick control (button or D-pad). Sticks are ignored because FPS touch mode hides them. */
    static boolean hitsButtonOrDpad(int n, int[] kind, float[] cx, float[] cy, float[] r, float x, float y) {
        for (int i = 0; i < n; i++) {
            if (kind[i] == StickFloat.STICK) continue;
            float d = (float) Math.hypot(x - cx[i], y - cy[i]) / r[i];
            float grab = kind[i] == StickFloat.DPAD ? 1.3f : StickFloat.BUTTON_GRAB;
            if (d <= grab) return true;
        }
        return false;
    }

    /** Left-half movement zone: open space (not a button/D-pad, not portrait picture) with x < viewW / 2. */
    static boolean inMoveZone(int n, int[] kind, float[] cx, float[] cy, float[] r, float x, float y, float viewW, boolean onPicture) {
        if (onPicture || viewW <= 0f || x >= viewW * 0.5f) return false;
        return !hitsButtonOrDpad(n, kind, cx, cy, r, x, y);
    }

    /** Right-half touch-look zone: open space (not a button/D-pad, not portrait picture) with x >= viewW / 2. */
    static boolean inLookZone(int n, int[] kind, float[] cx, float[] cy, float[] r, float x, float y, float viewW, boolean onPicture) {
        if (onPicture || viewW <= 0f || x < viewW * 0.5f) return false;
        return !hitsButtonOrDpad(n, kind, cx, cy, r, x, y);
    }

    /** Map relative drag offset (dx, dy) from finger-down center to left stick (+x right, +y up/forward) in [-1, 1]. */
    static float[] mapMove(float dx, float dy, float radiusPx) {
        float rad = Math.max(1f, radiusPx);
        float nx = dx / rad;
        float ny = -dy / rad;   // Android +y is down; Switch +y is forward/up
        float mag = (float) Math.hypot(nx, ny);
        if (mag <= MOVE_DEAD) return new float[] {0f, 0f};
        float rescaled = Math.min(1f, (mag - MOVE_DEAD) / (1f - MOVE_DEAD));
        float s = rescaled / mag;
        return new float[] {clamp(nx * s, -1f, 1f), clamp(ny * s, -1f, 1f)};
    }

    /** Pure per-frame delta-to-right-stick mapping: Android (+x right, +y down) -> Switch (+x right, +y up) in [-1, 1]. */
    static float[] mapLookDelta(float dx, float dy, float dtMs, float refPx, int sensLevel, boolean invertY) {
        if (dx == 0f && dy == 0f) return new float[] {0f, 0f};
        float dt = clamp(dtMs, MIN_DT_MS, MAX_DT_MS);
        float norm = Math.max(1f, refPx);
        float sens = sensitivityScale(sensLevel);
        float scale60 = FRAME_MS / dt;
        float vx = (dx * scale60 / norm) * sens;
        float vy = (-dy * scale60 / norm) * sens;
        if (invertY) vy = -vy;
        float mag = (float) Math.hypot(vx, vy);
        if (!(mag > 0f)) return new float[] {0f, 0f};
        float clamped = Math.min(1f, mag);
        float curved = (float) Math.pow(clamped, CURVE_GAMMA);
        float s = curved / mag;
        return new float[] {clamp(vx * s, -1f, 1f), clamp(vy * s, -1f, 1f)};
    }

    // ---- Move pointer lifecycle ----
    boolean isMovePointer(int id) { return movePointerId >= 0 && movePointerId == id; }

    boolean moveDown(int id, float x, float y) {
        if (movePointerId >= 0 || id == lookPointerId) return false;
        movePointerId = id;
        moveOriginX = x;
        moveOriginY = y;
        lx = 0f;
        ly = 0f;
        return true;
    }

    boolean moveDrag(int id, float x, float y, float radiusPx) {
        if (movePointerId < 0 || id != movePointerId) return false;
        float[] v = mapMove(x - moveOriginX, y - moveOriginY, radiusPx);
        lx = v[0];
        ly = v[1];
        return true;
    }

    boolean moveUp(int id) {
        if (movePointerId < 0 || id != movePointerId) return false;
        movePointerId = -1;
        lx = 0f;
        ly = 0f;
        return true;
    }

    // ---- Look pointer lifecycle ----
    boolean lookActive() { return lookPointerId >= 0 || lookHostDown || rx != 0f || ry != 0f; }

    boolean isLookPointer(int id) { return lookPointerId >= 0 && lookPointerId == id; }

    boolean lookDown(int id, float x, float y) {
        if (lookPointerId >= 0 || id == movePointerId) return false;
        lookPointerId = id;
        lookLastX = x;
        lookLastY = y;
        accDx = 0f;
        accDy = 0f;
        return true;
    }

    boolean lookDrag(int id, float x, float y) {
        if (lookPointerId < 0 || id != lookPointerId) return false;
        accDx += x - lookLastX;
        accDy += y - lookLastY;
        lookLastX = x;
        lookLastY = y;
        return true;
    }

    boolean lookUp(int id) {
        if (lookPointerId < 0 || id != lookPointerId) return false;
        lookPointerId = -1;
        return true;
    }

    /** Advance one display frame for right-half touch look. Returns true while another frame tick is needed. */
    boolean stepLook(float dtMs, float refPx, int sensLevel, boolean invertY) {
        float dx = accDx, dy = accDy;
        accDx = 0f;
        accDy = 0f;
        float dt = clamp(dtMs, MIN_DT_MS, MAX_DT_MS);
        if (dx != 0f || dy != 0f) {
            float[] v = mapLookDelta(dx, dy, dt, refPx, sensLevel, invertY);
            rx = v[0];
            ry = v[1];
        } else if (rx != 0f || ry != 0f) {
            float tau = lookPointerId >= 0 ? HOLD_DECAY_MS : LIFT_DECAY_MS;
            float decay = (float) Math.exp(-dt / tau);
            rx *= decay;
            ry *= decay;
            if ((float) Math.hypot(rx, ry) < DECAY_EPS) {
                rx = 0f;
                ry = 0f;
            }
        }
        return lookPointerId >= 0 || rx != 0f || ry != 0f;
    }

    void cancel() {
        movePointerId = -1;
        lx = 0f;
        ly = 0f;
        moveHostDown = false;
        lookPointerId = -1;
        accDx = 0f;
        accDy = 0f;
        rx = 0f;
        ry = 0f;
        lookHostDown = false;
    }
}
