package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.backend.Frame;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/**
 * A frame with no beam to draw, without haze or under a shader pack, reaches neither its lights nor the GPU; and a
 * device that refuses to draw one is asked again only once the game has loaded its resources again.
 */
class HazeTest {
    private static final Frame FRAME = new Frame(new Matrix4f(), Vec3.ZERO, null, null);
    private static final HazeBlock.Screen SCREEN = new HazeBlock.Screen(1920, 1080, false);
    private static final TestSpot SPOT = spot(0.3F);

    private final List<String> calls = new ArrayList<>();
    private boolean refuses;
    private boolean emptied;
    private boolean ready = true;
    private boolean richReady = true;
    /** The beams last drawn. */
    private HazeBlock.Beams last;
    private int loads;
    private final HazeGpu drawing = new HazeGpu() {
        @Override
        public void draw(Frame frame, DepthGpu.Pass pass, HazeBlock.Beams beams, int spacing) {
            calls.add("draw");
            last = beams;
            if (refuses) {
                throw new IllegalStateException("refused");
            }
        }

        @Override
        public boolean ready(boolean rich) {
            return ready && (richReady || !rich);
        }

        @Override
        public boolean refused() {
            return false;
        }

        @Override
        public boolean emptyAlpha(Frame frame) {
            calls.add("empty");
            emptied = true;
            return true;
        }

        @Override
        public void fillAlpha() {
            if (emptied) {
                calls.add("fill");
            }
            emptied = false;
        }

        @Override
        public PassClock clock() {
            return (PassClock) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {PassClock.class},
                (proxy, method, args) -> null);
        }

        @Override
        public void release() {
            calls.add("release");
        }
    };
    private final Haze haze = new Haze(drawing, () -> loads, light -> false, light -> false);

    private static TestSpot spot(float strength) {
        return new TestSpot(0, 0, -5, 1, 0, 0, 8, 0.2F, 0.4F, strength);
    }

    /** Without what wrote the lights, so that reading any would fail. */
    private static void unread(Haze haze, Frame frame, float strength) {
        haze.lit(frame, null, null, List.of(spot(strength)), 1, 0, SCREEN);
        assertNull(haze.waiting());
        haze.draw();
    }

    private void beam() {
        beam(haze);
    }

    private static void beam(Haze haze) {
        lay(haze);
        haze.draw();
    }

    private static void lay(Haze haze) {
        LightBlocks blocks = new LightBlocks();
        TiledLights tiled = new TiledLights();
        int written = HazeBlockTest.written(blocks, tiled, List.of(SPOT));
        haze.lit(FRAME, null, blocks, List.of(SPOT), written, tiled.roundCamera(), SCREEN);
    }

    @Test
    void aFrameWithoutHazeDrawsAndFreesNothing() {
        unread(haze, FRAME, 0F);
        unread(haze, FRAME.drawnWith(true, true), 0.3F);
        assertEquals(List.of(), calls);
        assertEquals(0, haze.beamsDrawn());
    }

    @Test
    void aDeviceThatRefusesIsAskedAgainOnceTheGameHasLoaded() {
        beam();
        assertEquals(1, haze.beamsDrawn());
        assertEquals("480x270", haze.targetKept());
        refuses = true;
        beam();
        beam();
        assertEquals(List.of("draw", "draw", "release"), calls);
        assertFalse(haze.draws());
        assertNull(haze.targetKept());
        assertEquals(0, haze.beamsDrawn());
        refuses = false;
        loads++;
        assertTrue(haze.draws());
        beam();
        assertEquals(1, haze.beamsDrawn());
    }

    @Test
    void noBeamIsDrawnUntilItsShadersAreThere() {
        ready = false;
        beam();
        assertEquals(List.of(), calls);
        assertTrue(haze.draws(), "nor given up");
        ready = true;
        beam();
        assertEquals(List.of("draw"), calls);
    }

    @Test
    void thePlainShaderDrawsEveryBeamUntilTheRicherOneIsThere() {
        richReady = false;
        beam();
        assertEquals(new HazeBlock.Beams(1, 0), last, "a plain beam waits for no other shader");
        Haze glass = new Haze(drawing, () -> 0, light -> true, light -> false);
        beam(glass);
        assertEquals(new HazeBlock.Beams(1, 0), last, "one past glass is drawn all the same");
        richReady = true;
        beam(glass);
        assertEquals(new HazeBlock.Beams(0, 1), last);
    }

    /** Once the level is drawn, whether the beams were drawn, refused or let go since. */
    @Test
    void thePicturesAlphaIsFilledAgainWhateverBecameOfTheBeams() {
        lay(haze);
        assertTrue(haze.emptyAlpha());
        haze.draw();
        assertEquals(List.of("empty", "draw", "fill"), calls);
        calls.clear();
        lay(haze);
        haze.emptyAlpha();
        haze.forget();
        haze.draw();
        assertEquals("fill", calls.get(calls.size() - 1));
        refuses = true;
        lay(haze);
        haze.emptyAlpha();
        haze.draw();
        assertEquals(List.of("empty", "draw", "release", "fill"), calls.subList(calls.size() - 4, calls.size()));
    }

    @Test
    void beamsTakeAsManyRowsOnAnyScreen() {
        int[][] settled = {{480, 2}, {810, 3}, {1080, 4}, {1440, 5}, {2160, 8}, {100, 1}};
        for (int[] row : settled) {
            assertEquals(row[1], Haze.spacingFor(row[0]), row[0] + " pixels high");
        }
    }
}
