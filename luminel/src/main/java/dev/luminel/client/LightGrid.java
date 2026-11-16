package dev.luminel.client;

import dev.luminel.api.PointLight;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * The square grid of test lights placed round the player for timing the pass and for filling the backend past its
 * cap: the command's {@code /luminel grid} and the play tests' grid alike.
 */
public final class LightGrid {
    /** The spacing between a grid's lights unless asked for otherwise, in blocks. */
    public static final float DEFAULT_SPACING = 4F;
    /** The most lights a grid places at once, enough to time the choice of lights past an owner's cap. */
    public static final int MOST_LIGHTS = 16384;
    /** The hues the grid cycles through, so its lights are told apart. */
    private static final String[] COLOURS = {"red", "green", "blue", "yellow", "cyan", "magenta", "white"};

    private LightGrid() {
    }

    /**
     * {@code count} lights of that reach in a square round {@code centre}, at its height, {@code spacing} blocks
     * apart, row by row.
     */
    public static List<PointLight> round(Vec3 centre, int count, float spacing, float reach) {
        int side = (int) Math.ceil(Math.sqrt(count));
        double origin = -(side - 1) * spacing / 2.0;
        List<PointLight> lights = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int rgb = Colours.parse(COLOURS[i % COLOURS.length]);
            double x = centre.x + origin + (i % side) * spacing;
            double z = centre.z + origin + (i / side) * spacing;
            lights.add(PointLight.at(x, centre.y, z).colour(rgb).reach(reach));
        }
        return lights;
    }
}
