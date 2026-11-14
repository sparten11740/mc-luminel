package dev.luminel.render;

import dev.luminel.backend.DrawnLight;
import java.nio.ByteBuffer;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * The two uniform blocks our renderer hands its light shader each frame, laid out by std140 alike on every version,
 * so that every version's shader reads them through the shared include ({@code luminel:lighting.glsl}) and each
 * version's renderer only finds the buffer to write them into: the frame's block (the screen's size, how many lights,
 * the depth conventions) and the lights' block (four vec4s a light). The projection is not here: each version's shader
 * takes the game's own. Both are written from the buffer's position on, in its byte order, which is the platform's
 * for a buffer the GPU reads.
 */
public final class LightBlocks {
    /** The most lights the pass takes in one frame: 256 lights fill a 16 KB uniform block, which every GPU allows. */
    public static final int MAX_LIGHTS = 256;
    /** The frame's block in bytes: a vec2 (8), two ints and a float (4 each), rounded up to a vec4 as std140 rounds a
     * block. */
    public static final int FRAME_BYTES = 32;
    /** One light in the lights' block in bytes: four vec4s (each end, the colour, the facing). */
    public static final int LIGHT_BYTES = 64;
    /** The lights' block in bytes, room for {@link #MAX_LIGHTS}. */
    public static final int LIGHTS_BYTES = LIGHT_BYTES * MAX_LIGHTS;

    private LightBlocks() {
    }

    /**
     * Writes the frame's block: the main target's size in pixels, how many lights the lights' block holds, whether the
     * depth buffer holds clip-space depth as it is, from 0 to 1, rather than moved there from -1..1 as OpenGL does, and
     * the depth where nothing was drawn (1, or 0 where the game draws depth reversed), then the padding to its size.
     */
    public static void writeFrame(ByteBuffer into, int width, int height, int count, boolean depthZeroToOne,
        float farDepth) {
        into.putFloat(width).putFloat(height).putInt(count).putInt(depthZeroToOne ? 1 : 0).putFloat(farDepth);
        into.putInt(0).putInt(0).putInt(0);
    }

    /**
     * Writes the lights' block, four vec4s a light in view space: one end with the reach, then the other end, then the
     * colour times its intensity and fade, then its facing, zero for a light facing every way. {@code modelView} takes
     * positions relative to the camera, at {@code camera} in the world, into view space; each end is taken relative to
     * the camera in doubles before it becomes a float, so a light far out keeps its place.
     */
    public static void writeLights(ByteBuffer into, Matrix4fc modelView, Vec3 camera,
        List<? extends DrawnLight> lights) {
        Vector3f vector = new Vector3f();
        for (DrawnLight light : lights) {
            modelView.transformPosition(vector.set(light.x1() - camera.x, light.y1() - camera.y,
                light.z1() - camera.z));
            putVec4(into, vector, light.reach());
            modelView.transformPosition(vector.set(light.x2() - camera.x, light.y2() - camera.y,
                light.z2() - camera.z));
            putVec4(into, vector, 0F);
            float strength = light.intensity() * light.fade();
            putVec4(into, vector.set(light.red(), light.green(), light.blue()).mul(strength), 0F);
            modelView.transformDirection(vector.set(light.facingX(), light.facingY(), light.facingZ()));
            putVec4(into, vector, 0F);
        }
    }

    private static void putVec4(ByteBuffer into, Vector3f xyz, float w) {
        into.putFloat(xyz.x).putFloat(xyz.y).putFloat(xyz.z).putFloat(w);
    }
}
