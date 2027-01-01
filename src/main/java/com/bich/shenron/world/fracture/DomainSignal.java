package com.bich.shenron.world.fracture;

import net.minecraft.world.phys.Vec3;

/** Shared geometry for a telegraph and its server impact. */
public record DomainSignal(Kind kind, Vec3 origin, long start, int phase, boolean crystal, boolean resolved) {
    public enum Kind { HEARTBEAT, ROOTS, HUNT, RESURRECTION, CORRUPTION, DESTRUCTION, STORM, PILLARS, THRONE,
        GRAVITY, RIFT, PULL, COLLAPSE }

    public DomainSignal(Kind kind, Vec3 origin, long start, int phase, boolean crystal) {
        this(kind, origin, start, phase, crystal, false);
    }

    public DomainSignal {
        if (!Double.isFinite(origin.lengthSqr()) || phase < 1 || phase > 3)
            throw new IllegalArgumentException("Invalid domain warning");
    }

    public int delay() { return switch (kind) {
        case STORM, RESURRECTION, COLLAPSE -> 45;
        case THRONE, HEARTBEAT -> 24;
        default -> 32;
    }; }
    public int lifetime() { return switch (kind) {
        case HEARTBEAT, THRONE -> 39;
        case GRAVITY, CORRUPTION, DESTRUCTION, RIFT -> 64;
        case PULL -> 35;
        default -> 8;
    }; }
    public int count() { return switch (kind) {
        case STORM -> 9;
        case PILLARS -> 5;
        case ROOTS -> 9;
        default -> 1;
    }; }
    public boolean wave() { return kind == Kind.HEARTBEAT || kind == Kind.THRONE; }
    DomainSignal resolve() { return new DomainSignal(kind, origin, start, phase, crystal, true); }

    public double radius(double elapsed) {
        return switch (kind) {
            case HEARTBEAT, THRONE -> elapsed < 0 ? 2 : 2 + elapsed * (phase == 3 ? 1.36 : 1.04);
            case STORM -> 3;
            case PILLARS -> 1.6;
            case PULL -> 13;
            case GRAVITY -> 10;
            case RIFT -> 3.5;
            case RESURRECTION -> 1.5;
            case COLLAPSE -> crystal ? 8 : 6;
            default -> 4.5;
        };
    }
    public Vec3 point(int i) {
        if (kind == Kind.ROOTS) return origin.add(i - 4, 0, Math.sin(i) * 2);
        if (i == 0 && kind != Kind.PILLARS) return origin;
        double a = (start % 211) * .13 + i * Math.TAU / (kind == Kind.PILLARS ? 5 : 8);
        double distance = kind == Kind.PILLARS ? 5 : (i & 1) == 0 ? 9 : 14;
        return origin.add(distance * Math.cos(a), 0, distance * Math.sin(a));
    }
}
