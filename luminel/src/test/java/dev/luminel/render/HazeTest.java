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
    private boolean ready = true;
    private int loads;
    private final HazeGpu drawing = new HazeGpu() {
        @Override
        public void draw(Frame frame, DepthGpu.Pass pass, int beams, int spacing) {
            calls.add("draw");
            if (refuses) {
                throw new IllegalStateException("refused");
            }
        }

        @Override
        public boolean ready() {
            return ready;
        }

        @Override
        public boolean refused() {
            return false;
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
    private final Haze haze = new Haze(drawing, () -> loads, light -> false);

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
        LightBlocks blocks = new LightBlocks();
        TiledLights tiled = new TiledLights();
        int written = HazeBlockTest.written(blocks, tiled, List.of(SPOT));
        haze.lit(FRAME, null, blocks, List.of(SPOT), written, tiled.roundCamera(), SCREEN);
        haze.draw();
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
    void beamsTakeAsManyRowsOnAnyScreen() {
        int[][] settled = {{480, 2}, {810, 3}, {1080, 4}, {1440, 5}, {2160, 8}, {100, 1}};
        for (int[] row : settled) {
            assertEquals(row[1], Haze.spacingFor(row[0]), row[0] + " pixels high");
        }
    }
}
