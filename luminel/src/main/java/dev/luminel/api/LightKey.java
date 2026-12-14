package dev.luminel.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A key for a light fixed in world coordinates or in a group's local pose. Points use position and facing. Segments
 * use both ends in either order and the facing. Spots use position alone so you can aim them freely. Different light
 * kinds have distinct keys.
 *
 * <p>Coordinates and unit facing components round to the nearest 1/64. Two nearby values can land on opposite sides
 * of a rounding boundary. Use doubles for world positions far from the origin. For a light moving in its own
 * coordinate system, supply a stable key yourself to avoid a new fade at every move.
 */
public final class LightKey {
    /** Steps a block that places and facings are rounded to: exact for a model's places, far above a double's error. */
    private static final double STEPS = 64;

    private final Class<? extends Light> kind;
    /** The ends in steps, the least first, held to an int: a point's or a spot's place twice. */
    private final int x1;
    private final int y1;
    private final int z1;
    private final int x2;
    private final int y2;
    private final int z2;
    /** The facing's unit normal in steps, zero where the light faces every way or is a spot. */
    private final byte facingX;
    private final byte facingY;
    private final byte facingZ;
    /** Its number among lights lying alike in one list keyed by place, from 0 ({@link #byPlace}). */
    private final int alike;
    private final int hash;

    private LightKey(Class<? extends Light> kind, int x1, int y1, int z1, int x2, int y2, int z2, byte facingX,
        byte facingY, byte facingZ, int alike) {
        this.kind = kind;
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
        this.x2 = x2;
        this.y2 = y2;
        this.z2 = z2;
        this.facingX = facingX;
        this.facingY = facingY;
        this.facingZ = facingZ;
        this.alike = alike;
        int sum = 31 * kind.hashCode() + x1;
        sum = 31 * (31 * (31 * (31 * (31 * sum + y1) + z1) + x2) + y2) + z2;
        sum = 31 * (31 * (31 * sum + facingX) + facingY) + facingZ;
        hash = mixed(31 * sum + alike);
    }

    /**
     * The sum with its bits mixed (MurmurHash3's finish): places lie on a grid of 64ths, so the sum's low bits barely
     * vary, which an {@code Map.copyOf} probing by them turns quadratic.
     */
    private static int mixed(int sum) {
        int mixed = (sum ^ sum >>> 16) * 0x85EBCA6B;
        mixed = (mixed ^ mixed >>> 13) * 0xC2B2AE35;
        return mixed ^ mixed >>> 16;
    }

    /**
     * Returns the cached place key for a non-null light, computing it on first use. Color, reach, intensity, cone,
     * smoothing, count and stand-in settings can change without changing this key.
     */
    public static LightKey at(Light light) {
        LightKey key = Objects.requireNonNull(light, "light").placeKey;
        if (key == null) {
            key = of(light);
            light.placeKey = key;
        }
        return key;
    }

    /**
     * Returns an unmodifiable map for {@link KeyedLightGroup#set}. Iteration follows the input list. Lights at the
     * same place get distinct keys, with {@link #at} identifying the first. All contribute light, so the receiving
     * group logs duplicates once. A null list or entry is rejected.
     */
    public static Map<LightKey, Light> byPlace(List<? extends Light> lights) {
        Objects.requireNonNull(lights, "lights");
        Map<LightKey, Light> byPlace = new LinkedHashMap<>(lights.size() * 2);
        for (Light light : lights) {
            LightKey key = at(Objects.requireNonNull(light, "a light of those given"));
            while (byPlace.putIfAbsent(key, light) != null) {
                key = key.next();
            }
        }
        return Collections.unmodifiableMap(byPlace);
    }

    private static LightKey of(Light light) {
        if (light instanceof SegmentLight segment) {
            return between(segment, steps(segment.x1()), steps(segment.y1()), steps(segment.z1()),
                steps(segment.x2()), steps(segment.y2()), steps(segment.z2()));
        }
        if (light instanceof SpotLight spot) {
            int x = steps(spot.x());
            int y = steps(spot.y());
            int z = steps(spot.z());
            return new LightKey(SpotLight.class, x, y, z, x, y, z, (byte) 0, (byte) 0, (byte) 0, 0);
        }
        PointLight point = (PointLight) light;
        int x = steps(point.x());
        int y = steps(point.y());
        int z = steps(point.z());
        return new LightKey(PointLight.class, x, y, z, x, y, z, facing(point.facingX()), facing(point.facingY()),
            facing(point.facingZ()), 0);
    }

    /** A segment's key from its ends in steps, the least first by x, then y, then z; a tie as given. */
    private static LightKey between(SegmentLight segment, int x1, int y1, int z1, int x2, int y2, int z2) {
        boolean swap = x2 != x1 ? x2 < x1 : y2 != y1 ? y2 < y1 : z2 < z1;
        byte facingX = facing(segment.facingX());
        byte facingY = facing(segment.facingY());
        byte facingZ = facing(segment.facingZ());
        return swap ? new LightKey(SegmentLight.class, x2, y2, z2, x1, y1, z1, facingX, facingY, facingZ, 0)
            : new LightKey(SegmentLight.class, x1, y1, z1, x2, y2, z2, facingX, facingY, facingZ, 0);
    }

    /** Blocks in steps, rounded, held to an int: places past 33 million blocks (the border is at 30) key alike. */
    private static int steps(double blocks) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(blocks * STEPS)));
    }

    /** A component of a facing's unit normal in steps, from -64 to 64. */
    private static byte facing(double component) {
        return (byte) Math.round(component * STEPS);
    }

    /** The key of the next light lying where this one does in one list, told apart by its order. */
    private LightKey next() {
        return new LightKey(kind, x1, y1, z1, x2, y2, z2, facingX, facingY, facingZ, alike + 1);
    }

    /** Whether it keys a light lying where an earlier one of its list lies ({@link #byPlace}). */
    boolean alike() {
        return alike > 0;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LightKey key && kind == key.kind && x1 == key.x1 && y1 == key.y1 && z1 == key.z1
            && x2 == key.x2 && y2 == key.y2 && z2 == key.z2 && facingX == key.facingX && facingY == key.facingY
            && facingZ == key.facingZ && alike == key.alike;
    }

    @Override
    public int hashCode() {
        return hash;
    }

    /** Where it lies, for a log line: its kind, place and facing in blocks, and its number among lights alike. */
    @Override
    public String toString() {
        String name = kind == SegmentLight.class ? "segment" : kind == SpotLight.class ? "spot" : "point";
        String at = blocks(x1) + " " + blocks(y1) + " " + blocks(z1);
        if (kind == SegmentLight.class) {
            at += " to " + blocks(x2) + " " + blocks(y2) + " " + blocks(z2);
        }
        String facing = facingX == 0 && facingY == 0 && facingZ == 0 ? ""
            : ", facing " + blocks(facingX) + " " + blocks(facingY) + " " + blocks(facingZ);
        return "LightKey[" + name + " " + at + facing + (alike > 0 ? ", alike " + alike : "") + "]";
    }

    /** Steps as blocks, exactly: a whole number without a point. */
    private static String blocks(int steps) {
        return steps % (int) STEPS == 0 ? Integer.toString(steps / (int) STEPS) : Double.toString(steps / STEPS);
    }
}
