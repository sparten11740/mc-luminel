package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.lights.Sight;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;

/**
 * What the camera sees through the frustum the game culled the level by, asked of each light's box without making one
 * of the game's boxes: through the frustum's own private test of a box by its corners, found once by its parameters,
 * as the loaders name it differently. A mod's subclass of the frustum, which may test boxes otherwise, or a game where
 * that test is not found, has a box made for its public test.
 */
public final class FrustumSight implements Sight {
    /** The frustum's test of a box by its corners, below 0 while any of the box is in sight; null if not found. */
    private static final MethodHandle CORNERS_TEST = cornersTest();

    private final Frustum frustum;
    private final boolean direct;

    /** Sight through the frustum the game culled the level by this frame. */
    public FrustumSight(Frustum frustum) {
        this.frustum = frustum;
        direct = CORNERS_TEST != null && frustum.getClass() == Frustum.class;
    }

    @Override
    public boolean sees(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (!direct) {
            return frustum.isVisible(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
        }
        try {
            return (int) CORNERS_TEST.invokeExact(frustum, minX, minY, minZ, maxX, maxY, maxZ) < 0;
        } catch (Throwable unexpected) {
            throw new IllegalStateException("The frustum's test of a box failed", unexpected);
        }
    }

    /** Whether it tests boxes through the frustum's own test of their corners, rather than making a box for each. */
    boolean direct() {
        return direct;
    }

    /**
     * Finds the frustum's private test of a box by its six corner coordinates, the one private method of the class
     * taking six doubles (Veil's mixin adds public ones), as one answering below 0 for a box in sight; null, logged,
     * where there is not exactly one.
     */
    private static MethodHandle cornersTest() {
        List<Method> found = Arrays.stream(Frustum.class.getDeclaredMethods())
            .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[] {double.class, double.class,
                double.class, double.class, double.class, double.class}))
            .filter(method -> method.getReturnType() == int.class || method.getReturnType() == boolean.class)
            .filter(method -> Modifier.isPrivate(method.getModifiers()) && !method.isSynthetic())
            .toList();
        if (found.size() != 1) {
            Luminel.LOGGER.info("The frustum's test of a box by its corners is not found; each light's box is made");
            return null;
        }
        try {
            Method test = found.get(0);
            MethodHandle handle = MethodHandles.privateLookupIn(Frustum.class, MethodHandles.lookup()).unreflect(test);
            if (test.getReturnType() == boolean.class) {
                handle = MethodHandles.filterReturnValue(handle, MethodHandles.lookup().findStatic(FrustumSight.class,
                    "belowZeroIfInSight", MethodType.methodType(int.class, boolean.class)));
            }
            return handle;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Luminel.LOGGER.info("The frustum's test of a box cannot be reached; each light's box is made", e);
            return null;
        }
    }

    /** The answer of the test before 1.21.11, true for a box in sight, as the later one gives it: below 0 in sight. */
    private static int belowZeroIfInSight(boolean inSight) {
        return inSight ? -1 : 0;
    }
}
