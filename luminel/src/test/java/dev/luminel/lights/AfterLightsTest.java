package dev.luminel.lights;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.luminel.api.LitFrame;
import dev.luminel.api.LuminelApi;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The moment after the lights, as mods are told of it: each is called with the frame, in the order handed over; one
 * that throws, or calls a method the Luminel installed lacks, is not called again and stops no other; the frame keeps
 * a copy of its view; nothing to hand over is refused.
 */
class AfterLightsTest {
    private LightRegistry registry;
    private final List<String> called = new ArrayList<>();

    @BeforeEach
    void freshRegistry() {
        registry = TestEngine.freshRegistry();
    }

    @Test
    void eachIsCalledWithTheFrameInTheOrderHandedOver() {
        assertFalse(registry.announces());
        List<LitFrame> seen = new ArrayList<>();
        LuminelApi.afterLights(frame -> called.add("first"));
        LuminelApi.afterLights(seen::add);
        assertTrue(registry.announces());
        LitFrame frame = new LitFrame(new Matrix4f(), 1, 2, 3, 0.5F);
        registry.announce(frame);
        assertEquals(List.of("first"), called);
        assertSame(frame, seen.get(0));
    }

    @Test
    void oneThatThrowsIsNotCalledAgainAndStopsNoOther() {
        LuminelApi.afterLights(frame -> {
            called.add("throws");
            throw new IllegalStateException("a mod's mistake");
        });
        LuminelApi.afterLights(frame -> called.add("draws"));
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        registry.announce(frame);
        assertEquals(List.of("throws", "draws", "draws"), called);
    }

    @Test
    void oneCallingWhatThisLuminelLacksIsNotCalledAgainAndStopsNoOther() {
        LuminelApi.afterLights(frame -> {
            called.add("links");
            throw new NoSuchMethodError("a method of a later API");
        });
        LuminelApi.afterLights(frame -> called.add("draws"));
        LitFrame frame = new LitFrame(new Matrix4f(), 0, 0, 0, 0F);
        registry.announce(frame);
        registry.announce(frame);
        assertEquals(List.of("links", "draws", "draws"), called);
    }

    @Test
    void aFrameKeepsACopyOfItsViewAndWhereItsCameraIs() {
        Matrix4f view = new Matrix4f().rotateY(1F);
        LitFrame frame = new LitFrame(view, 1.5, 64, -3.25, 0.25F);
        view.identity();
        assertEquals(new Matrix4f().rotateY(1F), frame.view());
        assertEquals(1.5, frame.cameraX());
        assertEquals(64, frame.cameraY());
        assertEquals(-3.25, frame.cameraZ());
        assertEquals(0.25F, frame.partialTick());
    }

    @Test
    void nothingToCallIsRefused() {
        assertThrows(NullPointerException.class, () -> LuminelApi.afterLights(null));
    }
}
