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
 * The uniform blocks our renderer hands its light shader each frame, laid out by std140 alike on every version, so
 * that every version's shader reads them through the shared include ({@code luminel:lighting.glsl}) and each version's
 * renderer only finds the buffer to write them into: the frame's block (the screen's size, how many lights, the depth
 * conventions, whether any light has shadows, the view's inverse and where in its block the camera is, for reading the
 * visibility volumes, what the game's light round the camera is read by, and the tiles a pixel looks its lights up by,
 * as {@link TiledLights} lays them out), the lights' block (four vec4s a light), the quad's block (two vec4s, the part
 * of the screen the one quad every light is drawn with covers) and, for a renderer drawing shadows, the shadows' block
 * (two ivec4s a light, its visibility volume's entry, as {@link VisibilityVolumes} writes it). The projection is not
 * here: each version's shader takes the game's own. All are written from the buffer's position on, in its byte order,
 * which is the platform's for a buffer the GPU reads.
 */
public final class LightBlocks {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /**
     * The frame's block in bytes: a vec2 (8), three ints and a float (4 each), padded to a vec4's boundary (32), a
     * mat4 (64), a vec3 and a float (16), a vec3 and a float (16), and the tiles' three rows of four
     * ({@link TiledLights#writeFrame}).
     */
    public static final int FRAME_BYTES = 176;
    /** One light in the lights' block in bytes: four vec4s (each end, the colour, the facing). */
    public static final int LIGHT_BYTES = 64;
    /** The lights' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** The quad's block in bytes: two vec4s (its rectangle, where it is set up). */
    public static final int QUAD_BYTES = 32;
    /**
     * The cosine written for both cones of a light without one, a cone open all the way round, as the shader's {@code
     * LUMINEL_OPEN_CONE}.
     */
    static final float OPEN_CONE_COSINE = -1F;
    /**
     * What a light aboard one of Sable's ships adds to the lightmap texel in its colour's fourth float, past every
     * texel's number (16 by 16), so that the shader takes the surfaces it lights to lie in the game's light where it
     * hangs, its ship's blocks being lit by their plot's light, which the grid round the camera does not hold.
     */
    static final int ABOARD_SHIP = GameLight.LEVELS * GameLight.LEVELS;
    /**
     * What a light standing in for its block's game light adds there too, past a ship's mark, for each of the
     * {@link #STAND_IN_STEPS} of how far it stands in, as the shader's {@code LUMINEL_STANDS_IN}: the shader takes that
     * block's game light out of the picture where such a light falls, as far as it stands in.
     */
    static final int STANDS_IN = 2 * ABOARD_SHIP;
    /** The steps a light's share of standing in for its block's game light is written in, as the shader's. */
    static final int STAND_IN_STEPS = 255;

    /** Writes each light's entry in the shadows' block, as {@link VisibilityVolumes} does. */
    public interface ShadowEntries {
        /** Writes a light's entry, from the buffer's position on. */
        void write(ByteBuffer into, DrawnLight light);
    }

    private LightBlocks() {
    }

    /**
     * Writes the frame's block: the main target's size in pixels, how many lights the lights' block holds, whether the
     * depth buffer holds clip-space depth as it is, from 0 to 1, rather than moved there from -1..1 as OpenGL does, the
     * depth where nothing was drawn (1, or 0 where the game draws depth reversed), and whether any light of the frame
     * has shadows, so that a frame without them reads no light's entry in the shadows' block; then, for reading the
     * visibility volumes, whose places are counted from the block {@code camera} is in, the inverse of {@code
     * modelView}, taking view space back to world positions relative to the camera, and where in that block the camera
     * is; then, for reading the game's light round the camera ({@link GameLightGrid}), how the dimension shades a face
     * facing down and one facing up, and the camera's block modulo the grid's edge; then the tiles of {@code tiled}, as
     * the lights were last written with it; each with the padding std140 lays out.
     */
    public static void writeFrame(ByteBuffer into, int width, int height, int count, boolean depthZeroToOne,
        float farDepth, boolean shadows, Matrix4fc modelView, Vec3 camera, float faceShadeDown, float faceShadeUp,
        TiledLights tiled) {
        into.putFloat(width).putFloat(height).putInt(count).putInt(depthZeroToOne ? 1 : 0).putFloat(farDepth);
        into.putInt(shadows ? 1 : 0).putInt(0).putInt(0);
        Matrix4f viewToWorld = modelView.invert(new Matrix4f());
        for (int column = 0; column < 4; column++) {
            into.putFloat(viewToWorld.get(column, 0)).putFloat(viewToWorld.get(column, 1))
                .putFloat(viewToWorld.get(column, 2)).putFloat(viewToWorld.get(column, 3));
        }
        into.putFloat((float) (camera.x - Math.floor(camera.x))).putFloat((float) (camera.y - Math.floor(camera.y)))
            .putFloat((float) (camera.z - Math.floor(camera.z))).putFloat(faceShadeDown);
        into.putFloat(inGameLightGrid(camera.x)).putFloat(inGameLightGrid(camera.y)).putFloat(inGameLightGrid(camera.z))
            .putFloat(faceShadeUp);
        tiled.writeFrame(into);
    }

    /** A camera coordinate's block modulo the edge of the game light grid's window, from 0 up. */
    private static float inGameLightGrid(double coordinate) {
        return Math.floorMod((int) Math.floor(coordinate), GameLightGrid.WINDOW_BLOCKS);
    }

    /**
     * Writes the lights' block and the shadows' block beside it, for the lights with anything within reach in front of
     * the camera, and lays them out in {@code tiled} for the one quad they are drawn with; how many lights it wrote.
     * The lights' block takes four vec4s a light in view space: one end with the reach, then the other end with the
     * cosine of a spot light's inner cone, then the colour times its intensity and fade with the game's own light where
     * it hangs, as {@code gameLight} gives its lightmap texel ({@link GameLight#texelOf}), {@link #ABOARD_SHIP} more
     * for a light aboard one of Sable's ships and {@link #STANDS_IN} more for each {@link #STAND_IN_STEPS}th of its
     * block's game light {@code standInShare} says it stands in for, then its facing, zero for a light facing every
     * way, with the cosine of a spot light's outer cone; both cosines {@link #OPEN_CONE_COSINE} for any other light.
     * {@code modelView} takes positions relative to the camera, at {@code camera} in the world, into view space; each
     * end is taken relative to the camera in doubles before it becomes a float, so a light far out keeps its place. The
     * lights reaching round the camera, which every pixel tests, come first, then the others, which {@code tiled} lists
     * tile by tile by the part of the screen each reaches (a spot light's held by its cone), each light's entry in the
     * shadows' block, written by {@code entries}, in the same place as the light. A light wholly behind the camera
     * lights nothing on screen, so it is left out of both blocks.
     */
    public static int writeLights(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries,
        Matrix4fc modelView, Vec3 camera, List<? extends DrawnLight> lights,
        ToIntFunction<? super DrawnLight> gameLight, ToDoubleFunction<? super DrawnLight> standInShare,
        TiledLights tiled) {
        ToIntFunction<DrawnLight> marked = light -> gameLight.applyAsInt(light)
            + STANDS_IN * (int) Math.round(standInShare.applyAsDouble(light) * STAND_IN_STEPS);
        LightWriter writer = new LightWriter(lightsInto, shadowsInto, entries, modelView, camera, marked);
        tiled.clear();
        for (DrawnLight light : lights) {
            if (writer.measure(light) && writer.volume.wholeScreen()) {
                writer.write(light);
                tiled.addRoundCamera();
            }
        }
        for (DrawnLight light : lights) {
            if (writer.measure(light) && !writer.volume.wholeScreen()) {
                writer.write(light);
                tiled.addListed(writer.volume);
            }
        }
        tiled.lay();
        return tiled.lights();
    }

    /**
     * Measures a light's part of the screen into {@code volume}, a spot light's by its cone; false when it lights
     * nothing on screen. Its ends go into {@code first} and {@code second} in view space, each taken relative to the
     * camera in doubles first, and a spot light's aim into {@code aim}.
     */
    static boolean measure(LightVolume volume, DrawnLight light, Matrix4fc modelView, Vec3 camera, Vector3f first,
        Vector3f second, Vector3f aim) {
        modelView.transformPosition(first.set(light.x1() - camera.x, light.y1() - camera.y, light.z1() - camera.z));
        modelView.transformPosition(second.set(light.x2() - camera.x, light.y2() - camera.y, light.z2() - camera.z));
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
        putVec4(into, second, coneCosine(light, light.coneInner()));
        float strength = light.intensity() * light.fade();
        into.putFloat(light.red() * strength).putFloat(light.green() * strength).putFloat(light.blue() * strength)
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

    /** Writes lights and their entries in the shadows' block from one frame's view, measuring each light's volume. */
    private static final class LightWriter {
        final LightVolume volume = new LightVolume();
        private final ByteBuffer lightsInto;
        /** The shadows' block and what writes each light's entry in it. */
        private final ByteBuffer shadowsInto;
        private final ShadowEntries entries;
        private final Matrix4fc modelView;
        private final Vec3 camera;
        private final ToIntFunction<? super DrawnLight> gameLight;
        private final Vector3f first = new Vector3f();
        private final Vector3f second = new Vector3f();
        private final Vector3f facing = new Vector3f();
        /** A spot light's aim in view space, as its volume is measured. */
        private final Vector3f aim = new Vector3f();

        LightWriter(ByteBuffer lightsInto, ByteBuffer shadowsInto, ShadowEntries entries, Matrix4fc modelView,
            Vec3 camera, ToIntFunction<? super DrawnLight> gameLight) {
            this.lightsInto = lightsInto;
            this.shadowsInto = shadowsInto;
            this.entries = entries;
            this.modelView = modelView;
            this.camera = camera;
            this.gameLight = gameLight;
        }

        /** Measures a light's volume, which {@link #volume} then holds; false when it lights nothing on screen. */
        boolean measure(DrawnLight light) {
            return LightBlocks.measure(volume, light, modelView, camera, first, second, aim);
        }

        /** Writes the light just measured and its entry in the shadows' block. */
        void write(DrawnLight light) {
            writeLight(lightsInto, light, modelView, first, second, facing, gameLight.applyAsInt(light));
            entries.write(shadowsInto, light);
        }
    }
}
