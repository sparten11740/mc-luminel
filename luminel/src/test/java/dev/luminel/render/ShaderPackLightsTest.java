package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * The texture a shader pack reads the lights from (docs/shader-packs.md), read back as the include reads it: words,
 * floats to the bit, the header, lights relative to the camera with linear colour and cones as cosines, at most 256,
 * and each tile's lights, at most 32, so that every light reaching a position is found in its tile.
 */
class ShaderPackLightsTest {
    /** A camera far out, as a Sable plot lies, where a float alone could not place a light to the block. */
    private static final Vec3 CAMERA = new Vec3(2.0E7 + 0.5, 64.0, -3.25);
    /** A view turned and tipped, so that the tiles are seen to follow the view rather than the world's axes. */
    private static final Matrix4f VIEW = new Matrix4f().rotationX((float) Math.toRadians(20))
        .rotateY((float) Math.toRadians(35));
    /** How far in front of the camera the include takes a position's slopes at least, in blocks. */
    private static final float NEAREST = 1e-4F;
    /** Positions tried round each light in the lookup check. */
    private static final int TRIES = 400;

    @Test
    void theLayoutFitsTheTextureTheSpecDescribes() {
        assertEquals(10336, ShaderPackLights.WORDS);
        assertEquals(41, ShaderPackLights.HEIGHT);
        assertEquals(256 * 41 * 4, ShaderPackLights.BYTES);
        assertEquals(9, ShaderPackLights.TILE_WORDS);
        assertTrue(ShaderPackLights.MAX_LIGHTS <= 256, "a light's number fits the byte a tile lists it in");
    }

    @Test
    void theHeaderSaysWhatFollowsAndWhereTheMagicReadsLmnl() {
        Pack pack = write(List.of(point(0, 0, -6)), 41);
        assertEquals('L', pack.bytes.get(0));
        assertEquals('M', pack.bytes.get(1));
        assertEquals('N', pack.bytes.get(2));
        assertEquals('L', pack.bytes.get(3));
        assertEquals(ShaderPackLights.MAGIC, pack.word(0));
        assertEquals(3, pack.word(1), "version 3, whose lights carry their second end's colour");
        assertEquals(1, pack.word(2));
        assertEquals(32, pack.word(3));
        assertEquals(20, pack.word(4));
        assertEquals(ShaderPackLights.TILES_AT, pack.word(5));
        assertEquals(9, pack.word(6));
        assertEquals(32, pack.word(7));
        assertEquals(32, pack.word(8));
        assertEquals(18, pack.word(9));
        assertEquals(41, pack.word(26));
        IntStream.rangeClosed(27, 31).forEach(word -> assertEquals(0, pack.word(word), "word " + word + " is kept"));
    }

    @Test
    void theViewIsWrittenToTheBit() {
        Pack pack = write(List.of(), 0);
        float[] columns = {VIEW.m00(), VIEW.m01(), VIEW.m02(), VIEW.m10(), VIEW.m11(), VIEW.m12(), VIEW.m20(),
            VIEW.m21(), VIEW.m22(), VIEW.m30(), VIEW.m31(), VIEW.m32()};
        for (int at = 0; at < columns.length; at++) {
            assertEquals(Float.floatToRawIntBits(columns[at]), pack.word(ShaderPackLights.AT_VIEW + at));
        }
    }

    @Test
    void aLightFarOutIsWrittenRelativeToTheCameraToTheBit() {
        Light segment = new Light(CAMERA.x + 2.125, CAMERA.y + 1, CAMERA.z - 3, CAMERA.x + 2.125, CAMERA.y + 1,
            CAMERA.z - 7.5, 0xFF8000, 0.75F, 6F, new Vector3f(0, 0, 1), 0.5F, DrawnLight.OPEN_CONE,
            DrawnLight.OPEN_CONE);
        Pack pack = write(List.of(segment), 0);
        int at = ShaderPackLights.LIGHTS_AT;
        assertBits((float) (segment.x1() - CAMERA.x), pack.floatAt(at));
        assertBits(1F, pack.floatAt(at + 1));
        assertBits(-3F, pack.floatAt(at + 2));
        assertBits(6F, pack.floatAt(at + 3));
        assertBits(-7.5F, pack.floatAt(at + 6));
        assertBits(0.75F * LightBlocks.BRIGHTNESS, pack.floatAt(at + 7));
        assertBits(1F, pack.floatAt(at + 8));
        assertEquals(0.2158605F, pack.floatAt(at + 9), 1e-6F, "the colour's green with the sRGB curve taken off");
        assertBits(0F, pack.floatAt(at + 10));
        assertBits(0.5F, pack.floatAt(at + 11));
        assertBits(1F, pack.floatAt(at + 14));
        assertBits(-1F, pack.floatAt(at + 15));
        assertBits(-1F, pack.floatAt(at + 16));
        assertBits(1F, pack.floatAt(at + 17));
        assertEquals(0.2158605F, pack.floatAt(at + 18), 1e-6F, "one colour, so its second end's is the same");
        assertBits(0F, pack.floatAt(at + 19));
    }

    @Test
    void aSegmentWhoseColourRunsCarriesItsSecondEndsLinearColourAfterItsCones() {
        Light running = new Light(CAMERA.x, CAMERA.y, CAMERA.z - 3, CAMERA.x + 4, CAMERA.y, CAMERA.z - 3, 0xFF0000,
            1F, 6F, new Vector3f(), 1F, DrawnLight.OPEN_CONE, DrawnLight.OPEN_CONE, 0x0080FF);
        Pack pack = write(List.of(running), 0);
        int at = pack.lightAt(0);
        assertBits(1F, pack.floatAt(at + 8));
        assertBits(0F, pack.floatAt(at + 10));
        assertBits(0F, pack.floatAt(at + ShaderPackLights.LIGHT_END_COLOUR));
        assertEquals(0.2158605F, pack.floatAt(at + ShaderPackLights.LIGHT_END_COLOUR + 1), 1e-6F,
            "the second end's green, 0x80, with the sRGB curve taken off");
        assertBits(1F, pack.floatAt(at + ShaderPackLights.LIGHT_END_COLOUR + 2));
        assertBits(-1F, pack.floatAt(at + 16));
    }

    @Test
    void aSpotLightsConesAreWrittenAsTheCosinesOfTheirHalfAngles() {
        float inner = (float) Math.toRadians(10);
        float outer = (float) Math.toRadians(20);
        Pack pack = write(List.of(spot(0, 0, -6, new Vector3f(0, -1, 0), inner, outer)), 0);
        int at = ShaderPackLights.LIGHTS_AT;
        assertBits(-1F, pack.floatAt(at + 13));
        assertBits((float) Math.cos(outer), pack.floatAt(at + 15));
        assertBits((float) Math.cos(inner), pack.floatAt(at + 16));
    }

    @Test
    void everyByteSurvivesTheIncludesRoundingAsItReadsTheTexture() {
        for (int value = 0; value < 256; value++) {
            float sampled = value / 255F;
            assertEquals(value, (int) (sampled * 255F + 0.5F), "the include reads a channel back as its byte");
        }
    }

    @Test
    void aTextureOfNoneHasNoMagic() {
        ByteBuffer bytes = buffer();
        new ShaderPackLights().write(bytes, VIEW, CAMERA, List.of(point(0, 0, -6)), 1);
        ShaderPackLights.writeNone(bytes);
        assertEquals(0, new Pack(bytes).word(0));
        assertEquals(0, new Pack(bytes).word(2));
    }

    @Test
    void aLightBehindTheCameraIsLeftOut() {
        Matrix4f toWorld = VIEW.invert(new Matrix4f());
        Vector3f behind = toWorld.transformDirection(new Vector3f(0, 0, 20));
        Vector3f ahead = toWorld.transformDirection(new Vector3f(0, 0, -20));
        Pack pack = write(List.of(point(behind.x, behind.y, behind.z), point(ahead.x, ahead.y, ahead.z)), 0);
        assertEquals(1, pack.word(2));
        assertEquals(ahead.x, pack.floatAt(ShaderPackLights.LIGHTS_AT), 1e-5F);
    }

    @Test
    void atMost256LightsAreWrittenTheFirstInTheirOrder() {
        List<Light> lights = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            lights.add(point(0, 0, 0.001 * i));
        }
        Pack pack = write(lights, 0);
        assertEquals(256, pack.word(2));
        assertEquals(0.255F, pack.floatAt(pack.lightAt(255) + 2), 1e-6F, "the 256th light last");
    }

    @Test
    void aTileListsAtMost32LightsTheFirstInTheirOrder() {
        List<Light> lights = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            lights.add(point(0, 0.01 * i, 0));
        }
        Pack pack = write(lights, 0);
        List<Integer> first = IntStream.range(0, 32).boxed().toList();
        for (int tile = 0; tile < 32 * 18; tile++) {
            assertEquals(32, pack.tileCount(tile), "every light round the camera reaches every tile");
            assertEquals(first, pack.tileLights(tile));
        }
    }

    @Test
    void aLightToOneSideIsListedOnlyInTheTilesOnThatSide() {
        Matrix4f toWorld = VIEW.invert(new Matrix4f());
        Vector3f left = toWorld.transformDirection(new Vector3f(-12, 0, -10));
        Vector3f right = toWorld.transformDirection(new Vector3f(12, 0, -10));
        Pack pack = write(List.of(point(left.x, left.y, left.z, 2F), point(right.x, right.y, right.z, 2F)), 0);
        int columns = pack.word(8);
        int leftmost = 9 * columns;
        int rightmost = 9 * columns + columns - 1;
        assertEquals(List.of(0), pack.tileLights(leftmost));
        assertEquals(List.of(1), pack.tileLights(rightmost));
        assertEquals(List.of(), pack.tileLights(9 * columns + columns / 2), "the middle of the view lists neither");
    }

    @Test
    void aSpotLightIsListedOnlyInTheTilesItsConeReaches() {
        Matrix4f toWorld = VIEW.invert(new Matrix4f());
        Vector3f at = toWorld.transformDirection(new Vector3f(0, 0, -10));
        Vector3f right = toWorld.transformDirection(new Vector3f(1, 0, 0));
        Vector3f farLeft = toWorld.transformDirection(new Vector3f(-12, 0, -10));
        Light spot = spot(at.x, at.y, at.z, right, (float) Math.toRadians(10), (float) Math.toRadians(20));
        Pack asSpot = write(List.of(spot, point(farLeft.x, farLeft.y, farLeft.z, 2F)), 0);
        Pack asPoint = write(List.of(point(at.x, at.y, at.z, 6F), point(farLeft.x, farLeft.y, farLeft.z, 2F)), 0);
        int behindItsAim = asSpot.tileOf(toWorld.transformDirection(new Vector3f(-3, 0, -10)));
        int alongItsAim = asSpot.tileOf(toWorld.transformDirection(new Vector3f(4, 0, -10)));
        assertTrue(asPoint.tileLights(asPoint.tileOf(toWorld.transformDirection(new Vector3f(-3, 0, -10))))
            .contains(0), "a point of that reach lights behind the spot's aim");
        assertFalse(asSpot.tileLights(behindItsAim).contains(0), "the spot light is not listed behind its aim");
        assertTrue(asSpot.tileLights(alongItsAim).contains(0));
    }

    @Test
    void everyLightReachingAPositionInFrontIsListedInItsTile() {
        Random random = new Random(7);
        List<Light> lights = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            lights.add(point(random.nextGaussian() * 12, random.nextGaussian() * 6, random.nextGaussian() * 12,
                1F + random.nextFloat() * 6F));
        }
        Pack pack = write(lights, 0);
        int count = pack.word(2);
        for (int light = 0; light < count; light++) {
            assertFoundRound(pack, light, random);
        }
    }

    @Test
    void everyPositionWithinASpotLightsConeIsListedInItsTile() {
        Random random = new Random(11);
        List<Light> lights = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Vector3f aim = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(),
                (float) random.nextGaussian()).normalize();
            float outer = (float) Math.toRadians(5 + random.nextFloat() * 85);
            lights.add(spot(random.nextGaussian() * 12, random.nextGaussian() * 6, random.nextGaussian() * 12, aim,
                outer / 2, outer, 1F + random.nextFloat() * 8F));
        }
        Pack pack = write(lights, 0);
        for (int light = 0; light < pack.word(2); light++) {
            assertFoundInCone(pack, light, random);
        }
    }

    /**
     * Tries positions within a light's reach of its point, each in front of the camera: the tile each falls in, looked
     * up as the include does, lists the light, unless the tile is full.
     */
    private static void assertFoundRound(Pack pack, int light, Random random) {
        int at = pack.lightAt(light);
        Vector3f centre = new Vector3f(pack.floatAt(at), pack.floatAt(at + 1), pack.floatAt(at + 2));
        float reach = pack.floatAt(at + 3);
        for (int tried = 0; tried < TRIES; tried++) {
            Vector3f position = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(),
                (float) random.nextGaussian()).normalize(reach * random.nextFloat() * 0.999F).add(centre);
            assertListed(pack, light, position);
        }
    }

    /**
     * Tries positions within a spot light's reach and outer cone, read from its words as the include reads them, each
     * in front of the camera: the tile each falls in lists the light, unless the tile is full.
     */
    private static void assertFoundInCone(Pack pack, int light, Random random) {
        int at = pack.lightAt(light);
        Vector3f apex = new Vector3f(pack.floatAt(at), pack.floatAt(at + 1), pack.floatAt(at + 2));
        Vector3f aim = new Vector3f(pack.floatAt(at + 12), pack.floatAt(at + 13), pack.floatAt(at + 14));
        float outer = (float) Math.acos(pack.floatAt(at + 15));
        Vector3f side = Math.abs(aim.x) < 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f across = side.cross(aim).normalize();
        Vector3f other = aim.cross(across, new Vector3f());
        for (int tried = 0; tried < TRIES; tried++) {
            float off = outer * random.nextFloat() * 0.999F;
            float round = (float) (random.nextFloat() * 2 * Math.PI);
            Vector3f way = new Vector3f(aim).mul((float) Math.cos(off))
                .fma((float) (Math.sin(off) * Math.cos(round)), across)
                .fma((float) (Math.sin(off) * Math.sin(round)), other);
            assertListed(pack, light, way.mul(pack.floatAt(at + 3) * random.nextFloat() * 0.999F).add(apex));
        }
    }

    /** The tile a position in front of the camera falls in lists that light, unless the tile is full. */
    private static void assertListed(Pack pack, int light, Vector3f position) {
        int tile = pack.tileOf(position);
        if (pack.inFront(position) && pack.tileCount(tile) < ShaderPackLights.TILE_LIGHTS) {
            assertTrue(pack.tileLights(tile).contains(light), "light " + light + " reaches " + position
                + " in tile " + tile + ", which lists " + pack.tileLights(tile));
        }
    }

    private static Pack write(List<Light> lights, int frame) {
        ByteBuffer bytes = buffer();
        new ShaderPackLights().write(bytes, VIEW, CAMERA, lights, frame);
        return new Pack(bytes);
    }

    /** A buffer as the backend hands one over: direct, in the platform's byte order, which the writer ignores. */
    private static ByteBuffer buffer() {
        return ByteBuffer.allocateDirect(ShaderPackLights.BYTES).order(ByteOrder.nativeOrder());
    }

    private static void assertBits(float expected, float actual) {
        assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(actual), expected + " to the bit");
    }

    /** A white point light facing every way, that far from the camera in world axes, reaching eight blocks. */
    private static Light point(double x, double y, double z) {
        return point(x, y, z, 8F);
    }

    private static Light point(double x, double y, double z, float reach) {
        return new Light(CAMERA.x + x, CAMERA.y + y, CAMERA.z + z, CAMERA.x + x, CAMERA.y + y, CAMERA.z + z,
            0xFFFFFF, 1F, reach, new Vector3f(), 1F, DrawnLight.OPEN_CONE, DrawnLight.OPEN_CONE);
    }

    /** A white spot light that far from the camera, aimed that way, its cones in radians, reaching six blocks. */
    private static Light spot(double x, double y, double z, Vector3f aim, float inner, float outer) {
        return spot(x, y, z, aim, inner, outer, 6F);
    }

    private static Light spot(double x, double y, double z, Vector3f aim, float inner, float outer, float reach) {
        return new Light(CAMERA.x + x, CAMERA.y + y, CAMERA.z + z, CAMERA.x + x, CAMERA.y + y, CAMERA.z + z,
            0xFFFFFF, 1F, reach, aim, 1F, inner, outer);
    }

    /** The texture read as a pack's include reads it. */
    private record Pack(ByteBuffer bytes) {
        /** Word {@code index}: its texel's four bytes, red the least significant, as the include assembles them. */
        int word(int index) {
            int at = index * 4;
            return Byte.toUnsignedInt(bytes.get(at)) | Byte.toUnsignedInt(bytes.get(at + 1)) << 8
                | Byte.toUnsignedInt(bytes.get(at + 2)) << 16 | Byte.toUnsignedInt(bytes.get(at + 3)) << 24;
        }

        float floatAt(int index) {
            return Float.intBitsToFloat(word(index));
        }

        /** The first word of a light, by its number, where the header says the lights start and how long each is. */
        int lightAt(int light) {
            return word(3) + light * word(4);
        }

        /** A camera-relative position in view space, by the header's view. */
        Vector3f view(Vector3f position) {
            int at = ShaderPackLights.AT_VIEW;
            float x = floatAt(at) * position.x + floatAt(at + 3) * position.y + floatAt(at + 6) * position.z;
            float y = floatAt(at + 1) * position.x + floatAt(at + 4) * position.y + floatAt(at + 7) * position.z;
            float z = floatAt(at + 2) * position.x + floatAt(at + 5) * position.y + floatAt(at + 8) * position.z;
            return new Vector3f(x + floatAt(at + 9), y + floatAt(at + 10), z + floatAt(at + 11));
        }

        boolean inFront(Vector3f position) {
            return view(position).z < 0F;
        }

        /** The tile a camera-relative position falls in, as the include finds it. */
        int tileOf(Vector3f position) {
            Vector3f view = view(position);
            float depth = Math.max(-view.z, NEAREST);
            int columns = word(8);
            int rows = word(9);
            int grid = ShaderPackLights.AT_GRID;
            int column = place(view.x / depth, floatAt(grid), floatAt(grid + 2), columns);
            int row = place(view.y / depth, floatAt(grid + 1), floatAt(grid + 3), rows);
            return row * columns + column;
        }

        private static int place(float slope, float least, float most, int count) {
            return Math.clamp((int) Math.floor((slope - least) / (most - least) * count), 0, count - 1);
        }

        int tileCount(int tile) {
            return word(word(5) + tile * word(6));
        }

        /** The lights a tile lists, by their numbers, in its order. */
        List<Integer> tileLights(int tile) {
            int at = word(5) + tile * word(6);
            List<Integer> lights = new ArrayList<>();
            for (int listed = 0; listed < word(at); listed++) {
                lights.add(word(at + 1 + listed / 4) >>> (8 * (listed % 4)) & 0xFF);
            }
            return lights;
        }
    }

    /**
     * A light as a backend is handed it, its facing zero when it faces every way, its cones open but a spot's, its
     * colour at its second end the first's but where it runs.
     */
    private record Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour,
        float intensity, float reach, Vector3f facing, float fade, float coneInner, float coneOuter, int endColour)
        implements DrawnLight {
        /** A light of one colour. */
        Light(double x1, double y1, double z1, double x2, double y2, double z2, int colour, float intensity,
            float reach, Vector3f facing, float fade, float coneInner, float coneOuter) {
            this(x1, y1, z1, x2, y2, z2, colour, intensity, reach, facing, fade, coneInner, coneOuter, colour);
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
        public boolean shadows() {
            return false;
        }
    }
}
