package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;
import dev.luminel.backend.DrawnLight;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Every kind of light the API has, and how each becomes the stretch between two ends that backends draw, with the cone
 * it shines in: a point light's ends are its position twice, a segment light's are its own, and a spot light's are its
 * position twice, its cone round its facing, which is its aim. A new kind of light adds its entry here.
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
    },
    SPOT(SpotLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            SpotLight spot = (SpotLight) light;
            write(ends, spot.x(), spot.y(), spot.z(), spot.x(), spot.y(), spot.z());
        }

        @Override
        float coneInner(Light light) {
            return (float) Math.toRadians(((SpotLight) light).innerAngle());
        }

        @Override
        float coneOuter(Light light) {
            return (float) Math.toRadians(((SpotLight) light).outerAngle());
        }
    };

    /** Each kind by the class of its lights. */
    private static final Map<Class<? extends Light>, LightKind> BY_CLASS =
        Arrays.stream(values()).collect(Collectors.toUnmodifiableMap(kind -> kind.type, Function.identity()));
    /** The classes of every kind. */
    private static final Set<Class<? extends Light>> ALL = Set.copyOf(BY_CLASS.keySet());
    /** The classes of the kinds that shine all round their stretch, with no cone. */
    private static final Set<Class<? extends Light>> STRETCHES = Set.of(PointLight.class, SegmentLight.class);

    private final Class<? extends Light> type;

    LightKind(Class<? extends Light> type) {
        this.type = type;
    }

    /** Writes the light's two ends into {@code ends}: x, y and z of the first, then of the second. */
    abstract void ends(Light light, double[] ends);

    /** The angle from its facing within which the light shines at full strength, in radians, for a drawn light. */
    float coneInner(Light light) {
        return DrawnLight.OPEN_CONE;
    }

    /** The angle from its facing beyond which the light lights nothing, in radians, for a drawn light. */
    float coneOuter(Light light) {
        return DrawnLight.OPEN_CONE;
    }

    /** The kind of that light. */
    static LightKind of(Light light) {
        return BY_CLASS.get(light.getClass());
    }

    /** The classes of every kind, for backends that draw every kind, spot lights' cones among them. */
    public static Set<Class<? extends Light>> all() {
        return ALL;
    }

    /**
     * The classes of the kinds drawn as a stretch alone, points and segments, for backends that draw no cone: a spot
     * light, which such a backend could only draw shining every way, is not handed to it.
     */
    public static Set<Class<? extends Light>> stretches() {
        return STRETCHES;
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
