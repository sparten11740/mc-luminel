package dev.luminel.render;

import dev.luminel.api.BlockBox;
import dev.luminel.api.SpotMask;
import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The uniform blocks our renderer hands its light shader each frame, laid out by std140 alike on every version for
 * the shared include ({@code luminel:lighting.glsl}): the frame's ({@link #writeFrame}), the lights'
 * ({@link #writeLights}), the quad's ({@link TiledLights#writeQuad}) and the shadows' (two vec4s and an ivec4 a
 * light, {@link VisibilityVolumes#write}). Each is written from the buffer's position in its byte order, the
 * platform's for a buffer the GPU reads.
 */
public final class LightBlocks {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /** The lights' shares of their blocks' game light in the frame's block: a byte a light, four to an int. */
    static final int PARTS_BYTES = MAX_LIGHTS;
    /** The bytes of the lights' stand-in boxes: two ints a light ({@link #boxCorner}). */
    static final int BOXES_BYTES = 2 * Integer.BYTES * MAX_LIGHTS;
    /**
     * The lights' counts ({@link DrawnLight#countsAs}) in the frame's block: 16 bits a light, two to an int, in
     * {@link DrawnLight#PART_STEPS}. They hold {@link dev.luminel.api.Light#MAX_COUNT}; a count past 257 needs another
     * packing.
     */
    static final int COUNTS_BYTES = Short.BYTES * MAX_LIGHTS;
    /** The bytes of the blocks the lights standing in aboard a ship lie in: an ivec4 a light ({@link #writeSource}). */
    static final int SOURCES_BYTES = 4 * Integer.BYTES * MAX_LIGHTS;
    /**
     * The steps a block is cut into along each axis where those blocks' ends are written, 16 bits signed from the
     * camera's block: they reach 64 blocks, past which a block lights nothing the game light's grid holds.
     */
    static final int SOURCE_STEPS = 512;
    /** The bytes of the lights shining through a mask, a bit a light, and of their masks, an ivec4 a light. */
    static final int MASKED_BYTES = MAX_LIGHTS / Byte.SIZE;
    static final int MASKS_BYTES = 4 * Integer.BYTES * MAX_LIGHTS;
    /**
     * Where a mask's fourth int holds the share let through past its image's edge, in 255ths, and the image's width and
     * height less one, above its slot in the masks' texture.
     */
    static final int MASK_OUTSIDE_SHIFT = 6;
    static final int MASK_WIDTH_SHIFT = 14;
    static final int MASK_HEIGHT_SHIFT = 22;
    /** How far a box's corner is shifted on each axis, in blocks, so the shader reads it from ten bits unsigned. */
    static final int BOX_BIAS = 512;
    /** The bits of a box's corner on each axis. */
    static final int BOX_AXIS_BITS = 10;
    /** The bit a box's least corner holds when the light has one. */
    static final int BOX_HELD = 1 << 3 * BOX_AXIS_BITS;
    /**
     * How far past its span's ball a light reaches from its stand-in box at the box's corners, where the shader holds
     * the box ({@link #boxHeld}), in blocks: the shader's LUMINEL_VOLUME_LIFT less the volume's own margin.
     */
    static final float BOX_SLACK = 0.5F - 1F / 64F - LightVolume.BOB_MARGIN;
    /**
     * The frame's block in bytes: a vec2 (8), three ints and a float (4 each), padded to a vec4's boundary (32), a
     * mat4 (64), a vec3 and a float (16), a vec3 and a float (16), the tiles' three rows of four
     * ({@link TiledLights#writeFrame}), the mask's row of four ints, the bins' rows with the lights standing in
     * ({@link TiledLights#writeBins}), the plane bound's row with the table of {@link OwnBlocks} (16), the lights'
     * shares of their blocks' game light, a byte each ({@link #PARTS_BYTES}), their stand-in boxes
     * ({@link #BOXES_BYTES}), their counts ({@link #COUNTS_BYTES}), their blocks aboard a ship
     * ({@link #SOURCES_BYTES}), the set of those shining through a mask ({@link #MASKED_BYTES}) and their masks
     * ({@link #MASKS_BYTES}).
     */
    public static final int FRAME_BYTES = 192 + TiledLights.BINS_BYTES + 16 + PARTS_BYTES + BOXES_BYTES
        + COUNTS_BYTES + SOURCES_BYTES + MASKED_BYTES + MASKS_BYTES;
    /** One light in the lights' block in bytes: four vec4s (each end, the color, the facing). */
    public static final int LIGHT_BYTES = 64;
    /** Where a light's reach lies in its four vec4s, in bytes: its first end's w, which the shader reaches by. */
    static final int REACH_AT = 3 * Float.BYTES;
    /** The lights' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The quad's block in bytes: two vec4s (its rectangle, where it is set up). */
    public static final int QUAD_BYTES = 32;
    /**
     * How bright a light is drawn against its color and intensity, so a room's walls keep their nearest light's color
     * short of white; its strength for standing in is not scaled, so it replaces only part of its blocks' game light.
     */
    public static final float BRIGHTNESS = 0.6F;
    /** How tightly a light's strength gathers about its source at a falloff of 1, the most: the shader's constant. */
    public static final float DISTANCE_FALLOFF = 16F;
    /** The low bits of a written reach: how much gentler its light falls off, in 255ths ({@link #packedReach}). */
    private static final int GENTLER_STEPS = 0xFF;
    /** How many times dimmer a light is halfway to its reach at a falloff of 1 than at 0. */
    static final double DIMMER_HALFWAY = 1 + DISTANCE_FALLOFF / 4;
    /** The cosine written for both cones of a light without one; the shader's {@code LUMINEL_OPEN_CONE}. */
    static final float OPEN_CONE_COSINE = -1F;
    /**
     * The bit of a segment's second w, its inner cone's place, marking its color as running from one end to the
     * other: as a float that w is then 2 or more, never a denormal and past any cone's cosine. The shader's
     * {@code LUMINEL_COLORS_RUN}.
     */
    static final int COLORS_RUN = 0x40000000;
    /** Another, set where the color written is the second end's, the brighter; {@code LUMINEL_SECOND_BRIGHTER}. */
    static final int SECOND_BRIGHTER = 0x01000000;
    /** The bits of one channel of a 0xRRGGBB color, how far apart each channel's bits lie, and red's place. */
    private static final int CHANNEL_BITS = 0xFF;
    private static final int CHANNEL_WIDTH = 8;
    private static final int TOP_CHANNEL_SHIFT = 16;
    /**
     * Added to the lightmap texel in a light's color w, past every texel (16 by 16), for a light aboard one of Sable's
     * ships: the shader then takes the surfaces it lights to lie in the light where it hangs, the plot's light being
     * outside the grid round the camera.
     */
    static final int ABOARD_SHIP = GameLight.LEVELS * GameLight.LEVELS;
    /**
     * Added to the color's w too for a light placed standing in: once, once more for each step of how far it has
     * taken its blocks' game light over, and {@code STAND_IN_STEPS + 1} times for each step of its fade; the shader's
     * {@code LUMINEL_STANDS_IN}.
     */
    static final int STANDS_IN = 2 * ABOARD_SHIP;
    /** The steps how far a light has taken its block's game light over is written in, as the shader's. */
    static final int STAND_IN_STEPS = 63;
    /**
     * The steps a standing-in light's fade is written in, as the shader's, which takes its strength at a place, its
     * color there times intensity in its brightest channel, from its color written over that fade and
     * {@link #BRIGHTNESS}. Its blocks' game light is given back at that strength.
     */
    static final int STAND_IN_FADE_STEPS = 255;
    /**
     * What a renderer hands as how far a light has taken its blocks' game light over where it takes it out whole
     * whatever its fade: taken over whole, its fade marked whole, while the terrain still shows that light, which a
     * change of its blocks waiting to be shown puts out, so a light switched off with its blocks gives none of it back.
     */
    public static final float KEPT_WHOLE = 2F;
    /** A bit of what the scene holds, in the frame's block: its fog; the shader's {@code LUMINEL_SCENE_FOGGED}. */
    static final int SCENE_FOGGED = 1;
    /**
     * Another: opaque particles drawn before this frame's pass, marked as lit already; the shader's
     * {@code LUMINEL_SCENE_MARKED}.
     */
    static final int SCENE_MARKED = 2;
    /** The play tests' bit keeping every normal as rebuilt from the depth; the shader's LUMINEL_NORMALS_REBUILT. */
    static final int NORMALS_REBUILT = 4;
    /**
     * The play tests' bit having the pass read the depth as a 24-bit buffer holds it at 3840 by 2054 pixels; the
     * shader's {@code LUMINEL_DEPTH_COARSE}.
     */
    static final int DEPTH_COARSE = 8;
    /**
     * A bit having the sky's light yield to the lights where they add to a surface, drawn by the stand-in shader; the
     * shader's {@code LUMINEL_MOON_YIELD}.
     */
    static final int MOON_YIELD = 16;
    /**
     * The play tests' bit keeping the sky's light whole on that path, its sky part zeroed; the shader's
     * {@code LUMINEL_SKY_KEPT}.
     */
    static final int SKY_KEPT = 32;
    /**
     * How much farther than its stretch and reach a light is taken to light, in blocks, where the lights' surfaces are
     * judged alike ({@link #surfacesAlike}): from the camera, and round its stretch, against the floats' rounding.
     */
    static final float SURFACE_MARGIN = 1F;
    /**
     * How near the camera, in blocks, a pixel shows every light not aboard a ship on one surface, whatever light each
     * hangs in: {@link #SURFACE_MARGIN} short of {@link GameLightGrid#FADES_FROM}; the shader's
     * {@code LUMINEL_SURFACE_ONCE_WITHIN}.
     */
    static final float ONCE_WITHIN = GameLightGrid.FADES_FROM - SURFACE_MARGIN;
    /**
     * The play tests' bit having the pass read every block's texel of the game light's grids, as before neighbors
     * sharing a texel shared its read; the shader's {@code LUMINEL_EVERY_TEXEL}.
     */
    static final int EVERY_TEXEL = 64;
    /**
     * A bit saying a light's volume this frame holds a color a cell, so a light's hue looks its volume up only then;
     * the shader's {@code LUMINEL_VOLUMES_COLORED}.
     */
    static final int VOLUMES_COLORED = 128;
    /** A bit saying a light this frame has a ship entry, looked up only then; the shader's LUMINEL_SHIP_ENTRIES. */
    static final int SHIP_ENTRIES = 256;
    /**
     * A bit saying a stand-in frame is split by distance ({@link #surfacesAlikeNear}): its once variant draws only the
     * pixels nearer than {@link #ONCE_WITHIN}; the shader's {@code LUMINEL_SURFACES_SPLIT}.
     */
    static final int SURFACES_SPLIT = 512;
    /** The bit leaving pixels marked full-bright as drawn; the shader's {@code LUMINEL_SCENE_FULL_BRIGHT}. */
    static final int SCENE_FULL_BRIGHT = 1024;
    /** A bit saying a light written counts as more than one, its count read only then; the shader's LUMINEL_COUNTED. */
    static final int COUNTED = 2048;
    /**
     * A bit saying a light this frame stands in aboard a ship, its blocks there read only then
     * ({@link #writeSource}); the shader's {@code LUMINEL_ABOARD_SOURCES}.
     */
    static final int ABOARD_SOURCES = 4096;
    /**
     * The play tests' bit having a pixel on a light's own block shaded with the lights standing in, as before it
     * skipped them; the shader's {@code LUMINEL_OWN_SHADED}.
     */
    static final int OWN_SHADED = 8192;
    /** A bit saying a light written is far ({@link VisibilityVolume#far}); the shader's {@code LUMINEL_FAR_ENTRIES}. */
    static final int FAR_ENTRIES = 16384;
    /** Where the bits past those hold how far apart the pixels shaded lie ({@link LightDetail#spacing}). */
    static final int SPACING_SHIFT = 15;

    /** A far light's box ({@link #farBoxes}): its least corner, then its most, each along the world's three axes. */
    private static final int AXES = 3;
    private static final int BOX_FLOATS = 2 * AXES;

    /** Writes each light's entry in the shadows' block, as {@link VisibilityVolumes} does. */
    public interface ShadowEntries {
        /** Writes a light's entry, from the buffer's position on. */
        void write(ByteBuffer into, DrawnLight light);

        /**
         * Puts the lights reaching round the camera, {@code count} of them by their places in {@code lights}, in the
         * order they are to be written in; as they come unless it says otherwise.
         */
        default void order(List<? extends DrawnLight> lights, int[] roundCamera, int count) {
        }

        /** Writes the frame's row for the mask of the lights that may be shadowed at each block; none unless said. */
        default void writeMask(ByteBuffer into) {
            into.putInt(0).putInt(0).putInt(0).putInt(0);
        }

        /** The mask's place in the volumes' texture, as {@code x | y << 16}. */
        default int maskPlace() {
            return 0;
        }
    }

    /** The blocks a light standing in aboard a ship lies in, as the world would hold them where the ship shows them. */
    @FunctionalInterface
    public interface Sources {
        /** None for any light. */
        Sources NONE = (light, ends) -> 0;

        /**
         * Their brightest level, 0 for none, with the middles of the first and last giving light put into {@code ends}
         * in world blocks, x, y, z twice ({@link GameLight#aboardSource}).
         */
        int into(DrawnLight light, double[] ends);
    }

    /** The images lights shine through, as the masks' texture holds them this frame ({@link MaskImages}). */
    @FunctionalInterface
    public interface Masks {
        /** What {@link #place} answers for an image the texture doesn't hold. */
        int NOT_HELD = -1;
        /** Holding no image. */
        Masks NONE = light -> NOT_HELD;

        /**
         * The slot of the image a light with a mask, about to be written, shines through, with the image's width and
         * height less one at {@link #MASK_WIDTH_SHIFT} and {@link #MASK_HEIGHT_SHIFT}; {@link #NOT_HELD} for none, the
         * light then shining as the plain beam.
         */
        int place(DrawnLight light);
    }

    /** Where a frame draws each light: its ends in world blocks, x, y, z, then x, y, z, into {@code ends}. */
    @FunctionalInterface
    public interface Ends {
        /** Each light at its ends as set. */
        Ends AS_SET = (light, ends) -> {
            ends[0] = light.x1();
            ends[1] = light.y1();
            ends[2] = light.z1();
            ends[3] = light.x2();
            ends[4] = light.y2();
            ends[5] = light.z2();
        };

        /** Puts where that light is drawn into {@code ends}. */
        void into(DrawnLight light, double[] ends);
    }

    /** Each of the frame's lights' volume, as measured. */
    private final LightVolume[] volumes = volumes();
    /**
     * The lights listed by tile, by their places among the frame's lights, under their depth: the depth's float bits
     * above, which order as the depths do since a listed light lies past {@link LightVolume#NEAREST_DEPTH}, the place
     * below.
     */
    private final long[] byDepth = new long[MAX_LIGHTS];
    /** A light's facing in view space, and a spot light's aim, as it is measured and written. */
    private final Vector3f facing = new Vector3f();
    private final Vector3f aim = new Vector3f();
    private final Matrix4f viewToWorld = new Matrix4f();
    /** Whether each of the frame's lights is written, and listed by tile, noted as it is measured. */
    private final boolean[] wrote = new boolean[MAX_LIGHTS];
    private final boolean[] listed = new boolean[MAX_LIGHTS];
    /** The frame's lights reaching round the camera, by their places among its lights. */
    private final int[] roundCamera = new int[MAX_LIGHTS];
    /** Each of the frame's lights' ends in world blocks and in view space, as measured. */
    private final double[][] worldEnds = new double[MAX_LIGHTS][2 * AXES];
    private final Vector3f[] viewFirst = vectors();
    private final Vector3f[] viewSecond = vectors();
    /** Each light's share of its blocks' game light in {@link DrawnLight#PART_STEPS}, by its place in the block. */
    private final int[] parts = new int[MAX_LIGHTS];
    /** Each light's stand-in box as the shader reads it, by its place in the block: its two corners, else zeros. */
    private final int[] boxes = new int[2 * MAX_LIGHTS];
    /** Each light's count in {@link DrawnLight#PART_STEPS}, by its place in the block, and whether one passes 1. */
    private final int[] counts = new int[MAX_LIGHTS];
    private boolean counted;
    /** Each light's blocks aboard a ship as the shader reads them, by its place in the block ({@link #writeSource}). */
    private final int[] sources = new int[4 * MAX_LIGHTS];
    private final double[] sourceEnds = new double[2 * AXES];
    private boolean aboardSources;
    /**
     * The lights written shining through a mask, a bit a light by its place in the block, whether any does, and each
     * one's mask as the shader reads it: its image's up in view space over the tangent of its half-angle, as floats'
     * bits, then what {@link Masks#place} answers with the share past its edge.
     */
    private final int[] masked = new int[MASKED_BYTES / Integer.BYTES];
    private final int[] masks = new int[MASKS_BYTES / Integer.BYTES];
    private boolean anyMasked;
    private final Vector3f maskUp = new Vector3f();
    private final Masks images;
    /** Room for a light's span ({@link DrawnLight#spanned}) and the middle of it in view space. */
    private final double[] spanned = new double[2 * AXES];
    private final Vector3f spanMiddle = new Vector3f();
    /** How near and how far in front of the camera each of the frame's lights reaches, in blocks, as measured. */
    private final float[] nearDepth = new float[MAX_LIGHTS];
    private final float[] farDepth = new float[MAX_LIGHTS];
    /** Whether the lights written last show on every surface alike ({@link #surfacesAlike}). */
    private boolean surfacesAlike;
    /**
     * Whether one of them lies aboard a ship, and whether those that may reach far hang in more than one light, without
     * which their boxes need not be compared.
     */
    private boolean aboardShip;
    private boolean farTexelsDiffer;
    /**
     * How many of them may reach past {@link GameLightGrid#FADES_FROM}, the lightmap texel each hangs in, and the box
     * each may light, its stretch grown by its reach and {@link #SURFACE_MARGIN}, in blocks from the camera along the
     * world's axes: least x, y and z, then most. The view turns and moves those places alike, so a place two boxes
     * share in view space they share here.
     */
    private int farLights;
    private final int[] farTexels = new int[MAX_LIGHTS];
    private final float[] farBoxes = new float[MAX_LIGHTS * BOX_FLOATS];

    /** Whether a light written last shines through a mask. */
    boolean anyMasked() {
        return anyMasked;
    }

    /** Lights shining through no mask. */
    public LightBlocks() {
        this(Masks.NONE);
    }

    /** Lights shining through the masks whose images {@code images} holds. */
    public LightBlocks(Masks images) {
        this.images = images;
    }

    private static LightVolume[] volumes() {
        LightVolume[] made = new LightVolume[MAX_LIGHTS];
        for (int at = 0; at < MAX_LIGHTS; at++) {
            made[at] = new LightVolume();
        }
        return made;
    }

    private static Vector3f[] vectors() {
        Vector3f[] made = new Vector3f[MAX_LIGHTS];
        for (int at = 0; at < MAX_LIGHTS; at++) {
            made[at] = new Vector3f();
        }
        return made;
    }

    /**
     * Writes the frame's block in rows of four: (width, height, light count, depth already 0 to 1 rather than
     * OpenGL's -1 to 1), ({@code farDepth}, any light with shadows, what the scene holds as {@code SCENE_} bits, the
     * entries' ({@link VisibilityVolumes#entryBits}), {@link #COUNTED}, {@link #ABOARD_SOURCES} and past
     * {@link #SPACING_SHIFT} the light spacing, the mask's place in the volumes' texture),
     * the inverse of {@code modelView}, (the camera's place in its block, the down face's shade), (the camera's block
     * modulo the {@link GameLightGrid}'s edge, the up face's shade), then the tiles ({@link TiledLights#writeFrame}),
     * the mask's row, as {@code entries} last ordered the lights, the bins ({@link TiledLights#writeBins}), and
     * ({@code planeSnap}, as {@link GpuFacts#planeSnap}, then the table of the blocks lights standing in lie in:
     * {@link OwnBlocks#writeFrame}), then each light's share of its blocks' game light, as last written, a byte each,
     * the first light's the lowest of the first int, then each light's stand-in box ({@link #boxCorner}), then each
     * light's count, 16 bits each, the first light's the lower half of the first int, then each light's blocks aboard
     * a ship ({@link #writeSource}), then the lights shining through a mask, a bit each, and each light's mask
     * ({@link #writeMask}), which a frame without any leaves out.
     */
    public void writeFrame(ByteBuffer into, int width, int height, int count, boolean depthZeroToOne,
        float farDepth, boolean shadows, int scene, Matrix4fc modelView, Vec3 camera, float faceShadeDown,
        float faceShadeUp, TiledLights tiled, ShadowEntries entries, float planeSnap, OwnBlocks ownBlocks) {
        into.putFloat(width).putFloat(height).putInt(count).putInt(depthZeroToOne ? 1 : 0).putFloat(farDepth);
        into.putInt(shadows ? 1 : 0).putInt(scene | (counted ? COUNTED : 0) | (aboardSources ? ABOARD_SOURCES : 0))
            .putInt(entries.maskPlace());
        modelView.invert(viewToWorld);
        for (int column = 0; column < 4; column++) {
            into.putFloat(viewToWorld.get(column, 0)).putFloat(viewToWorld.get(column, 1))
                .putFloat(viewToWorld.get(column, 2)).putFloat(viewToWorld.get(column, 3));
        }
        into.putFloat((float) (camera.x - Math.floor(camera.x))).putFloat((float) (camera.y - Math.floor(camera.y)))
            .putFloat((float) (camera.z - Math.floor(camera.z))).putFloat(faceShadeDown);
        into.putFloat(inGameLightGrid(camera.x)).putFloat(inGameLightGrid(camera.y)).putFloat(inGameLightGrid(camera.z))
            .putFloat(faceShadeUp);
        tiled.writeFrame(into);
        entries.writeMask(into);
        tiled.writeBins(into);
        into.putFloat(planeSnap);
        ownBlocks.writeFrame(into, tiled.rows());
        for (int light = 0; light < MAX_LIGHTS; light += Integer.BYTES) {
            into.putInt(parts[light] | parts[light + 1] << Byte.SIZE | parts[light + 2] << 2 * Byte.SIZE
                | parts[light + 3] << 3 * Byte.SIZE);
        }
        for (int corner : boxes) {
            into.putInt(corner);
        }
        for (int light = 0; light < MAX_LIGHTS; light += 2) {
            into.putInt(counts[light] | counts[light + 1] << Short.SIZE);
        }
        for (int source : sources) {
            into.putInt(source);
        }
        for (int word : masked) {
            into.putInt(word);
        }
        for (int at = 0; anyMasked && at < masks.length; at++) {
            into.putInt(masks[at]);
        }
    }

    /** A camera coordinate's block modulo the edge of the game light grid's window, from 0 up. */
    private static float inGameLightGrid(double coordinate) {
        return Math.floorMod((int) Math.floor(coordinate), GameLightGrid.WINDOW_BLOCKS);
    }

    /**
     * Writes the lights' block, and each light's entry from {@code entries} in the same place in the shadows' block,
     * for the lights with anything within reach in front of the camera and inside the screen's side planes where it is
     * known, at most {@link #MAX_LIGHTS}, laid out in {@code tiled} over the screen and in its bins of depth: those
     * reaching round the camera first, the rest nearest first, so a bin's lights share few of the tiles' words; how
     * many it wrote. A light is four vec4s in view space:
     * (one end, reach), (other end, inner cone's cosine), (color times intensity and fade, the lightmap texel from
     * {@code gameLight}, plus {@link #ABOARD_SHIP} aboard a ship and, unless {@code standInTakenOver} is negative, as
     * for a light not placed standing in, {@link #STANDS_IN} times its marks for standing in), (facing, zero for
     * every way, outer cone's cosine); both cosines are {@link #OPEN_CONE_COSINE} without a cone. A segment whose
     * color runs has its brighter end's color written, and the other end in its second w ({@link #runningColors}).
     * One standing in aboard a ship has its blocks there noted from {@code aboard} for the frame's block.
     * Each light lies where {@code ends} draws it, its ends taken relative to {@code camera} in doubles first, so a
     * light far out keeps its place.
     */
    public int writeLights(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries, Matrix4fc modelView,
        Vec3 camera, List<? extends DrawnLight> lights, Ends ends, ToIntFunction<? super DrawnLight> gameLight,
        ToDoubleFunction<? super DrawnLight> standInTakenOver, Sources aboard, TiledLights tiled,
        ScreenBounds screen) {
        tiled.clear();
        counted = false;
        aboardSources = false;
        anyMasked = false;
        Arrays.fill(masked, 0);
        aboardShip = false;
        farTexelsDiffer = false;
        farLights = 0;
        int round = 0;
        int listedCount = 0;
        for (int at = 0; at < lights.size(); at++) {
            DrawnLight light = lights.get(at);
            LightVolume volume = volumes[at];
            double[] drawnAt = worldEnds[at];
            ends.into(light, drawnAt);
            boolean onScreen = measure(volume, light, drawnAt, modelView, camera, viewFirst[at], viewSecond[at], aim);
            if (light.standInBox() == null) {
                onScreen = onScreen
                    && !screen.outside(viewFirst[at], viewSecond[at], light.reach() + LightVolume.BOB_MARGIN);
            } else {
                boolean held = boxHeld(light, standInTakenOver.applyAsDouble(light), camera);
                float radius = light.reach() + measureSpan(light, drawnAt, modelView, camera) + (held ? BOX_SLACK : 0F);
                onScreen = volume.measure(spanMiddle, spanMiddle, radius)
                    && !screen.outside(spanMiddle, spanMiddle, radius + LightVolume.BOB_MARGIN);
            }
            wrote[at] = onScreen;
            listed[at] = onScreen && !volume.wholeScreen();
            nearDepth[at] = volume.nearDepth();
            farDepth[at] = volume.depth();
            if (listed[at]) {
                float middle = (nearDepth[at] + farDepth[at]) / 2;
                byDepth[listedCount++] = (long) Float.floatToIntBits(middle) << Integer.SIZE | at;
            } else if (onScreen) {
                roundCamera[round++] = at;
                tiled.addRoundCamera();
            }
        }
        entries.order(lights, roundCamera, round);
        int written = 0;
        for (int at = 0; at < round; at++) {
            write(lightsInto, shadowsInto, entries, modelView, camera, lights.get(roundCamera[at]), roundCamera[at],
                written++, tiled, gameLight, standInTakenOver, aboard);
        }
        Arrays.sort(byDepth, 0, listedCount);
        for (int place = 0; place < listedCount; place++) {
            int at = (int) byDepth[place];
            tiled.addListed(volumes[at]);
            write(lightsInto, shadowsInto, entries, modelView, camera, lights.get(at), at, written++, tiled,
                gameLight, standInTakenOver, aboard);
        }
        tiled.lay(screen);
        surfacesAlike = !aboardShip && (!farTexelsDiffer || farLightsKeepApart());
        return tiled.lights();
    }

    /**
     * Writes a light, the {@code at}th of the frame's as measured, into the lights' block and the shadows' as the
     * {@code index}th, and puts it in its bins of depth.
     */
    private void write(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries, Matrix4fc modelView,
        Vec3 camera, DrawnLight light, int at, int index, TiledLights tiled,
        ToIntFunction<? super DrawnLight> gameLight, ToDoubleFunction<? super DrawnLight> standInTakenOver,
        Sources aboard) {
        double takenOver = standInTakenOver.applyAsDouble(light);
        int texel = gameLight.applyAsInt(light);
        int start = lightsInto.position();
        writeLight(lightsInto, light, modelView, viewFirst[at], viewSecond[at], facing,
            marked(light, texel, takenOver));
        parts[index] = Math.round(light.blockPart() * DrawnLight.PART_STEPS);
        counts[index] = Math.round(light.countsAs() * DrawnLight.PART_STEPS);
        counted |= counts[index] > DrawnLight.PART_STEPS;
        boolean onShip = light.ship() != null;
        writeBox(light, index, camera, takenOver);
        int sourceLevel = takenOver >= 0 && onShip ? aboard.into(light, sourceEnds) : 0;
        aboardSources |= sourceLevel > 0;
        writeSource(index, camera, sourceLevel);
        writeMask(index, light, modelView);
        noteSurfaces(light, at, camera, texel, lightsInto.getFloat(start + REACH_AT));
        entries.write(shadowsInto, light);
        tiled.bin(index, nearDepth[at], farDepth[at], takenOver >= 0);
        tiled.cut(index, volumes[at]);
    }

    /**
     * Puts a light's span, its stretch at {@code ends} with its stand-in box ({@link DrawnLight#spanned}), in view
     * space as a ball: its middle into {@link #spanMiddle}, and how far past its reach the ball reaches, in blocks.
     */
    private float measureSpan(DrawnLight light, double[] ends, Matrix4fc modelView, Vec3 camera) {
        light.spanned(ends, spanned);
        double halfX = (spanned[3] - spanned[0]) / 2;
        double halfY = (spanned[4] - spanned[1]) / 2;
        double halfZ = (spanned[5] - spanned[2]) / 2;
        modelView.transformPosition(spanMiddle.set(spanned[0] + halfX - camera.x, spanned[1] + halfY - camera.y,
            spanned[2] + halfZ - camera.z));
        return (float) Math.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ);
    }

    /**
     * Notes the stand-in box of the light written {@code index}th for the shader, where it holds it
     * ({@link #boxHeld}); else none.
     */
    private void writeBox(DrawnLight light, int index, Vec3 camera, double takenOver) {
        boolean held = boxHeld(light, takenOver, camera);
        BlockBox box = light.standInBox();
        boxes[2 * index] = held ? cornerFrom(box.minX(), box.minY(), box.minZ(), camera) | BOX_HELD : 0;
        boxes[2 * index + 1] = held ? cornerFrom(box.maxX(), box.maxY(), box.maxZ(), camera) : 0;
    }

    /**
     * Whether the shader holds a light's stand-in box: it stands in, {@code takenOver} not below 0, off a ship, and
     * the box lies within {@link #BOX_BIAS} of the camera's block.
     */
    private static boolean boxHeld(DrawnLight light, double takenOver, Vec3 camera) {
        BlockBox box = takenOver >= 0 && light.ship() == null ? light.standInBox() : null;
        return box != null && cornerFrom(box.minX(), box.minY(), box.minZ(), camera) >= 0
            && cornerFrom(box.maxX(), box.maxY(), box.maxZ(), camera) >= 0;
    }

    /** {@link #boxCorner} of a corner block in the world, taken from the camera's block. */
    private static int cornerFrom(int x, int y, int z, Vec3 camera) {
        return boxCorner(x - (int) Math.floor(camera.x), y - (int) Math.floor(camera.y),
            z - (int) Math.floor(camera.z));
    }

    /**
     * Notes the blocks aboard a ship of the light written {@code index}th for the shader, their brightest {@code level}
     * and their ends as {@link #sourceEnds} holds them: the six numbers in {@link #SOURCE_STEPS} from the camera's
     * block, 16 bits each, two to an int, the first in its lower half, then the level; all zeros for none.
     */
    private void writeSource(int index, Vec3 camera, int level) {
        for (int part = 0; part < AXES; part++) {
            sources[4 * index + part] = level == 0 ? 0
                : sourceStep(2 * part, camera) & 0xFFFF | sourceStep(2 * part + 1, camera) << Short.SIZE;
        }
        sources[4 * index + AXES] = level;
    }

    /**
     * Notes the mask of the light written {@code index}th, a spot light whose image is held; else none. Its image's up
     * goes into view space by the matrix its aim does, so the two stay square.
     */
    private void writeMask(int index, DrawnLight light, Matrix4fc modelView) {
        SpotMask mask = light.mask();
        int place = mask == null ? Masks.NOT_HELD : images.place(light);
        if (place == Masks.NOT_HELD) {
            return;
        }
        anyMasked = true;
        masked[index / Integer.SIZE] |= 1 << index % Integer.SIZE;
        float tangent = (float) Math.tan(Math.toRadians(mask.angle().orElseThrow()));
        modelView.transformDirection(maskUp.set(light.maskUpX(), light.maskUpY(), light.maskUpZ())).div(tangent);
        masks[4 * index] = Float.floatToRawIntBits(maskUp.x);
        masks[4 * index + 1] = Float.floatToRawIntBits(maskUp.y);
        masks[4 * index + 2] = Float.floatToRawIntBits(maskUp.z);
        masks[4 * index + 3] = place | Math.round(mask.outside() * DrawnLight.PART_STEPS) << MASK_OUTSIDE_SHIFT;
    }

    /** Whether the light last written {@code index}th shines through a mask whose image is held. */
    boolean masked(int index) {
        return (masked[index / Integer.SIZE] >> index % Integer.SIZE & 1) != 0;
    }

    /** One of {@link #sourceEnds}' six numbers in {@link #SOURCE_STEPS} from the camera's block, held to 16 bits. */
    private int sourceStep(int at, Vec3 camera) {
        int axis = at % AXES;
        double block = Math.floor(axis == 0 ? camera.x : axis == 1 ? camera.y : camera.z);
        return Math.clamp(Math.round((sourceEnds[at] - block) * SOURCE_STEPS), Short.MIN_VALUE, Short.MAX_VALUE);
    }

    /**
     * A box's corner block from the camera's block as the shader reads it, ten bits an axis from x up, each shifted by
     * {@link #BOX_BIAS}; -1 where an axis lies out of reach of the bits.
     */
    static int boxCorner(int x, int y, int z) {
        int axisMost = (1 << BOX_AXIS_BITS) - 1;
        int shiftedX = x + BOX_BIAS;
        int shiftedY = y + BOX_BIAS;
        int shiftedZ = z + BOX_BIAS;
        if (Math.min(shiftedX, Math.min(shiftedY, shiftedZ)) < 0
            || Math.max(shiftedX, Math.max(shiftedY, shiftedZ)) > axisMost) {
            return -1;
        }
        return shiftedX | shiftedY << BOX_AXIS_BITS | shiftedZ << 2 * BOX_AXIS_BITS;
    }

    /**
     * The place among the frame's lights of the one last written {@code index}th, of which {@code round} came first as
     * reaching round the camera.
     */
    int placeOf(int index, int round) {
        return index < round ? roundCamera[index] : (int) byDepth[index - round];
    }

    /** The part of the screen the light at that place among the frame's lights reaches, as last measured. */
    LightVolume volume(int place) {
        return volumes[place];
    }

    /** Where the first end of the light at that place among the frame's lights lies in view space, as measured. */
    Vector3fc viewPlace(int place) {
        return viewFirst[place];
    }

    /** Hands {@code into} each of the frame's lights last written, among {@code lights}, with its ends as drawn. */
    void forEachWritten(List<? extends DrawnLight> lights, BiConsumer<DrawnLight, double[]> into) {
        for (int at = 0; at < lights.size(); at++) {
            if (wrote[at]) {
                into.accept(lights.get(at), worldEnds[at]);
            }
        }
    }

    /**
     * Notes what of a light written, the {@code at}th as measured, decides whether every light shows on every surface
     * alike ({@link #surfacesAlike}): whether it lies aboard a ship, and, where it may reach past
     * {@link GameLightGrid#FADES_FROM} as far as written for the shader, {@code reach}, the lightmap texel it hangs in,
     * {@code texel}, and the box it may light, from {@code camera}.
     */
    private void noteSurfaces(DrawnLight light, int at, Vec3 camera, int texel, float reach) {
        double[] ends = worldEnds[at];
        aboardShip |= light.ship() != null;
        if (Math.max(viewFirst[at].length(), viewSecond[at].length()) + reach + SURFACE_MARGIN
            <= GameLightGrid.FADES_FROM) {
            return;
        }
        farTexelsDiffer |= farLights > 0 && farTexels[0] != texel;
        farTexels[farLights] = texel;
        float grown = reach + SURFACE_MARGIN;
        int box = farLights++ * BOX_FLOATS;
        farBoxes[box] = (float) (Math.min(ends[0], ends[3]) - camera.x) - grown;
        farBoxes[box + 1] = (float) (Math.min(ends[1], ends[4]) - camera.y) - grown;
        farBoxes[box + 2] = (float) (Math.min(ends[2], ends[5]) - camera.z) - grown;
        farBoxes[box + 3] = (float) (Math.max(ends[0], ends[3]) - camera.x) + grown;
        farBoxes[box + 4] = (float) (Math.max(ends[1], ends[4]) - camera.y) + grown;
        farBoxes[box + 5] = (float) (Math.max(ends[2], ends[5]) - camera.z) + grown;
    }

    /**
     * Whether no two of the lights that may reach past {@link GameLightGrid#FADES_FROM} and hang in different light may
     * light one place, their boxes apart, so that no pixel there takes both.
     */
    boolean farLightsKeepApart() {
        for (int at = 1; at < farLights; at++) {
            if (meetsOneApart(at)) {
                return false;
            }
        }
        return true;
    }

    /** Whether the box of the {@code at}th far light meets that of one before it hanging in other light. */
    private boolean meetsOneApart(int at) {
        for (int before = 0; before < at; before++) {
            if (farTexels[before] != farTexels[at] && boxesMeet(at * BOX_FLOATS, before * BOX_FLOATS)) {
                return true;
            }
        }
        return false;
    }

    /** Whether two far lights' boxes, from those places in {@link #farBoxes}, meet. */
    private boolean boxesMeet(int one, int other) {
        for (int axis = 0; axis < AXES; axis++) {
            boolean apart = farBoxes[one + axis] > farBoxes[other + AXES + axis]
                || farBoxes[other + axis] > farBoxes[one + AXES + axis];
            if (apart) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether the lights written last show on every surface alike, so the stand-in shader works a pixel's surface out
     * once ({@link ShaderContract#SURFACE_PER_LIGHT_DEFINE}): the shader gives every light the grid's light but for one
     * aboard a ship and past {@link GameLightGrid#FADES_FROM}, so none may lie aboard a ship and no two that may reach
     * that far and hang in different light may light one place.
     */
    public boolean surfacesAlike() {
        return surfacesAlike;
    }

    /**
     * Whether the lights written last show alike on every surface nearer the camera than {@link #ONCE_WITHIN}, where
     * the shader gives every light the grid's light: none lies aboard a ship.
     */
    public boolean surfacesAlikeNear() {
        return !aboardShip;
    }

    /**
     * The game's light where a light hangs, its lightmap texel {@code texel}, marked with how far the light has taken
     * its blocks' game light over, {@code takenOver}, and its fade (see {@link #STANDS_IN}), whole for
     * {@link #KEPT_WHOLE}; unmarked for {@code takenOver} below 0, a light not placed standing in.
     */
    private static int marked(DrawnLight light, int texel, double takenOver) {
        if (takenOver < 0) {
            return texel;
        }
        float fade = takenOver >= KEPT_WHOLE ? 1F : Math.min(Math.max(light.fade(), 0F), 1F);
        int marks = 1 + (int) Math.round(Math.min(takenOver, 1.0) * STAND_IN_STEPS)
            + (STAND_IN_STEPS + 1) * Math.round(fade * STAND_IN_FADE_STEPS);
        return texel + STANDS_IN * marks;
    }

    /**
     * A segment's second w, as bits, for a color running from {@code start} to {@code end}, 0xRRGGBB: {@link
     * #COLORS_RUN}, {@link #SECOND_BRIGHTER} where the second end is the brighter in its brightest channel, whose
     * color is written, and the other end in the low 24 bits, each channel against that brightest, as fine as its own.
     */
    static int runningColors(int start, int end) {
        boolean secondBrighter = brightest(end) > brightest(start);
        int brighter = brightest(secondBrighter ? end : start);
        int other = secondBrighter ? start : end;
        int against = 0;
        for (int shift = 0; shift <= TOP_CHANNEL_SHIFT; shift += CHANNEL_WIDTH) {
            against |= Math.round((other >> shift & CHANNEL_BITS) * (float) CHANNEL_BITS / Math.max(brighter, 1))
                << shift;
        }
        return COLORS_RUN | (secondBrighter ? SECOND_BRIGHTER : 0) | against;
    }

    /** A 0xRRGGBB color's brightest channel, from 0 to 255. */
    private static int brightest(int rgb) {
        return Math.max(rgb >> TOP_CHANNEL_SHIFT & CHANNEL_BITS,
            Math.max(rgb >> CHANNEL_WIDTH & CHANNEL_BITS, rgb & CHANNEL_BITS));
    }

    /**
     * Measures a light's part of the screen into {@code volume}, a spot light's by its cone, the light lying at
     * {@code ends} ({@link Ends}); false when it lights nothing on screen. Its ends go into {@code first} and
     * {@code second} in view space, each taken relative to the camera in doubles first, and a spot light's aim into
     * {@code aim}.
     */
    static boolean measure(LightVolume volume, DrawnLight light, double[] ends, Matrix4fc modelView, Vec3 camera,
        Vector3f first, Vector3f second, Vector3f aim) {
        modelView.transformPosition(first.set(ends[0] - camera.x, ends[1] - camera.y, ends[2] - camera.z));
        modelView.transformPosition(second.set(ends[3] - camera.x, ends[4] - camera.y, ends[5] - camera.z));
        if (!light.hasCone()) {
            return volume.measure(first, second, light.reach());
        }
        modelView.transformDirection(aim.set(light.facingX(), light.facingY(), light.facingZ()));
        return volume.measureCone(first, aim, light.reach(), light.coneOuter(), light.lens());
    }

    /**
     * One light's four vec4s, its ends already in view space and {@code gameLightTexel} the game's light where it
     * hangs; {@code facing} is turned into view space here.
     */
    private static void writeLight(ByteBuffer into, DrawnLight light, Matrix4fc modelView, Vector3f first,
        Vector3f second, Vector3f facing, int gameLightTexel) {
        putVec4(into, first, packedReach(light.reach(), light.falloff()));
        int color = light.color();
        if (light.colorsRun()) {
            int running = runningColors(color, light.endColor());
            color = (running & SECOND_BRIGHTER) != 0 ? light.endColor() : color;
            putVec4(into, second, Float.intBitsToFloat(running));
        } else {
            putVec4(into, second, coneCosine(light, light.coneInner()));
        }
        float strength = light.intensity() * light.fade() * BRIGHTNESS;
        into.putFloat(DrawnLight.red(color) * strength).putFloat(DrawnLight.green(color) * strength)
            .putFloat(DrawnLight.blue(color) * strength)
            .putFloat(gameLightTexel + (light.ship() == null ? 0 : ABOARD_SHIP));
        modelView.transformDirection(facing.set(light.facingX(), light.facingY(), light.facingZ()));
        putVec4(into, facing, coneCosine(light, light.coneOuter()));
    }

    /**
     * A light's reach as the shader's {@code luminelFalloff} reads it: its low 8 bits, at most 2^-15 of it, give way to
     * how far below {@link #DISTANCE_FALLOFF} the light's falloff takes it, 0 for a falloff of 1. Equal steps of the
     * falloff dim a light halfway to its reach by equal shares.
     */
    static float packedReach(float reach, float falloff) {
        int gentler = (int) Math.round(
            GENTLER_STEPS * (DIMMER_HALFWAY - Math.pow(DIMMER_HALFWAY, falloff)) / (DIMMER_HALFWAY - 1));
        return Float.intBitsToFloat(Float.floatToRawIntBits(reach) & ~GENTLER_STEPS | gentler);
    }

    /** The cosine of the half-angle of one of a light's cones, or {@link #OPEN_CONE_COSINE} for a light without. */
    static float coneCosine(DrawnLight light, float angle) {
        return light.hasCone() ? (float) Math.cos(angle) : OPEN_CONE_COSINE;
    }

    private static void putVec4(ByteBuffer into, Vector3f xyz, float w) {
        into.putFloat(xyz.x).putFloat(xyz.y).putFloat(xyz.z).putFloat(w);
    }
}
