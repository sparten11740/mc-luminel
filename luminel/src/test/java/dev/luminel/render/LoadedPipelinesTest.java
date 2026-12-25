//? if >=26.3 {
/*package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.lang.reflect.Proxy;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/^* A missed build affects its own passes only and a later reload can supply it. ^/
class LoadedPipelinesTest {
    @AfterEach
    void clear() {
        LoadedPipelines.install(null);
    }

    @Test
    void aFailedDrawClearsVisibilityAndDoesNotAdvanceTheLitFrameCount() {
        DepthGpu gpu = (DepthGpu) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {DepthGpu.class},
            (proxy, method, args) -> null);
        DepthLights lights = new DepthLights(gpu, null, null, false);
        HeldEndsTest.Strip strip = new HeldEndsTest.Strip(new double[6], new long[0], false);
        DepthGpu.Shading shader = DepthGpu.Shading.STAND_IN;
        DepthGpu.Drawn whole = new DepthGpu.Drawn(false, false);
        assertTrue(lights.notePass(shader, whole, 1));
        assertTrue(lights.showed(strip));
        assertFalse(lights.notePass(shader, null, 1));
        assertFalse(lights.showed(strip));
        assertEquals("none", lights.shadingSummary());
        assertEquals(1, lights.litFrames());
        assertTrue(lights.notePass(shader, whole, 1));
        assertTrue(lights.showed(strip));
        assertEquals(2, lights.litFrames());
    }

    @Test
    void translucentsFallBackToFullUntilBothHalfPipelinesLoad() {
        for (DepthGpu.VolumeRead reads : DepthGpu.VolumeRead.values()) {
            RenderPipeline whole = LightPipelines.translucents(reads);
            List<RenderPipeline> half = LightPipelines.translucentHalf(reads);
            assertTrue(LightPipelines.keepsHalf(half.getFirst()));
            assertFalse(LightPipelines.keepsHalf(whole));
            Map<RenderPipeline, Object> loaded = new IdentityHashMap<>();
            LoadedPipelines.install((LoadedPipelines.Cache) () -> loaded);
            loaded.put(half.getFirst(), new Object());
            assertTrue(LoadedPipelines.translucents(reads, true).isEmpty());
            loaded.put(whole, new Object());
            assertEquals(List.of(whole), LoadedPipelines.translucents(reads, true));
            Map<RenderPipeline, Object> next = new IdentityHashMap<>();
            half.forEach(pipeline -> next.put(pipeline, new Object()));
            LoadedPipelines.install((LoadedPipelines.Cache) () -> next);
            assertEquals(half, LoadedPipelines.translucents(reads, true));
            assertTrue(LoadedPipelines.translucents(reads, false).isEmpty());
        }
    }

    @Test
    void missingFillSkipsTheWholeGroupUntilReload() {
        DepthGpu.Shading shading = DepthGpu.Shading.STAND_IN;
        DepthGpu.VolumeRead reads = DepthGpu.VolumeRead.PLAIN;
        List<RenderPipeline> group = List.of(LightPipelines.half(shading, reads, DepthGpu.HalfStep.KEEP),
            LightPipelines.half(shading, reads, DepthGpu.HalfStep.COMPOSITE),
            LightPipelines.half(shading, reads, DepthGpu.HalfStep.FILL));
        RenderPipeline whole = LightPipelines.firstPass(shading, reads);
        Map<RenderPipeline, Object> loaded = new IdentityHashMap<>();
        loaded.put(whole, new Object());
        loaded.put(group.get(0), new Object());
        loaded.put(group.get(1), new Object());
        LoadedPipelines.install((LoadedPipelines.Cache) () -> loaded);
        for (int frame = 0; frame < 3; frame++) {
            assertFalse(LoadedPipelines.hasAll(group));
            assertTrue(LoadedPipelines.has(whole));
            assertFalse(loaded.containsKey(group.get(2)));
        }
        Map<RenderPipeline, Object> next = new IdentityHashMap<>();
        group.forEach(pipeline -> next.put(pipeline, new Object()));
        LoadedPipelines.install((LoadedPipelines.Cache) () -> next);
        assertTrue(LoadedPipelines.hasAll(group));
        assertFalse(LoadedPipelines.has(whole));
    }
}
*///?}
