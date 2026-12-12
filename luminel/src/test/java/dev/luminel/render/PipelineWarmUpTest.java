package dev.luminel.render;
//? if >=1.21.11 && <26.3 {

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.shaders.ShaderType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** Work done only for drivers compiling ahead, with the sources of this reload. */
class PipelineWarmUpTest {
    private final List<Identifier> reads = new ArrayList<>();

    private String read(Identifier file) {
        reads.add(file);
        return file.getPath().endsWith(".glsl") ? "int imported;" : "#version 330\n#moj_import <luminel:a.glsl>\n";
    }

    @Test
    void anotherBackendReadsNoSourcesAndNeedsNoOpenGlContext() {
        List<String> calls = new ArrayList<>();
        BooleanSupplier openGl = () -> {
            calls.add("backend");
            return false;
        };
        CompletableFuture<ShaderWarmUp> prepared = ShaderWarmUp.prepare(openGl, List::of, false,
            task -> calls.add("sources"), Runnable::run);
        // A premature GL probe would fail on this thread and be swallowed by the optional warm-up.
        assertEquals(List.of("backend"), calls);
        assertTrue(prepared.isDone());
        assertNull(prepared.join());
    }

    @Test
    void onlyTheExpansionIsSharedAndOnlyWithinOneReload() {
        Identifier shader = Identifier.parse("luminel:core/example");
        PipelineWarmUp.Sources sources = new PipelineWarmUp.Sources(this::read);
        String sky = sources.text(shader, ShaderType.FRAGMENT, new ShaderDefines(Map.of(), Set.of("SKY_YIELD")));
        String plain = sources.text(shader, ShaderType.FRAGMENT, ShaderDefines.EMPTY);
        assertTrue(sky.contains("#define SKY_YIELD") && sky.contains("int imported;"));
        assertTrue(plain.contains("int imported;"));
        assertFalse(plain.contains("SKY_YIELD"));
        assertEquals(2, reads.size());
        sources.text(shader, ShaderType.VERTEX, ShaderDefines.EMPTY);
        assertEquals(4, reads.size());
        PipelineWarmUp.Sources reloaded = new PipelineWarmUp.Sources(file -> "#version 330\nint changed;");
        assertTrue(reloaded.text(shader, ShaderType.FRAGMENT, ShaderDefines.EMPTY).contains("int changed;"));
    }
}
//?}
