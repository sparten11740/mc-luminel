package dev.luminel.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.engine.EngineSide;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** A spot light's mask as a value: its image, its settings held to their ranges, and the light it is given to. */
class SpotMaskTest {
    private static final double CLOSE = 1e-9;
    private static final SpotMask BAT = SpotMask.of("mymod:textures/mask/bat.png");

    @Test
    void aNewMaskFollowsTheConeStandsUprightAndLetsNoLightPassBesideIt() {
        assertEquals(Optional.of("mymod:textures/mask/bat.png"), BAT.texture());
        assertEquals(Optional.empty(), BAT.angle());
        assertEquals(0F, BAT.outside());
        assertEquals(1, BAT.upY());
        assertEquals("SpotMask[mymod:textures/mask/bat.png]", BAT.toString());
    }

    @Test
    void settingsAreHeldToTheirRangesAndOnlyNaNAndInfinityAreRefused() {
        assertEquals(Optional.of(1F), BAT.angle(-5).angle());
        assertEquals(Optional.of(80F), BAT.angle(90).angle());
        assertEquals(1F, BAT.outside(2).outside());
        assertEquals(0F, BAT.outside(-1).outside());
        assertEquals(0.6, BAT.up(3, 0, 4).upX(), CLOSE);
        assertSame(BAT, BAT.up(0, 0, 0), "a way of no length keeps it");
        assertThrows(IllegalArgumentException.class, () -> BAT.angle(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> BAT.outside(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> BAT.up(0, Double.NaN, 0));
    }

    @Test
    void aTextureIsNamedAsAQuadsIs() {
        for (String wrong : new String[] {null, "", "bat.png", "mymod:Bat.png", "mymod:../bat.png"}) {
            assertThrows(IllegalArgumentException.class, () -> SpotMask.of(wrong));
        }
    }

    @Test
    void drawingAsksForEachPixelOnceRowByRowFromTheTopLeft() {
        AtomicInteger asked = new AtomicInteger();
        SpotMask drawn = SpotMask.draw(3, 2, (x, y) -> asked.getAndIncrement() * 100 + y * 10 + x);
        assertArrayEquals(new int[] {0, 101, 202, 310, 411, 512}, EngineSide.maskImage(drawn).argb());
        assertEquals(Optional.empty(), drawn.texture());
        assertEquals("SpotMask[3x2 pixels]", drawn.toString());
    }

    @Test
    void aDrawnImagesSidesAreBounded() {
        assertEquals(4096, EngineSide.maskImage(SpotMask.draw(4096, 1, (x, y) -> x)).width());
        assertThrows(IllegalArgumentException.class, () -> SpotMask.draw(0, 1, (x, y) -> 0));
        assertThrows(IllegalArgumentException.class, () -> SpotMask.draw(1 << 16, 1 << 16, (x, y) -> 0));
        IllegalArgumentException tooWide = assertThrows(IllegalArgumentException.class,
            () -> SpotMask.draw(4097, 1, (x, y) -> 0));
        assertEquals("A mask's sides are 1 to 4096 pixels, not 4097x1", tooWide.getMessage());
    }

    @Test
    void masksAreEqualByImageAndSettings() {
        assertEquals(BAT, SpotMask.of("mymod:textures/mask/bat.png"));
        assertEquals(BAT.angle(20).hashCode(), SpotMask.of("mymod:textures/mask/bat.png").angle(20).hashCode());
        assertNotEquals(BAT, BAT.angle(30), "an angle given, though it may be the cone's");
        assertNotEquals(BAT, BAT.outside(1));
        assertNotEquals(BAT, BAT.up(1, 0, 0));
        assertNotEquals(BAT, SpotMask.of("mymod:textures/mask/owl.png"));
        SpotMask pixels = SpotMask.draw(2, 3, (x, y) -> x);
        assertEquals(pixels.hashCode(), SpotMask.draw(2, 3, (x, y) -> x).hashCode());
        assertNotEquals(pixels, SpotMask.draw(3, 2, (x, y) -> x));
        assertEquals("SpotMask[mymod:textures/mask/bat.png, angle 20.0, outside 0.5, up 1.0 0.0 0.0]",
            BAT.angle(20).outside(0.5F).up(2, 0, 0).toString());
    }

    @Test
    void aSpotLightKeepsItsMaskThroughEveryOtherStepUntilGivenNone() {
        SpotLight plain = SpotLight.at(1, 2, 3);
        SpotLight masked = plain.mask(BAT);
        assertEquals(Optional.empty(), plain.mask());
        assertEquals(Optional.of(BAT), masked.movedTo(4, 5, 6).aim(1, 0, 0).cone(5, 10).color(0xFF0000)
            .intensity(0.5F).reach(3).standsInFor(7).standInShare(0.5F).standInBox(BlockBox.of(0, 0, 0, 1, 0, 0))
            .countsAs(4).smooth(false).mask());
        assertEquals(plain, masked.mask(null));
        assertNotEquals(plain, masked);
        assertEquals(masked, plain.mask(SpotMask.of("mymod:textures/mask/bat.png")));
        assertEquals(masked.hashCode(), plain.mask(BAT).hashCode());
        assertTrue(masked.toString().endsWith(", mask SpotMask[mymod:textures/mask/bat.png]]"), masked.toString());
        assertFalse(plain.toString().contains("mask"));
        assertEquals(LightKey.at(plain), LightKey.at(masked), "the same light in another image");
    }
}
