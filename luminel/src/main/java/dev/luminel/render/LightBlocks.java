package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * The uniform blocks our renderer hands its light shader each frame, laid out by std140 alike on every version, so
 * that every version's shader reads them through the shared include ({@code luminel:lighting.glsl}) and each version's
 * renderer only finds the buffer to write them into: the frame's block (the screen's size, how many lights, the depth
 * conventions, and the view's inverse and the camera's block for marching shadows), the lights' block (four vec4s a
 * light) and the volumes' block beside it (two vec4s a light, the part of the screen it reaches, as
 * {@link LightVolume} works it out). The projection is not here: each version's shader takes
 * the game's own. All are written from the buffer's position on, in its byte order, which is the platform's for a
 * buffer the GPU reads.
 */
public final class LightBlocks {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /**
     * The frame's block in bytes: a vec2 (8), two ints and a float (4 each), padded to a vec4's boundary (32), a mat4
     * (64), an ivec3 (16 with its padding) and a vec3, rounded up to a vec4 as std140 rounds a block.
     */
    public static final int FRAME_BYTES = 128;
    /** One light in the lights' block in bytes: four vec4s (each end, the colour, the facing). */
    public static final int LIGHT_BYTES = 64;
    /** The lights' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;
    /** One light's volume in the volumes' block in bytes: two vec4s (its rectangle, where it is set up). */
    public static final int VOLUME_BYTES = 32;
    /** The volumes' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int VOLUMES_BYTES = VOLUME_BYTES * MAX_LIGHTS;

    private LightBlocks() {
    }

    /**
     * Writes the frame's block: the main target's size in pixels, how many lights the lights' block holds, whether the
     * depth buffer holds clip-space depth as it is, from 0 to 1, rather than moved there from -1..1 as OpenGL does, and
     * the depth where nothing was drawn (1, or 0 where the game draws depth reversed); then, for marching shadows
     * through the blocks round the camera, the inverse of {@code modelView}, taking view space back to world positions
     * relative to the camera, the block {@code camera} is in, as whole numbers so that no float holds a coordinate far
     * out in the world, and where in that block the camera is; each with the padding std140 lays out.
     */
    public static void writeFrame(ByteBuffer into, int width, int height, int count, boolean depthZeroToOne,
        float farDepth, Matrix4fc modelView, Vec3 camera) {
        into.putFloat(width).putFloat(height).putInt(count).putInt(depthZeroToOne ? 1 : 0).putFloat(farDepth);
        into.putInt(0).putInt(0).putInt(0);
        Matrix4f viewToWorld = modelView.invert(new Matrix4f());
        for (int column = 0; column < 4; column++) {
            into.putFloat(viewToWorld.get(column, 0)).putFloat(viewToWorld.get(column, 1))
                .putFloat(viewToWorld.get(column, 2)).putFloat(viewToWorld.get(column, 3));
        }
        int blockX = (int) Math.floor(camera.x);
        int blockY = (int) Math.floor(camera.y);
        int blockZ = (int) Math.floor(camera.z);
        into.putInt(blockX).putInt(blockY).putInt(blockZ).putInt(0);
        into.putFloat((float) (camera.x - blockX)).putFloat((float) (camera.y - blockY))
            .putFloat((float) (camera.z - blockZ)).putFloat(0F);
    }

    /**
     * Writes the lights' block and the volumes' block beside it, for the lights with anything within reach in front of
     * the camera; how many lights it wrote. The lights' block takes four vec4s a light in view space: one end with the
     * reach, then the other end, then the colour times its intensity and fade with the game's own light where it hangs,
     * as {@code gameLight} gives its lightmap texel ({@link GameLight#texelOf}), then its facing, zero for a light
     * facing every way. {@code modelView} takes positions relative to the camera, at {@code camera} in the world, into
     * view space; each end is taken relative to the camera in doubles before it becomes a float, so a light far out
     * keeps its place. The lights go quad by quad, as {@link LightQuads} gathers them, and each light's volume in the
     * same place as the light: for the first light of a quad, the quad's rectangle of view-space slopes (least x, least
     * y, most x, most y), then how far in front of the camera that is set up, in blocks, 1 where the quad covers the
     * whole screen instead and 0 where it does not, and how many lights the quad lights, its own first; for the other
     * lights of a quad, a quad lighting none. A light wholly behind the camera lights nothing on screen, so it is left
     * out of both blocks. With {@code shadows}, the frame marching shadows, the second end's fourth float is 1 for each
     * light that asks for them, and 0 otherwise.
     */
    public static int writeLightsAndVolumes(ByteBuffer lightsInto, ByteBuffer volumesInto, Matrix4fc modelView,
        Vec3 camera, List<? extends DrawnLight> lights, ToIntFunction<? super DrawnLight> gameLight, boolean shadows) {
        VolumeWriter writer = new VolumeWriter(lightsInto, volumesInto, modelView, camera, gameLight, shadows);
        List<DrawnLight> drawn = new ArrayList<>(lights.size());
        LightQuads quads = new LightQuads();
        for (DrawnLight light : lights) {
            if (writer.measure(light)) {
                drawn.add(light);
                quads.add(writer.volume);
            }
        }
        for (int quad = 0; quad < quads.count(); quad++) {
            writer.writeQuad(quads, quad, drawn);
        }
        return drawn.size();
    }

    /** A light's two ends in view space, each taken relative to the camera in doubles first. */
    static void viewEnds(DrawnLight light, Matrix4fc modelView, Vec3 camera, Vector3f first,
        Vector3f second) {
        modelView.transformPosition(first.set(light.x1() - camera.x, light.y1() - camera.y, light.z1() - camera.z));
        modelView.transformPosition(second.set(light.x2() - camera.x, light.y2() - camera.y, light.z2() - camera.z));
    }

    /**
     * One light's four vec4s, its ends already in view space and {@code gameLightTexel} the game's light where it
     * hangs; {@code facing} is turned into view space here, and {@code shadows} says whether the frame marches the
     * light's shadows.
     */
    private static void writeLight(ByteBuffer into, DrawnLight light, Matrix4fc modelView, Vector3f first,
        Vector3f second, Vector3f facing, int gameLightTexel, boolean shadows) {
        putVec4(into, first, light.reach());
        putVec4(into, second, shadows && light.shadows() ? 1F : 0F);
        float strength = light.intensity() * light.fade();
        into.putFloat(light.red() * strength).putFloat(light.green() * strength).putFloat(light.blue() * strength)
            .putFloat(gameLightTexel);
        modelView.transformDirection(facing.set(light.facingX(), light.facingY(), light.facingZ()));
        putVec4(into, facing, 0F);
    }

    private static void putVec4(ByteBuffer into, Vector3f xyz, float w) {
        into.putFloat(xyz.x).putFloat(xyz.y).putFloat(xyz.z).putFloat(w);
    }

    /** Writes lights and their volumes from one frame's view, measuring each light's volume. */
    private static final class VolumeWriter {
        final LightVolume volume = new LightVolume();
        private final ByteBuffer lightsInto;
        private final ByteBuffer volumesInto;
        private final Matrix4fc modelView;
        private final Vec3 camera;
        private final ToIntFunction<? super DrawnLight> gameLight;
        /** Whether the frame marches the shadows of the lights that ask for them. */
        private final boolean shadows;
        private final Vector3f first = new Vector3f();
        private final Vector3f second = new Vector3f();
        private final Vector3f facing = new Vector3f();

        VolumeWriter(ByteBuffer lightsInto, ByteBuffer volumesInto, Matrix4fc modelView, Vec3 camera,
            ToIntFunction<? super DrawnLight> gameLight, boolean shadows) {
            this.lightsInto = lightsInto;
            this.volumesInto = volumesInto;
            this.modelView = modelView;
            this.camera = camera;
            this.gameLight = gameLight;
            this.shadows = shadows;
        }

        /** Measures a light's volume, which {@link #volume} then holds; false when it lights nothing on screen. */
        boolean measure(DrawnLight light) {
            viewEnds(light, modelView, camera, first, second);
            return volume.measure(first, second, light.reach());
        }

        /** Writes the lights of that quad, the first carrying the quad's volume and the others a quad lighting none. */
        void writeQuad(LightQuads quads, int quad, List<DrawnLight> drawn) {
            List<Integer> lights = quads.lights(quad);
            for (int at = 0; at < lights.size(); at++) {
                DrawnLight light = drawn.get(lights.get(at));
                measure(light);
                writeLight(lightsInto, light, modelView, first, second, facing, gameLight.applyAsInt(light), shadows);
                volumesInto.putFloat(quads.leastX(quad)).putFloat(quads.leastY(quad)).putFloat(quads.mostX(quad))
                    .putFloat(quads.mostY(quad));
                volumesInto.putFloat(quads.depth(quad)).putFloat(quads.wholeScreen(quad) ? 1F : 0F)
                    .putFloat(at == 0 ? lights.size() : 0).putFloat(0F);
            }
        }
    }
}
