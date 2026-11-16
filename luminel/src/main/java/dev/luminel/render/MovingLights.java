package dev.luminel.render;

import dev.luminel.api.Light;
import dev.luminel.api.LightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LightOwner;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PoseSource;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The lights of the things that move near the camera, entities and what they hold (docs/light-files.md), as placed:
 * each client tick the things found lit are offered with their lights, and the nearest {@link #MOST_LIT} are placed
 * through the API as the owner {@value #OWNER}, a light a thing, each in a group of its own that follows the thing's
 * pose, so that it moves with it every frame, at low priority, so that among the lights in view a mod's own rank
 * above them. The nearest {@link #MOST_SHADOWED} cast shadows. A thing no longer offered loses its light.
 *
 * @param <K> what is lit, known by its object
 */
public final class MovingLights<K> {
    /** The mod id the lights are placed by. */
    public static final String OWNER = "luminel-entities";
    /** The most lights placed at once: half of what a backend draws at most. */
    public static final int MOST_LIT = 128;
    /**
     * The most of them that cast shadows, the nearest: each one that moves has its visibility volume worked out again
     * within the millisecond a frame all volumes share (docs/plan.md 9).
     */
    public static final int MOST_SHADOWED = 4;
    /** How many places past {@link #MOST_SHADOWED} a light casting shadows may fall before it casts none. */
    static final int SHADOWS_KEPT_FOR = 2;

    /** Makes the pose a thing's group follows: where the thing is each frame, moved by {@code offset} as it then is. */
    @FunctionalInterface
    public interface Poses<K> {
        PoseSource of(K thing, double[] offset);
    }

    /** A thing lit: its group and light, where the light lies from the thing, and the scan that last offered it. */
    private static final class Lit {
        LightGroup group;
        LightHandle handle;
        Light light;
        final double[] offset = new double[3];
        boolean shadowed;
        int offered;
    }

    private final LightOwner owner = LuminelApi.owner(OWNER);
    private final Poses<K> poses;
    private final Map<K, Lit> lit = new IdentityHashMap<>();
    /** The things offered this scan, with their lights, offsets (x, y, z each) and distances from the camera. */
    private Object[] things = new Object[MOST_LIT];
    private Light[] lights = new Light[MOST_LIT];
    private double[] offsets = new double[MOST_LIT * 3];
    private long[] byDistance = new long[MOST_LIT];
    private int offered;
    private int scan;
    private int mostShadowed = MOST_SHADOWED;

    public MovingLights(Poses<K> poses) {
        this.poses = poses;
    }

    /** Starts a scan: what is not offered before {@link #place} loses its light. */
    public void begin() {
        offered = 0;
        scan++;
    }

    /**
     * Offers a thing found lit, with its light at its group's origin, where that origin lies from the thing, and the
     * thing's square distance from the camera.
     */
    public void offer(K thing, Light light, double offsetX, double offsetY, double offsetZ, double distanceSquared) {
        if (offered == things.length) {
            things = Arrays.copyOf(things, offered * 2);
            lights = Arrays.copyOf(lights, offered * 2);
            offsets = Arrays.copyOf(offsets, offered * 6);
            byDistance = Arrays.copyOf(byDistance, offered * 2);
        }
        things[offered] = thing;
        lights[offered] = light;
        offsets[offered * 3] = offsetX;
        offsets[offered * 3 + 1] = offsetY;
        offsets[offered * 3 + 2] = offsetZ;
        byDistance[offered] = (long) Float.floatToIntBits((float) distanceSquared) << Integer.SIZE | offered;
        offered++;
    }

    /** Ends a scan: the nearest things offered are lit, the nearest of them with shadows, and the rest are not. */
    @SuppressWarnings("unchecked")
    public void place() {
        Arrays.sort(byDistance, 0, offered);
        int placed = Math.min(offered, MOST_LIT);
        for (int nearest = 0; nearest < placed; nearest++) {
            int at = (int) byDistance[nearest];
            light((K) things[at], lights[at], at * 3, nearest);
        }
        Arrays.fill(things, 0, offered, null);
        Arrays.fill(lights, 0, offered, null);
        Iterator<Lit> each = lit.values().iterator();
        while (each.hasNext()) {
            Lit one = each.next();
            if (one.offered != scan) {
                one.handle.remove();
                each.remove();
            }
        }
    }

    /**
     * Lights a thing, the one so many places from the nearest, or changes its light. One that gains or loses its
     * shadows is placed anew in another group, the old light fading out as the new fades in, as a light given shadows
     * is not shown until its volume is worked out.
     */
    private void light(K thing, Light light, int offsetAt, int nearest) {
        Lit one = lit.get(thing);
        boolean keeps = one != null && one.shadowed && mostShadowed > 0;
        boolean shadowed = nearest < mostShadowed + (keeps ? SHADOWS_KEPT_FOR : 0);
        if (one != null && one.shadowed != shadowed) {
            one.handle.remove();
            one = null;
        }
        if (one == null) {
            one = new Lit();
            one.group = owner.group().priority(LightPriority.LOW).shadows(shadowed).follow(poses.of(thing, one.offset));
            one.shadowed = shadowed;
            lit.put(thing, one);
        }
        System.arraycopy(offsets, offsetAt, one.offset, 0, one.offset.length);
        if (one.handle == null) {
            one.handle = one.group.add(light);
        } else if (!light.equals(one.light)) {
            one.handle.set(light);
        }
        one.light = light;
        one.offered = scan;
    }

    /** Takes every light away. */
    public void clear() {
        owner.clear();
        lit.clear();
    }

    /** How many things the last scan offered, and how many are lit. */
    public int found() {
        return offered;
    }

    public int placed() {
        return lit.size();
    }

    /** Has that many of the nearest lights cast shadows from the next scan on, for measuring what they cost. */
    public void mostShadowed(int most) {
        mostShadowed = most;
    }
}
