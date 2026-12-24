package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * A light's visibility volume: all of it in open air, none behind a wall, a pillar's shadow as wide as it hides, a
 * lamp's own block hiding nothing, a lamp in a floor or wall of lamps or stone, or by slabs, lighting all that any of
 * its open faces sees and nothing past a second layer, a thick wall, or a block, slab or carpet on it, a light near a
 * solid face shining from beyond it, a strip on a wall lighting only the room before it, and the same shares whether or
 * not rays missing the box of solid blocks are marched; glass tinting what lies beyond it, never the room a light lying
 * on it faces, and never a place's reading beside a pane; slabs, stairs, snow layers, doors and trapdoors stopping
 * light only where a ray crosses their shapes, a light lying on a slab shining up and not through it, one inside a
 * shape shining from the open side nearest it, and a part-filled cell seen from its open part, weighed by how much of
 * it is open and read only by places whose own cell reaches it, stepping along each axis at most once through faces
 * where both open parts touch the same quarter, so a wall over snow reads as over the bare ground and none under a
 * trapdoor or past a door's plate reads beyond it; the texels read as the shader reads them giving what the shapes say,
 * the filtered read among them, either side of every cell's middle alike, the old blend where no block is filled in
 * part, a place within a solid cell reading every open one round it, and the known limits: a low step before a light
 * under its top leaves a band behind it, a cell reached only round a corner steps at the face between two cells that
 * reach each other, and a gap between two solid blocks meeting along an edge, which the old blend reads through, is
 * shut beside a block filled in part; and the shader's cube of eight cells.
 */
class VisibilityVolumeTest {
    /** The height the tests' lights hang at, in the middle of a section. */
    private static final int Y = 72;
    /** A share as close as the tests ask: a byte's step. */
    private static final float CLOSE = 1 / 255F;
    /** Red and blue stained glass's tints, from their sprites' means as vanilla draws them. */
    private static final int RED_GLASS = GlassTints.tint(new float[] {0.6F, 0.2F, 0.2F, 0.46F, 0F});
    private static final int BLUE_GLASS = GlassTints.tint(new float[] {0.2F, 0.3F, 0.7F, 0.46F, 0F});
    /** A color letting every channel through whole. */
    private static final int WHITE = 0xFFFFFF;
    /** A texel's byte standing for all of it. */
    private static final int TEXEL_FULL = 255;
    /** A block's sixteenth cubes along an edge. */
    private static final int SIXTEENTHS = 16;
    /** The shaders' include reading the volumes, as the shader is built from it. */
    private static final String OCCLUSION = shaderSource("/assets/luminel/shaders/include/occlusion.glsl");
    /** The shaders' stand-in math and lighting math, whose text the stand-in base's pin holds to. */
    private static final String STAND_IN = shaderSource("/assets/luminel/shaders/include/stand_in.glsl");
    private static final String LIGHTING = shaderSource("/assets/luminel/shaders/include/lighting.glsl");
    /** The shaders' include of the frame's blocks, which reads a light's shadows. */
    private static final String LIGHT_BLOCKS = shaderSource("/assets/luminel/shaders/include/light_blocks.glsl");
    /** The light shader's body, whose stand-in pass reads the volumes for what its lights recolor. */
    private static final String DEPTH_LIGHTS = shaderSource("/assets/luminel/shaders/include/depth_lights.glsl");
    /** The least light a surface counts as lit by, LUMINEL_SURFACE_LEAST_LIGHT, as pinned. */
    private static final double LEAST_LIGHT = 1 / 255.0;
    /** The least a channel of the stand-in blocks' light counts against its brightest, as pinned. */
    private static final double STAND_IN_LEAST_HUE = 0.3;
    /** How far past white under the game's light a pixel starts to glow by its own light, and wholly, as pinned. */
    private static final double GLOWS_FROM = 0.1;
    private static final double GLOWS = 0.2;
    /** How much a light on a surface grows by the headroom it had filled, LUMINEL_HEADROOM_BOOST, as pinned. */
    private static final double HEADROOM_BOOST = 1;
    /**
     * How much more a light standing in counts for each light level more its blocks give a place, and the most levels
     * counted, LUMINEL_STAND_IN_PROVENANCE and LUMINEL_STAND_IN_MOST_LEVELS, as pinned.
     */
    private static final double STAND_IN_PROVENANCE = 2.0;
    private static final double STAND_IN_MOST_LEVELS = 32.0;
    /**
     * As the include gives them: the mask's bit marking a wrapping cell within a block, how near a wrapping cell's
     * middle the four sides' mean takes over, in cells, and a third-layer texel for a cell kept by one share.
     */
    private static final int WRAPPING_NEAR = 1 << Integer.parseInt(inShader(
        "const int LUMINEL_WRAPPING_NEAR = 1 << (\\d+);")[0]);
    /** Where a mask names its one wrapping cell, and the name for many, as the shader reads them. */
    private static final int WRAPPING_SHIFT = Integer.parseInt(inShader(
        "const int LUMINEL_WRAPPING_SHIFT = (\\d+);")[0]);
    private static final int WRAPPING_MANY = Integer.parseInt(inShader(
        "const int LUMINEL_WRAPPING_MANY = (\\d+);")[0]);
    private static final double SIDES_FADE = Double.parseDouble(inShader(
        "const float LUMINEL_SIDES_FADE = ([0-9.]+);")[0]);
    private static final int ONE_SHARE = -1;
    /**
     * The include's cube of eight cells as bits among a cell's neighbors, the steps along y and z of the shift that
     * moves it to a place's least cell, and how it takes out the place's own bit: the bits kept below it, then the
     * shift down and up of those above.
     */
    private static final int EIGHT_CELLS = Integer.parseInt(inShader("const int LUMINEL_EIGHT_CELLS = (\\d+);")[0]);
    private static final int[] EIGHT_SHIFT = Arrays.stream(inShader(
        "int eight = LUMINEL_EIGHT_CELLS << \\(from\\.x \\+ (\\d+) \\* from\\.y \\+ (\\d+) \\* from\\.z\\);"))
        .mapToInt(Integer::parseInt).toArray();
    private static final String[] OWN_OUT = inShader(
        "int others = \\(eight & 0x([0-9A-F]+)\\) \\| \\(\\(eight >> (\\d+)\\) << (\\d+)\\);");
    private static final int[] OWN_TAKEN_OUT = {Integer.parseInt(OWN_OUT[0], 16), Integer.parseInt(OWN_OUT[1]),
        Integer.parseInt(OWN_OUT[2])};

    /** The shapes the tests' grids name blocks' shapes by, and the names of those the tests place. */
    private final BlockShapes shapes = new BlockShapes();
    private final int bottomSlab = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16});
    private final int topSlab = shapes.nameOf(new byte[] {0, 8, 0, 16, 16, 16});
    /** Stairs climbing east: a bottom half and the back's upper quarter. */
    private final int stairs = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 16});
    /** A door closed along its west side, and open along its north side. */
    private final int doorClosed = shapes.nameOf(new byte[] {0, 0, 0, 3, 16, 16});
    private final int doorOpen = shapes.nameOf(new byte[] {0, 0, 0, 16, 16, 3});
    /** Snow one layer deep and seven, and a closed bottom trapdoor. */
    private final int snow = shapes.nameOf(new byte[] {0, 0, 0, 16, 2, 16});
    private final int deepSnow = shapes.nameOf(new byte[] {0, 0, 0, 16, 14, 16});
    private final int trapdoor = shapes.nameOf(new byte[] {0, 0, 0, 16, 3, 16});
    /** A carpet, a sixteenth of a block high. */
    private final int carpet = shapes.nameOf(new byte[] {0, 0, 0, 16, 1, 16});
    /** Stairs turned round an outer corner, a bottom half and the north-east upper quarter, and their mirror. */
    private final int outerStairs = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 8});
    private final int mirroredStairs = shapes.nameOf(new byte[] {0, 0, 0, 16, 8, 16, 0, 8, 0, 8, 16, 8});
    /** A door closed along its south side. */
    private final int doorSouth = shapes.nameOf(new byte[] {0, 0, 13, 16, 16, 16});
    /** A lectern's base and post, and a dirt path. */
    private final int lectern = shapes.nameOf(new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12});
    /** A piston head facing north, whose open part wraps its arm. */
    private final int piston = shapes.nameOf(new byte[] {0, 0, 0, 16, 16, 4, 6, 6, 4, 10, 10, 16});
    private final int path = shapes.nameOf(new byte[] {0, 0, 0, 16, 15, 16});
    /** The shapes the random scenes scatter. */
    private final int[] kinds = {bottomSlab, topSlab, stairs, doorClosed, doorOpen, snow, deepSnow, trapdoor,
        outerStairs, lectern};

    private final Set<Long> solid = new HashSet<>();
    private final Map<Long, Integer> glass = new HashMap<>();
    private final Map<Long, Integer> shaped = new HashMap<>();

    @Test
    void aVolumeServesALightThatWentOnWhereTheOneShownWasWorkedOutNoNearer() {
        VisibilityVolume[] at = new VisibilityVolume[5];
        for (int x = 0; x < at.length; x++) {
            at[x] = fitted(point(x, Y, 0, 8));
        }
        DrawnLight light = point(3, Y, 0, 8);
        assertTrue(at[2].servesLate(light, at[0]), "from nearer");
        assertTrue(at[4].servesLate(light, at[1]), "from nearer, past it");
        assertTrue(at[2].servesLate(light, at[4]), "from as near, as it is the newer");
        assertFalse(at[0].servesLate(light, at[2]), "from farther");
        assertTrue(at[0].servesLate(point(300, Y, 0, 8), null), "from however far, with none shown");
        assertFalse(at[2].servesLate(point(3, Y, 0, 9), at[0]), "of another reach");
        assertTrue(at[0].servesLate(light, fitted(point(3, Y, 0, 9))), "of its reach, the one shown of another");
        assertTrue(fitted(strip(3, 100)).servesLate(strip(3, 200), fitted(strip(3, 0))), "turned less, though by 100");
        assertFalse(fitted(strip(3, 0)).servesLate(strip(3, 50), fitted(strip(3, 20))), "turned more than that shown");
    }

    @Test
    void aVolumeSeesALightWhereItsOwnLightReaches() {
        fill(3, Y - 9, -9, 3, Y + 9, 9);
        fill(-5, Y, 0, -4, Y, 0);
        VisibilityVolume volume = new VisibilityVolume();
        volume.copyFrom(worked(point(0.5, Y + 0.5, 0.5, 8)));
        assertTrue(volume.sees(point(0.5, Y + 0.5, 4.5, 8)), "in the open");
        assertFalse(volume.sees(point(5.5, Y + 0.5, 0.5, 8)), "behind the wall");
        assertFalse(volume.sees(point(100.5, Y + 0.5, 0.5, 8)), "out of its box");
        assertFalse(volume.sees(point(-6.5, Y + 7.5, 7.5, 8)), "past its reach");
        assertTrue(volume.sees(point(3.5, Y + 0.5, 0.5, 8)), "a lamp in the wall");
        assertTrue(volume.sees(point(-3.5, Y + 0.5, 0.5, 8)), "a lamp facing it");
        assertTrue(volume.sees(point(3.1, Y + 0.5, 0.5, 8)), "just within the wall's near face");
        assertFalse(volume.sees(point(3.9, Y + 0.5, 0.5, 8)), "just within its far face");
        assertTrue(volume.sees(new TestLight(3, Y + 0.5, 0.5, 3, Y + 2.5, 0.5, 8, -1, 0, 0)), "a strip on its face");
        assertFalse(volume.sees(new TestLight(4, Y + 0.5, 0.5, 4, Y + 2.5, 0.5, 8, 1, 0, 0)), "one on its far face");
        assertFalse(volume.sees(new TestLight(1.5, Y + 0.5, 0.5, 5.5, Y + 0.5, 0.5, 8, 0, 0, 0)), "one end behind it");
    }

    /** An upright strip at that x, turned so many degrees about the vertical. */
    private static DrawnLight strip(double x, double turned) {
        double turn = Math.toRadians(turned);
        return new TestLight(x, Y, 0, x, Y + 1, 0, 8, Math.cos(turn), 0, Math.sin(turn));
    }

    private static VisibilityVolume fitted(DrawnLight light) {
        VisibilityVolume volume = new VisibilityVolume();
        volume.fit(light);
        return volume;
    }

    @Test
    void openAirLetsAllOfTheLightThrough() {
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(17, volume.sizeX);
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                assertEquals(1F, volume.shareAt(x, Y - 3, z), CLOSE, "within the reach");
            }
        }
        assertEquals(0F, volume.shareAt(8, Y + 8, 8), CLOSE, "beyond the reach, where the shader never reads");
    }

    @Test
    void aWallKeepsTheLightOffWhatLiesBehindIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "before the wall");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "behind the wall");
        assertEquals(0F, volume.shareAt(8, Y + 3, 3), CLOSE, "behind the wall, off to one side");
    }

    @Test
    void aPillarsShadowIsAsWideAsThePillarHides() {
        fill(2, Y - 8, 0, 2, Y + 8, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(8, Y, 0), CLOSE, "straight behind the pillar");
        assertEquals(0F, volume.shareAt(8, Y, -2), CLOSE, "within the shadow's edge, which widens behind it");
        assertEquals(0F, volume.shareAt(8, Y, 2), CLOSE, "the same the other way");
        assertEquals(1F, volume.shareAt(8, Y, 3), CLOSE, "past the shadow's edge");
        assertEquals(1F, volume.shareAt(5, Y, 5), CLOSE, "well off to its side");
    }

    @Test
    void aLampsOwnBlockHidesNothingRoundIt() {
        fill(0, Y, 0, 0, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 6));
        assertEquals(1F, volume.shareAt(1, Y, 0), CLOSE);
        assertEquals(1F, volume.shareAt(0, Y + 1, 0), CLOSE);
        assertEquals(1F, volume.shareAt(3, Y - 1, 2), CLOSE);
    }

    @Test
    void aLightNearASolidFaceShinesFromBeyondIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void aStripOnAWallLightsTheRoomBeforeItAndNotTheOneBehind() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "the wall's own face");
        assertEquals(1F, volume.shareAt(-2, Y - 2, 4), CLOSE, "the room it faces");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "the room behind the wall");
    }

    @Test
    void theClearBoxFillsARoomAndStopsAtAShadow() {
        fill(-5, Y - 2, -5, 5, Y + 3, 5);
        clear(-4, Y - 1, -4, 4, Y + 2, 4);
        VisibilityVolume room = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(-4 - room.leastX, room.clearLeast[0], "out to the room's west wall");
        assertEquals(4 - room.leastX, room.clearMost[0]);
        assertEquals(Y - 1 - room.leastY, room.clearLeast[1], "down to its floor");
        assertEquals(Y + 2 - room.leastY, room.clearMost[1], "up to its ceiling");
        solid.clear();
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume walled = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(2 - walled.leastX, walled.clearMost[0], "up to the wall, whose far side is dark");
        assertEquals(0, walled.clearLeast[0], "the open side out to the box's edge, past the reach");
    }

    @Test
    void everyPlaceTheClearBoxHoldsReadsAllOfTheLightThoughItReachesIntoTheWallsRoundIt() {
        Random random = new Random(23);
        int intoSolid = 0;
        for (int scene = 0; scene < 24; scene++) {
            solid.clear();
            glass.clear();
            shaped.clear();
            int floor = Y - 1 - random.nextInt(3);
            int ceiling = Y + 2 + random.nextInt(4);
            int west = -1 - random.nextInt(6);
            int east = 1 + random.nextInt(6);
            fill(-12, floor - 2, -12, 12, floor, 12);
            fill(west - 1, floor, -12, west, ceiling, 12);
            fill(east, floor, -12, east + 1, ceiling, 12);
            if (scene % 4 != 3) {
                fill(-12, ceiling, -12, 12, ceiling + 1, 12);
            }
            if (scene % 3 == 1) {
                scatter(random, 6, west + 1, floor + 1, -8, east - 1, ceiling - 1, 8);
                scatterGlass(random, 4, west + 1, floor + 1, -8, east - 1, ceiling - 1, 8);
            }
            if (scene % 3 == 2) {
                shape(west + 1, floor + 1, 3, east - 1, floor + 1, 3, kinds[scene % kinds.length]);
            }
            double x = random.nextInt(east - west - 1) + west + 1 + random.nextDouble();
            double z = random.nextInt(9) - 4 + random.nextDouble();
            DrawnLight light = scene % 2 == 0 ? new TestLight(x, floor + 1 + 1 / 32.0, z, x + 1, floor + 1 + 1 / 32.0,
                z, 8, 0, 1, 0) : point(x, floor + 1.5 + random.nextDouble(), z, 8);
            solid.remove(key((int) Math.floor(x), floor + 1, (int) Math.floor(z)));
            intoSolid += assertClearBoxReadWhole(worked(light), light, random);
        }
        assertTrue(intoSolid > 1000, intoSolid + " places past the clear cells, in the solid layers round them");
    }

    /**
     * Holds every place a volume's clear box, as an entry writes it, holds to reading all of the light, as the shader
     * reads it: but the 256th past a clear cell's middle on a side not solid, which the shader's filter weighs nothing
     * and this read a little, and the last block of the reach, whose places may weigh a cell beyond it a little; how
     * many of those lie past the clear cells' middles, in a solid layer.
     */
    private static int assertClearBoxReadWhole(VisibilityVolume volume, DrawnLight light, Random random) {
        int[] origin = {volume.leastX, volume.leastY, volume.leastZ};
        double[] least = new double[3];
        double[] most = new double[3];
        for (int axis = 0; axis < 3; axis++) {
            least[axis] = origin[axis] + volume.clearLeast[axis] + 0.5
                + Math.min(VisibilityVolumes.edge(axis, volume.solidSides, false) + VisibilityVolumes.NO_SHARE, 0);
            most[axis] = origin[axis] + volume.clearMost[axis] + 0.5
                + Math.max(VisibilityVolumes.edge(axis, volume.solidSides, true) - VisibilityVolumes.NO_SHARE, 0);
        }
        int past = 0;
        for (int sample = 0; sample < 4000; sample++) {
            double[] place = new double[3];
            Arrays.setAll(place, axis -> least[axis] + random.nextDouble() * (most[axis] - least[axis]));
            if (distanceToStretch(light, place) >= light.reach() - 1) {
                continue;
            }
            double[] seen = shaderRead(volume, place, true);
            for (double channel : seen) {
                assertEquals(1, channel, 1e-6, "the place " + Arrays.toString(place) + " in the clear box");
            }
            boolean outside = false;
            for (int axis = 0; axis < 3; axis++) {
                outside |= place[axis] < origin[axis] + volume.clearLeast[axis] + 0.5
                    || place[axis] > origin[axis] + volume.clearMost[axis] + 0.5;
            }
            past += outside ? 1 : 0;
        }
        return past;
    }

    /** How far a place lies from a light's stretch, in blocks. */
    private static double distanceToStretch(DrawnLight light, double[] place) {
        double[] start = {light.x1(), light.y1(), light.z1()};
        double[] along = {light.x2() - light.x1(), light.y2() - light.y1(), light.z2() - light.z1()};
        double lengthSquared = along[0] * along[0] + along[1] * along[1] + along[2] * along[2];
        double share = 0;
        for (int axis = 0; axis < 3 && lengthSquared > 0; axis++) {
            share += (place[axis] - start[axis]) * along[axis] / lengthSquared;
        }
        double clamped = Math.clamp(share, 0, 1);
        double squared = 0;
        for (int axis = 0; axis < 3; axis++) {
            double apart = place[axis] - start[axis] - along[axis] * clamped;
            squared += apart * apart;
        }
        return Math.sqrt(squared);
    }

    @Test
    void raysMissingTheBoxOfSolidBlocksAreClearAsTheMarchFindsThem() {
        Random random = new Random(20261115L);
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8), point(-3.2, Y + 1.9, 2.7, 6),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0),
            new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 8, -1, 0, 0));
        for (int scene = 0; scene < 12; scene++) {
            solid.clear();
            if (scene % 2 == 0) {
                scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            } else {
                scatter(random, 4 + scene * 4, 5, Y - 5, 5, 10, Y + 5, 10);
            }
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void theMaskIsClearOnlyWhereEveryPlaceReadsAllOfTheLight() {
        scatter(new Random(7), 40, -6, Y - 4, -6, 6, Y + 4, 6);
        clear(0, Y, 0, 0, Y, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        ShadowMask mask = new ShadowMask();
        mask.follow(0, Y, 0);
        volume.markShadowed(mask, 3, new byte[2][volume.cells()]);
        int clear = 0;
        int shadowed = 0;
        for (int cell = 0; cell < volume.cells(); cell++) {
            int x = volume.leastX + cell % volume.sizeX;
            int y = volume.leastY + cell / volume.sizeX % volume.sizeY;
            int z = volume.leastZ + cell / (volume.sizeX * volume.sizeY);
            if ((mask.at(x, y, z) >> 3 & 1) != 0) {
                shadowed++;
                continue;
            }
            clear++;
            assertEquals(0, mask.at(x, y, z), "no other light's bit");
            assertAllSeenWithin(volume, x, y, z);
        }
        assertTrue(clear > 1000 && shadowed > 100, clear + " blocks clear, " + shadowed + " that may be shadowed");
        assertEquals(-1, mask.at(40, Y, 0), "a block outside the window may be shadowed by every light");
    }

    @Test
    void glassTintsTheLightBeyondItAndNotBeforeIt() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertTrue(volume.colored);
        assertEquals(1F, volume.shareAt(2, Y, 0), CLOSE, "before the glass");
        assertEquals(WHITE, volume.tintSeenAt(2, Y, 0), "before the glass");
        assertEquals(1F, volume.shareAt(5, Y, 0), CLOSE, "glass stops nothing");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(5, Y, 0), "beyond the glass");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(7, Y + 3, -4), "beyond it, slanting through it once");
    }

    @Test
    void glassTwoBlocksThickTintsOnceAsTheGameDrawsNoFaceBetween() {
        glaze(3, Y - 8, -8, 4, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y, 0));
    }

    @Test
    void glassBehindGlassTintsTwice() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        glaze(4, Y - 8, -8, 4, Y + 8, 8, BLUE_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        int seen = volume.tintSeenAt(6, Y, 0);
        for (int shift = 0; shift <= 16; shift += 8) {
            float through = (RED_GLASS >> shift & 255) * (BLUE_GLASS >> shift & 255) / 255F;
            assertEquals(through, seen >> shift & 255, 1F, "the channel shifted by " + shift);
        }
    }

    @Test
    void aBoxWithoutGlassIsNotColored() {
        glaze(30, Y, 0, 30, Y, 0, RED_GLASS);
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(false, volume.colored, "glass beyond the box");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "behind the wall");
    }

    @Test
    void aStripLyingOnGlassLightsTheRoomItFacesUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(3, Y + 0.5, -3, 3, Y + 0.5, 3, 12, -1, 0, 0));
        assertAllUntinted(volume, 2, Integer.MAX_VALUE, "the room the strip faces");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y, 0), "the room behind the glass");
    }

    @Test
    void aCornerStripByGlassAndAWallLightsTheRoomUntinted() {
        glaze(3, Y - 8, -12, 3, Y + 8, 12, RED_GLASS);
        fill(-12, Y - 8, 3, 3, Y + 8, 3);
        DrawnLight corner = new TestLight(2.75, Y - 1.5, 2.75, 2.75, Y + 2.5, 2.75, 12, -Math.sqrt(0.5), 0,
            -Math.sqrt(0.5));
        assertAllUntinted(worked(corner), 2, 2, "the room the strip faces, grazing the glass along its face");
    }

    @Test
    void aLightNearAGlassFaceShinesFromBeyondItAndOneDeepInGlassFromItsBlock() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume near = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, near.tintSeenAt(1, Y, 0), "the room it lies before");
        assertEquals(RED_GLASS & WHITE, near.tintSeenAt(6, Y, 0), "through the glass");
        VisibilityVolume deep = worked(point(3.5, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, deep.tintSeenAt(1, Y, 0), "its own glass tints none of its light");
        assertEquals(WHITE, deep.tintSeenAt(6, Y, 0), "either way");
    }

    @Test
    void aLightNearAGlassFaceReachesSlantedCellsBeforeItUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(WHITE, volume.tintSeenAt(2, Y + 3, -4), "slanted up and along the glass, before it");
        assertEquals(WHITE, volume.tintSeenAt(-4, Y - 3, 6), "slanted down and along it, farther");
    }

    @Test
    void aSegmentInGlassEndingOnABlocksFaceReachesSlantedCellsBeforeItUntinted() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(3.1, Y + 0.5, -2, 3.1, Y + 0.5, 2, 8, 0, 0, 0));
        assertEquals(WHITE, volume.tintSeenAt(2, Y + 4, 6), "beyond its end, slanted up and along the glass");
        assertEquals(WHITE, volume.tintSeenAt(2, Y - 3, -6), "beyond its start, slanted down and along it");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(5, Y, 0), "through the glass");
    }

    @Test
    void aLampNearTwoFacesShinesThroughTheNearestOpenOne() {
        fill(3, Y, 0, 3, Y, 0);
        fill(2, Y, 0, 2, Y, 0);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.2, 8));
        assertEquals(1F, volume.shareAt(3, Y, -3), CLOSE, "past the open face, a tenth of a block farther");
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "past the lamp's far side, which it no longer shines from");
    }

    @Test
    void aRowInAFloorOfLampsLightsTheFootOfAWallEightRowsOff() {
        fill(-8, Y - 2, -4, 8, Y, 8);
        fill(-8, Y + 1, -5, 8, Y + 5, -5);
        VisibilityVolume volume = worked(new TestLight(-7.5, Y + 0.5, 4.5, 7.5, Y + 0.5, 4.5, 12, 0, 0, 0));
        assertEquals(1F, volume.shareAt(0, Y + 1, -4), CLOSE, "the wall's foot, eight rows off");
        assertEquals(1F, volume.shareAt(0, Y + 3, -4), CLOSE, "the wall two blocks up");
        assertEquals(0F, volume.shareAt(0, Y + 1, -6), CLOSE, "behind the wall");
    }

    @Test
    void aRowInAWallOfLampsLightsTheRoomsEitherSide() {
        fill(-8, Y - 2, -8, 8, Y - 1, 8);
        fill(-4, Y, 0, 4, Y + 4, 0);
        VisibilityVolume volume = worked(new TestLight(-3.5, Y + 4.5, 0.5, 3.5, Y + 4.5, 0.5, 12, 0, 0, 0));
        assertEquals(1F, volume.shareAt(0, Y, -2), CLOSE, "the floor before it, four rows down");
        assertEquals(1F, volume.shareAt(0, Y, 2), CLOSE, "the floor behind it, four rows down");
    }

    @Test
    void aLampInAStoneFloorLightsTheFloorBesideIt() {
        fill(-8, Y - 2, -8, 8, Y, 8);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 0), CLOSE, "three blocks off, just over the floor");
    }

    @Test
    void aLampInAStoneWallLightsTheGroundAlongItsFoot() {
        fill(-8, Y - 2, -8, 8, Y - 1, 8);
        fill(-8, Y, 0, 8, Y + 5, 2);
        VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y, -1), CLOSE, "the ground before the wall, three blocks along it");
    }

    @Test
    void aLampUnderASlabLightsWhatItsOpenSideSees() {
        fill(0, Y - 6, 0, 0, Y, 0);
        shape(0, Y + 1, 0, 0, Y + 1, 0, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(1, Y + 2, 0), CLOSE, "over its side, by the slab");
        assertEquals(1F, volume.shareAt(3, Y + 4, 0), CLOSE, "further over its side");
    }

    @Test
    void aLampBesideATopSlabLightsWhatItsTopSees() {
        fill(0, Y - 6, 0, 0, Y, 0);
        shape(1, Y, 0, 1, Y, 0, topSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 0), CLOSE, "past the slab, a block up");
        assertEquals(1F, volume.shareAt(4, Y + 2, 0), CLOSE, "past the slab, two blocks up");
    }

    @Test
    void aLampAtALedgesEdgeLightsOverABlockBeforeItsSideAlongXAndZ() {
        fill(-8, Y - 6, -8, 0, Y, 8);
        fill(2, Y + 1, 0, 2, Y + 1, 0);
        assertEquals(1F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(2, Y + 2, 0), CLOSE, "the edge along z");
        solid.clear();
        fill(-8, Y - 6, -8, 8, Y, 0);
        fill(0, Y + 1, 2, 0, Y + 1, 2);
        assertEquals(1F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(0, Y + 2, 2), CLOSE, "the edge along x");
    }

    @Test
    void aRowLightsNothingPastASecondLayerOfLamps() {
        fill(-8, Y - 2, -8, 8, Y - 1, 8);
        fill(-4, Y, 0, 4, Y + 4, 1);
        VisibilityVolume volume = worked(new TestLight(-3.5, Y + 2.5, 0.5, 3.5, Y + 2.5, 0.5, 12, 0, 0, 0));
        assertEquals(1F, volume.shareAt(0, Y, -2), CLOSE, "the room its open face lights");
        assertEquals(0F, volume.shareAt(0, Y + 2, 3), CLOSE, "past the second layer, level with it");
        assertEquals(0F, volume.shareAt(0, Y, 3), CLOSE, "past the second layer, below it");
    }

    @Test
    void aLampInAThickStoneWallLightsNothingBehindIt() {
        fill(-8, Y - 2, -8, 8, Y - 1, 8);
        fill(-8, Y, 0, 8, Y + 5, 2);
        VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(0, Y + 2, 3), CLOSE, "behind the wall");
        assertEquals(0F, volume.shareAt(3, Y, 4), CLOSE, "behind the wall, along it");
    }

    @Test
    void aCoveredLampLightsNothing() {
        fill(-8, Y - 2, -8, 8, Y, 8);
        fill(0, Y + 1, 0, 0, Y + 1, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(0, Y + 3, 0), CLOSE, "over the stone on it");
        assertEquals(0F, volume.shareAt(3, Y + 1, 0), CLOSE, "beside it, over the floor");
    }

    @Test
    void aLampInAFloorUnderABottomSlabLightsNothingOverIt() {
        fill(-8, Y - 2, -8, 8, Y, 8);
        shape(0, Y + 1, 0, 0, Y + 1, 0, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(0, Y + 3, 0), CLOSE, "over the slab");
        assertEquals(0F, volume.shareAt(3, Y + 1, 0), CLOSE, "beside it, over the floor");
    }

    @Test
    void aLampInAFloorUnderACarpetLightsNothingOverIt() {
        fill(-8, Y - 2, -8, 8, Y, 8);
        shape(0, Y + 1, 0, 0, Y + 1, 0, carpet);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(0, Y + 3, 0), CLOSE, "over the carpet");
        assertEquals(0F, volume.shareAt(3, Y + 1, 0), CLOSE, "beside it, over the floor");
    }

    @Test
    void aFacingLightLiftedIntoGlassBesideAFloorShinesFromBeforeTheGlass() {
        fill(-8, Y - 1, -8, 10, Y - 1, 8);
        glaze(3, Y, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(new TestLight(2.7, Y + 0.05, -2, 2.7, Y + 0.05, 2, 8, 1, 0, 0));
        assertEquals(WHITE, volume.tintSeenAt(0, Y + 1, 0), "the room it lies in");
        assertEquals(RED_GLASS & WHITE, volume.tintSeenAt(6, Y + 1, 0), "through the glass it faces");
    }

    @Test
    void aLightNearASolidFaceLightsSlantedCellsBeforeIt() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        VisibilityVolume volume = worked(point(3.1, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y + 3, -4), CLOSE, "slanted up and along the wall, before it");
        assertEquals(1F, volume.shareAt(-4, Y - 3, 6), CLOSE, "slanted down and along it, farther");
    }

    @Test
    void theClearBoxStopsShortOfGlass() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(2 - volume.leastX, volume.clearMost[0], "up to the glass");
    }

    @Test
    void theMaskMarksGlassAndWhatLiesTintedBeyondIt() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        ShadowMask mask = new ShadowMask();
        mask.follow(0, Y, 0);
        volume.markShadowed(mask, 0, new byte[2][volume.cells()]);
        assertEquals(1, mask.at(3, Y, 0) & 1, "the glass");
        assertEquals(1, mask.at(6, Y, 0) & 1, "tinted beyond it");
        assertEquals(0, mask.at(2, Y, 0) & 1, "before the glass, which no place reads past");
        assertEquals(0, mask.at(-3, Y, 0) & 1, "the open room before it");
    }

    @Test
    void aColoredTexelHoldsEachChannelAndGlassLetsNoneIn() {
        glaze(3, Y - 8, -8, 3, Y + 8, 8, RED_GLASS);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(RED_GLASS & WHITE, Integer.reverseBytes(texel(volume, 5, Y, 0)) >>> 8,
            "red, green and blue beyond the glass");
        assertEquals(255, texel(volume, 5, Y, 0) >>> 24, "letting light in");
        assertEquals(0, texel(volume, 3, Y, 0), "the glass itself");
        assertEquals(0xFFFFFFFF, texel(volume, 2, Y, 0), "before the glass");
    }

    @Test
    void raysMissingTheBoxOfGlassAndSolidBlocksAreUntintedAsTheMarchFindsThem() {
        Random random = new Random(20261117L);
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0));
        for (int scene = 0; scene < 8; scene++) {
            solid.clear();
            glass.clear();
            scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            scatterGlass(random, 6 + scene * 4, 4, Y - 5, -10, 10, Y + 5, 10);
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void aGlassBlockChangedInTheBoxMakesTheVolumeStale() {
        glaze(3, Y, 0, 3, Y, 0, RED_GLASS);
        DrawnLight light = point(0.5, Y + 0.5, 0.5, 8);
        OcclusionGrid grid = grid(light.x1(), light.y1(), light.z1());
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        assertEquals(false, volume.stale(grid), "nothing changed");
        grid.setTint(3, Y, 0, BLUE_GLASS);
        assertTrue(volume.stale(grid), "the red glass made blue");
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        grid.setTint(3, Y, 0, GlassTints.NONE);
        assertTrue(volume.stale(grid), "the glass taken away");
    }

    @Test
    void aSlabFloorKeepsALightUnderItFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room under the floor");
        assertEquals(0F, volume.shareAt(3, Y + 2, 2), CLOSE, "the slab's open half, over it");
        assertEquals(0F, volume.shareAt(3, Y + 3, 2), CLOSE, "the room over it");
        assertEquals(0F, volume.shareAt(0, Y + 4, 0), CLOSE, "straight over the light");
        assertEquals(TEXEL_FULL, texel(volume, 3, Y + 1, 2) >> 8 & TEXEL_FULL, "the room under it, all open");
        assertEquals(shapes.openShare(bottomSlab), texel(volume, 3, Y + 2, 2) >> 8 & TEXEL_FULL, "the slab, half");
    }

    @Test
    void aTopSlabCeilingAndStairsKeepALightUnderThemFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, topSlab);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(3, Y + 3, 2), CLOSE, "over top slabs");
        shape(-8, Y + 2, -8, 8, Y + 2, 8, stairs);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(3, Y + 3, 2), CLOSE, "over stairs");
    }

    @Test
    void aLightLyingOnASlabShinesUpAndNotThroughIt() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.55, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room it lies in");
        assertEquals(1F, volume.shareAt(3, Y, 2), CLOSE, "the open half of a slab beside it");
        assertEquals(0F, volume.shareAt(3, Y - 1, 2), CLOSE, "the room under the floor");
    }

    @Test
    void aLightInsideAShapeShinesFromTheOpenSideNearestIt() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, bottomSlab);
        VisibilityVolume under = worked(point(0.5, Y + 2 + 1 / 32.0, 0.5, 8));
        assertEquals(1F, under.shareAt(3, Y + 1, 2), CLOSE, "a 32nd into its underside: the room under the floor");
        assertEquals(0F, under.shareAt(3, Y + 3, 2), CLOSE, "and not the room over it");
        VisibilityVolume over = worked(point(0.5, Y + 2.45, 0.5, 8));
        assertEquals(1F, over.shareAt(3, Y + 3, 2), CLOSE, "a 20th under its top: the room over it");
        assertEquals(0F, over.shareAt(3, Y + 1, 2), CLOSE, "and not the room under it");
    }

    @Test
    void aLightOverATrapdoorsPlateShinesOverIt() {
        shape(-8, Y, -8, 8, Y, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.22, 0.5, 8));
        assertEquals(1F, volume.shareAt(3, Y + 1, 2), CLOSE, "the room over the trapdoors");
        assertEquals(0F, volume.shareAt(3, Y - 1, 2), CLOSE, "the room under them");
    }

    @Test
    void slabsBesideALightLetItOverThem() {
        shape(1, Y, -3, 6, Y, 3, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.75, 0.5, 8));
        for (int x = 2; x <= 6; x++) {
            assertEquals(1F, volume.shareAt(x, Y + 1, 0), CLOSE, "over the slab at " + x);
        }
    }

    @Test
    void aSlabStopsARaySlantingThroughItsSolidHalf() {
        shape(2, Y, 0, 2, Y, 0, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.25, 0.5, 8));
        assertEquals(0F, volume.shareAt(4, Y, 0), CLOSE, "past the slab, level with its solid half");
        assertEquals(1F, volume.shareAt(4, Y + 1, 0), CLOSE, "over it");
    }

    @Test
    void aClosedDoorStopsLightAndAnOpenOneLetsItBy() {
        fill(3, Y - 8, -8, 3, Y + 8, 8);
        clear(3, Y, 0, 3, Y + 1, 0);
        shape(3, Y, 0, 3, Y + 1, 0, doorClosed);
        assertEquals(0F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(5, Y, 0), CLOSE, "beyond the closed door");
        shape(3, Y, 0, 3, Y + 1, 0, doorOpen);
        assertEquals(1F, worked(point(0.5, Y + 0.5, 0.5, 8)).shareAt(5, Y, 0), CLOSE, "beyond the open door");
    }

    @Test
    void aWallOverSnowOrTrapdoorsReadsTheLightDownToThem() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(3, Y, -8, 3, Y + 4, 8);
        for (int floor : new int[] {snow, deepSnow, trapdoor, bottomSlab}) {
            shape(-8, Y, -8, 2, Y, 8, floor);
            VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
            double top = shapes.boxes(floor)[4] / 16.0;
            for (double over = 0.05; over < 0.6; over += 0.1) {
                assertEquals(1F, read(volume, 2.5, Y + top + over, 0.5), CLOSE, "the wall " + over + " over the top");
            }
        }
    }

    @Test
    void aThinFloorKeepsALightUnderItFromTheRoomAbove() {
        shape(-8, Y + 2, -8, 8, Y + 2, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(3, Y + 2, 2), CLOSE, "its own cell, over it");
        assertEquals(0F, volume.shareAt(3, Y + 3, 2), CLOSE, "the room over it");
        assertEquals(0F, read(volume, 2.5, Y + 2.5, 0.5), CLOSE, "a wall half a block over it");
    }

    @Test
    void aPlaceUnderASlabReadsNoneOfItsOpenHalf() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        VisibilityVolume under = worked(point(0.5, Y - 1.5, 0.5, 8));
        assertEquals(1F, read(under, 2.5, Y - 0.05, 0.5), CLOSE,
            "a wall's top just under the floor, lit from under it");
        VisibilityVolume over = worked(point(0.5, Y + 2.5, 0.5, 8));
        assertEquals(1F, read(over, 2.5, Y + 1, 0.5), CLOSE, "the slab's top, half a block off it");
        assertEquals(0F, read(over, 2.5, Y - 0.05, 0.5), CLOSE, "just under the floor, none from over it");
        VisibilityVolume lying = worked(point(0.5, Y + 0.55, 0.5, 8));
        assertEquals(0F, read(lying, 2.5, Y - 0.1, 0.5), CLOSE, "nor from a light lying on it");
    }

    @Test
    void aThinFloorKeepsALightOverItFromTheRoomUnder() {
        shape(-8, Y, -8, 8, Y, 8, trapdoor);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        for (double under = 0.05; under < 0.5; under += 0.1) {
            assertEquals(0, shaderRead(volume, new double[] {2.5, Y - under, 0.5}, true)[0], CLOSE,
                "a wall " + under + " under the trapdoors");
        }
    }

    @Test
    void aDoorsPlateKeepsALightPastItFromThePlacesWithinItsBlock() {
        fill(3, Y - 1, -8, 3, Y + 4, 8);
        clear(3, Y, 0, 3, Y + 1, 0);
        shape(3, Y, 0, 3, Y + 1, 0, doorClosed);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        for (double past = 0.2; past < 0.85; past += 0.1) {
            assertEquals(0, shaderRead(volume, new double[] {3 + past, Y + 0.5, 0.5}, true)[0], CLOSE,
                "within the door's block " + past + " in");
        }
    }

    @Test
    void aShapeKnowsTheQuartersOfTheFacesItsOpenPartTouchesAndHowMuchOfItIsOpen() {
        assertEquals(0xCCF0AA, shapes.openQuarters(bottomSlab), "a bottom slab's open half: its sides' upper quarters");
        assertEquals(128, shapes.openShare(bottomSlab), "and is half of it");
        assertEquals(0x330F55, shapes.openQuarters(topSlab), "a top slab's: its sides' lower quarters");
        assertEquals(BlockShapes.ALL_QUARTERS & ~0xF, shapes.openQuarters(doorClosed), "a door closed along its west");
        for (int name : new int[] {outerStairs, mirroredStairs}) {
            int quarters = shapes.openQuarters(name);
            assertEquals(9, Integer.bitCount(quarters), "an outer corner of stairs: its L touches nine quarters");
            assertEquals(3, Integer.bitCount(quarters >> 12 & 0xF), "three quarters of its top, its L");
            assertEquals(0, quarters >> 8 & 0xF, "none of its floor");
        }
        assertEquals(BlockShapes.ALL_QUARTERS & ~(0xF << 8), shapes.openQuarters(lectern), "a lectern round its post");
        assertEquals(207, shapes.openShare(trapdoor), "a trapdoor, thirteen sixteenths open");
    }

    @Test
    void everyShapesOpenPointsLieInItsOpenPartAndALecternsAreSeenAlikeFromEverySide() {
        List<byte[]> boxes = new ArrayList<>(List.of(new byte[] {0, 0, 0, 16, 8, 16}, new byte[] {0, 8, 0, 16, 16, 16},
            new byte[] {0, 0, 0, 16, 15, 16}, new byte[] {0, 0, 0, 3, 16, 16}, new byte[] {13, 0, 0, 16, 16, 16},
            new byte[] {0, 0, 0, 16, 16, 3}, new byte[] {0, 0, 13, 16, 16, 16}, new byte[] {0, 0, 0, 16, 3, 16},
            new byte[] {0, 13, 0, 16, 16, 16}, new byte[] {0, 0, 0, 16, 6, 16}, new byte[] {0, 0, 0, 16, 9, 16},
            new byte[] {0, 0, 0, 16, 12, 16}, new byte[] {0, 0, 0, 16, 13, 16},
            new byte[] {0, 0, 0, 16, 13, 16, 4, 13, 4, 12, 16, 12},
            new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12},
            new byte[] {0, 0, 0, 16, 2, 16, 0, 0, 0, 2, 16, 16, 14, 0, 0, 16, 16, 16, 0, 0, 0, 16, 16, 2, 0, 0, 14, 16,
                16, 16}));
        for (int layers = 1; layers < 8; layers++) {
            boxes.add(new byte[] {0, 0, 0, 16, (byte) (2 * layers), 16});
        }
        for (byte[] half : new byte[][] {{0, 0, 0, 16, 8, 16}, {0, 8, 0, 16, 16, 16}}) {
            int upper = half[1] == 0 ? 8 : 0;
            for (int[] step : new int[][] {{8, 0, 16, 16}, {0, 0, 8, 16}, {0, 8, 16, 16}, {0, 0, 16, 8}, {8, 8, 16, 16},
                {0, 0, 8, 8}, {8, 0, 16, 8}}) {
                boxes.add(new byte[] {half[0], half[1], half[2], half[3], half[4], half[5], (byte) step[0],
                    (byte) upper, (byte) step[1], (byte) step[2], (byte) (upper + 8), (byte) step[3]});
            }
        }
        for (byte[] shape : boxes) {
            assertTrue(shapes.openPoints(shapes.nameOf(shape)).length < BlockShapes.MOST_POINTS,
                "the open points of " + Arrays.toString(shape) + " short of the most kept, so none is cut");
            for (double[] point : shapes.openPoints(shapes.nameOf(shape))) {
                assertTrue(!within(shape, point), "an open point of " + Arrays.toString(shape) + " within it: "
                    + Arrays.toString(point));
            }
        }
        double[][] lecternPoints = shapes.openPoints(lectern);
        assertTrue(lecternPoints.length > 1, "a lectern's open middle within its post, so its nearest open cubes");
        assertEquals(0.5, Arrays.stream(lecternPoints).mapToDouble(point -> point[0]).average().orElse(0), 1e-9,
            "their mean over the post's middle, east to west");
        assertEquals(0.5, Arrays.stream(lecternPoints).mapToDouble(point -> point[2]).average().orElse(0), 1e-9,
            "and north to south");
    }

    @Test
    void aPartialVolumesSecondLayerHoldsTheNeighborsEachCellReaches() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        VisibilityVolume volume = worked(point(0.5, Y - 1.5, 0.5, 8));
        assertTrue(volume.partial());
        int under = texel(volume, 2, Y - 1, 2, 1);
        for (int neighbor = 0; neighbor < 27; neighbor++) {
            int[] step = {neighbor % 3 - 1, neighbor / 3 % 3 - 1, neighbor / 9 - 1};
            if (neighbor != 13) {
                assertEquals(step[1] == 1 ? 0 : 1, under >> neighbor - (neighbor > 13 ? 1 : 0) & 1,
                    "from under the floor, " + Arrays.toString(step));
            }
        }
        assertEquals((1 << 26) - 1, texel(volume, 2, Y - 3, 2, 1), "in the open room, every neighbor");
        fill(2, Y - 1, 2, 2, Y - 1, 2);
        assertEquals((1 << 26) - 1, texel(worked(point(0.5, Y - 1.5, 0.5, 8)), 2, Y - 1, 2, 1),
            "a cell letting no light in reaches all, as a place within it reads every open cell round it");
    }

    @Test
    void aBottomSlabBesideATopSlabMeetsItAlongALineAndTheyDoNotJoin() {
        shape(2, Y, 0, 2, Y, 0, bottomSlab);
        shape(3, Y, 0, 3, Y, 0, topSlab);
        VisibilityVolume volume = worked(point(0.5, Y + 0.75, 0.5, 8));
        assertTrue(!reaches(texel(volume, 2, Y, 0, 1), 1, 0, 0),
            "the top slab east of the bottom one, not reached across their shared face");
    }

    @Test
    void aPartialVolumesTexelsAreWrittenWithinTheBudgetAndAsInOneGo() {
        fill(-8, Y - 2, -8, 8, Y - 2, 8);
        shape(-8, Y - 1, -8, 8, Y - 1, 8, snow);
        DrawnLight light = point(0.5, Y + 0.5, 0.5, 8);
        VisibilityVolume whole = worked(light);
        VisibilityVolume stepped = new VisibilityVolume();
        assertTrue(stepped.fit(light));
        stepped.begin(grid(light.x1(), light.y1(), light.z1()), false);
        long[] clock = {0};
        int calls = 1;
        while (!stepped.advance(clock[0] + 3, () -> clock[0]++)) {
            calls++;
        }
        assertTrue(calls > 9, "the work, the march's 20 checks and the texels' 40, stopped at the budget " + calls
            + " times");
        assertEquals(whole.texels.limit(), stepped.texels.limit());
        for (int at = 0; at < whole.texels.limit(); at++) {
            assertEquals(whole.texels.get(at), stepped.texels.get(at), "the texels' byte " + at);
        }
    }

    @Test
    void readsEitherSideOfEveryCellsMiddleAgree() {
        Random random = new Random(20261122L);
        for (int scene = 0; scene < 6; scene++) {
            scatterShapes(random, scene % 2 == 1);
            VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
            for (int place = 0; place < 3000; place++) {
                double[] p = anywhere(random, volume);
                int axis = place % 3;
                p[axis] = Math.floor(p[axis]) + 0.5;
                double[] before = p.clone();
                double[] after = p.clone();
                before[axis] -= 1e-5;
                after[axis] += 1e-5;
                assertArrayEquals(shaderRead(volume, before, true), shaderRead(volume, after, true), 1e-3,
                    "scene " + scene + " across a middle along " + axis + " at " + Arrays.toString(p));
            }
        }
    }

    @Test
    void theWallUnderAShelfOfSlabsReadsNoneOfTheSlabsFromAnyBlock() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(3, Y - 1, -8, 3, Y + 4, 8);
        shape(2, Y + 1, -8, 2, Y + 1, 8, bottomSlab);
        VisibilityVolume volume = worked(point(1.5, Y + 2.5, 0.5, 8));
        assertEquals(1F, volume.shareAt(2, Y + 1, 0), CLOSE, "the shelf's slabs lit from over them");
        for (double under = 0.05; under < 0.5; under += 0.05) {
            for (double along = 0.1; along < 1; along += 0.2) {
                double[] p = {2.5 + 1 / 64.0, Y + 1 - under, along};
                assertEquals(0, shaderRead(volume, p, true)[0], CLOSE, "the wall " + under + " under the shelf");
                assertArrayEquals(expectedRead(volume, p), shaderRead(volume, p, true), 1e-4, "as the shapes say");
            }
        }
    }

    @Test
    void aGapBetweenSolidBlocksMeetingAlongAnEdgeIsShutOnlyBesideABlockFilledInPart() {
        fill(-8, Y - 8, -8, 8, Y + 8, 8);
        clear(-2, Y, -2, 2, Y, 2);
        fill(1, Y, 1, 1, Y, 1);
        fill(2, Y, 2, 2, Y, 2);
        clear(1, Y, 2, 1, Y, 2);
        shape(-2, Y, -2, -2, Y, -2, bottomSlab);
        double[] p = {1.9, Y + 0.5, 2.1};
        VisibilityVolume far = worked(point(-1.5, Y + 0.5, 2.5, 8));
        assertTrue(far.partial());
        assertEquals(0F, far.shareAt(2, Y, 1), CLOSE, "the cell across the gap, dark");
        assertArrayEquals(oldBlend(far, p), shaderRead(far, p, true), 1e-4, "the gap far from the slab, read through");
        shape(2, Y, 1, 2, Y, 1, bottomSlab);
        VisibilityVolume beside = worked(point(-1.5, Y + 0.5, 2.5, 8));
        assertArrayEquals(expectedRead(beside, p), shaderRead(beside, p, true), 1e-4, "beside a slab, shut");
        assertTrue(Math.abs(oldBlend(beside, p)[0] - shaderRead(beside, p, true)[0]) > 0.01,
            "where the old blend reads otherwise");
    }

    @Test
    void theShadersCubeOfEightShiftedByItsLeastCellsNumberHoldsThePlacesOtherSevenCells() {
        for (int corner = 0; corner < 8; corner++) {
            int[] from = {corner & 1, corner >> 1 & 1, corner >> 2};
            assertEquals(othersCellByCell(from), othersOf(from), "from " + Arrays.toString(from));
            assertEquals(7, Integer.bitCount(othersOf(from)), "seven cells but the place's own");
        }
    }

    @Test
    void aLecternCastsItsShadowBehindItByTheShareOnThatSideAndReadsAsItsMirrorImage() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        shape(0, Y, 0, 0, Y, 0, lectern);
        double high = Y + 3 - 1 / 32.0;
        VisibilityVolume south = worked(new TestLight(0.05, high, 1.5, 0.95, high, 1.5, 8, 0, -1, 0));
        VisibilityVolume north = worked(new TestLight(0.05, high, -0.5, 0.95, high, -0.5, 8, 0, -1, 0));
        assertTrue(south.wrapsAt(0, Y, 0), "the lectern keeps its share by side");
        assertEquals(0F, south.sideShareAt(0, Y, 0, 2), CLOSE, "its north side, the post between it and the strip");
        assertEquals(1F, south.sideShareAt(0, Y, 0, 3), CLOSE, "its south side, under the strip");
        double lift = 0.5 - 1 / 64.0;
        double open = shapes.openShare(lectern) / 255.0;
        double[] behind = {0.05, 0.2, 0.4, 0.6};
        for (int at = 0; at < behind.length; at++) {
            double fromSouth = shaderRead(south, new double[] {0.5, Y + lift, -behind[at]}, true)[0];
            double lectern = Math.max(0.5 - behind[at], 0);
            assertEquals((1 - lectern) / (1 - lectern + lectern * open), fromSouth, 1e-3, "the floor " + behind[at]
                + " north of the lectern: the cell north of it, lit, and its own, weighed by the filter, by how open"
                + " it is and by its north side's share, none");
            assertEquals(fromSouth, shaderRead(north, new double[] {0.5, Y + lift, 1 + behind[at]}, true)[0], 1e-4,
                "its mirror image from a strip north");
        }
        double seen = seenPastBoxes(new double[] {0.5, Y + 1e-3, -0.2}, new double[] {0.05, high, 1.5},
            new double[] {0.95, high, 1.5}, new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12}, Y);
        assertTrue(seen < 0.05, "the floor 0.2 behind the lectern sees almost none of the strip past its real boxes: "
            + seen);
        assertTrue(shaderRead(south, new double[] {0.5, Y + lift, -0.2}, true)[0] <= 0.85,
            "so a read half a block over it keeps a shadow, however the volume counts it");
        assertEquals(1, shaderRead(south, new double[] {0.5, Y + lift, 1.2}, true)[0], 1e-4,
            "the floor between the lectern and the strip, unshadowed");
        double up = 2 / 16.0 + lift - 0.5;
        double litAround = 0.4 * (1 - up) + up;
        assertEquals(litAround / (litAround + 0.6 * (1 - up) * open),
            shaderRead(south, new double[] {0.5, Y + 2 / 16.0 + lift, 0.1}, true)[0], 1e-3,
            "the lectern's base behind its post: the lectern's cell read by its north side, none");
        assertEquals(1, shaderRead(south, new double[] {0.5, Y + 2 / 16.0 + lift, 0.9}, true)[0], 1e-4,
            "and before it");
    }

    @Test
    void eachCellsMaskNamesTheOneWrappingCellWithinABlockOrMany() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        shape(0, Y, 0, 0, Y, 0, lectern);
        shape(4, Y, 0, 4, Y, 0, lectern);
        shape(5, Y, 0, 5, Y, 0, lectern);
        shape(-4, Y, 0, -4, Y, 0, lectern);
        shape(-4, Y, 1, -4, Y, 1, piston);
        VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int mask = cellTexel(volume, cellOf(volume, dx, Y + 1, dz), 1);
                boolean near = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                assertEquals(near, (mask & WRAPPING_NEAR) != 0, "a cell " + dx + ", 1, " + dz + " from a lectern");
                assertEquals(near ? -dx + 1 + 9 * (-dz + 1) : 0, near ? mask >>> WRAPPING_SHIFT : 0,
                    "named by its step to the lectern, from " + dx + ", 1, " + dz);
            }
        }
        for (int[] between : new int[][] {{4, 0}, {5, 0}, {4, 1}, {-4, 0}, {-4, 1}, {-5, 1}}) {
            int mask = cellTexel(volume, cellOf(volume, between[0], Y, between[1]), 1);
            assertEquals(WRAPPING_MANY, mask >>> WRAPPING_SHIFT, "a cell within a block of two wrapping cells, at "
                + Arrays.toString(between) + ", names many");
        }
        for (double x = -5.9; x < 6.9; x += 0.3) {
            for (double z = -1.4; z < 2.4; z += 0.3) {
                assertReadByWrappingCells(volume, x, z);
            }
        }
    }

    /** The shader reads a place over x, z at each height by the one wrapping cell named, or each of many. */
    private void assertReadByWrappingCells(VisibilityVolume volume, double x, double z) {
        for (double up : new double[] {0.2, 0.6, 0.95}) {
            double[] p = {x, Y + up, z};
            assertArrayEquals(expectedRead(volume, p), shaderRead(volume, p, true), 1e-4,
                "at " + Arrays.toString(p) + ", by the one wrapping cell named, or each of many");
        }
    }

    @Test
    void aWrappingCellAtTheBoxsFarEdgeIsReadFromItsOwnMiddleByPlacesPastIt() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        shape(8, Y, 0, 8, Y, 0, lectern);
        shape(8, Y, 8, 8, Y, 8, lectern);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(8, volume.leastX + volume.sizeX - 1, "the lectern in the box's last cell along x");
        assertTrue(volume.wrapsAt(8, Y, 0) && volume.wrapsAt(8, Y, 8), "both keep side shares");
        for (double x : new double[] {8.2, 8.5, 8.8, 9.3}) {
            for (double z : new double[] {0.2, 0.5, 0.9, 8.4, 8.9, 9.4}) {
                double[] p = {x, Y + 0.6, z};
                assertArrayEquals(expectedRead(volume, p), shaderRead(volume, p, true), 1e-4,
                    "at " + Arrays.toString(p) + ", the cell held at the edge read from its own middle");
            }
        }
    }

    @Test
    void standingInBehindALecternTheBlocksLightGoesAsFarAsTheShadowedLightReplacesIt() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(-1, Y + 3, 1, 0, Y + 3, 1);
        shape(0, Y, 0, 0, Y, 0, lectern);
        double high = Y + 3 - 1 / 32.0;
        VisibilityVolume volume = worked(new TestLight(0, high, 1.5, 1, high, 1.5, 12, 0, -1, 0));
        double[] whole = {0.55, 0.5, 0.38};
        double[] rest = {0.05, 0.05, 0.08};
        double block = whole[0] - rest[0];
        double strongerThanItsBlock = 1.2;
        double[] red = {1, 0, 0, 1};
        double lift = 0.5 - 1 / 64.0;
        for (double behind : new double[] {0.05, 0.2, 0.45, 0.8}) {
            double seen = shaderRead(volume, new double[] {0.5, Y + lift, -behind}, true)[0];
            double replaced = Math.min(1, strongerThanItsBlock * seen);
            double[] base = standInBase(whole, whole, rest, 1, new double[] {replaced, replaced, replaced}, red);
            String at = behind + " behind, " + seen + " of the light seen";
            assertEquals(rest[0] + block * (1 - replaced), base[0], 1e-9,
                "at " + at + ", the block's light left as far as the shadowed light does not replace it");
            assertEquals(rest[1], base[1], 1e-9, "at " + at + ", what is left of it in the light's color");
            if (seen * strongerThanItsBlock >= 1) {
                assertArrayEquals(rest, base, 1e-9, "at " + at + ", the block's light gone, as with the block away");
            }
        }
        assertTrue(shaderRead(volume, new double[] {0.5, Y + lift, -0.05}, true)[0] * strongerThanItsBlock < 1,
            "the floor just behind keeps some of the block's light, which the game floods round the lectern");
    }

    @Test
    void theStandInBaseThisTestReadsByIsTheShadersLineForLine() {
        String head = "vec3 luminelStandInBase(vec3 scene, LuminelGameLights gameLight, float faceShade, "
            + "vec3 replaced, vec4 tint) {";
        int from = STAND_IN.indexOf(head);
        assertTrue(from >= 0, "luminelStandInBase in the stand-in include");
        assertEquals(String.join("\n", head,
            "    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));",
            "    float brightest = luminelBrightest(share);",
            "    if (brightest <= LUMINEL_SURFACE_LEAST_LIGHT) {",
            "        return scene;",
            "    }",
            "    vec3 blocksPart = scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, "
                + "1.0);",
            "    vec3 warm = max(share / brightest, vec3(LUMINEL_STAND_IN_LEAST_HUE));",
            "    vec3 recolor = mix(vec3(1.0), tint.rgb / warm, tint.a);",
            "    vec3 relit = clamp(scene - blocksPart + blocksPart * (1.0 - replaced) * recolor, 0.0, 1.0);",
            "    return mix(relit, scene, luminelGlows(scene, gameLight.steady * faceShade));",
            "}"), STAND_IN.substring(from, STAND_IN.indexOf("\n}", from) + 2),
            "the shader's stand-in base as standInBase here has it: change both together");
        for (String held : new String[] {"    return max(max(color.r, color.g), color.b);",
            "const float LUMINEL_STAND_IN_LEAST_HUE = " + STAND_IN_LEAST_HUE + ";"}) {
            assertTrue(STAND_IN.contains(held), "the stand-in include as standInBase reads it: " + held);
        }
        for (String held : new String[] {"    vec3 past = scene - lightOn;",
            "    return smoothstep(LUMINEL_GLOWS_FROM, LUMINEL_GLOWS, max(max(past.r, past.g), past.b));",
            "const float LUMINEL_GLOWS_FROM = " + GLOWS_FROM + ";", "const float LUMINEL_GLOWS = " + GLOWS + ";"}) {
            assertTrue(LIGHTING.contains(held), "the lighting include's glow as standInBase reads it: " + held);
        }
        assertTrue(LIGHTING.contains("const float LUMINEL_SURFACE_LEAST_LIGHT = 1.0 / 255.0;"),
            "the least light a surface counts as lit by, as LEAST_LIGHT here");
        double[] whole = {0.4, 0.35, 0.3};
        double[] scene = {0.9, 0.9, 0.9};
        assertArrayEquals(scene, standInBase(scene, whole, new double[3], 1, new double[3], new double[] {1, 0, 0, 1}),
            1e-9, "a pixel far brighter than white would be under the game's light glows by its own and is kept");
    }

    @Test
    void theStandInPassReadsALightsVolumeForWhiteWhereItSumsItsReach() {
        String white = "seenPastBlocks(light, lit.volumePlace, lit.mayBeShadowed, vec3(1.0))";
        for (String head : new String[] {"vec3 deliverySeen(", "void reachStandIn("}) {
            int from = DEPTH_LIGHTS.indexOf(head);
            assertTrue(from >= 0, head + " in the light shader's body");
            String body = DEPTH_LIGHTS.substring(from, DEPTH_LIGHTS.indexOf("\n}", from));
            assertTrue(body.contains(white), head + " reads the volume for white");
            assertEquals(body.indexOf("seenPastBlocks("), body.lastIndexOf("seenPastBlocks("),
                head + " reads it once, so never for the light's color, which a faint light would read as seen");
        }
    }

    @Test
    void theScreenedReplacedThisTestReadsByIsTheShadersLineForLine() {
        String head = "vec3 luminelStandInScreenedReplaced(vec3 scene, LuminelGameLights gameLight, float faceShade, "
            + "vec3 direct) {";
        int from = STAND_IN.indexOf(head);
        assertTrue(from >= 0, "luminelStandInScreenedReplaced in the stand-in include");
        assertEquals(String.join("\n", head,
            "    vec3 steadyShare = luminelSteadyShare(gameLight);",
            "    float brightest = luminelBrightest(steadyShare);",
            "    if (brightest <= LUMINEL_SURFACE_LEAST_LIGHT) {",
            "        return vec3(1.0);",
            "    }",
            "    vec3 share = max(gameLight.whole - gameLight.rest, vec3(0.0));",
            "    vec3 p = scene * clamp(share / max(gameLight.whole, vec3(LUMINEL_SURFACE_LEAST_LIGHT)), 0.0, 1.0);",
            "    float d = luminelBrightest(direct) / (brightest * faceShade);",
            "    float b = LUMINEL_HEADROOM_BOOST;",
            "    vec3 linear = 1.0 - d * p * (1.0 - b + 2.0 * b * scene);",
            "    vec3 constant = d * (1.0 + b * scene) * (1.0 - scene);",
            "    vec3 root = sqrt(linear * linear + 4.0 * d * b * p * p * constant);",
            "    vec3 replaced = clamp(2.0 * constant / max(linear + root, vec3(1e-6)), 0.0, 1.0);",
            "    return mix(vec3(1.0), replaced, step(vec3(LUMINEL_SURFACE_LEAST_LIGHT), steadyShare));",
            "}"), STAND_IN.substring(from, STAND_IN.indexOf("\n}", from) + 2),
            "the shader's screened share replaced as screenedReplaced here has it: change both together");
        String replaced = "float luminelStandInReplaced(LuminelGameLights gameLight, float faceShade, vec3 direct) {";
        assertEquals(String.join("\n", replaced,
            "    float brightest = luminelBrightest(luminelSteadyShare(gameLight));",
            "    return brightest <= LUMINEL_SURFACE_LEAST_LIGHT ? 1.0",
            "        : clamp(luminelBrightest(direct) / (brightest * faceShade), 0.0, 1.0);",
            "}"), function(STAND_IN, replaced),
            "how far the lights replace their blocks' share for a particle or the hand, judged as the screened share "
                + "is: its guard and its delivery by the share without the flicker, so neither flips with it");
        assertTrue(LIGHTING.contains("const float LUMINEL_HEADROOM_BOOST = " + HEADROOM_BOOST + ";"),
            "the headroom boost as HEADROOM_BOOST here");
    }

    @Test
    void theStandInReachThisTestReadsByIsTheShadersLineForLine() {
        String reached = "float luminelStandInReachedAt(vec3 position, float distanceSquared, vec4 first, vec4 second, "
            + "float share,";
        assertEquals(String.join("\n", reached,
            "    vec4 facing) {",
            "    return clamp(first.w - sqrt(distanceSquared), 0.0, 1.0) * share",
            "        * luminelConeShare(position, first, second, facing);",
            "}"), function(STAND_IN, reached), "the shader's reach as standInReached here has it: change both");
        String summed = "void luminelReachStandIn(inout LuminelStandInReach sum, vec4 color, float part, vec3 hue, "
            + "float reached,";
        assertEquals(String.join("\n", summed,
            "    float provenance) {",
            "    float weight = reached * provenance * part;",
            "    float hueWeight = luminelStandInStrength(color, part) * weight;",
            "    sum.tint += hue * hueWeight;",
            "    sum.hueWeight += hueWeight;",
            "    sum.like += luminelLikeGameLight(hue) * hueWeight;",
            "    sum.weight += weight;",
            "    // Held at 0: a share may round past 1, and pow of a negative is NaN, a black pixel.",
            "    float unreached = max(1.0 - reached, 0.0);",
            "    if (part <= 0.0) {",
            "        unreached = 1.0;",
            "    } else if (part != 1.0) {",
            "        unreached = pow(unreached, part);",
            "    }",
            "    sum.unrecolored *= unreached;",
            "}"), function(STAND_IN, summed), "the shader's reach sums as tintStrength and recolored here have them");
        for (String held : new String[] {
            "    float levels = clamp(reach - sqrt(distanceSquared), 0.0, LUMINEL_STAND_IN_MOST_LEVELS);",
            "    return exp2(LUMINEL_STAND_IN_PROVENANCE * (levels - (1.0 - seen) * LUMINEL_STAND_IN_HIDDEN_LEVELS));",
            "const float LUMINEL_STAND_IN_PROVENANCE = " + STAND_IN_PROVENANCE + ";",
            "const float LUMINEL_STAND_IN_MOST_LEVELS = " + STAND_IN_MOST_LEVELS + ";",
            "    if (sum.weight <= 0.0) {",
            " * (sum.hueWeight / sum.weight),"}) {
            assertTrue(STAND_IN.contains(held), "the stand-in include as tintStrength reads it: " + held);
        }
    }

    @Test
    void aLightStandingInRecolorsAllOfItsBlocksLightAtTheStrengthOfWhoseLightItIs() {
        double reach = 12;
        for (double distance = 0; distance <= reach - 1; distance += 0.5) {
            assertEquals(1, standInReached(distance, reach), 1e-9,
                distance + " blocks off, where its blocks' light is left, it is recolored wholly");
        }
        assertEquals(0.5, standInReached(reach - 0.5, reach), 1e-9, "fading over the last level");
        assertEquals(0, standInReached(reach, reach), 1e-9, "and none past its reach, where its blocks give none");
        double dim = 0.2;
        assertEquals(dim, tintStrength(new double[][] {{dim, 1}, {1, 8}}, reach), 1e-3,
            "a block off a dim light, a bright one eight blocks off reaching too, what is left of the game's light"
                + " there, the dim light's blocks' far the most, comes back at the dim light's strength");
    }

    @Test
    void lightsPartingTheirBlocksLightTakeItOutAndGiveItBackAsOneLightDoes() {
        double[] hue = {1, 0.2, 0.6};
        int whole = LightBlocks.STAND_IN_FADE_STEPS;
        double[] one = new double[3];
        Arrays.setAll(one, c -> hue[c] * LightBlocks.BRIGHTNESS);
        int tubes = 8;
        double[] taken = new double[3];
        for (int at = 0; at < tubes; at++) {
            double steps = at == 0 ? 31 : 32;
            double[] parted = new double[3];
            Arrays.setAll(parted, c -> one[c] * steps / DrawnLight.PART_STEPS);
            double[] each = undimmed(parted, whole, steps / DrawnLight.PART_STEPS);
            Arrays.setAll(taken, c -> taken[c] + each[c]);
        }
        double[] alone = undimmed(one, whole, 1);
        assertArrayEquals(alone, taken, 1e-9, "eight tubes parting their block's light take it out as one light does");
        double part = 32.0 / DrawnLight.PART_STEPS;
        double[] tube = new double[3];
        Arrays.setAll(tube, c -> one[c] * part);
        double strength = standInStrength(tube, whole, part);
        double[][] parted = new double[tubes][];
        Arrays.setAll(parted, at -> new double[] {strength, 1 + at * 0.1, part});
        assertEquals(1, tintStrength(parted, 12), 1e-6,
            "and give what is left of it back at their own strength, not an eighth of it");
        double[][] divided = new double[tubes][];
        Arrays.setAll(divided, at -> new double[] {standInStrength(tube, whole, 1), 1 + at * 0.1});
        assertEquals(part, tintStrength(divided, 12), 1e-6, "where their intensity were divided, an eighth");
        assertEquals(0.8, tintStrength(new double[][] {{1, 2, 0.75}, {0.2, 2, 0.25}}, 12), 1e-9,
            "two lights parting it unevenly, each weighed by its part");
        double[][] reachedHalf = new double[tubes][];
        Arrays.setAll(reachedHalf, at -> new double[] {0.5, (at == 0 ? 31.0 : 32.0) / DrawnLight.PART_STEPS});
        assertEquals(recolored(new double[][] {{0.5, 1}}), recolored(reachedHalf), 1e-9,
            "and recolor it as far as one light does where each reaches half of it, not as eight lamps");
        assertEquals(1, recolored(new double[][] {{1, 1}, {1, 0}}), 1e-9, "a light of no part recolors nothing");
    }

    @Test
    void aLightCountingAsMoreTakesItsBlocksLightOutAndGivesItBackAsItsCopiesDo() {
        double[] hue = {1, 0.2, 0.6};
        int whole = LightBlocks.STAND_IN_FADE_STEPS;
        for (double part : new double[] {1, 0.5, 0.25}) {
            for (int copies : new int[] {2, 4, 6}) {
                String as = copies + " copies at a share of " + part;
                double[] copy = new double[3];
                Arrays.setAll(copy, c -> hue[c] * LightBlocks.BRIGHTNESS * part);
                double[] counted = new double[3];
                Arrays.setAll(counted, c -> copy[c] * copies);
                double[] each = undimmed(copy, whole, part);
                double[] taken = new double[3];
                Arrays.setAll(taken, c -> each[c] * copies);
                assertArrayEquals(taken, undimmed(counted, whole, part * copies), 1e-9, as + " take out as one");
                double strength = standInStrength(copy, whole, part);
                assertEquals(strength, standInStrength(counted, whole, part * copies), 1e-9, as + ", as strong");
                double[][] apart = new double[copies + 1][];
                Arrays.fill(apart, new double[] {strength, 2, part});
                apart[copies] = new double[] {0.2, 3};
                assertEquals(tintStrength(apart, 12), tintStrength(new double[][] {{strength, 2, part * copies},
                    {0.2, 3}}, 12), 1e-9, as + ", weighed alike beside another light");
                double[][] reachedHalf = new double[copies][];
                Arrays.fill(reachedHalf, new double[] {0.5, part});
                assertEquals(recolored(reachedHalf), recolored(new double[][] {{0.5, part * copies}}), 1e-9,
                    as + ", recoloring as far");
            }
        }
    }

    @Test
    void lightsPartingABlocksLightAreShadowedAsTheOneLightTheyMake() {
        String whole = "    vec3 whole = lit / max(luminelBlockPart(light), 1.0 / LUMINEL_PART_STEPS);\n";
        String seen = "    vec3 seen = luminelVolumeVisibility(at, whole, shadowOf(light));";
        assertTrue(LIGHT_BLOCKS.contains(whole + seen),
            "each too faint alone to have its shadow read, they are read as one");
        assertTrue(LIGHT_BLOCKS.contains("seen *= shipVisibility(at, whole, "), "a ship's shadow too");
    }

    @Test
    void onASurfaceALightStandingInGivesBackWhatItTakesOutInEveryChannelWithinAByte() {
        double[] rest = {0.2, 0.22, 0.3};
        double[] warm = {1, 0.9, 0.7};
        double[][] surfaces = {{0.4, 0.4, 0.4}, {1, 1, 1}, {0.9, 0.5, 0.3}, {0.3, 0.6, 0.9}, {0.2, 0.2, 1}};
        for (double[] surface : surfaces) {
            for (double block : new double[] {0.2, 0.4, 0.6}) {
                givesBackWhatItTakesAtEachShare(surface, rest, block, warm);
            }
        }
    }

    /** {@link #givesBackWhatItTakes} for a light of the blocks' hue giving each share of their light back. */
    private static void givesBackWhatItTakesAtEachShare(double[] surface, double[] rest, double block,
        double[] warm) {
        for (double delivered : new double[] {0.25, 0.5, 0.75, 1}) {
            String at = "a surface of " + Arrays.toString(surface) + ", its blocks' share " + block
                + ", a light of the share's hue giving " + delivered + " of it";
            givesBackWhatItTakes(surface, rest, block, warm, delivered, at);
        }
    }

    /**
     * Holds a light standing in, of its blocks' warm hue, to giving back screened in what it takes out of a surface of
     * that color, in every channel, within a byte; and, short of its blocks' light, to replacing part of it.
     */
    private static void givesBackWhatItTakes(double[] surface, double[] rest, double block, double[] warm,
        double delivered, String at) {
        double[] whole = new double[3];
        double[] scene = new double[3];
        double[] direct = new double[3];
        for (int c = 0; c < 3; c++) {
            whole[c] = rest[c] + warm[c] * block;
            scene[c] = surface[c] * whole[c];
            direct[c] = delivered * warm[c] * block;
        }
        double[] replaced = screenedReplaced(scene, whole, rest, 1, direct);
        double[] left = standInBase(scene, whole, rest, 1, replaced, new double[] {1, 1, 1, 0});
        for (int c = 0; c < 3; c++) {
            double given = delivered * warm[c] * block * surface[c];
            double shown = left[c] + given * (1 + HEADROOM_BOOST * left[c]) * (1 - left[c]);
            assertEquals(scene[c], shown, 1 / 255.0, at + ", channel " + c + ": what it gives back is what it takes");
            assertTrue(replaced[c] < 1, at + ", channel " + c + ": short of its blocks' light, it replaces part");
        }
    }

    @Test
    void aLightStandingInShowsAsFarBetweenItsBlocksLightAndItselfAsItHasFadedIn() {
        double[] surface = {0.85, 0.85, 0.85};
        double[] rest = {0.22, 0.23, 0.41};
        double[] warm = {1, 0.9, 0.7};
        double block = 0.45;
        double[] whole = new double[3];
        double[] alone = new double[3];
        for (int c = 0; c < 3; c++) {
            whole[c] = rest[c] + warm[c] * block;
            alone[c] = surface[c] * whole[c];
        }
        for (double stronger : new double[] {1, 1.5}) {
            double[] red = {1, 0x30 / 255.0, 0x30 / 255.0};
            double[] settled = wholeStandingIn(1, alone, whole, rest, surface, red, block * stronger);
            for (int tenths = 1; tenths < 10; tenths++) {
                double fade = tenths / 10.0;
                double[] faded = wholeStandingIn(fade, alone, whole, rest, surface, red, block * stronger);
                assertOnTheLine(alone, faded, settled, fade, "a red light standing in, " + stronger + " times as"
                    + " bright as its blocks' share there, taken over, at a fade of " + fade);
            }
        }
        for (String held : new String[] {"    return mix(without, written, fade);",
            "    return sum.weighed > 0.0 && !sum.onLightsBlock ? sum.faded / sum.weighed : 1.0;",
            "    reached *= luminelStandInTakenOver(color);",
            "    sum.faded += luminelStandInFade(color) * reached * provenance;",
            "    return luminelStandInColorAt(luminelStandInWhole(color), luminelStandInTakenOver(color), "
                + "gameHue);", "    shaded.written = standInWritten(lit, sum, shaded.written, shown, clear, lights, "
                + "first);"}) {
            assertTrue(DEPTH_LIGHTS.contains(held), "the light shader crosses a light standing in faded in whole with"
                + " the pixel without it by its fade, as here: " + held);
        }
    }

    /** Each channel shown at a fade lies on the line from its blocks' light alone to the light settled. */
    private static void assertOnTheLine(double[] alone, double[] faded, double[] settled, double fade, String what) {
        for (int c = 0; c < 3; c++) {
            double shown = alone[c] + (faded[c] - alone[c]) * fade;
            double line = alone[c] + (settled[c] - alone[c]) * fade;
            assertEquals(line, shown, LEAST_LIGHT, what + ", channel " + c
                + ": on the line from its blocks' light alone to itself settled");
        }
    }

    /**
     * A pixel of a surface beside a light standing in, wholly taken over, faded in whole from its color as written
     * at a fade: the light as LightBlocks writes it, delivering {@code share} of its blocks' light at full, its color
     * taken to that whole (luminelStandInWhole), what it replaces from its undimmed color (undimmed) and what it gives
     * back screened over what is left, as on a surface; the same at every fade, as the shader crosses it with the
     * pixel without it by that fade.
     */
    private static double[] wholeStandingIn(double fade, double[] scene, double[] whole, double[] rest,
        double[] surface, double[] hue, double share) {
        int fadeSteps = (int) Math.round(fade * LightBlocks.STAND_IN_FADE_STEPS);
        double[] color = new double[3];
        Arrays.setAll(color, c -> hue[c] * fade * LightBlocks.BRIGHTNESS);
        double delivers = share / LightBlocks.BRIGHTNESS;
        double[] full = undimmed(color, fadeSteps, 1);
        double[] direct = new double[3];
        Arrays.setAll(direct, c -> full[c] * delivers);
        double strength = standInStrength(color, fadeSteps, 1);
        double[] tint = {hue[0] * strength, hue[1] * strength, hue[2] * strength, 1};
        double[] left = standInBase(scene, whole, rest, 1, screenedReplaced(scene, whole, rest, 1, direct), tint);
        double fadeRead = Math.max(fadeSteps, 1) / (double) LightBlocks.STAND_IN_FADE_STEPS;
        double[] shown = new double[3];
        for (int c = 0; c < 3; c++) {
            double given = color[c] / fadeRead * delivers * surface[c];
            shown[c] = left[c] + given * (1 + HEADROOM_BOOST * left[c]) * (1 - left[c]);
        }
        return shown;
    }

    @Test
    void theUndimmedColorThisTestReadsByIsTheShadersLineForLine() {
        String undimmed = "vec3 luminelStandInUndimmed(vec4 color, float part) {";
        assertEquals(String.join("\n", undimmed,
            "    return color.rgb / (max(luminelStandInStrength(color, part), LUMINEL_STAND_IN_LEAST_STRENGTH)",
            "        * luminelStandInFade(color));",
            "}"), function(STAND_IN, undimmed), "the shader's undimmed color as undimmed here has it: change both");
        String fade = "float luminelStandInFade(vec4 color) {";
        assertEquals(String.join("\n", fade,
            "    return max(float(luminelStandInMarks(color) / (LUMINEL_STAND_IN_STEPS + 1)), 1.0)",
            "        / float(LUMINEL_STAND_IN_FADE_STEPS);",
            "}"), function(LIGHTING, fade), "the shader's fade as undimmed here reads it");
        String strength = "float luminelStandInStrength(vec4 color, float part) {";
        assertEquals(String.join("\n", strength,
            "    return min(max(max(color.r, color.g), color.b)",
            "        / (luminelStandInFade(color) * max(part, LUMINEL_LEAST_PART) * LUMINEL_BRIGHTNESS), 1.0);",
            "}"), function(LIGHTING, strength), "the shader's strength as standInStrength here has it");
        assertTrue(LIGHTING.contains("const float LUMINEL_LEAST_PART = 1.0 / " + DrawnLight.PART_STEPS + ".0;"),
            "the least part strength divides by, a step of a light's part as LightBlocks writes it");
        assertTrue(STAND_IN.contains("const float LUMINEL_STAND_IN_LEAST_STRENGTH = 1.0 / 255.0;"),
            "the least strength undimmed divides by, as LEAST_LIGHT here");
        assertTrue(LIGHTING.contains("const float LUMINEL_BRIGHTNESS = " + LightBlocks.BRIGHTNESS + ";"));
        String particles = shaderSource("/assets/luminel/shaders/include/particle_light.glsl");
        assertEquals(String.join("\n", "vec3 luminelStandInWhole(vec4 color) {",
            "    return color.rgb / luminelStandInFade(color);",
            "}"), function(STAND_IN, "vec3 luminelStandInWhole(vec4 color) {"), "the color faded in whole as here");
        for (String held : new String[] {
            "sum.direct += luminelStandInUndimmed(color, luminelCountedPart(light, count)) * delivers\n"
                + "                * luminelStandInTakenOver(color);",
            "sum.direct += luminelStandInUndimmed(color, luminelCountedPart(light, count)) * delivers\n"
                + "                * luminelStandInShare(color);",
            "    luminelReachStandIn(sum.reach, color, luminelCountedPart(light, count), hueAt(light, "
                + "luminelHue(color.rgb), seen),\n        reached, provenance);"}) {
            assertTrue(DEPTH_LIGHTS.contains(held), "what a light standing in replaces and how its blocks' light comes"
                + " back, its part and count taken out of its strength: " + held);
        }
        assertEquals(3, DEPTH_LIGHTS.split("luminelCountedPart\\(light, count\\)", -1).length - 1,
            "the light shader reads a light's part only there");
        assertFalse(DEPTH_LIGHTS.contains("luminelBlockPart("), "and never without its count");
        for (String held : new String[] {"        float part = luminelCountedPart(light, count);\n"
            + "        point.direct += luminelStandInUndimmed(color, part) * delivered * luminelStandInShare(color);",
            "        luminelReachStandIn(reach, color, part, hueAt(light, luminelHue(color.rgb), seen), reached,"}) {
            assertTrue(particles.contains(held), "and a particle or the hand likewise: " + held);
        }
        assertTrue(LIGHTING.contains("    return luminelStandInTakenOver(color) * luminelStandInFade(color);"),
            "how far a light stands in now, its share");
    }

    /**
     * A pin of stand_in.glsl's luminelStandInUndimmed, held to the shader's text: a light's color as written, carrying
     * its fade and its part of its blocks' light, taken to full strength and faded in whole, its part kept, its fade
     * read from its marks in {@code fadeSteps}.
     */
    private static double[] undimmed(double[] color, int fadeSteps, double part) {
        double fade = Math.max(fadeSteps, 1) / (double) LightBlocks.STAND_IN_FADE_STEPS;
        double strength = Math.max(standInStrength(color, fadeSteps, part), LEAST_LIGHT);
        double[] full = new double[3];
        Arrays.setAll(full, c -> color[c] / (strength * fade));
        return full;
    }

    /**
     * A pin of lighting.glsl's luminelStandInStrength: a light's color as written over its fade and its part of its
     * blocks' light, held to 1.
     */
    private static double standInStrength(double[] color, int fadeSteps, double part) {
        double fade = Math.max(fadeSteps, 1) / (double) LightBlocks.STAND_IN_FADE_STEPS;
        double least = 1.0 / DrawnLight.PART_STEPS;
        return Math.min(Arrays.stream(color).max().orElseThrow() / (fade * Math.max(part, least)
            * LightBlocks.BRIGHTNESS), 1);
    }

    @Test
    void theBoardOverALecternsPostReadsItsSideSharesWherePixelsReadIt() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        shape(0, Y, 0, 0, Y, 0, lectern);
        double high = Y + 3 - 1 / 32.0;
        VisibilityVolume south = worked(new TestLight(0.05, high, 1.5, 0.95, high, 1.5, 8, 0, -1, 0));
        for (double along = 0.1; along < 0.95; along += 0.2) {
            double[] board = boardPlace(along);
            assertArrayEquals(expectedRead(south, board), shaderRead(south, board, true), 1e-4,
                "the board " + along + " of the way from its north edge, as the shares say");
            assertTrue(shaderRead(south, board, true)[0] >= 0.94, "the board " + along + " of the way from its north"
                + " edge sees the strip but where its place reads the lectern's cell by its north side, about a"
                + " sixteenth of its weight there: " + shaderRead(south, board, true)[0]);
        }
    }

    @Test
    void theShadersSideShareIsTheOneThisTestReadsBy() {
        int from = OCCLUSION.indexOf("float luminelSideShare(vec4 sides, vec2 away) {");
        assertTrue(from >= 0, "luminelSideShare in the occlusion include");
        assertEquals(String.join("\n", "float luminelSideShare(vec4 sides, vec2 away) {",
            "    float alongX = mix(sides.y, sides.x, float(away.x < 0.0));",
            "    float alongZ = mix(sides.w, sides.z, float(away.y < 0.0));",
            "    float apart = abs(away.x) + abs(away.y);",
            "    float blend = (abs(away.x) * alongX + abs(away.y) * alongZ) / max(apart, 1e-6);",
            "    return mix(dot(sides, vec4(0.25)), blend, min(apart / LUMINEL_SIDES_FADE, 1.0));",
            "}"), OCCLUSION.substring(from, OCCLUSION.indexOf("\n}", from) + 2),
            "the shader's side share as sideShare here reads it: change both together");
        Random random = new Random(20261121L);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        for (int sample = 0; sample < 2000; sample++) {
            double[] sides = {random.nextDouble(), random.nextDouble(), random.nextDouble(), random.nextDouble()};
            int[] cell = {random.nextInt(volume.sizeX), random.nextInt(volume.sizeY), random.nextInt(volume.sizeZ)};
            double[] at = {cell[0] + random.nextDouble() * 2 - 0.5, cell[1] + 0.5,
                cell[2] + random.nextDouble() * 2 - 0.5};
            assertEquals(asTheShaderWrites(sides, at[0] - cell[0] - 0.5, at[2] - cell[2] - 0.5),
                sideShare(sides, at, cell, volume), 1e-9, "sideShare as the shader's lines, at " + Arrays.toString(at));
        }
        assertTrue(OCCLUSION.contains("ivec3 near = min(least + step, size - 1);")
            && OCCLUSION.contains("luminelVolumeCellTexel(near, size, columns, corner, 2 * layerRows)")
            && OCCLUSION.contains("float side = luminelSideShare(sides, at.xz - vec2(near.xz) - 0.5);")
            && OCCLUSION.contains("int named = (mask >> LUMINEL_WRAPPING_SHIFT) & 31;")
            && OCCLUSION.contains("ivec3 one = own + ivec3(named % 3, (named / 3) % 3, named / 9) - 1 - least;")
            && OCCLUSION.contains("} else if (any(lessThan(one, ivec3(0))) || any(greaterThan(one, ivec3(1)))) {")
            && OCCLUSION.contains("for (int which = 0; which < count; which++) {"),
            "the shader reads a wrapping cell's sides from the third layer, from its middle held within the box, the"
                + " one cell its own cell's mask names or each of many, as shaderRead here does");
        assertEquals(0.5, Double.parseDouble(inShader("const float LUMINEL_SIDES_WHOLE = 1.0 - ([0-9.]+) / 255.0;")[0]),
            "a third layer's byte read as whole half a level short of 255, so only a texel of 255s is one share, as"
                + " ONE_SHARE here");
    }

    /** The shader's luminelSideShare, line for line, its mix, abs, max, dot and min as GLSL's. */
    private static double asTheShaderWrites(double[] sides, double awayX, double awayZ) {
        double alongX = mix(sides[1], sides[0], awayX < 0.0 ? 1 : 0);
        double alongZ = mix(sides[3], sides[2], awayZ < 0.0 ? 1 : 0);
        double apart = Math.abs(awayX) + Math.abs(awayZ);
        double blend = (Math.abs(awayX) * alongX + Math.abs(awayZ) * alongZ) / Math.max(apart, 1e-6);
        return mix((sides[0] + sides[1] + sides[2] + sides[3]) * 0.25, blend, Math.min(apart / SIDES_FADE, 1.0));
    }

    /**
     * The share of a stretch of light seen from a point past a shape's boxes in the block at the origin and height
     * {@code y}, by rays to 64 points along it, each stopped where it crosses a box.
     */
    private static double seenPastBoxes(double[] from, double[] start, double[] end, byte[] shape, int y) {
        int seen = 0;
        for (int along = 0; along < 64; along++) {
            double t = (along + 0.5) / 64;
            double[] to = {start[0] + (end[0] - start[0]) * t, start[1] + (end[1] - start[1]) * t,
                start[2] + (end[2] - start[2]) * t};
            seen += crossesAnyBox(from, to, shape, y) ? 0 : 1;
        }
        return seen / 64.0;
    }

    /** Whether the segment between two points crosses a box of a shape in the block at the origin and height y. */
    private static boolean crossesAnyBox(double[] from, double[] to, byte[] shape, int y) {
        for (int box = 0; box < shape.length; box += 6) {
            if (crossesBox(from, to, shape, box, y)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the segment between two points crosses one box of a shape, by the box's three slabs in turn. */
    private static boolean crossesBox(double[] from, double[] to, byte[] shape, int box, int y) {
        double enter = 0;
        double leave = 1;
        for (int axis = 0; axis < 3; axis++) {
            double low = shape[box + axis] / 16.0 + (axis == 1 ? y : 0);
            double high = shape[box + axis + 3] / 16.0 + (axis == 1 ? y : 0);
            double way = to[axis] - from[axis];
            if (way == 0 && (from[axis] <= low || from[axis] >= high)) {
                return false;
            }
            double first = way == 0 ? 0 : (low - from[axis]) / way;
            double second = way == 0 ? 1 : (high - from[axis]) / way;
            enter = Math.max(enter, Math.min(first, second));
            leave = Math.min(leave, Math.max(first, second));
        }
        return enter < leave;
    }

    /**
     * Where the shader reads the volume for a point so far along the top of a lectern's board facing north, from its
     * north edge to its south: the top face of the turned box of the game's own model (facing north unturned, as its
     * blockstate has it), turned about x round its origin by its angle, right-handed as the game bakes it, then half a
     * block less a 64th along that face's turned normal.
     */
    private static double[] boardPlace(double along) {
        JsonObject board = null;
        for (JsonElement element : modelOf("lectern").getAsJsonArray("elements")) {
            board = element.getAsJsonObject().has("rotation") ? element.getAsJsonObject() : board;
        }
        JsonObject turn = board.getAsJsonObject("rotation");
        assertEquals("x", turn.get("axis").getAsString(), "the lectern's board turned about x");
        JsonObject north = JsonParser.parseString(shaderSource("/assets/minecraft/blockstates/lectern.json"))
            .getAsJsonObject().getAsJsonObject("variants").getAsJsonObject("facing=north");
        assertTrue(!north.has("y") && !north.has("x"), "a lectern facing north drawn as its model stands");
        double angle = Math.toRadians(turn.get("angle").getAsDouble());
        double[] origin = sixteenths(turn.getAsJsonArray("origin"));
        double[] from = sixteenths(board.getAsJsonArray("from"));
        double[] to = sixteenths(board.getAsJsonArray("to"));
        double y = to[1] - origin[1];
        double z = from[2] + (to[2] - from[2]) * along - origin[2];
        double lift = 0.5 - 1 / 64.0;
        return new double[] {0.5,
            Y + origin[1] + y * Math.cos(angle) - z * Math.sin(angle) + lift * Math.cos(angle),
            origin[2] + y * Math.sin(angle) + z * Math.cos(angle) + lift * Math.sin(angle)};
    }

    /** A block model of the game's own, by its name under models/block. */
    private static JsonObject modelOf(String name) {
        return JsonParser.parseString(shaderSource("/assets/minecraft/models/block/" + name + ".json"))
            .getAsJsonObject();
    }

    /** A model's three numbers in sixteenths of a block, in blocks. */
    private static double[] sixteenths(JsonArray numbers) {
        return new double[] {numbers.get(0).getAsDouble() / 16, numbers.get(1).getAsDouble() / 16,
            numbers.get(2).getAsDouble() / 16};
    }

    /** GLSL's mix: from a to b by t. */
    private static double mix(double a, double b, double t) {
        return a * (1 - t) + b * t;
    }

    @Test
    void aVolumeWhoseThirdLayerWouldOutgrowTheTextureReadsItsWrappingCellsByTheirOneShare() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        shape(0, Y, 0, 0, Y, 0, lectern);
        VisibilityVolume volume = worked(new TestLight(0.5, Y + 2, 0.5, 0.5, Y + 200, 0.5, 16, 0, 0, 0));
        assertEquals(6, volume.rows, "a tall box, its slices in six rows");
        assertTrue(volume.rows * volume.sizeY * 3 > VisibilityAtlas.MOST_EDGE, "three layers past the texture's edge");
        assertTrue(volume.partial() && !volume.wrapsAt(0, Y, 0), "partial, its lectern read by its one share");
        assertEquals(volume.rows * volume.sizeY * 2, volume.height(), "two layers, within the texture");
    }

    @Test
    void theVanillaShapesWhoseOpenPartWrapsACoreAreTheLecternTheEyedFrameAndThePistonHead() {
        Map<String, byte[]> cored = Map.of("lectern", new byte[] {0, 0, 0, 16, 2, 16, 4, 2, 4, 12, 14, 12},
            "end portal frame with an eye", new byte[] {0, 0, 0, 16, 13, 16, 4, 13, 4, 12, 16, 12},
            "piston head", new byte[] {0, 0, 0, 16, 16, 4, 6, 6, 4, 10, 10, 16});
        for (Map.Entry<String, byte[]> shape : cored.entrySet()) {
            assertTrue(within(shape.getValue(), meanOfOpen(shape.getValue())), shape.getKey() + " wraps its core");
            assertTrue(shapes.wraps(shapes.nameOf(shape.getValue())), shape.getKey() + " kept by side");
            assertSidePointsOnTheirSides(shape.getKey(), shape.getValue());
        }
        byte[] halfEmpty = {0, 0, 0, 8, 16, 16, 10, 0, 6, 14, 16, 10};
        assertTrue(shapes.wraps(shapes.nameOf(halfEmpty)), "a post in an open half beside a solid one wraps");
        assertArrayEquals(shapes.openPoints(shapes.nameOf(halfEmpty)), shapes.sidePoints(shapes.nameOf(halfEmpty), 0),
            "its solid half's side seen from its open points, as none of that half is open");
        for (byte[] shape : List.of(new byte[] {0, 0, 0, 16, 13, 16}, new byte[] {0, 0, 0, 16, 8, 16},
            new byte[] {0, 0, 0, 16, 8, 16, 8, 8, 0, 16, 16, 8}, new byte[] {0, 0, 0, 16, 16, 12},
            new byte[] {0, 0, 13, 16, 16, 16, 0, 12, 11, 16, 16, 13, 0, 0, 11, 16, 4, 13},
            new byte[] {0, 0, 0, 16, 2, 16, 0, 0, 0, 2, 16, 16, 14, 0, 0, 16, 16, 16, 0, 0, 0, 16, 16, 2, 0, 0, 14, 16,
                16, 16})) {
            assertTrue(!within(shape, meanOfOpen(shape)), Arrays.toString(shape) + " has its open part on a side");
            assertTrue(!shapes.wraps(shapes.nameOf(shape)), Arrays.toString(shape) + " kept by one share");
        }
    }

    /** Asserts that a wrapping shape's points on each side lie in its open part, in that half of the block. */
    private void assertSidePointsOnTheirSides(String name, byte[] shape) {
        for (int side = 0; side < BlockShapes.SIDES; side++) {
            int axis = side < 2 ? 0 : 2;
            for (double[] point : shapes.sidePoints(shapes.nameOf(shape), side)) {
                assertTrue(!within(shape, point) && point[axis] > 0.5 == (side % 2 == 1),
                    name + "'s point on side " + side + " in its open part on that side: " + Arrays.toString(point));
            }
        }
    }

    @Test
    void aCellReachedOnlyRoundACornerStepsAtTheFaceBetweenTwoCellsThatReachEachOther() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(3, Y, -8, 3, Y + 4, 8);
        fill(-8, Y, 1, 2, Y + 4, 1);
        shape(2, Y + 1, -8, 2, Y + 1, 0, bottomSlab);
        VisibilityVolume volume = worked(new TestLight(-0.5, Y + 1 / 32.0, -3.5, -0.5, Y + 1 / 32.0, 0.5, 8, 0, 0, 0));
        assertEquals(0F, volume.shareAt(2, Y + 1, 0), CLOSE, "the slab over the shelf's end, dark");
        double side = 1 - (0.5 - 1 / 64.0);
        double under = shaderRead(volume, new double[] {2 + 1e-3, Y + 0.95, side}, true)[0];
        double before = shaderRead(volume, new double[] {2 - 1e-3, Y + 0.95, side}, true)[0];
        assertEquals(1, under, CLOSE, "the side wall just under the shelf's end: the slab over it unreached");
        assertEquals(0.873, before, 0.01, "just before it, the slab reached round over the cell in front: the limit");
    }

    @Test
    void theTexelsReadAsTheShaderReadsThemGiveWhatTheShapesSay() {
        Random random = new Random(20261119L);
        for (int scene = 0; scene < 8; scene++) {
            scatterShapes(random, scene % 2 == 1);
            VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
            assertEquals(scene % 2 == 1, volume.colored, "scene " + scene + " colored");
            int fast = 0;
            for (int place = 0; place < 4000; place++) {
                double[] p = anywhere(random, volume);
                double[] expected = expectedRead(volume, p);
                String where = "scene " + scene + " at " + Arrays.toString(p);
                assertArrayEquals(expected, shaderRead(volume, p, false), 1e-4, where + ", the eight read apart");
                assertArrayEquals(expected, shaderRead(volume, p, true), 1e-4, where + ", read as the shader does");
                fast += reachesAll(volume, p) ? 1 : 0;
            }
            assertTrue(fast > 1000, fast + " places whose own cell reaches all eight");
        }
    }

    @Test
    void whereAPlacesOwnCellReachesAllEightTheEightReadApartAreTheOldBlend() {
        Random random = new Random(20261120L);
        for (int scene = 0; scene < 6; scene++) {
            solid.clear();
            glass.clear();
            shaped.clear();
            scatter(random, 40, -8, Y - 6, -8, 8, Y + 6, 8);
            if (scene % 2 == 1) {
                scatterGlass(random, 20, -8, Y - 6, -8, 8, Y + 6, 8);
            }
            shape(-8, Y - 8, -8, -8, Y - 8, -8, bottomSlab);
            VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
            assertTrue(volume.partial());
            assertEightReadApartAreTheOldBlend(volume, random, "scene " + scene);
        }
    }

    /** At places at random whose own cell reaches all eight, the eight read apart are the old blend. */
    private void assertEightReadApartAreTheOldBlend(VisibilityVolume volume, Random random, String scene) {
        for (int place = 0; place < 3000; place++) {
            double[] p = {-5 + random.nextDouble() * 11, Y - 5 + random.nextDouble() * 11,
                -5 + random.nextDouble() * 11};
            if (reachesAll(volume, p)) {
                assertArrayEquals(oldBlend(volume, p), shaderRead(volume, p, false), 1e-4,
                    scene + " at " + Arrays.toString(p));
            }
        }
    }

    @Test
    void aPlaceWithinASolidCellReadsEveryOpenCellRoundIt() {
        shape(-8, Y, -8, 8, Y, 8, bottomSlab);
        fill(2, Y - 1, 0, 2, Y - 1, 0);
        VisibilityVolume volume = worked(point(0.5, Y + 2.5, 0.5, 8));
        double[] within = {2.4, Y - 0.4, 0.5};
        double read = shaderRead(volume, within, true)[0];
        assertTrue(read > 0.2, "within the block under the slabs, the lit slabs over it read: " + read);
        assertArrayEquals(expectedRead(volume, within), shaderRead(volume, within, true), 1e-4, "as the shapes say");
        assertEquals(0, shaderRead(volume, new double[] {1.4, Y - 0.4, 0.5}, true)[0], CLOSE,
            "beside it in the room under the floor, none of the slabs");
    }

    @Test
    void cellsJoinedOnlyRoundThroughTheNextCellsReadTheSameFromEitherBlock() {
        fill(-8, Y - 8, -8, 8, Y + 8, 8);
        clear(2, Y, 0, 3, Y, 1);
        shape(2, Y, 0, 2, Y, 0, doorSouth);
        VisibilityVolume volume = worked(point(2.5, Y + 0.5, 0.3, 8));
        assertEquals(0F, volume.shareAt(2, Y, 1), CLOSE, "the cell south of the door's plate, dark");
        double first = shaderRead(volume, new double[] {2.5 - 1e-3, Y + 0.5, 0.95}, true)[0];
        double next = shaderRead(volume, new double[] {2.5 + 1e-3, Y + 0.5, 0.95}, true)[0];
        assertEquals(1, first, CLOSE, "from the block west, the dark cell past the plate unreached");
        assertEquals(1, next, CLOSE, "and from the door's own block alike, reached only round");
    }

    @Test
    void anOpenDoorsDoorwayReadsWithoutASeam() {
        fill(-8, Y - 1, -8, 8, Y - 1, 8);
        fill(3, Y, -8, 3, Y + 1, -1);
        fill(3, Y, 1, 3, Y + 1, 8);
        shape(3, Y, 0, 3, Y + 1, 0, doorOpen);
        VisibilityVolume volume = worked(point(0.5, Y + 0.5, 0.5, 8));
        assertEquals(0F, volume.shareAt(4, Y, -1), CLOSE, "the cell beside the wall past the doorway, dark");
        for (double z = 0.25; z < 0.5; z += 0.1) {
            double west = shaderRead(volume, new double[] {4 - 1e-3, Y + 0.5, z}, true)[0];
            double east = shaderRead(volume, new double[] {4 + 1e-3, Y + 0.5, z}, true)[0];
            assertEquals(west, east, 0.01, "the floor either side of the door's east face, " + z + " along");
        }
    }

    @Test
    void aLowStepBeforeAFloorLevelLightLeavesABandBehindIt() {
        double[] most = {0.35, 0.27, 0.15, 0.06, 0};
        double[] past = {0.05, 0.15, 0.3, 0.45, 0.8};
        for (int kind : new int[] {0, bottomSlab, deepSnow, path}) {
            solid.clear();
            shaped.clear();
            fill(-8, Y - 1, -8, 8, Y - 1, 8);
            if (kind == 0) {
                fill(2, Y, -3, 2, Y, 3);
            } else {
                shape(2, Y, -3, 2, Y, 3, kind);
            }
            double floor = Y + 1 / 32.0;
            VisibilityVolume volume = worked(new TestLight(0.5, floor, -3.5, 0.5, floor, 3.5, 6, 0, 0, 0));
            for (int at = 0; at < past.length; at++) {
                double read = shaderRead(volume, new double[] {3 + past[at], Y + 0.5, 0.5}, true)[0];
                assertEquals(0, read, kind == bottomSlab ? most[at] : CLOSE, kind + ", " + past[at] + " past the step");
            }
            if (kind == bottomSlab) {
                assertTrue(shaderRead(volume, new double[] {3.05, Y + 0.5, 0.5}, true)[0] > 0.2,
                    "the band behind a slab, the known limit, still there; if it has gone, say so here");
            }
        }
    }

    @Test
    void raysMissingTheBoxOfSlabsAndSolidBlocksAreClearAsTheMarchFindsThem() {
        Random random = new Random(20261118L);
        int[] kinds = {bottomSlab, topSlab, stairs, doorClosed, snow, trapdoor};
        List<DrawnLight> lights = List.of(point(0.5, Y + 0.5, 0.5, 8),
            new TestLight(-3, Y + 0.5, -3, 3, Y + 2.5, 3, 7, 0, 0, 0));
        for (int scene = 0; scene < 8; scene++) {
            solid.clear();
            shaped.clear();
            scatter(random, 4 + scene * 4, -10, Y - 10, -10, 10, Y - 1, 10);
            for (int i = 0; i < 6 + scene * 4; i++) {
                int x = 4 + random.nextInt(7);
                int y = Y - 5 + random.nextInt(11);
                int z = -10 + random.nextInt(21);
                shape(x, y, z, x, y, z, kinds[i % kinds.length]);
            }
            for (DrawnLight light : lights) {
                assertSameShares(light, "scene " + scene);
            }
        }
    }

    @Test
    void aSlabChangedInTheBoxMakesTheVolumeStale() {
        shape(3, Y, 0, 3, Y, 0, bottomSlab);
        DrawnLight light = point(0.5, Y + 0.5, 0.5, 8);
        OcclusionGrid grid = grid(light.x1(), light.y1(), light.z1());
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        assertEquals(false, volume.stale(grid), "nothing changed");
        grid.setShape(3, Y, 0, topSlab);
        assertTrue(volume.stale(grid), "the slab turned over");
        volume.begin(grid, false);
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        grid.setShape(3, Y, 0, BlockShapes.NONE);
        assertTrue(volume.stale(grid), "the slab taken away");
    }

    /** Finds every block of the volume within a box west and north of {@code mostX}, {@code mostZ} untinted. */
    private static void assertAllUntinted(VisibilityVolume volume, int mostX, int mostZ, String where) {
        for (int cell = 0; cell < volume.cells(); cell++) {
            int x = volume.leastX + cell % volume.sizeX;
            int y = volume.leastY + cell / volume.sizeX % volume.sizeY;
            int z = volume.leastZ + cell / (volume.sizeX * volume.sizeY);
            if (x <= mostX && z <= mostZ && !volume.solidAt(x, y, z)) {
                assertEquals(WHITE, volume.tintSeenAt(x, y, z), where + ", the block at " + x + ", " + y + ", " + z);
            }
        }
    }

    /** A block's texel in a colored volume's texture, a cell a texel, as the shader reads it: red the lowest byte. */
    private static int texel(VisibilityVolume volume, int x, int y, int z) {
        return texel(volume, x, y, z, 0);
    }

    /** A block's texel in a layer of a volume's rectangle, as the shader reads it unfiltered. */
    private static int texel(VisibilityVolume volume, int x, int y, int z, int layer) {
        return cellTexel(volume, new int[] {x - volume.leastX, y - volume.leastY, z - volume.leastZ}, layer);
    }

    /** A cell's texel in a layer of a volume's rectangle, the cell held within the volume, as the shader reads it. */
    private static int cellTexel(VisibilityVolume volume, int[] cell, int layer) {
        int x = Math.min(cell[0], volume.sizeX - 1);
        int y = Math.min(cell[1], volume.sizeY - 1);
        int z = Math.min(cell[2], volume.sizeZ - 1);
        return texelAt(volume, z % volume.columns * volume.sizeX + x,
            z / volume.columns * volume.sizeY + y + layer * volume.rows * volume.sizeY);
    }

    /** The texel at a column and row of a volume's rectangle. */
    private static int texelAt(VisibilityVolume volume, int column, int row) {
        return volume.texels.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            .getInt((row * volume.width() + column) * VisibilityVolume.TEXEL_BYTES);
    }

    /** A place in cells from the box's least corner, held within its first and last cells' middles. */
    private static double[] cellsOf(VisibilityVolume volume, double[] place) {
        return new double[] {held(place[0] - volume.leastX, volume.sizeX), held(place[1] - volume.leastY, volume.sizeY),
            held(place[2] - volume.leastZ, volume.sizeZ)};
    }

    /** The least of the eight cells round a place in cells, and the place's own cell. */
    private static int[] leastOf(double[] at) {
        return new int[] {(int) Math.floor(at[0] - 0.5), (int) Math.floor(at[1] - 0.5), (int) Math.floor(at[2] - 0.5)};
    }

    private static int[] ownOf(double[] at) {
        return new int[] {(int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2])};
    }

    /** A place anywhere in the volume's box or a block past it, where the shader holds it to the box's cells. */
    private static double[] anywhere(Random random, VisibilityVolume volume) {
        return new double[] {volume.leastX - 1 + random.nextDouble() * (volume.sizeX + 2),
            volume.leastY - 1 + random.nextDouble() * (volume.sizeY + 2),
            volume.leastZ - 1 + random.nextDouble() * (volume.sizeZ + 2)};
    }

    /**
     * What the shader reads at a place from the volume's texels, red, green and blue, as luminelVolumePartial does:
     * where its own cell reaches every other of the eight round it, if {@code fast}, the first layer's filtered read;
     * elsewhere the eight cells from four texels of two slices (eight in a colored volume), those its own cell reaches
     * alone.
     */
    private static double[] shaderRead(VisibilityVolume volume, double[] place, boolean fast) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        int[] own = ownOf(at);
        if (!volume.partial()) {
            return filteredRead(volume, at);
        }
        if (fast && reachesAll(volume, place)) {
            return filteredRead(volume, at);
        }
        int mask = cellTexel(volume, own, 1);
        double[] sums = new double[4];
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            boolean reached = reaches(mask, near[0] - own[0], near[1] - own[1], near[2] - own[2]);
            int lower = cellTexel(volume, new int[] {near[0], near[1], least[2]}, 0);
            int texel = volume.colored ? cellTexel(volume, near, 0) : lower >>> 16 * (corner >> 2);
            double open = (texel >> (volume.colored ? 24 : 8) & TEXEL_FULL) / 255.0;
            double[] channels = new double[3];
            Arrays.setAll(channels, c -> (texel >> (volume.colored ? 8 * c : 0) & TEXEL_FULL) / 255.0);
            int named = mask >>> WRAPPING_SHIFT & WRAPPING_MANY;
            int[] wrapped = {own[0] + named % 3 - 1, own[1] + named / 3 % 3 - 1, own[2] + named / 9 - 1};
            boolean read = (mask & WRAPPING_NEAR) != 0 && (named == WRAPPING_MANY || Arrays.equals(near, wrapped));
            int sides = read ? cellTexel(volume, near, 2) : ONE_SHARE;
            if (sides != ONE_SHARE) {
                double side = sideShare(sideBytes(sides), at, near, volume);
                Arrays.setAll(channels, c -> side * (volume.colored ? channels[c] : open));
            }
            double weight = reached ? tent(at, near) : 0;
            Arrays.setAll(sums, c -> sums[c] + weight * (c < 3 ? channels[c] : open));
        }
        return normalized(Arrays.copyOf(sums, 3), sums[3]);
    }

    /** A third-layer texel's four side shares, 0 to 1, less x, more x, less z, more z. */
    private static double[] sideBytes(int sides) {
        return new double[] {(sides & TEXEL_FULL) / 255.0, (sides >> 8 & TEXEL_FULL) / 255.0,
            (sides >> 16 & TEXEL_FULL) / 255.0, (sides >>> 24) / 255.0};
    }

    /**
     * A wrapping cell's share at a place in cells, as the shader's luminelSideShare: the side along each of x and z
     * the place lies on, weighed by how far along it, toward the four's mean within a quarter cell of the middle.
     */
    private static double sideShare(double[] sides, double[] at, int[] cell, VisibilityVolume volume) {
        double awayX = at[0] - Math.min(cell[0], volume.sizeX - 1) - 0.5;
        double awayZ = at[2] - Math.min(cell[2], volume.sizeZ - 1) - 0.5;
        double apart = Math.abs(awayX) + Math.abs(awayZ);
        double blend = (Math.abs(awayX) * sides[awayX < 0 ? 0 : 1] + Math.abs(awayZ) * sides[awayZ < 0 ? 2 : 3])
            / Math.max(apart, 1e-6);
        double mean = Arrays.stream(sides).average().orElse(0);
        return mean + (blend - mean) * Math.min(apart / SIDES_FADE, 1);
    }

    /** Whether a place's own cell in a partial volume reaches every other of the eight round it, as its mask says. */
    private static boolean reachesAll(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        int[] own = ownOf(at);
        int others = othersOf(new int[] {least[0] - own[0] + 1, least[1] - own[1] + 1, least[2] - own[2] + 1});
        int mask = cellTexel(volume, own, 1);
        return (mask & WRAPPING_NEAR) == 0 && (mask & others) == others;
    }

    /**
     * The bits of a place's eight cells but its own among its own cell's neighbors, as the shader finds them: the
     * shader's cube of eight shifted by the number of the least, {@code from} its own cell's least neighbor.
     */
    private static int othersOf(int[] from) {
        int eight = EIGHT_CELLS << from[0] + EIGHT_SHIFT[0] * from[1] + EIGHT_SHIFT[1] * from[2];
        return eight & OWN_TAKEN_OUT[0] | eight >> OWN_TAKEN_OUT[1] << OWN_TAKEN_OUT[2];
    }

    /** The same bits found cell by cell. */
    private static int othersCellByCell(int[] from) {
        int others = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] away = {from[0] - 1 + (corner & 1), from[1] - 1 + (corner >> 1 & 1), from[2] - 1 + (corner >> 2)};
            int number = away[0] + 1 + 3 * (away[1] + 1) + 9 * (away[2] + 1);
            others |= number == 13 ? 0 : 1 << number - (number > 13 ? 1 : 0);
        }
        return others;
    }

    /**
     * A pin of the stand-in base: stand_in.glsl's luminelStandInBase written out line for line, held to the shader's
     * text, so a change to the shader's algebra fails here until this follows. The scene with its blocks' share of the
     * game's light (whole less rest) cut by what the lights deliver, shadows counted, against that share, what is left
     * turned to tint's color (rgb) as far as its fourth says, and a pixel glowing by its own light kept: judged by the
     * game's light without the lightmap's flicker, which here, where nothing flickers, is whole.
     */
    private static double[] standInBase(double[] scene, double[] whole, double[] rest, double faceShade,
        double[] replaced, double[] tint) {
        double[] share = new double[3];
        Arrays.setAll(share, channel -> Math.max(whole[channel] - rest[channel], 0));
        double brightest = Arrays.stream(share).max().orElseThrow();
        if (brightest <= LEAST_LIGHT) {
            return scene.clone();
        }
        double past = Double.NEGATIVE_INFINITY;
        for (int c = 0; c < 3; c++) {
            past = Math.max(past, scene[c] - whole[c] * faceShade);
        }
        double glows = smoothstep(GLOWS_FROM, GLOWS, past);
        double[] relit = new double[3];
        for (int c = 0; c < 3; c++) {
            double blocksPart = scene[c] * Math.clamp(share[c] / Math.max(whole[c], LEAST_LIGHT), 0, 1);
            double recolor = 1 + (tint[c] / Math.max(share[c] / brightest, STAND_IN_LEAST_HUE) - 1) * tint[3];
            double left = scene[c] - blocksPart + blocksPart * (1 - replaced[c]) * recolor;
            relit[c] = mix(Math.clamp(left, 0, 1), scene[c], glows);
        }
        return relit;
    }

    /**
     * A pin of stand_in.glsl's luminelStandInScreenedReplaced, held to the shader's text: how far the lights standing
     * in replace their blocks' share where what they give back is screened over what is left and grown by the headroom.
     */
    private static double[] screenedReplaced(double[] scene, double[] whole, double[] rest, double faceShade,
        double[] direct) {
        double[] share = new double[3];
        Arrays.setAll(share, channel -> Math.max(whole[channel] - rest[channel], 0));
        double brightest = Arrays.stream(share).max().orElseThrow();
        double[] replaced = {1, 1, 1};
        if (brightest <= LEAST_LIGHT) {
            return replaced;
        }
        double d = Arrays.stream(direct).max().orElseThrow() / (Math.max(brightest, LEAST_LIGHT) * faceShade);
        double b = HEADROOM_BOOST;
        for (int c = 0; c < 3; c++) {
            double p = scene[c] * Math.clamp(share[c] / Math.max(whole[c], LEAST_LIGHT), 0, 1);
            double linear = 1 - d * p * (1 - b + 2 * b * scene[c]);
            double constant = d * (1 + b * scene[c]) * (1 - scene[c]);
            double root = Math.sqrt(linear * linear + 4 * d * b * p * p * constant);
            replaced[c] = share[c] >= LEAST_LIGHT ? Math.clamp(2 * constant / Math.max(linear + root, 1e-6), 0, 1) : 1;
        }
        return replaced;
    }

    /** A pin of luminelStandInReachedAt for a light standing in whole, in no cone: how far it recolors there. */
    private static double standInReached(double distance, double reach) {
        return Math.clamp(reach - distance, 0, 1);
    }

    /**
     * The strength luminelStandInTint gives what is left of the blocks' light back at, from lights standing in, each
     * {strength, distance} or {strength, distance, part} and seen whole, all of one reach: their strengths weighed by
     * how far each reaches times how far the game's light there is its blocks' (luminelStandInProvenanceAt) times its
     * part of its blocks' light, 1 unless given.
     */
    private static double tintStrength(double[][] lights, double reach) {
        double hueWeight = 0;
        double weight = 0;
        for (double[] light : lights) {
            double levels = Math.clamp(reach - light[1], 0, STAND_IN_MOST_LEVELS);
            double part = light.length > 2 ? light[2] : 1;
            double one = standInReached(light[1], reach) * Math.pow(2, STAND_IN_PROVENANCE * levels) * part;
            hueWeight += light[0] * one;
            weight += one;
        }
        return hueWeight / weight;
    }

    /**
     * How far luminelStandInTint recolors the blocks' light, from lights standing in, each {reached, part}, the part
     * times any count: 1 less what every light leaves unreached, each to the power of its part.
     */
    private static double recolored(double[][] lights) {
        double unrecolored = 1;
        for (double[] light : lights) {
            unrecolored *= light[1] <= 0 ? 1 : Math.pow(1 - light[0], light[1]);
        }
        return 1 - unrecolored;
    }

    /** A function's text in a shader source, from its first line, as given, to its closing brace. */
    private static String function(String source, String head) {
        int from = source.indexOf(head);
        assertTrue(from >= 0, head + " in the shader source");
        return source.substring(from, source.indexOf("\n}", from) + 2);
    }

    /** GLSL's smoothstep: 0 below an edge, 1 past the other, a smooth step between. */
    private static double smoothstep(double from, double to, double x) {
        double t = Math.clamp((x - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** A block's cell in a volume, by its world coordinates. */
    private static int[] cellOf(VisibilityVolume volume, int x, int y, int z) {
        return new int[] {x - volume.leastX, y - volume.leastY, z - volume.leastZ};
    }

    /** A shader source file, or any other text file, on the class path, as text. */
    private static String shaderSource(String path) {
        try (InputStream in = VisibilityVolumeTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What a pattern's groups find in the occlusion include, which must hold it. */
    private static String[] inShader(String pattern) {
        Matcher found = Pattern.compile(pattern).matcher(OCCLUSION);
        assertTrue(found.find(), pattern + " in the occlusion include");
        String[] groups = new String[found.groupCount()];
        Arrays.setAll(groups, group -> found.group(group + 1));
        return groups;
    }

    /** Whether a cell's mask holds the neighbor so many steps away along x, y and z; the cell itself, always. */
    private static boolean reaches(int mask, int dx, int dy, int dz) {
        int number = dx + 1 + 3 * (dy + 1) + 9 * (dz + 1);
        return number == 13 || (mask >> number - (number > 13 ? 1 : 0) & 1) != 0;
    }

    /**
     * The first layer's filtered read at a place in cells, as the shader's luminelVolumeShare or luminelVolumeColor:
     * across x and y within a slice by the filter's weights, then between that slice's and the next.
     */
    private static double[] filteredRead(VisibilityVolume volume, double[] at) {
        double[] inside = {at[0] - 0.5, at[1] - 0.5, at[2] - 0.5};
        int slice = (int) inside[2];
        double up = inside[2] - slice;
        double[] below = sliceRead(volume, inside, slice);
        double[] above = volume.colored ? sliceRead(volume, inside, Math.min(slice + 1, volume.sizeZ - 1)) : below;
        double[] seen = new double[3];
        if (volume.colored) {
            Arrays.setAll(seen, channel -> below[channel] * (1 - up) + above[channel] * up);
            return normalized(seen, below[3] * (1 - up) + above[3] * up);
        }
        Arrays.fill(seen, below[0] * (1 - up) + below[2] * up);
        return normalized(seen, below[1] * (1 - up) + below[3] * up);
    }

    /** A slice's four bytes at a place, between the four texels round it by the filter's weights. */
    private static double[] sliceRead(VisibilityVolume volume, double[] inside, int slice) {
        int x = (int) Math.floor(inside[0]);
        int y = (int) Math.floor(inside[1]);
        double[] read = new double[4];
        for (int corner = 0; corner < 4; corner++) {
            double weight = (corner % 2 == 0 ? 1 - (inside[0] - x) : inside[0] - x)
                * (corner / 2 == 0 ? 1 - (inside[1] - y) : inside[1] - y);
            int texel = weight > 0 ? cellTexel(volume, new int[] {x + corner % 2, y + corner / 2, slice}, 0) : 0;
            Arrays.setAll(read, b -> read[b] + weight * (texel >> 8 * b & 0xFF) / 255.0);
        }
        return read;
    }

    /** Each channel of what the cells round a place let through over how open they are, none among closed cells. */
    private static double[] normalized(double[] seen, double open) {
        double[] share = new double[3];
        Arrays.setAll(share, channel -> open > 1.0 / 64 ? seen[channel] / open : 0);
        return share;
    }

    /**
     * What the scene's blocks and the cells' shares say a place reads, red, green and blue, worked out from the shapes'
     * boxes and the blocks placed, not from the volume's texels: the eight cells round it by the filter's weights
     * times how open each is, those its own cell reaches by a path stepping along each axis at most once through faces
     * where both open parts touch the same quarter alone, unless that cell lets no light in or no block filled in part
     * lies between them; a corner past the box, which the filter weighs nothing, reached.
     */
    private double[] expectedRead(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        int[] own = blockAt(volume, ownOf(at));
        boolean ownOpen = opennessOf(own) > 0;
        boolean wrappingNear = wrappingRound(volume, own);
        double[] seen = new double[3];
        double open = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            int[] block = blockAt(volume, near);
            boolean past = !Arrays.equals(block, new int[] {volume.leastX + near[0], volume.leastY + near[1],
                volume.leastZ + near[2]});
            boolean reached = !ownOpen || past || !shapeAmong(own, block) || pathFrom(own, block);
            double weight = reached ? tent(at, near) : 0;
            int openness = opennessOf(block);
            double[] channels = wrappingNear ? byOwnSides(volume, block, at, near, openness) : null;
            if (channels == null) {
                int[] bytes = channelBytes(volume, block, openness);
                channels = new double[] {bytes[0] / 255.0, bytes[1] / 255.0, bytes[2] / 255.0};
            }
            for (int channel = 0; channel < 3; channel++) {
                seen[channel] += weight * channels[channel];
            }
            open += weight * openness / 255.0;
        }
        return normalized(seen, open);
    }

    /** Whether a block within a block of another, within the volume's box, keeps its share by side. */
    private static boolean wrappingRound(VisibilityVolume volume, int[] block) {
        for (int around = 0; around < 27; around++) {
            int[] at = {block[0] + around % 3 - 1, block[1] + around / 3 % 3 - 1, block[2] + around / 9 - 1};
            boolean inBox = at[0] >= volume.leastX && at[1] >= volume.leastY && at[2] >= volume.leastZ
                && at[0] < volume.leastX + volume.sizeX && at[1] < volume.leastY + volume.sizeY
                && at[2] < volume.leastZ + volume.sizeZ;
            if (inBox && volume.wrapsAt(at[0], at[1], at[2])) {
                return true;
            }
        }
        return false;
    }

    /**
     * A block's channels at a place, 0 to 1, from its shares on each side where it keeps them and they are not all
     * whole: the side share times how open it is, and in a colored volume times its tint; null for any other.
     */
    private static double[] byOwnSides(VisibilityVolume volume, int[] block, double[] at, int[] near, int openness) {
        if (!volume.wrapsAt(block[0], block[1], block[2])) {
            return null;
        }
        double[] sides = new double[BlockShapes.SIDES];
        Arrays.setAll(sides, side -> Math.round(volume.sideShareAt(block[0], block[1], block[2], side) * 255) / 255.0);
        if (Arrays.stream(sides).allMatch(side -> side == 1)) {
            return null;
        }
        double side = sideShare(sides, at, near, volume);
        int tint = volume.tintSeenAt(block[0], block[1], block[2]);
        double[] channels = new double[3];
        Arrays.setAll(channels, c -> side * (volume.colored
            ? (openness * (tint >> 16 - 8 * c & TEXEL_FULL) + 127) / 255 / 255.0 : openness / 255.0));
        return channels;
    }

    /** Whether a block filled in part lies in the box two blocks span. */
    private boolean shapeAmong(int[] from, int[] to) {
        boolean found = false;
        for (int x = Math.min(from[0], to[0]); x <= Math.max(from[0], to[0]) && !found; x++) {
            for (int z = Math.min(from[2], to[2]); z <= Math.max(from[2], to[2]) && !found; z++) {
                found = shaped.containsKey(key(x, from[1], z)) || shaped.containsKey(key(x, to[1], z));
            }
        }
        return found;
    }

    /**
     * Whether a path leads from one block to another, stepping toward it along one axis at a time, each step through a
     * face both blocks' open parts touch in the same quarter; a block letting no light in counts as reached.
     */
    private boolean pathFrom(int[] from, int[] to) {
        if (Arrays.equals(from, to) || closedAt(to)) {
            return true;
        }
        for (int axis = 0; axis < 3; axis++) {
            int step = Integer.signum(to[axis] - from[axis]);
            int[] next = from.clone();
            next[axis] += step;
            if (step != 0 && meet(from, next, axis, step) && (Arrays.equals(next, to) || !closedAt(next))
                && pathFrom(next, to)) {
                return true;
            }
        }
        return false;
    }

    /** Whether two neighboring blocks' open parts touch the same quarter of the face between them. */
    private boolean meet(int[] from, int[] to, int axis, int step) {
        int lower = step > 0 ? quartersOf(from) : quartersOf(to);
        int upper = step > 0 ? quartersOf(to) : quartersOf(from);
        return (lower >> (2 * axis + 1) * 4 & upper >> 2 * axis * 4 & 15) != 0;
    }

    /** A cell's block in world coordinates, held within the volume's box as the shader holds a corner. */
    private static int[] blockAt(VisibilityVolume volume, int[] cell) {
        return new int[] {volume.leastX + Math.min(cell[0], volume.sizeX - 1),
            volume.leastY + Math.min(cell[1], volume.sizeY - 1), volume.leastZ + Math.min(cell[2], volume.sizeZ - 1)};
    }

    /** Whether the scene has a block stop or tint light there. */
    private boolean closedAt(int[] block) {
        long at = key(block[0], block[1], block[2]);
        return solid.contains(at) || glass.containsKey(at);
    }

    /** How open a block is, a byte as the texels hold it: none closed, the share of its shape's open cubes, or all. */
    private int opennessOf(int[] block) {
        if (closedAt(block)) {
            return 0;
        }
        Integer name = shaped.get(key(block[0], block[1], block[2]));
        if (name == null) {
            return TEXEL_FULL;
        }
        int open = 0;
        for (int cube = 0; cube < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; cube++) {
            open += inShape(name, cube) ? 0 : 1;
        }
        int cubes = SIXTEENTHS * SIXTEENTHS * SIXTEENTHS;
        return Math.max(1, (open * TEXEL_FULL + cubes / 2) / cubes);
    }

    /**
     * The quarters of a block's faces its open part touches, four bits a face, the lesser face of each axis first and
     * within a face the halves of the other two axes, the lesser the low bit: none closed, all for open air.
     */
    private int quartersOf(int[] block) {
        if (closedAt(block)) {
            return 0;
        }
        Integer name = shaped.get(key(block[0], block[1], block[2]));
        int quarters = name == null ? BlockShapes.ALL_QUARTERS : 0;
        for (int cube = 0; name != null && cube < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; cube++) {
            int[] at = {cube % SIXTEENTHS, cube / SIXTEENTHS % SIXTEENTHS, cube / (SIXTEENTHS * SIXTEENTHS)};
            for (int axis = 0; !inShape(name, cube) && axis < 3; axis++) {
                int[] others = axis == 0 ? new int[] {1, 2} : axis == 1 ? new int[] {0, 2} : new int[] {0, 1};
                int quarter = at[others[0]] / 8 | at[others[1]] / 8 << 1;
                quarters |= (at[axis] == 0 ? 1 : 0) << 2 * axis * 4 + quarter;
                quarters |= (at[axis] == SIXTEENTHS - 1 ? 1 : 0) << (2 * axis + 1) * 4 + quarter;
            }
        }
        return quarters;
    }

    /** Whether a point, in blocks from a block's least corner, lies within a box of a shape, its faces left out. */
    /** The mean of the middles of a shape's open sixteenth cubes, in blocks. */
    private static double[] meanOfOpen(byte[] shape) {
        double[] sum = new double[3];
        int count = 0;
        for (int at = 0; at < SIXTEENTHS * SIXTEENTHS * SIXTEENTHS; at++) {
            double[] middle = {(at % SIXTEENTHS + 0.5) / SIXTEENTHS, (at / SIXTEENTHS % SIXTEENTHS + 0.5) / SIXTEENTHS,
                (at / (SIXTEENTHS * SIXTEENTHS) + 0.5) / SIXTEENTHS};
            if (!within(shape, middle)) {
                Arrays.setAll(sum, axis -> sum[axis] + middle[axis]);
                count++;
            }
        }
        return new double[] {sum[0] / count, sum[1] / count, sum[2] / count};
    }

    private static boolean within(byte[] shape, double[] point) {
        for (int box = 0; box < shape.length; box += 6) {
            boolean in = true;
            for (int axis = 0; axis < 3; axis++) {
                double at = point[axis] * SIXTEENTHS;
                in &= at > shape[box + axis] && at < shape[box + axis + 3];
            }
            if (in) {
                return true;
            }
        }
        return false;
    }

    /** Whether a sixteenth cube of a block, numbered x fastest, lies within one of a shape's boxes, by its middle. */
    private boolean inShape(int name, int cube) {
        byte[] boxes = shapes.boxes(name);
        double[] middle = {cube % SIXTEENTHS + 0.5, cube / SIXTEENTHS % SIXTEENTHS + 0.5,
            cube / (SIXTEENTHS * SIXTEENTHS) + 0.5};
        for (int box = 0; box < boxes.length; box += 6) {
            boolean within = true;
            for (int axis = 0; axis < 3; axis++) {
                within &= middle[axis] > boxes[box + axis] && middle[axis] < boxes[box + axis + 3];
            }
            if (within) {
                return true;
            }
        }
        return false;
    }

    /**
     * What a block lets through of each channel as its texel holds it, a byte each: its share times how open it is,
     * times the tint seen there in a colored volume.
     */
    private static int[] channelBytes(VisibilityVolume volume, int[] block, int openness) {
        int share = Math.round(volume.shareAt(block[0], block[1], block[2]) * 255);
        int open = (share * openness + 127) / 255;
        int tint = volume.tintSeenAt(block[0], block[1], block[2]);
        int[] channels = new int[3];
        Arrays.setAll(channels, c -> volume.colored ? (open * (tint >> 16 - 8 * c & TEXEL_FULL) + 127) / 255 : open);
        return channels;
    }

    /**
     * The old blend of the eight cells round a place, red, green and blue: by the filter's weights alone, a cell
     * counting whole unless the scene has it stop or tint light.
     */
    private double[] oldBlend(VisibilityVolume volume, double[] place) {
        double[] at = cellsOf(volume, place);
        int[] least = leastOf(at);
        double[] seen = new double[3];
        double open = 0;
        for (int corner = 0; corner < 8; corner++) {
            int[] near = {least[0] + (corner & 1), least[1] + (corner >> 1 & 1), least[2] + (corner >> 2)};
            int[] block = blockAt(volume, near);
            double weight = closedAt(block) ? 0 : tent(at, near);
            int[] channels = channelBytes(volume, block, TEXEL_FULL);
            for (int channel = 0; channel < 3; channel++) {
                seen[channel] += weight * channels[channel] / 255.0;
            }
            open += weight;
        }
        return normalized(seen, open);
    }

    /** The filter's weight of a cell at a place, both in cells. */
    private static double tent(double[] at, int[] cell) {
        double weight = 1;
        for (int axis = 0; axis < 3; axis++) {
            weight *= Math.max(0, 1 - Math.abs(at[axis] - cell[axis] - 0.5));
        }
        return weight;
    }

    /** Scatters solid blocks and blocks of every shape, glass too if asked, round a light at the box's middle. */
    private void scatterShapes(Random random, boolean withGlass) {
        solid.clear();
        glass.clear();
        shaped.clear();
        scatter(random, 30, -8, Y - 6, -8, 8, Y + 6, 8);
        if (withGlass) {
            scatterGlass(random, 20, -8, Y - 6, -8, 8, Y + 6, 8);
        }
        for (int i = 0; i < 80; i++) {
            int x = -8 + random.nextInt(17);
            int y = Y - 6 + random.nextInt(13);
            int z = -8 + random.nextInt(17);
            glass.remove(key(x, y, z));
            shape(x, y, z, x, y, z, kinds[i % kinds.length]);
        }
        clear(0, Y, 0, 0, Y, 0);
        glass.remove(key(0, Y, 0));
        shaped.remove(key(0, Y, 0));
    }

    /**
     * Finds every place tried in a block reading all of the light, as the shader reads the eight cells round it, of
     * the places it reads at all: those within the light's reach of 8 and the half block a lit surface is read off.
     */
    private static void assertAllSeenWithin(VisibilityVolume volume, int x, int y, int z) {
        for (int corner = 0; corner < 27; corner++) {
            double px = x + 0.01 + corner % 3 * 0.49;
            double py = y + 0.01 + corner / 3 % 3 * 0.49;
            double pz = z + 0.01 + corner / 9 * 0.49;
            if (Math.sqrt(Math.pow(px - 0.5, 2) + Math.pow(py - Y - 0.5, 2) + Math.pow(pz - 0.5, 2)) <= 8.5) {
                assertEquals(1F, read(volume, px, py, pz), 1e-6F, "the place " + px + ", " + py + ", " + pz);
            }
        }
    }

    /** The share the shader reads at a place within reach of a volume holding no glass. */
    private static float read(VisibilityVolume volume, double px, double py, double pz) {
        return (float) shaderRead(volume, new double[] {px, py, pz}, true)[0];
    }

    /** A place along an axis, in cells from the box's least corner, held between its first and last cells' middles. */
    private static double held(double at, int size) {
        return Math.min(Math.max(at, 0.5), size - 0.5);
    }

    /** Sets that many random blocks solid in a box clear of the lights, given by its least and most block. */
    private void scatter(Random random, int count, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int i = 0; i < count; i++) {
            int x = x1 + random.nextInt(x2 - x1 + 1);
            int y = y1 + random.nextInt(y2 - y1 + 1);
            int z = z1 + random.nextInt(z2 - z1 + 1);
            fill(x, y, z, x, y, z);
        }
    }

    /** Sets that many random blocks to red glass in a box clear of the lights, given by its least and most block. */
    private void scatterGlass(Random random, int count, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int i = 0; i < count; i++) {
            int x = x1 + random.nextInt(x2 - x1 + 1);
            int y = y1 + random.nextInt(y2 - y1 + 1);
            int z = z1 + random.nextInt(z2 - z1 + 1);
            glaze(x, y, z, x, y, z, i % 2 == 0 ? RED_GLASS : BLUE_GLASS);
        }
    }

    /** Works a light's volume out with the box test and without it, and finds the same shares and clear box. */
    private void assertSameShares(DrawnLight light, String scene) {
        VisibilityVolume tested = worked(light);
        VisibilityVolume marched = new VisibilityVolume();
        marched.boxTest = false;
        assertTrue(marched.fit(light));
        marched.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(marched.advance(Long.MAX_VALUE, System::nanoTime));
        for (int z = 0; z < tested.sizeZ; z++) {
            for (int y = 0; y < tested.sizeY; y++) {
                assertSameRow(tested, marched, y, z, scene);
            }
        }
        assertEquals(Arrays.toString(marched.clearLeast), Arrays.toString(tested.clearLeast), scene);
        assertEquals(Arrays.toString(marched.clearMost), Arrays.toString(tested.clearMost), scene);
    }

    private static void assertSameRow(VisibilityVolume tested, VisibilityVolume marched, int y, int z, String scene) {
        for (int x = 0; x < tested.sizeX; x++) {
            int atX = tested.leastX + x;
            int atY = tested.leastY + y;
            int atZ = tested.leastZ + z;
            assertEquals(marched.shareAt(atX, atY, atZ), tested.shareAt(atX, atY, atZ),
                scene + ", the cell at " + atX + ", " + atY + ", " + atZ);
            assertEquals(marched.tintSeenAt(atX, atY, atZ), tested.tintSeenAt(atX, atY, atZ),
                scene + ", the tint at " + atX + ", " + atY + ", " + atZ);
        }
    }

    private OcclusionGrid grid(double x, double y, double z) {
        OcclusionGrid grid = new OcclusionGrid(shapes);
        grid.follow(x, y, z);
        grid.update(this::read, Long.MAX_VALUE / 2, System::nanoTime);
        return grid;
    }

    private VisibilityVolume worked(DrawnLight light) {
        VisibilityVolume volume = new VisibilityVolume();
        assertTrue(volume.fit(light));
        volume.begin(grid(light.x1(), light.y1(), light.z1()), light.hasFacing());
        assertTrue(volume.advance(Long.MAX_VALUE, System::nanoTime));
        return volume;
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2) {
        solid.addAll(box(x1, y1, z1, x2, y2, z2));
    }

    /** Fills the blocks between two corners with glass of a tint. */
    private void glaze(int x1, int y1, int z1, int x2, int y2, int z2, int tint) {
        box(x1, y1, z1, x2, y2, z2).forEach(block -> glass.put(block, tint));
    }

    /** Gives the blocks between two corners that shape, by its name ({@link BlockShapes}). */
    private void shape(int x1, int y1, int z1, int x2, int y2, int z2, int name) {
        box(x1, y1, z1, x2, y2, z2).forEach(block -> shaped.put(block, name));
    }

    private void clear(int x1, int y1, int z1, int x2, int y2, int z2) {
        box(x1, y1, z1, x2, y2, z2).forEach(solid::remove);
    }

    /** The keys of the blocks between two corners, the first the least. */
    private static List<Long> box(int x1, int y1, int z1, int x2, int y2, int z2) {
        int sizeY = y2 - y1 + 1;
        int sizeZ = z2 - z1 + 1;
        int blocks = Math.max(x2 - x1 + 1, 0) * Math.max(sizeY, 0) * Math.max(sizeZ, 0);
        List<Long> keys = new ArrayList<>(blocks);
        for (int at = 0; at < blocks; at++) {
            keys.add(key(x1 + at / (sizeY * sizeZ), y1 + at / sizeZ % sizeY, z1 + at % sizeZ));
        }
        return keys;
    }

    private boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        boolean tinted = false;
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            int x = sectionX * 16 + (block & 15);
            int z = sectionZ * 16 + (block >> 4 & 15);
            int y = sectionY * 16 + (block >> 8);
            if (solid.contains(key(x, y, z))) {
                bits[block >> 6] |= 1L << block;
            } else if (glass.containsKey(key(x, y, z))) {
                tints[block] = glass.get(key(x, y, z));
                tinted = true;
            } else if (shaped.containsKey(key(x, y, z))) {
                names[block] = shaped.get(key(x, y, z)).byteValue();
            }
        }
        return tinted;
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFF) | ((long) y & 0xFFFFF) << 20 | ((long) z & 0xFFFFF) << 40;
    }

    private static DrawnLight point(double x, double y, double z, float reach) {
        return new TestLight(x, y, z, x, y, z, reach, 0, 0, 0);
    }

    /** A light as a backend is handed it, with shadows. */
    private record TestLight(double x1, double y1, double z1, double x2, double y2, double z2, float reach,
        double facingX, double facingY, double facingZ) implements DrawnLight {
        @Override
        public int color() {
            return 0xFFFFFF;
        }

        @Override
        public float intensity() {
            return 1F;
        }

        @Override
        public boolean hasFacing() {
            return facingX != 0 || facingY != 0 || facingZ != 0;
        }

        @Override
        public float fade() {
            return 1F;
        }

        @Override
        public boolean shadows() {
            return true;
        }
    }
}
