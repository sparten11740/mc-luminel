package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.BlockBox;
import dev.luminel.api.HandleLightGroup;
import dev.luminel.api.LightHandle;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A light's stand-in box: every block of it stood in for beside the light's own while the light stands in, a box
 * neither holding nor touching the light passed over, a light moving within its box not counted as moved but a changed
 * box so, lights sharing a box holding it together, the span the box widens, and the box's reach in ranking; a box
 * past the limits passed over.
 */
class StandInBoxTest {
    /** A sign four blocks wide and two high. */
    private static final BlockBox SIGN = BlockBox.of(3, 3, 3, 0, 2, 3);
    private static final PointLight LAMP = PointLight.at(1.5, 2.5, 3.5).standsIn(true).standInBox(SIGN);

    private final LightRegistry registry = TestEngine.freshRegistry();
    private final HandleLightGroup group = LuminelApi.owner("boxes").newHandleGroup();

    private Set<Long> blocks() {
        return Set.copyOf(registry.standInBlocks());
    }

    private static Set<Long> signBlocks() {
        Set<Long> blocks = new HashSet<>();
        for (int x = 0; x <= 3; x++) {
            blocks.add(BlockCells.of(x, 2, 3));
            blocks.add(BlockCells.of(x, 3, 3));
        }
        return blocks;
    }

    @Test
    void aLightStandsInForEveryBlockOfItsBoxBesideItsOwn() {
        LightHandle lamp = group.add(LAMP);
        assertEquals(signBlocks(), blocks());
        assertEquals(Set.of(SIGN), Set.copyOf(registry.standInBoxes()));
        assertEquals(SIGN, TestEngine.frame(registry, 8, 0F).get(0).standInBox());
        lamp.set(LAMP.movedTo(4.5, 2.5, 3.5));
        Set<Long> touching = new HashSet<>(signBlocks());
        touching.add(BlockCells.of(4, 2, 3));
        assertEquals(touching, blocks(), "a light beside the box, its own block too");
        lamp.set(LAMP.standsIn(false));
        assertTrue(blocks().isEmpty(), "only while it stands in");
        assertTrue(registry.standInBoxes().isEmpty());
    }

    @Test
    void aLightRanksByItsReachOutFromTheBoxItStandsInFor() {
        group.add(LAMP.standInBox(null).movedTo(-1.5, 2.5, 3.5));
        group.add(LAMP);
        assertEquals(1.5, TestEngine.frame(registry, 1, 0F).get(0).x1(), "as far away, the boxed light lights more");
    }

    @Test
    void aBoxPastTheLimitsIsPassedOverAndALightOfNoReachStandsInForNothing() {
        LightHandle lamp = group.add(LAMP.standInBox(BlockBox.of(0, 2, 3, BlockBox.MAX_SIDE, 2, 3)));
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "too long, its own block alone");
        lamp.set(LAMP.standInBox(BlockBox.of(0, 0, 0, 15, 15, 1)));
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "too many blocks");
        lamp.set(LAMP.standInBox(BlockBox.of(Integer.MIN_VALUE, 2, 3, Integer.MAX_VALUE, 2, 3)));
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "no overflow");
        assertTrue(registry.standInBoxes().isEmpty());
        assertNull(TestEngine.frame(registry, 8, 0F).get(0).standInBox());
        lamp.set(LAMP.reach(0));
        assertTrue(blocks().isEmpty(), "lighting nothing, it stands in for nothing");
        assertTrue(registry.standInBoxes().isEmpty());
    }

    @Test
    void aBoxCrossingThePackedRangeLeavesTheLightsOwnBlockAlone() {
        PointLight high = LAMP.movedTo(1.5, 2047.5, 3.5);
        LightHandle lamp = group.add(high.standInBox(BlockBox.of(1, 2046, 3, 1, 2047, 3)));
        assertEquals(Set.of(BlockCells.of(1, 2046, 3), BlockCells.of(1, 2047, 3)), blocks());
        lamp.set(high.standInBox(BlockBox.of(1, 2047, 3, 1, 2048, 3)));
        assertEquals(Set.of(BlockCells.of(1, 2047, 3)), blocks(), "y 2048 must not wrap to y -2048");
        assertTrue(registry.standInBoxes().isEmpty());
    }

    @Test
    void aBoxNeitherHoldingNorTouchingTheLightIsPassedOver() {
        LightHandle lamp = group.add(LAMP.movedTo(5.5, 2.5, 3.5));
        assertEquals(Set.of(BlockCells.of(5, 2, 3)), blocks());
        assertTrue(registry.standInBoxes().isEmpty());
        assertNull(TestEngine.frame(registry, 8, 0F).get(0).standInBox());
        lamp.set(LAMP.standInBox(null));
        assertEquals(Set.of(BlockCells.of(1, 2, 3)), blocks(), "no box, its own block alone");
    }

    @Test
    void aLightMovingWithinItsBoxIsNotRestlessButAChangedBoxIs() {
        LightHandle lamp = group.add(LAMP);
        lamp.set(LAMP.movedTo(2.5, 3.5, 3.5));
        registry.tick(true);
        lamp.set(LAMP.movedTo(0.5, 2.5, 3.5));
        assertEquals(signBlocks(), blocks(), "moved twice within a second, inside the same box");
        lamp.set(LAMP.standInBox(BlockBox.of(1, 2, 3, 1, 4, 3)));
        registry.tick(true);
        lamp.set(LAMP.standInBox(BlockBox.of(1, 2, 3, 2, 2, 3)));
        assertTrue(blocks().isEmpty(), "its box changed twice within a second");
        assertTrue(registry.standInBoxes().isEmpty(), "nor its box");
        for (int tick = 0; tick < StandInPlaces.SETTLE_TICKS; tick++) {
            registry.tick(true);
        }
        assertEquals(Set.of(BlockCells.of(1, 2, 3), BlockCells.of(2, 2, 3)), blocks(), "rested");
        assertEquals(Set.of(BlockBox.of(1, 2, 3, 2, 2, 3)), Set.copyOf(registry.standInBoxes()));
    }

    @Test
    void lightsSharingABoxHoldItTogether() {
        LightHandle left = group.add(LAMP.movedTo(0.5, 2.5, 3.5));
        int version = registry.standInVersion();
        LightHandle right = group.add(LAMP.movedTo(3.5, 3.5, 3.5));
        assertEquals(version, registry.standInVersion(), "the same blocks and box");
        left.remove();
        assertEquals(Set.of(SIGN), Set.copyOf(registry.standInBoxes()));
        assertEquals(signBlocks(), blocks());
        right.remove();
        assertTrue(registry.standInBoxes().isEmpty());
        assertTrue(blocks().isEmpty());
    }

    @Test
    void theSpanHoldsTheStretchAndTheBox() {
        group.add(LAMP);
        DrawnLight drawn = TestEngine.frame(registry, 8, 0F).get(0);
        double[] spanned = new double[6];
        drawn.spanned(new double[] {1.5, 2.5, 3.5, 1.5, 6.5, 3.5}, spanned);
        assertArrayEquals(new double[] {0, 2, 3, 4, 6.5, 4}, spanned, "the box's blocks whole, the stretch above");
    }

    @Test
    void aLightWithoutABoxSpansItsStretchAlone() {
        group.add(PointLight.at(1.5, 2.5, 3.5).standsIn(true));
        double[] spanned = new double[6];
        TestEngine.frame(registry, 8, 0F).get(0).spanned(new double[] {1.5, 2.5, 3.5, 0.5, 2.5, 3.5}, spanned);
        assertArrayEquals(new double[] {0.5, 2.5, 3.5, 1.5, 2.5, 3.5}, spanned);
        assertEquals(List.of(), List.copyOf(registry.standInBoxes()));
    }
}
