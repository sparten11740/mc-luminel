package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Every kind of light the API has, and how each becomes the stretch between two ends that backends draw: a point
 * light's ends are its position twice, a segment light's are its own. A new kind of light adds its entry here.
 */
public enum LightKind {
    POINT(PointLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            PointLight point = (PointLight) light;
            write(ends, point.x(), point.y(), point.z(), point.x(), point.y(), point.z());
        }
    },
    SEGMENT(SegmentLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            SegmentLight segment = (SegmentLight) light;
            write(ends, segment.x1(), segment.y1(), segment.z1(), segment.x2(), segment.y2(), segment.z2());
        }
    };

    /** Each kind by the class of its lights. */
    private static final Map<Class<? extends Light>, LightKind> BY_CLASS =
        Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(kind -> kind.type, Function.identity()));
    /** The classes of every kind. */
    private static final Set<Class<? extends Light>> ALL = Set.copyOf(BY_CLASS.keySet());

    private final Class<? extends Light> type;

    LightKind(Class<? extends Light> type) {
        this.type = type;
    }

    /** Writes the light's two ends into {@code ends}: x, y and z of the first, then of the second. */
    abstract void ends(Light light, double[] ends);

    /** The kind of that light. */
    static LightKind of(Light light) {
        return BY_CLASS.get(light.getClass());
    }

    /** The classes of every kind, for backends that draw every kind as a stretch. */
    public static Set<Class<? extends Light>> all() {
        return ALL;
    }

    private static void write(double[] ends, double x1, double y1, double z1, double x2, double y2, double z2) {
        ends[0] = x1;
        ends[1] = y1;
        ends[2] = z1;
        ends[3] = x2;
        ends[4] = y2;
        ends[5] = z2;
    }
}
