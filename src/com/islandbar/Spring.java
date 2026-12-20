package com.islandbar;

/** Tiny critically/under-damped spring. Only ticks while moving, so idle cost is zero. */
final class Spring {
    float v, vel, target;
    private float k = 400f, c = 30f;
    private final float eps;
    boolean rest = true;

    Spring(float eps) { this.eps = eps; }

    void config(float stiffness, float ratio) {
        k = stiffness;
        c = 2f * ratio * (float) Math.sqrt(stiffness);
    }

    void to(float t) {
        target = t;
        if (v != t || vel != 0) rest = false;
    }

    void snap(float t) { v = target = t; vel = 0; rest = true; }

    boolean step(float dt) {
        if (rest) return false;
        int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
        float h = dt / n;
        for (int i = 0; i < n; i++) {
            float a = -k * (v - target) - c * vel;
            vel += a * h;
            v += vel * h;
        }
        if (Math.abs(v - target) < eps && Math.abs(vel) < eps * 8f) {
            v = target; vel = 0; rest = true;
        }
        return true;
    }
}
