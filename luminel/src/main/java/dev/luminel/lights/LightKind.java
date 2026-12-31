package dev.luminel.lights;

import dev.luminel.api.Light;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;
import dev.luminel.api.SpotMask;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Every kind of light the API has, and how each becomes the stretch between two ends that backends draw, with a spot
 * light's cone round its aim. A new kind of light adds its entry here.
 */
public enum LightKind {
    POINT(PointLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            PointLight point = (PointLight) light;
            write(ends, point.x(), point.y(), point.z(), point.x(), point.y(), point.z());
        }

        @Override
        void facing(Light light, double[] into) {
            PointLight point = (PointLight) light;
            write(into, point.facingX(), point.facingY(), point.facingZ());
        }

        @Override
        float falloff(Light light) {
            return ((PointLight) light).falloff();
        }
    },
    SEGMENT(SegmentLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            SegmentLight segment = (SegmentLight) light;
            write(ends, segment.x1(), segment.y1(), segment.z1(), segment.x2(), segment.y2(), segment.z2());
        }

        @Override
        int endColor(Light light) {
            return ((SegmentLight) light).endColor();
        }

        @Override
        void facing(Light light, double[] into) {
            SegmentLight segment = (SegmentLight) light;
            write(into, segment.facingX(), segment.facingY(), segment.facingZ());
        }
    },
    SPOT(SpotLight.class) {
        @Override
        void ends(Light light, double[] ends) {
            SpotLight spot = (SpotLight) light;
            write(ends, spot.x(), spot.y(), spot.z(), spot.x(), spot.y(), spot.z());
        }

        @Override
        void facing(Light light, double[] into) {
            SpotLight spot = (SpotLight) light;
            write(into, spot.aimX(), spot.aimY(), spot.aimZ());
        }

        @Override
        float falloff(Light light) {
            return ((SpotLight) light).falloff();
        }

        @Override
        float coneInner(Light light) {
            return (float) Math.toRadians(((SpotLight) light).innerAngle());
        }

        @Override
        float coneOuter(Light light) {
            return (float) Math.toRadians(((SpotLight) light).outerAngle());
        }

        @Override
        SpotMask mask(Light light) {
            SpotLight spot = (SpotLight) light;
            SpotMask mask = spot.mask().orElse(null);
            return mask == null || mask.angle().isPresent() ? mask : mask.angle(spot.outerAngle());
        }

        @Override
        float haze(Light light) {
            return ((SpotLight) light).haze();
        }

        @Override
        float lens(Light light) {
            return ((SpotLight) light).lens();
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

    /** Writes the light's facing into {@code into}, x, y and z, of unit length, or zero where it faces every way. */
    abstract void facing(Light light, double[] into);

    /** The light's color at its second end, 0xRRGGBB: its one color but for a segment's that runs. */
    int endColor(Light light) {
        return light.color();
    }

    /** How much the light dims on the way to its reach, 0 to 1. */
    float falloff(Light light) {
        return 1F;
    }

    /** The angle from its facing within which the light shines at full strength, in radians, for a drawn light. */
    float coneInner(Light light) {
        return DrawnLight.OPEN_CONE;
    }

    /** The angle from its facing beyond which the light lights nothing, in radians, for a drawn light. */
    float coneOuter(Light light) {
        return DrawnLight.OPEN_CONE;
    }

    /** The mask the light shines through, spanning its outer cone unless given an angle; null for none. */
    SpotMask mask(Light light) {
        return null;
    }

    /** How strongly the light's beam shows in the air, 0 to 1. */
    float haze(Light light) {
        return 0F;
    }

    /** The radius of the light's lens, in blocks. */
    float lens(Light light) {
        return 0F;
    }

    /** The kind of that light. */
    static LightKind of(Light light) {
        return BY_CLASS.get(light.getClass());
    }

    /** The classes of every kind, for backends that draw every kind, spot lights' cones among them. */
    public static Set<Class<? extends Light>> all() {
        return ALL;
    }

    private static void write(double[] into, double x, double y, double z) {
        into[0] = x;
        into[1] = y;
        into[2] = z;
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
