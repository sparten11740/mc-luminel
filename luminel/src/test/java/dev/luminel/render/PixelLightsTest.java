package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
 * (luminelLightsAt): through a bobbing, tilted view, every light able to reach a place on screen, its reach's margin
 * in, is among those its tile and its depth's bin hold, for lights round and behind the camera, spot cones narrow and
 * wide, segments running deep into the view and lights standing in, past their stand-in boxes' corners too; the bins
 * leave out lights far off in depth that the tile alone would have a pixel try, and the cells lights the tile and bin
 * would, read from the cell's row (luminel:zcells off reads the tile's own).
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
    /** A view wide past the tiles' most slope on an ultrawide screen, and a narrow one on a tall screen. */
    private static final Matrix4f WIDE = new Matrix4f().perspective((float) Math.toRadians(130), 32F / 9F, 0.05F,
        1024F);
    private static final Matrix4f TALL = new Matrix4f().perspective((float) Math.toRadians(60), 9F / 21F, 0.05F, 1024F);
    /** The views the random scenes are drawn through in turn, the last with the screen not known. */
    private static final View[] VIEWS = {new View(PROJECTION, true), new View(WIDE, true), new View(TALL, true),
        new View(WIDE, false)};
    private static final Matrix4f VIEW_TO_WORLD = new Matrix4f(VIEW).invert();
    /** The shader's LUMINEL_VOLUME_LIFT, which a light's reach from its stand-in box is grown by. */
    private static final float VOLUME_LIFT = 0.5F - 1F / 64F;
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
    private static final int OWN_ROW = BINS + TiledLights.BINS_BYTES + Float.BYTES;
    /** luminelBitsBelow's body, which {@link #bitsBelow} ports. */
    private static final String BITS_BELOW = """
            int below = bits & ~(-1 << at);
            below -= below >> 1 & 0x55555555;
            below = (below & 0x33333333) + (below >> 2 & 0x33333333);
            below = (below + (below >> 4)) & 0x0F0F0F0F;
            below += below >> 8;
            return (below + (below >> 16)) & 63;
        """;
    private static final int SET_BYTES = DepthBins.WORDS * Integer.BYTES;
    /** A light's share of standing in, for the lights placed so. */
    private static final double STANDING_IN = 0.5;
    /** How near two places must be to be the same light's end, in blocks. */
    private static final float SAME = 1e-3F;
    /**
     * The random scenes the lights' reach is sampled in, their lights each, all a frame takes every so many, and the
     * places sampled in each.
     */
    private static final int RANDOM_SCENES = 200;
    private static final int RANDOM_LIGHTS = 48;
    private static final int FULL_EVERY = 8;
    private static final int RANDOM_PLACES = 3000;

    @Test
    void everyLightAbleToReachAPlaceIsAmongThoseItsTileAndBinHold() {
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

    /** How a light fares at a place, failing where it reaches it but is not tried. */
    private static Tried tried(Frame frame, Seen light, Vector3f place, int[] set, int[] tile) {
        int at = frame.written(light);
        if (light.reaches(place)) {
            assertTrue(at >= 0 && contains(set, at), light.name + " reaches " + place + " but is not tried");
            return Tried.REACHING;
        }
        return at >= 0 && contains(tile, at) && !contains(set, at) ? Tried.LEFT_OUT : Tried.NEITHER;
    }

    @Test
    void everyLightAbleToReachAPlaceIsTriedInRandomScenes() {
        Random random = new Random(11);
        int reached = 0;
        for (int scene = 0; scene < RANDOM_SCENES; scene++) {
            reached += reachedInRandomScene(random, scene);
        }
        assertTrue(reached > RANDOM_SCENES * RANDOM_PLACES / 4, "the places sample the lights' reach: " + reached);
    }

    /** How many lights reach random places of a random scene, failing where one is not tried. */
    private static int reachedInRandomScene(Random random, int scene) {
        View view = VIEWS[scene % VIEWS.length];
        List<Seen> lights = new ArrayList<>();
        for (int at = 0; at < (scene % FULL_EVERY == 0 ? LightBlocks.MAX_LIGHTS : RANDOM_LIGHTS); at++) {
            lights.add(randomLight(scene + "/" + at, random));
        }
        Frame frame = frameOf(lights, false, true, view);
        int[] written = lights.stream().mapToInt(frame::written).toArray();
        int reached = 0;
        for (int sample = 0; sample < RANDOM_PLACES; sample++) {
            Vector3f place = randomPlace(random, lights.get(random.nextInt(lights.size())), view.projection());
            reached += place == null ? 0 : reachedAt(frame, lights, written, place);
        }
        return reached;
    }

    /** How many of the lights, written at those places, reach a place, failing where one is not tried. */
    private static int reachedAt(Frame frame, List<Seen> lights, int[] written, Vector3f place) {
        int[] set = frame.lightsAt(place);
        int reached = 0;
        for (int at = 0; at < lights.size(); at++) {
            Seen light = lights.get(at);
            if (light.reaches(place) || light.reachesFromBox(place)) {
                assertTrue(written[at] >= 0 && contains(set, written[at]), light + " reaches " + place
                    + " but is not tried");
                reached++;
            }
        }
        return reached;
    }

    /**
     * A random point, stretch or spot light, round the camera, across the eye's plane, deep into the view or in the
     * last bin, some standing in, with a stand-in box or not.
     */
    private static Seen randomLight(String name, Random random) {
        float deep = switch (random.nextInt(10)) {
            case 0, 1, 2 -> 6F;
            case 3 -> 800F;
            default -> 200F;
        };
        Vector3f at = new Vector3f(random.nextFloat() * 60 - 30, random.nextFloat() * 30 - 15,
            8 - random.nextFloat() * (deep + 8));
        float reach = 0.5F + random.nextFloat() * 15;
        Seen light = switch (random.nextInt(3)) {
            case 0 -> Seen.point("random point " + name, at, reach);
            case 1 -> Seen.segment("random stretch " + name, at, new Vector3f(random.nextFloat() * 60 - 30,
                random.nextFloat() * 30 - 15, 8 - random.nextFloat() * (deep + 60)).sub(at).mul(random.nextFloat())
                .add(at), reach / 2);
            default -> Seen.spot("random spot " + name, at, new Vector3f(random.nextFloat() - 0.5F,
                random.nextFloat() - 0.5F, random.nextFloat() - 0.5F).add(0, 0, 1e-3F), reach * 2,
                5 + random.nextFloat() * 80);
        };
        if (random.nextInt(4) != 0 || light.cone() != 0F) {
            return light;
        }
        return random.nextBoolean() ? light.standingIn() : light.standingIn().boxed(randomBox(light, random));
    }

    /** A box of one to three blocks a side round a light's first end. */
    private static BlockBox randomBox(Seen light, Random random) {
        Vector3f at = VIEW_TO_WORLD.transformPosition(new Vector3f(light.first()));
        int x = (int) Math.floor(CAMERA.x + at.x);
        int y = (int) Math.floor(CAMERA.y + at.y);
        int z = (int) Math.floor(CAMERA.z + at.z);
        return BlockBox.of(x - random.nextInt(2), y - random.nextInt(2), z - random.nextInt(2), x + random.nextInt(2),
            y + random.nextInt(2), z + random.nextInt(2));
    }

    /**
     * A place on screen within or just past a light's reach, its margin in, or past a corner of its stand-in box, half
     * of them at the reach's edge, at times moved along its ray to just before or past a bin's start; null for one off
     * the screen that projection draws.
     */
    private static Vector3f randomPlace(Random random, Seen light, Matrix4f projection) {
        float share = random.nextBoolean() ? 0.999F : random.nextFloat() * 1.1F;
        Vector3f place = light.box() != null && random.nextBoolean()
            ? pastCorner(random, light.box(), (light.reach() + VOLUME_LIFT) * share)
            : offStretch(random, light, (light.reach() + LightVolume.BOB_MARGIN) * share);
        if (random.nextBoolean()) {
            int bin = 1 + random.nextInt(DepthBins.COUNT - 1);
            float depth = DepthBins.start(bin) * (random.nextBoolean() ? 1.0001F : 0.9999F);
            place.mul(depth / Math.max(-place.z, 1e-3F));
        }
        Vector4f clip = projection.transform(new Vector4f(place, 1F), new Vector4f());
        boolean onScreen = -place.z > 0.06F && Math.abs(clip.x) <= clip.w && Math.abs(clip.y) <= clip.w;
        return onScreen ? place : null;
    }

    /** A place that far from a random point of a light's stretch, in a random way. */
    private static Vector3f offStretch(Random random, Seen light, float away) {
        return new Vector3f(light.second()).sub(light.first()).mul(random.nextFloat()).add(light.first())
            .add(new Vector3f(random.nextFloat() - 0.5F, random.nextFloat() - 0.5F, random.nextFloat() - 0.5F)
                .normalize(away));
    }

    /** A place in view space that far out from a random corner of a box, away from the box on every axis. */
    private static Vector3f pastCorner(Random random, BlockBox box, float away) {
        int[] least = {box.minX(), box.minY(), box.minZ()};
        int[] most = {box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1};
        double[] corner = new double[3];
        Vector3f out = new Vector3f();
        for (int axis = 0; axis < 3; axis++) {
            boolean high = random.nextBoolean();
            corner[axis] = high ? most[axis] : least[axis];
            out.setComponent(axis, (high ? 1 : -1) * (0.2F + random.nextFloat()));
        }
        out.normalize(away);
        return VIEW.transformPosition(new Vector3f((float) (corner[0] - CAMERA.x) + out.x,
            (float) (corner[1] - CAMERA.y) + out.y, (float) (corner[2] - CAMERA.z) + out.z));
    }

    @Test
    void theCellsHoldFewerOfTheLightsTheTileAndBinHold() {
        List<Seen> lights = scene();
        Frame cut = frameOf(lights, false, true);
        Frame whole = frameOf(lights, false, false);
        assertEquals(0, whole.frame.getInt(BINS + 12), "uncut, a pixel reads its tile's row");
        assertTrue(cut.frame.getInt(BINS + 12) != 0, "cut, the frame says which bins");
        int fewer = 0;
        for (Vector3f place : places()) {
            List<Integer> inCell = lightsIn(cut.lightsAt(place));
            List<Integer> inTileAndBin = lightsIn(whole.lightsAt(place));
            assertTrue(inTileAndBin.containsAll(inCell), "at " + place);
            fewer += inCell.size() < inTileAndBin.size() ? 1 : 0;
        }
        assertTrue(fewer > places().size() / 10, "the cells leave out lights at " + fewer + " places");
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
    void aLightIsTriedAsFarPastItsStandInBoxsCornerAsItReachesFromIt() {
        Vector3f middle = VIEW_TO_WORLD.transformPosition(new Vector3f(0, 0, -20));
        int x = (int) Math.floor(CAMERA.x + middle.x);
        int y = (int) Math.floor(CAMERA.y + middle.y);
        int z = (int) Math.floor(CAMERA.z + middle.z);
        Vector3f center = inView(x + 0.5, y + 0.5, z + 0.5);
        Vector3f corner = new Vector3f(0, 0, Float.NEGATIVE_INFINITY);
        for (int at = 0; at < 8; at++) {
            Vector3f other = inView(x + (at & 1), y + (at >> 1 & 1), z + (at >> 2 & 1));
            corner = other.z > corner.z ? other : corner;
        }
        int bin = DepthBins.bin(-center.z - 4);
        float reach = -center.z - (float) Math.sqrt(0.75) - LightVolume.BOB_MARGIN - DepthBins.start(bin) - 0.05F;
        Seen light = Seen.point("a light standing in, its box", center, reach).standingIn()
            .boxed(BlockBox.of(x, y, z, x, y, z));
        Vector3f place = new Vector3f(corner).add(0, 0, reach + VOLUME_LIFT - 0.01F);
        assertTrue(light.reachesFromBox(place) && DepthBins.bin(-place.z) < bin,
            "toward the eye from the box's nearest corner, in the bin before the ball's own reach begins");
        Frame frame = frameOf(List.of(light));
        assertTrue(contains(frame.lightsAt(place), frame.written(light)), "the light is tried at " + place);
    }

    /** A place in the world, in view space. */
    private static Vector3f inView(double x, double y, double z) {
        return VIEW.transformPosition(new Vector3f((float) (x - CAMERA.x), (float) (y - CAMERA.y),
            (float) (z - CAMERA.z)));
    }

    @Test
    void theTableOfTheBlocksLightsStandingInLieInFollowsTheCells() {
        Frame frame = frameOf(scene());
        int firstRow = frame.frame().getInt(OWN_ROW);
        int slots = frame.frame().getInt(OWN_ROW + Integer.BYTES);
        assertTrue(firstRow > TiledLights.HEIGHT && slots > 0, "past the cells, row " + firstRow + ", " + slots);
        Vector3f at = VIEW_TO_WORLD.transformPosition(new Vector3f(2, -1.5F, -12));
        int key = OwnBlocks.key((int) Math.floor(CAMERA.x + at.x) - (int) Math.floor(CAMERA.x),
            (int) Math.floor(CAMERA.y + at.y) - (int) Math.floor(CAMERA.y),
            (int) Math.floor(CAMERA.z + at.z) - (int) Math.floor(CAMERA.z), OwnBlocks.LIES_IN);
        boolean found = false;
        int slot = OwnBlocks.home(key, slots);
        for (int probe = 0; probe < frame.frame().getInt(OWN_ROW + 2 * Integer.BYTES); probe++) {
            found |= frame.texels().getInt((firstRow * TiledLights.WIDTH + slot) * TiledLights.TEXEL_BYTES) == key;
            slot = (slot + 1) & (slots - 1);
        }
        assertTrue(found, "the short light standing in's block, where the shader looks");
    }

    @Test
    void aPixelCountsTheBinsCutBeforeItsOwnAsTheShaderDoes() throws IOException {
        assertTrue(DepthBinsTest.shader("light_blocks.glsl").contains(BITS_BELOW), "the shader's count, as ported");
        Random random = new Random(7);
        for (int at = 0; at < 100_000; at++) {
            int bits = random.nextInt();
            int bin = random.nextInt(DepthBins.COUNT);
            assertEquals(Integer.bitCount(bits & ~(-1 << bin)), bitsBelow(bits, bin), bits + " below " + bin);
        }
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
        lights.add(Seen.point("beside the eye, across its plane", new Vector3f(10, 0, -2), 5F));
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
        return frameOf(lights, false, true);
    }

    private static Frame frameOf(List<Seen> lights, boolean whole) {
        return frameOf(lights, whole, true);
    }

    private static Frame frameOf(List<Seen> lights, boolean whole, boolean cells) {
        return frameOf(lights, whole, cells, VIEWS[0]);
    }

    /**
     * Writes the lights' block, the frame's and the tiles' texture for the lights through that view, the bins held
     * whole and the tiles' sets cut into cells if asked, and the table of the blocks those standing in lie in after
     * them.
     */
    private static Frame frameOf(List<Seen> lights, boolean whole, boolean cells, View view) {
        List<World> drawn = lights.stream().map(light -> light.inWorld(VIEW_TO_WORLD)).toList();
        ScreenBounds screen = new ScreenBounds();
        if (view.known()) {
            screen.take(view.projection());
        }
        TiledLights tiled = new TiledLights();
        tiled.holdBinsWhole(whole);
        tiled.cutIntoCells(cells);
        LightBlocks blocks = new LightBlocks();
        ByteBuffer lightsBlock = buffer(LightBlocks.LIGHTS_BYTES);
        int count = blocks.writeLights(lightsBlock, buffer(VisibilityVolumes.BLOCK_BYTES),
            (into, light) -> into.position(into.position() + VisibilityVolumes.ENTRY_BYTES), VIEW, CAMERA, drawn,
            LightBlocks.Ends.AS_SET, light -> 0, light -> ((World) light).standsIn() ? STANDING_IN : -1,
            LightBlocks.Sources.NONE, tiled, screen);
        OwnBlocks own = new OwnBlocks();
        own.frame(drawnAt -> blocks.forEachWritten(drawn, drawnAt), CAMERA.x, CAMERA.y, CAMERA.z);
        ByteBuffer frame = buffer(LightBlocks.FRAME_BYTES);
        blocks.writeFrame(frame, 1920, 1080, count, false, 1F, false, 0, VIEW, CAMERA, 0.5F, 1F, tiled,
            (into, light) -> { }, GpuFacts.assumed("24 bits").planeSnap(), own);
        ByteBuffer texels = ByteBuffer.allocateDirect((tiled.rows() + own.rows()) * TiledLights.WIDTH
            * TiledLights.TEXEL_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(tiled.rows(), tiled.writeTexture(texels));
        assertEquals(own.rows(), own.writeTexture(texels));
        assertEquals(texels.capacity(), texels.position());
        return new Frame(lightsBlock, count, frame, texels);
    }

    /** A projection the frame is drawn through, and whether the renderer knows it, or holds its tiles to a slope. */
    private record View(Matrix4f projection, boolean known) { }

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
            int cut = frame.getInt(BINS + 12);
            return tileLights(place, wanted, (cut >> bin & 1) * (bitsBelow(cut, bin) + 1) * frame.getInt(TILES + 4));
        }

        /** Every light of the frame a place's tile holds. */
        int[] tileLightsAt(Vector3f place) {
            int[] every = new int[DepthBins.WORDS];
            for (int word = 0; word < DepthBins.WORDS; word++) {
                every[word] = DepthBins.firstLights(count, word);
            }
            return tileLights(place, every, 0);
        }

        /**
         * Of the lights wanted, those a place's tile holds, read that many rows down the texture, as luminelTileWords
         * and luminelLightWord find them.
         */
        private int[] tileLights(Vector3f place, int[] wanted, int rowsDown) {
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
                int texel = ((row + rowsDown) * columns + column) * words + word;
                int bits = listed ? texels.getInt(texel * Integer.BYTES)
                    : DepthBins.firstLights(frame.getInt(TILES + 8), word);
                found[word] = wanted[word] & bits;
            }
            return found;
        }
    }

    /** luminelBitsBelow, line for line. */
    private static int bitsBelow(int bits, int at) {
        int below = bits & ~(-1 << at);
        below -= below >> 1 & 0x55555555;
        below = (below & 0x33333333) + (below >> 2 & 0x33333333);
        below = (below + (below >> 4)) & 0x0F0F0F0F;
        below += below >> 8;
        return (below + (below >> 16)) & 63;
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
     * A light in view space: its ends, its reach, a spot light's aim and outer cone in degrees (0 for none), whether
     * it is placed standing in, and its stand-in box in the world, null for none.
     */
    private record Seen(String name, Vector3f first, Vector3f second, float reach, Vector3f aim, float cone,
        boolean standsIn, BlockBox box) {
        static Seen point(String name, Vector3f at, float reach) {
            return new Seen(name, at, at, reach, new Vector3f(), 0F, false, null);
        }

        static Seen segment(String name, Vector3f first, Vector3f second, float reach) {
            return new Seen(name, first, second, reach, new Vector3f(), 0F, false, null);
        }

        static Seen spot(String name, Vector3f at, Vector3f aim, float reach, float cone) {
            return new Seen(name, at, at, reach, new Vector3f(aim).normalize(), cone, false, null);
        }

        Seen standingIn() {
            return new Seen(name, first, second, reach, aim, cone, true, box);
        }

        Seen boxed(BlockBox standInBox) {
            return new Seen(name, first, second, reach, aim, cone, standsIn, standInBox);
        }

        /**
         * Whether the light can add to or change anything at a place, as the shader asks it, the margin its volume is
         * measured with in: within its reach and a spot light's cone (luminelReachesInCone, luminelStandInReaches).
         */
        boolean reaches(Vector3f place) {
            return distance(place) < reach + LightVolume.BOB_MARGIN && inCone(place);
        }

        /** Whether the light standing in recolors a place from its stand-in box, as reachesFromBox asks it. */
        boolean reachesFromBox(Vector3f place) {
            return box != null && standsIn && fromBox(place) < reach + VOLUME_LIFT && inCone(place);
        }

        private boolean inCone(Vector3f place) {
            Vector3f away = new Vector3f(place).sub(first);
            return cone == 0F
                || away.dot(aim) / Math.max(away.length(), 1e-4F) > (float) Math.cos(Math.toRadians(cone));
        }

        /** How far a place lies from the light's stand-in box, measured from the camera's block as the shader does. */
        private float fromBox(Vector3f place) {
            Vector3f at = VIEW_TO_WORLD.transformPosition(new Vector3f(place)).add((float) (CAMERA.x - Math.floor(
                CAMERA.x)), (float) (CAMERA.y - Math.floor(CAMERA.y)), (float) (CAMERA.z - Math.floor(CAMERA.z)));
            Vector3f least = new Vector3f(box.minX(), box.minY(), box.minZ()).sub((float) Math.floor(CAMERA.x),
                (float) Math.floor(CAMERA.y), (float) Math.floor(CAMERA.z));
            Vector3f most = new Vector3f(least).add(box.maxX() - box.minX() + 1, box.maxY() - box.minY() + 1,
                box.maxZ() - box.minZ() + 1);
            return new Vector3f(least).sub(at).max(new Vector3f(at).sub(most)).max(new Vector3f()).length();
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
                CAMERA.z + two.z, reach, facing, outer, standsIn, box);
        }
    }

    /** A white light in the world, as a backend is handed it. */
    private record World(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        Vector3f facing, float coneOuter, boolean standsIn, BlockBox box) implements DrawnLight {
        @Override
        public BlockBox standInBox() {
            return box;
        }

        @Override
        public int color() {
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
}
