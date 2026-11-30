package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/**
 * The lights a pixel tries, found from the frame's block and the tiles' texture as luminel:light_blocks.glsl finds them
 * (luminelLightsAt): through a bobbing, tilted view, every light able to reach a place on screen is among those its
 * tile and its depth's bin hold, for lights round and behind the camera, spot cones narrow and wide and segments
 * running deep into the view, and a light standing in that its tile holds is, as near as the shader asks whether one
 * lies in a surface's block; and the bins leave out lights far off in depth that the tile alone would have a pixel try.
 */
class PixelLightsTest {
    /** A camera away from the world's origin, so the lights are taken from it in doubles as in play. */
    private static final Vec3 CAMERA = new Vec3(100.5, 70.25, -40.75);
    /** The camera's turn: looking down a little and to one side. */
    private static final Matrix4f VIEW = new Matrix4f().rotateX((float) Math.toRadians(25))
        .rotateY((float) Math.toRadians(-30));
    /** The game's projection at 70 degrees on a 16 by 9 screen, the eye shifted and the view rolled as it bobs. */
    private static final Matrix4f PROJECTION = new Matrix4f()
        .perspective((float) Math.toRadians(70), 16F / 9F, 0.05F, 1024F).translate(0.04F, -0.08F, 0F)
        .rotateZ((float) Math.toRadians(1.5));
    /** The pixels across and up the test samples the screen at, and the depths in front of the eye, in blocks. */
    private static final int ACROSS = 96;
    private static final int UP = 54;
    private static final float[] DEPTHS = {0.06F, 0.3F, 1F, 2F, 3.5F, 5F, 8F, 12F, 20F, 30F, 45F, 70F, 100F, 150F,
        250F, 400F, 700F};
    /** Where the frame's block holds the tiles' rows, the bins' and their sets, in bytes. */
    private static final int GRID = 8 * 16;
    private static final int LISTED = 9 * 16;
    private static final int TILES = 10 * 16;
    private static final int BINS = 12 * 16;
    private static final int SET_BYTES = DepthBins.WORDS * Integer.BYTES;
    /** A light's share of standing in, for the lights placed so. */
    private static final double STANDING_IN = 0.5;
    /** How near two places must be to be the same light's end, in blocks. */
    private static final float SAME = 1e-3F;

    @Test
    void everyLightAbleToReachAPlaceIsAmongThoseItsTileAndBinHold() throws IOException {
        assertTrue(shader("depth_lights.glsl").contains("const float IN_BLOCK_SQUARED = "
            + LightBlocks.IN_BLOCK * LightBlocks.IN_BLOCK + ";"), "the shader looks for a light's block that near");
        List<Seen> lights = scene();
        Frame frame = frameOf(lights);
        int reached = 0;
        int leftOut = 0;
        for (Vector3f place : places()) {
            int[] set = frame.lightsAt(place);
            int[] tile = frame.tileLightsAt(place);
            for (Seen light : lights) {
                Tried tried = tried(frame, light, place, set, tile);
                reached += tried == Tried.REACHING ? 1 : 0;
                leftOut += tried == Tried.LEFT_OUT ? 1 : 0;
            }
        }
        assertTrue(reached > 0, "the places sample the lights' reach");
        assertTrue(leftOut > 0, "the bins leave out lights the tiles alone would have tried");
    }

    /** How a light fares at a place: tried as it reaches it, left out though its tile holds it, or neither. */
    private enum Tried { REACHING, LEFT_OUT, NEITHER }

    /** How a light fares at a place, failing where it reaches it, or lies near enough its block, but is not tried. */
    private static Tried tried(Frame frame, Seen light, Vector3f place, int[] set, int[] tile) {
        int at = frame.written(light);
        if (light.reaches(place)) {
            assertTrue(at >= 0 && contains(set, at), light.name + " reaches " + place + " but is not tried");
            return Tried.REACHING;
        }
        if (at >= 0 && light.nearItsBlock(place) && contains(tile, at)) {
            assertTrue(contains(set, at), light.name + " lies near enough " + place + " but is not tried");
            return Tried.NEITHER;
        }
        return at >= 0 && contains(tile, at) && !contains(set, at) ? Tried.LEFT_OUT : Tried.NEITHER;
    }

    @Test
    void aLightFarOffInDepthIsNotTriedThoughItsTileHoldsIt() {
        Seen near = Seen.point("near", new Vector3f(0, 0, -10), 6F);
        Seen far = Seen.point("far", new Vector3f(0, 0, -90), 6F);
        Frame frame = frameOf(List.of(near, far));
        Vector3f onNear = new Vector3f(0.5F, 0, -12);
        Vector3f onFar = new Vector3f(2F, 0, -88);
        assertTrue(contains(frame.tileLightsAt(onNear), frame.written(far)), "the tile holds both");
        assertEquals(List.of(frame.written(near)), lightsIn(frame.lightsAt(onNear)));
        assertEquals(List.of(frame.written(far)), lightsIn(frame.lightsAt(onFar)));
    }

    @Test
    void aLightStandingInIsTriedAsNearAsItsOwnBlockIsLookedForPastItsReach() {
        float edge = (float) (DepthBins.NEAR_DEPTH * (Math.pow(2, 5 / DepthBins.PER_DOUBLING) - 1));
        float depth = edge - 1.5F;
        Seen standing = Seen.point("standing", new Vector3f(0, 0, -depth), 0.5F).standingIn();
        Seen plain = Seen.point("plain", new Vector3f(0, 0.01F, -depth), 0.5F);
        Frame frame = frameOf(List.of(standing, plain));
        Vector3f behind = new Vector3f(0, 0, -depth - 1.9F);
        assertEquals(List.of(frame.written(standing)), lightsIn(frame.lightsAt(behind)),
            "1.9 blocks behind, past both reaches and the bin the plain one ends in: the light standing in alone");
        assertFalse(contains(frame.lightsAt(new Vector3f(0, 0, -depth - 12F)), frame.written(standing)),
            "12 blocks behind");
    }

    @Test
    void heldWholeEveryLightItsTileHoldsIsTried() {
        List<Seen> lights = scene();
        Frame frame = frameOf(lights, true);
        for (Vector3f place : places()) {
            assertEquals(lightsIn(frame.tileLightsAt(place)), lightsIn(frame.lightsAt(place)), "at " + place);
        }
    }

    /** The scene's lights, in view space. */
    private static List<Seen> scene() {
        List<Seen> lights = new ArrayList<>();
        lights.add(Seen.point("round the camera", new Vector3f(0.5F, -1, -2), 8F));
        lights.add(Seen.point("behind the eye, reaching before it", new Vector3f(1, 0.5F, 3), 6F));
        lights.add(Seen.point("behind the eye, out of reach", new Vector3f(0, 0, 30), 5F));
        lights.add(Seen.segment("a segment running deep", new Vector3f(-20, -2, -4), new Vector3f(25, -2, -150), 3F));
        lights.add(Seen.segment("a segment to the far bins", new Vector3f(5, 8, -10), new Vector3f(5, 8, -400), 6F));
        lights.add(Seen.spot("a narrow cone", new Vector3f(-6, 4, -30), new Vector3f(1, -0.3F, -0.5F), 20F, 15F));
        lights.add(Seen.spot("a wide cone facing the eye", new Vector3f(3, -1, -60), new Vector3f(0, 0, 1), 25F, 80F));
        lights.add(Seen.spot("a cone behind the eye", new Vector3f(0, 0, 4), new Vector3f(0, 0, -1), 30F, 30F));
        lights.add(Seen.point("a short light standing in", new Vector3f(2, -1.5F, -12), 0.75F).standingIn());
        lights.add(Seen.segment("a short strip standing in", new Vector3f(-3, 0, -40), new Vector3f(-3, 0, -41), 0.5F)
            .standingIn());
        Random random = new Random(3);
        for (int at = 0; at < 120; at++) {
            Vector3f place = new Vector3f(random.nextFloat() * 80 - 40, random.nextFloat() * 15 - 10,
                -5 - random.nextFloat() * 195);
            lights.add(Seen.point("grid " + at, place, 3 + random.nextFloat() * 11));
        }
        return lights;
    }

    /** Places on screen at each depth, as the shader rebuilds them from a pixel's depth through the projection. */
    private static List<Vector3f> places() {
        Matrix4f inverse = new Matrix4f(PROJECTION).invert();
        List<Vector3f> places = new ArrayList<>();
        for (int x = 0; x < ACROSS; x++) {
            for (int y = 0; y < UP; y++) {
                float ndcX = (x + 0.5F) / ACROSS * 2 - 1;
                float ndcY = (y + 0.5F) / UP * 2 - 1;
                Vector3f nearer = unprojected(inverse, ndcX, ndcY, -1F);
                Vector3f farther = unprojected(inverse, ndcX, ndcY, 1F);
                addAtDepths(places, nearer, farther);
            }
        }
        return places;
    }

    /** The places at each of the depths along a pixel's ray, from its nearer end to its farther. */
    private static void addAtDepths(List<Vector3f> places, Vector3f nearer, Vector3f farther) {
        for (float depth : DEPTHS) {
            float along = (depth + nearer.z) / (nearer.z - farther.z);
            places.add(new Vector3f(farther).sub(nearer).mul(along).add(nearer));
        }
    }

    private static Vector3f unprojected(Matrix4f inverse, float x, float y, float z) {
        Vector4f clip = inverse.transform(new Vector4f(x, y, z, 1F));
        return new Vector3f(clip.x, clip.y, clip.z).div(clip.w);
    }

    private static Frame frameOf(List<Seen> lights) {
        return frameOf(lights, false);
    }

    /** Writes the lights' block, the frame's and the tiles' texture for the lights, the bins held whole if asked. */
    private static Frame frameOf(List<Seen> lights, boolean whole) {
        Matrix4f viewToWorld = new Matrix4f(VIEW).invert();
        List<World> drawn = lights.stream().map(light -> light.inWorld(viewToWorld)).toList();
        ScreenBounds screen = new ScreenBounds();
        screen.take(PROJECTION);
        TiledLights tiled = new TiledLights();
        tiled.holdBinsWhole(whole);
        LightBlocks blocks = new LightBlocks();
        ByteBuffer lightsBlock = buffer(LightBlocks.LIGHTS_BYTES);
        int count = blocks.writeLights(lightsBlock, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, drawn,
            LightBlocks.Ends.AS_SET, light -> 0, light -> ((World) light).standsIn() ? STANDING_IN : -1, tiled, screen);
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, count, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled,
            (into, light) -> { }, GpuFacts.assumed("24 bits").planeSnap());
        ByteBuffer texels = ByteBuffer.allocateDirect(TiledLights.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        tiled.writeTexture(texels);
        return new Frame(lightsBlock, count, frame, texels);
    }

    /** The lights a frame wrote, its block and texture, read as the shader reads them. */
    private record Frame(ByteBuffer lights, int count, ByteBuffer frame, ByteBuffer texels) {
        /** A light's place in the lights' block, by its first end and reach; -1 for one left out. */
        int written(Seen light) {
            for (int at = 0; at < count; at++) {
                int base = at * LightBlocks.LIGHT_BYTES;
                Vector3f first = new Vector3f(lights.getFloat(base), lights.getFloat(base + 4),
                    lights.getFloat(base + 8));
                if (first.distance(light.first) < SAME && Math.abs(lights.getFloat(base + 12) - light.reach) < SAME) {
                    return at;
                }
            }
            return -1;
        }

        /** The lights a place's tile and depth's bin hold, a word of 32 a light, as luminelLightsAt finds them. */
        int[] lightsAt(Vector3f place) {
            int bin = Math.clamp((int) (log2(1F + Math.max(-place.z, 0F) * frame.getFloat(BINS))
                * frame.getFloat(BINS + 4)), 0, frame.getInt(BINS + 8));
            int[] wanted = new int[DepthBins.WORDS];
            for (int word = 0; word < DepthBins.WORDS; word++) {
                wanted[word] = frame.getInt(BINS + 16 + bin * SET_BYTES + word * Integer.BYTES);
            }
            return tileLights(place, wanted);
        }

        /** Every light of the frame a place's tile holds. */
        int[] tileLightsAt(Vector3f place) {
            int[] every = new int[DepthBins.WORDS];
            for (int word = 0; word < DepthBins.WORDS; word++) {
                every[word] = DepthBins.firstLights(count, word);
            }
            return tileLights(place, every);
        }

        /** Of the lights wanted, those a place's tile holds, as luminelTileWords and luminelLightWord find them. */
        private int[] tileLights(Vector3f place, int[] wanted) {
            float x = place.x / -place.z;
            float y = place.y / -place.z;
            boolean listed = x >= frame.getFloat(LISTED) && y >= frame.getFloat(LISTED + 4)
                && x <= frame.getFloat(LISTED + 8) && y <= frame.getFloat(LISTED + 12);
            int columns = frame.getInt(TILES);
            int column = tileAlong(x, frame.getFloat(GRID), frame.getFloat(GRID + 8), columns);
            int row = tileAlong(y, frame.getFloat(GRID + 4), frame.getFloat(GRID + 12), frame.getInt(TILES + 4));
            int words = frame.getInt(TILES + 12);
            int[] found = new int[DepthBins.WORDS];
            for (int word = 0; word < DepthBins.WORDS; word++) {
                int bits = listed ? texels.getInt(((row * columns + column) * words + word) * Integer.BYTES)
                    : DepthBins.firstLights(frame.getInt(TILES + 8), word);
                found[word] = wanted[word] & bits;
            }
            return found;
        }
    }

    private static int tileAlong(float slope, float least, float most, int count) {
        return Math.clamp((int) Math.floor((slope - least) / (most - least) * count), 0, count - 1);
    }

    private static float log2(float value) {
        return (float) (Math.log(value) / Math.log(2));
    }

    private static boolean contains(int[] set, int light) {
        return (set[light / Integer.SIZE] >>> (light % Integer.SIZE) & 1) != 0;
    }

    /** A set's lights, in the order of the lights' block. */
    private static List<Integer> lightsIn(int[] set) {
        List<Integer> lights = new ArrayList<>();
        for (int light = 0; light < LightBlocks.MAX_LIGHTS; light++) {
            if (contains(set, light)) {
                lights.add(light);
            }
        }
        return lights;
    }

    /**
     * A light in view space: its ends, its reach, a spot light's aim and outer cone in degrees (0 for none), and
     * whether it is placed standing in.
     */
    private record Seen(String name, Vector3f first, Vector3f second, float reach, Vector3f aim, float cone,
        boolean standsIn) {
        static Seen point(String name, Vector3f at, float reach) {
            return new Seen(name, at, at, reach, new Vector3f(), 0F, false);
        }

        static Seen segment(String name, Vector3f first, Vector3f second, float reach) {
            return new Seen(name, first, second, reach, new Vector3f(), 0F, false);
        }

        static Seen spot(String name, Vector3f at, Vector3f aim, float reach, float cone) {
            return new Seen(name, at, at, reach, new Vector3f(aim).normalize(), cone, false);
        }

        Seen standingIn() {
            return new Seen(name, first, second, reach, aim, cone, true);
        }

        /**
         * Whether the light can add to or change anything at a place, as the shader asks it: within its reach and a
         * spot light's cone (luminelReachesInCone, luminelStandInReaches).
         */
        boolean reaches(Vector3f place) {
            Vector3f away = new Vector3f(place).sub(first);
            boolean inCone = cone == 0F || away.dot(aim) / Math.max(away.length(), 1e-4F)
                > (float) Math.cos(Math.toRadians(cone));
            return distance(place) < reach && inCone;
        }

        /** Whether it stands in near enough a place for the shader to look whether it lies in the place's block. */
        boolean nearItsBlock(Vector3f place) {
            return standsIn && distance(place) < LightBlocks.IN_BLOCK;
        }

        /** How far a place lies from the light's stretch. */
        private float distance(Vector3f place) {
            Vector3f along = new Vector3f(second).sub(first);
            float lengthSquared = along.lengthSquared();
            float share = lengthSquared > 0 ? Math.clamp(new Vector3f(place).sub(first).dot(along) / lengthSquared,
                0F, 1F) : 0F;
            return new Vector3f(along).mul(share).add(first).distance(place);
        }

        /** The light as a backend is handed it, its ends taken into the world from the camera. */
        World inWorld(Matrix4f viewToWorld) {
            Vector3f one = viewToWorld.transformPosition(new Vector3f(first));
            Vector3f two = viewToWorld.transformPosition(new Vector3f(second));
            Vector3f facing = viewToWorld.transformDirection(new Vector3f(aim));
            float outer = cone == 0F ? DrawnLight.OPEN_CONE : (float) Math.toRadians(cone);
            return new World(CAMERA.x + one.x, CAMERA.y + one.y, CAMERA.z + one.z, CAMERA.x + two.x, CAMERA.y + two.y,
                CAMERA.z + two.z, reach, facing, outer, standsIn);
        }
    }

    /** A white light in the world, as a backend is handed it. */
    private record World(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        Vector3f facing, float coneOuter, boolean standsIn) implements DrawnLight {
        @Override
        public int colour() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return false;
        }

        @Override
        public float coneInner() {
            return coneOuter == OPEN_CONE ? OPEN_CONE : 0F;
        }

        @Override
        public boolean hasFacing() {
            return facing.lengthSquared() > 0;
        }

        @Override
        public double facingX() {
            return facing.x;
        }

        @Override
        public double facingY() {
            return facing.y;
        }

        @Override
        public double facingZ() {
            return facing.z;
        }

        @Override
        public boolean placedStandingIn() {
            return standsIn;
        }
    }

    private static ByteBuffer buffer(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    private static String shader(String name) throws IOException {
        try (InputStream in = PixelLightsTest.class.getResourceAsStream("/assets/luminel/shaders/include/" + name)) {
            assertNotNull(in, name + " is in the jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
