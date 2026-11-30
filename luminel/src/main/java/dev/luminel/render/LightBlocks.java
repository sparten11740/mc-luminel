package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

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
    /**
     * The frame's block in bytes: a vec2 (8), three ints and a float (4 each), padded to a vec4's boundary (32), a
     * mat4 (64), a vec3 and a float (16), a vec3 and a float (16), the tiles' three rows of four
     * ({@link TiledLights#writeFrame}), the mask's row of four ints, the bins' rows with the lights standing in
     * ({@link TiledLights#writeBins}), and the plane bound's row (16).
     */
    public static final int FRAME_BYTES = 192 + TiledLights.BINS_BYTES + 16;
    /** One light in the lights' block in bytes: four vec4s (each end, the colour, the facing). */
    public static final int LIGHT_BYTES = 64;
    /** Where a light's reach lies in its four vec4s, in bytes: its first end's w, which the shader reaches by. */
    static final int REACH_AT = 3 * Float.BYTES;
    /** The lights' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The quad's block in bytes: two vec4s (its rectangle, where it is set up). */
    public static final int QUAD_BYTES = 32;
    /**
     * How bright a light is drawn against its colour and intensity, so a room's walls keep their nearest light's colour
     * short of white; its strength for standing in is not scaled, so it replaces only part of its blocks' game light.
     */
    public static final float BRIGHTNESS = 0.6F;
    /** How tightly a light's strength gathers about its source within its reach: the shader's falloff constant. */
    public static final float DISTANCE_FALLOFF = 16F;
    /** The cosine written for both cones of a light without one; the shader's {@code LUMINEL_OPEN_CONE}. */
    static final float OPEN_CONE_COSINE = -1F;
    /**
     * The bit of a segment's second w, its inner cone's place, marking its colour as running from one end to the
     * other: as a float that w is then 2 or more, never a denormal and past any cone's cosine. The shader's
     * {@code LUMINEL_COLOURS_RUN}.
     */
    static final int COLOURS_RUN = 0x40000000;
    /** Another, set where the colour written is the second end's, the brighter; {@code LUMINEL_SECOND_BRIGHTER}. */
    static final int SECOND_BRIGHTER = 0x01000000;
    /** The bits of one channel of a 0xRRGGBB colour, how far apart each channel's bits lie, and red's place. */
    private static final int CHANNEL_BITS = 0xFF;
    private static final int CHANNEL_WIDTH = 8;
    private static final int TOP_CHANNEL_SHIFT = 16;
    /**
     * Added to the lightmap texel in a light's colour w, past every texel (16 by 16), for a light aboard one of Sable's
     * ships: the shader then takes the surfaces it lights to lie in the light where it hangs, the plot's light being
     * outside the grid round the camera.
     */
    static final int ABOARD_SHIP = GameLight.LEVELS * GameLight.LEVELS;
    /**
     * Added to the colour's w too for a light placed standing in: once, once more for each step of how far it has
     * taken its blocks' game light over, and {@code STAND_IN_STEPS + 1} times for each step of its fade; the shader's
     * {@code LUMINEL_STANDS_IN}.
     */
    static final int STANDS_IN = 2 * ABOARD_SHIP;
    /** The steps how far a light has taken its block's game light over is written in, as the shader's. */
    static final int STAND_IN_STEPS = 63;
    /**
     * The steps a standing-in light's fade is written in, as the shader's, which takes its strength at a place, its
     * colour there times intensity in its brightest channel, from its colour written over that fade and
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
     * How near a light placed standing in may lie to a surface, in blocks from its stretch, for the shader to ask
     * whether it lies in that surface's block, even past its reach: the root of the shader's {@code IN_BLOCK_SQUARED}.
     * Such a light's bins reach that far too.
     */
    static final float IN_BLOCK = 2F;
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
     * The play tests' bit having the pass read every block's texel of the game light's grids, as before neighbours
     * sharing a texel shared its read; the shader's {@code LUMINEL_EVERY_TEXEL}.
     */
    static final int EVERY_TEXEL = 64;
    /**
     * A bit saying a light's volume this frame holds a colour a cell, so a light's hue looks its volume up only then;
     * the shader's {@code LUMINEL_VOLUMES_COLOURED}.
     */
    static final int VOLUMES_COLOURED = 128;
    /** A bit saying a light this frame has a ship entry, looked up only then; the shader's LUMINEL_SHIP_ENTRIES. */
    static final int SHIP_ENTRIES = 256;
    /**
     * A bit saying a stand-in frame is split by distance ({@link #surfacesAlikeNear}): its once variant draws only the
     * pixels nearer than {@link #ONCE_WITHIN}; the shader's {@code LUMINEL_SURFACES_SPLIT}.
     */
    static final int SURFACES_SPLIT = 512;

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

    private final LightVolume volume = new LightVolume();
    /** A light's facing in view space, and a spot light's aim, as it is measured and written. */
    private final Vector3f facing = new Vector3f();
    private final Vector3f aim = new Vector3f();
    private final Matrix4f viewToWorld = new Matrix4f();
    /** Whether each of the frame's lights is listed by tile, noted as it is measured. */
    private final boolean[] listed = new boolean[MAX_LIGHTS];
    /** The frame's lights reaching round the camera, by their places among its lights. */
    private final int[] roundCamera = new int[MAX_LIGHTS];
    /** Each of the frame's lights' ends in world blocks and in view space, as measured. */
    private final double[][] worldEnds = new double[MAX_LIGHTS][2 * AXES];
    private final Vector3f[] viewFirst = vectors();
    private final Vector3f[] viewSecond = vectors();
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

    private static Vector3f[] vectors() {
        Vector3f[] made = new Vector3f[MAX_LIGHTS];
        for (int at = 0; at < MAX_LIGHTS; at++) {
            made[at] = new Vector3f();
        }
        return made;
    }

    /**
     * Writes the frame's block in rows of four: (width, height, light count, depth already 0 to 1 rather than
     * OpenGL's -1 to 1), ({@code farDepth}, any light with shadows, what the scene holds as {@code SCENE_} bits and
     * the entries' ({@link VisibilityVolumes#entryBits}), the mask's place in the volumes' texture), the
     * inverse of {@code modelView}, (the camera's place in its block, the down face's shade), (the camera's block
     * modulo the {@link GameLightGrid}'s edge, the up face's shade), then the tiles ({@link TiledLights#writeFrame}),
     * the mask's row, as {@code entries} last ordered the lights, the bins ({@link TiledLights#writeBins}), and
     * ({@code planeSnap}, as {@link GpuFacts#planeSnap}, three unused ints).
     */
    public void writeFrame(ByteBuffer into, int width, int height, int count, boolean depthZeroToOne,
        float farDepth, boolean shadows, int scene, Matrix4fc modelView, Vec3 camera, float faceShadeDown,
        float faceShadeUp, TiledLights tiled, ShadowEntries entries, float planeSnap) {
        into.putFloat(width).putFloat(height).putInt(count).putInt(depthZeroToOne ? 1 : 0).putFloat(farDepth);
        into.putInt(shadows ? 1 : 0).putInt(scene).putInt(entries.maskPlace());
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
        into.putFloat(planeSnap).putInt(0).putInt(0).putInt(0);
    }

    /** A camera coordinate's block modulo the edge of the game light grid's window, from 0 up. */
    private static float inGameLightGrid(double coordinate) {
        return Math.floorMod((int) Math.floor(coordinate), GameLightGrid.WINDOW_BLOCKS);
    }

    /**
     * Writes the lights' block, and each light's entry from {@code entries} in the same place in the shadows' block,
     * for the lights with anything within reach in front of the camera and inside the screen's side planes where it is
     * known, at most {@link #MAX_LIGHTS}, laid out in {@code tiled} over the screen and in its bins of depth: those
     * reaching round the camera first; how many it wrote. A light is four vec4s in view space:
     * (one end, reach), (other end, inner cone's cosine), (colour times intensity and fade, the lightmap texel from
     * {@code gameLight}, plus {@link #ABOARD_SHIP} aboard a ship and, unless {@code standInTakenOver} is negative, as
     * for a light not placed standing in, {@link #STANDS_IN} times its marks for standing in), (facing, zero for
     * every way, outer cone's cosine); both cosines are {@link #OPEN_CONE_COSINE} without a cone. A segment whose
     * colour runs has its brighter end's colour written, and the other end in its second w ({@link #runningColours}).
     * Each light lies where {@code ends} draws it, its ends taken relative to {@code camera} in doubles first, so a
     * light far out keeps its place.
     */
    public int writeLights(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries, Matrix4fc modelView,
        Vec3 camera, List<? extends DrawnLight> lights, Ends ends, ToIntFunction<? super DrawnLight> gameLight,
        ToDoubleFunction<? super DrawnLight> standInTakenOver, TiledLights tiled, ScreenBounds screen) {
        tiled.clear();
        aboardShip = false;
        farTexelsDiffer = false;
        farLights = 0;
        int round = 0;
        for (int at = 0; at < lights.size(); at++) {
            DrawnLight light = lights.get(at);
            double[] drawnAt = worldEnds[at];
            ends.into(light, drawnAt);
            boolean onScreen = measure(volume, light, drawnAt, modelView, camera, viewFirst[at], viewSecond[at], aim)
                && !screen.outside(viewFirst[at], viewSecond[at], light.reach() + LightVolume.BOB_MARGIN);
            listed[at] = onScreen && !volume.wholeScreen();
            nearDepth[at] = volume.nearDepth();
            farDepth[at] = volume.depth();
            if (listed[at]) {
                tiled.addListed(volume);
            } else if (onScreen) {
                roundCamera[round++] = at;
                tiled.addRoundCamera();
            }
        }
        entries.order(lights, roundCamera, round);
        int written = 0;
        for (int at = 0; at < round; at++) {
            write(lightsInto, shadowsInto, entries, modelView, camera, lights.get(roundCamera[at]), roundCamera[at],
                written++, tiled, gameLight, standInTakenOver);
        }
        for (int at = 0; at < lights.size(); at++) {
            if (listed[at]) {
                write(lightsInto, shadowsInto, entries, modelView, camera, lights.get(at), at, written++, tiled,
                    gameLight, standInTakenOver);
            }
        }
        tiled.lay(screen);
        surfacesAlike = !aboardShip && (!farTexelsDiffer || farLightsKeepApart());
        return tiled.lights();
    }

    /**
     * Writes a light, the {@code at}th of the frame's as measured, into the lights' block and the shadows' as the
     * {@code index}th, and puts it in its bins of depth: a light placed standing in as far as {@link #IN_BLOCK} from
     * its stretch, if its reach is shorter.
     */
    private void write(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries, Matrix4fc modelView,
        Vec3 camera, DrawnLight light, int at, int index, TiledLights tiled,
        ToIntFunction<? super DrawnLight> gameLight, ToDoubleFunction<? super DrawnLight> standInTakenOver) {
        double takenOver = standInTakenOver.applyAsDouble(light);
        int texel = gameLight.applyAsInt(light);
        int start = lightsInto.position();
        writeLight(lightsInto, light, modelView, viewFirst[at], viewSecond[at], facing,
            marked(light, texel, takenOver));
        noteSurfaces(light, at, camera, texel, lightsInto.getFloat(start + REACH_AT));
        entries.write(shadowsInto, light);
        boolean standsIn = takenOver >= 0;
        float near = nearDepth[at];
        float far = farDepth[at];
        if (standsIn) {
            float aside = IN_BLOCK + LightVolume.BOB_MARGIN;
            near = Math.min(near, Math.min(-viewFirst[at].z, -viewSecond[at].z) - aside);
            far = Math.max(far, Math.max(-viewFirst[at].z, -viewSecond[at].z) + aside);
        }
        tiled.bin(index, near, far, standsIn);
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
     * A segment's second w, as bits, for a colour running from {@code start} to {@code end}, 0xRRGGBB: {@link
     * #COLOURS_RUN}, {@link #SECOND_BRIGHTER} where the second end is the brighter in its brightest channel, whose
     * colour is written, and the other end in the low 24 bits, each channel against that brightest, as fine as its own.
     */
    static int runningColours(int start, int end) {
        boolean secondBrighter = brightest(end) > brightest(start);
        int brighter = brightest(secondBrighter ? end : start);
        int other = secondBrighter ? start : end;
        int against = 0;
        for (int shift = 0; shift <= TOP_CHANNEL_SHIFT; shift += CHANNEL_WIDTH) {
            against |= Math.round((other >> shift & CHANNEL_BITS) * (float) CHANNEL_BITS / Math.max(brighter, 1))
                << shift;
        }
        return COLOURS_RUN | (secondBrighter ? SECOND_BRIGHTER : 0) | against;
    }

    /** A 0xRRGGBB colour's brightest channel, from 0 to 255. */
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
        return volume.measureCone(first, aim, light.reach(), light.coneOuter());
    }

    /**
     * One light's four vec4s, its ends already in view space and {@code gameLightTexel} the game's light where it
     * hangs; {@code facing} is turned into view space here.
     */
    private static void writeLight(ByteBuffer into, DrawnLight light, Matrix4fc modelView, Vector3f first,
        Vector3f second, Vector3f facing, int gameLightTexel) {
        putVec4(into, first, light.reach());
        int colour = light.colour();
        if (light.coloursRun()) {
            int running = runningColours(colour, light.endColour());
            colour = (running & SECOND_BRIGHTER) != 0 ? light.endColour() : colour;
            putVec4(into, second, Float.intBitsToFloat(running));
        } else {
            putVec4(into, second, coneCosine(light, light.coneInner()));
        }
        float strength = light.intensity() * light.fade() * BRIGHTNESS;
        into.putFloat(DrawnLight.red(colour) * strength).putFloat(DrawnLight.green(colour) * strength)
            .putFloat(DrawnLight.blue(colour) * strength)
            .putFloat(gameLightTexel + (light.ship() == null ? 0 : ABOARD_SHIP));
        modelView.transformDirection(facing.set(light.facingX(), light.facingY(), light.facingZ()));
        putVec4(into, facing, coneCosine(light, light.coneOuter()));
    }

    /** The cosine of the half-angle of one of a light's cones, or {@link #OPEN_CONE_COSINE} for a light without. */
    static float coneCosine(DrawnLight light, float angle) {
        return light.hasCone() ? (float) Math.cos(angle) : OPEN_CONE_COSINE;
    }

    private static void putVec4(ByteBuffer into, Vector3f xyz, float w) {
        into.putFloat(xyz.x).putFloat(xyz.y).putFloat(xyz.z).putFloat(w);
    }
}
