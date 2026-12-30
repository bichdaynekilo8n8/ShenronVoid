package com.bich.shenron.client.renderer;

/** Absolute cast ages. A pulse may coincide with release, so it has a separate edge. */
record VfxTimeline(int telegraph, int release, int interval, int aftermath, int duration) {
    enum Phase { PREPARATION, TELEGRAPH, RELEASE, IMPACT, AFTERMATH, CLEANUP }

    VfxTimeline {
        if (telegraph < 0 || release < telegraph || interval < 1 || aftermath <= release || duration < aftermath)
            throw new IllegalArgumentException("Invalid cast timeline");
    }

    Phase phase(long age) {
        if (age < 0 || age >= duration) return Phase.CLEANUP;
        if (age >= aftermath) return Phase.AFTERMATH;
        if (age > release) return Phase.IMPACT;
        if (age == release) return Phase.RELEASE;
        return age >= telegraph ? Phase.TELEGRAPH : Phase.PREPARATION;
    }

    boolean pulse(long age) {
        return age >= release && age < aftermath && (age - release) % interval == 0;
    }

    boolean releaseEdge(long previous, long age, boolean wasFiring, boolean firing) {
        return previous >= 0 && previous <= age && age >= release && age < aftermath && firing && !wasFiring;
    }

    static boolean fresh(long previous, long age) {
        return previous < 0 ? age == 0 : age > previous && age - previous <= 2;
    }
}
