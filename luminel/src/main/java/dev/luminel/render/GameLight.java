package dev.luminel.render;

import dev.luminel.lights.BlockCells;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Ship;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector3d;

/**
 * The game's light where a light hangs, packed as the game's lightmap texel (block light across, sky light up). Beyond
 * the grid round the camera ({@link GameLightGrid}) the shader takes the surfaces a light lights to lie in this light,
 * to find their own color ({@code luminelSurface} in {@code lighting.glsl}). A light aboard one of Sable's ships is
 * read at its place in the plot ({@link DrawnLight#inLevel}), whose light the game lights the ship with.
 */
public final class GameLight {
    /** Light levels, 0 to 15, and lightmap texels on each axis; the shader's {@code LUMINEL_LIGHT_LEVELS}. */
    public static final int LEVELS = 16;
    /** The sky light under the open sky, taken where no level is loaded. */
    private static final int FULL_SKY = LEVELS - 1;
    /** How far out along its facing a facing light's game light is read, in blocks: the air before what it lies on. */
    private static final double FACING_LIFT = 0.5;

    private GameLight() {
    }

    /**
     * The lightmap texel of the game's light where that light hangs: block light times {@link #LEVELS} plus sky light,
     * read at the middle of its stretch.
     */
    public static int texelOf(DrawnLight drawn) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return FULL_SKY;
        }
        DrawnLight light = drawn.inLevel();
        BlockPos at = BlockPos.containing((light.x1() + light.x2()) / 2 + light.facingX() * FACING_LIFT,
            (light.y1() + light.y2()) / 2 + light.facingY() * FACING_LIFT,
            (light.z1() + light.z2()) / 2 + light.facingZ() * FACING_LIFT);
        return level.getBrightness(LightLayer.BLOCK, at) * LEVELS + level.getBrightness(LightLayer.SKY, at);
    }

    /**
     * The blocks a light standing in aboard a ship lies in ({@link DrawnLight#aboardBlocks}), as the world would hold
     * them where the ship shows them: the brightest light they give off, 0 for none, with the middles of the first and
     * last giving any put into {@code ends} in world blocks, x, y, z twice: first and last along the light, or for a
     * light without a stretch along the box those blocks fill.
     */
    public static int aboardSource(DrawnLight drawn, double[] ends) {
        ClientLevel level = Minecraft.getInstance().level;
        Ship ship = drawn.ship();
        if (level == null || ship == null) {
            return 0;
        }
        long[] blocks = drawn.aboardBlocks();
        boolean[] gives = new boolean[blocks.length];
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE};
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int brightest = 0;
        for (int i = 0; i < blocks.length; i++) {
            int x = BlockCells.x(blocks[i]);
            int y = BlockCells.y(blocks[i]);
            int z = BlockCells.z(blocks[i]);
            int emits = LightRules.emission(level.getBlockState(at.set(x, y, z)));
            gives[i] = emits > 0;
            if (gives[i]) {
                brightest = Math.max(brightest, emits);
                box[0] = Math.min(box[0], x);
                box[1] = Math.min(box[1], y);
                box[2] = Math.min(box[2], z);
                box[3] = Math.max(box[3], x);
                box[4] = Math.max(box[4], y);
                box[5] = Math.max(box[5], z);
            }
        }
        if (brightest == 0) {
            return 0;
        }
        DrawnLight light = drawn.inLevel();
        double[] along = {light.x2() - light.x1(), light.y2() - light.y1(), light.z2() - light.z1()};
        if (along[0] == 0 && along[1] == 0 && along[2] == 0) {
            along = new double[] {box[3] - box[0], box[4] - box[1], box[5] - box[2]};
        }
        long first = 0;
        long last = 0;
        double least = Double.POSITIVE_INFINITY;
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < blocks.length; i++) {
            double placed = BlockCells.x(blocks[i]) * along[0] + BlockCells.y(blocks[i]) * along[1]
                + BlockCells.z(blocks[i]) * along[2];
            if (gives[i] && placed < least) {
                first = blocks[i];
                least = placed;
            }
            if (gives[i] && placed > most) {
                last = blocks[i];
                most = placed;
            }
        }
        middleInWorld(ship, first, ends, 0);
        middleInWorld(ship, last, ends, 3);
        return brightest;
    }

    /** Puts the middle of a block of a ship's plot, where the ship shows it, into {@code ends} from {@code at} on. */
    private static void middleInWorld(Ship ship, long block, double[] ends, int at) {
        Vector3d middle = ship.plotToWorld().transformPosition(new Vector3d(BlockCells.x(block) + 0.5,
            BlockCells.y(block) + 0.5, BlockCells.z(block) + 0.5));
        ends[at] = middle.x;
        ends[at + 1] = middle.y;
        ends[at + 2] = middle.z;
    }
}
