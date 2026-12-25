package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * The uniform block the beams of a frame's lights in the air are drawn by, laid out by std140 for {@code
 * luminel:haze_quad.glsl} in rows of four floats: the spacing of the targets' texels in pixels, how much of a target's
 * width and height the screen takes, and 1 where water and glass are told apart from what lies behind them
 * ({@link #tellApart}); how near and how far the beams reach before the camera, and 1 for zero-to-one depth; then two
 * rows a quad, its rectangle of view slopes, and how far off that is set up, 0 for the whole screen, the light's place
 * in the lights' block with its lens ({@link #told}), how much of its haze shows, and 1 for one on the screen itself,
 * not in a target. The first two quads hold every beam, {@link #DEPTHS_QUAD} and {@link #PICTURE_QUAD}; then comes one
 * a beam ({@link Beams}).
 */
final class HazeBlock {
    /** The quads the depths are found and the picture is drawn with, and the first beam's. */
    static final int DEPTHS_QUAD = 0;
    static final int PICTURE_QUAD = 1;
    static final int FIRST_BEAM = 2;
    /** What a lens's radius in blocks is told over, as luminel:haze.glsl has it. */
    private static final float LENS_PART = 8;
    private static final int ROW_BYTES = 16;
    private static final int HEAD_BYTES = 2 * ROW_BYTES;
    private static final int QUAD_BYTES = 2 * ROW_BYTES;
    /** The bytes of a block with a beam for every light a frame draws. */
    static final int BYTES = HEAD_BYTES + QUAD_BYTES * (FIRST_BEAM + LightBlocks.MAX_LIGHTS);
    /** Where the block says whether water and glass are told apart, in bytes. */
    private static final int APART_AT = 3 * Float.BYTES;

    /** The bounds of every beam, and of the one being written, and its light's aim in view space. */
    private final HazeBounds all = new HazeBounds();
    private final HazeBounds bounds = new HazeBounds();
    private final Vector3f aim = new Vector3f();
    /** Whether a light reaches colored glass, which the richer shader alone reads often enough. */
    private final Predicate<DrawnLight> glass;
    /** Whether a light that asks for shadows is drawn without, so that its beam would pass every wall. */
    private final Predicate<DrawnLight> lacksRoom;

    HazeBlock(Predicate<DrawnLight> glass, Predicate<DrawnLight> lacksRoom) {
        this.glass = glass;
        this.lacksRoom = lacksRoom;
    }

    /**
     * How much of a light's haze its beam shows, 0 to 1, seen from the camera: less far off, as shadows do, but all of
     * a far light's, whose shadows count everywhere.
     */
    static double shown(DrawnLight light, Vec3 camera) {
        if (light.haze() <= 0) {
            return 0;
        }
        if (VisibilityVolume.far(light)) {
            return light.haze();
        }
        double away = Math.sqrt(light.distanceSquaredTo(camera.x, camera.y, camera.z));
        double near = Math.clamp((VisibilityVolumes.SHADOWS_REACH - away)
            / (VisibilityVolumes.SHADOWS_REACH - GameLightGrid.FADES_FROM), 0, 1);
        return light.haze() * near * near * (3 - 2 * near);
    }

    /**
     * Writes the block for the beams of the lights {@code blocks} last wrote, {@code written} of {@code lights}, seen
     * from {@code camera} through {@code modelView}, for targets of that spacing under a screen of that size: which
     * there are, the block ready to be read.
     */
    Beams write(ByteBuffer into, LightBlocks blocks, List<? extends DrawnLight> lights, int written, int roundCamera,
        Vec3 camera, Matrix4fc modelView, Screen screen, int spacing) {
        all.clear();
        into.clear().position(HEAD_BYTES + FIRST_BEAM * QUAD_BYTES);
        View view = new View(camera, modelView, roundCamera);
        Beams beams = new Beams(write(into, blocks, lights, written, view, false),
            write(into, blocks, lights, written, view, true));
        into.flip();
        ByteBuffer head = into.duplicate().order(into.order());
        head.putFloat(spacing).putFloat(covered(screen.width(), spacing)).putFloat(covered(screen.height(), spacing))
            .putFloat(0F);
        head.putFloat(all.near).putFloat(all.far).putFloat(screen.depthZeroToOne() ? 1F : 0F).putFloat(0F);
        quad(head, all).putFloat(0F).putFloat(0F).putFloat(0F);
        quad(head, all).putFloat(0F).putFloat(0F).putFloat(1F);
        return beams;
    }

    /** What the lights were written as seen by: the camera, its rotation and how many lights lie round it. */
    private record View(Vec3 camera, Matrix4fc modelView, int roundCamera) {
    }

    /** Writes a quad for each beam that is {@code rich} or not, and bounds them all by it: how many there are. */
    private int write(ByteBuffer into, LightBlocks blocks, List<? extends DrawnLight> lights, int written, View view,
        boolean rich) {
        int beams = 0;
        for (int index = 0; index < written; index++) {
            int place = blocks.placeOf(index, view.roundCamera);
            DrawnLight light = lights.get(place);
            double strength = shown(light, view.camera);
            if (strength > 0 && rich == (blocks.masked(index) || light.lens() > 0 || glass.test(light))
                && !lacksRoom.test(light)) {
                view.modelView.transformDirection(aim.set(light.facingX(), light.facingY(), light.facingZ()));
                bounds.measure(blocks.viewPlace(place), aim, light.reach(), light.coneOuter(), light.lens(),
                    blocks.volume(place));
                all.hold(bounds);
                quad(into, bounds).putFloat(told(index, light.lens())).putFloat((float) strength).putFloat(0F);
                beams++;
            }
        }
        return beams;
    }

    /**
     * A light's place in the lights' block and, in the fraction, its lens's radius, which the plain shader drops. The
     * highest place leaves it steps of a ten thousandth of a block.
     */
    static float told(int index, float lens) {
        return index + lens / LENS_PART;
    }

    /** Notes in a block written that the frame's depths with and without its water and glass are told apart. */
    static void tellApart(ByteBuffer block) {
        block.putFloat(APART_AT, 1F);
    }

    /**
     * How many beams a block holds: the {@code plain} ones first, then the {@code rich}, through a mask, from a lens
     * or past colored glass, which a pipeline of their own draws.
     */
    record Beams(int plain, int rich) {
        int count() {
            return plain + rich;
        }
    }

    /** The screen the beams are drawn on: its size in pixels, and whether its depth runs from 0 to 1 in clip space. */
    record Screen(int width, int height, boolean depthZeroToOne) {
    }

    /** Writes a quad's rectangle and how far off it is set up, 0 for the whole screen. */
    private static ByteBuffer quad(ByteBuffer into, HazeBounds held) {
        return into.putFloat(held.leastX).putFloat(held.leastY).putFloat(held.mostX).putFloat(held.mostY)
            .putFloat(held.whole ? 0F : held.far);
    }

    /** How much of a target's side the screen's takes, whose last texel may reach past it. */
    private static float covered(int side, int spacing) {
        return (float) side / (LightDetail.kept(side, spacing) * spacing);
    }
}
