package dev.luminel.render;

import dev.luminel.render.ShaderContract.Block;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;

/**
 * Shaders few worlds need, asked for once a light needs them ({@link LatePrograms}): none is among
 * {@link LightShaders#programs}. Used on the render thread.
 */
final class LateShaders {
    static final LatePrograms<Late> PROGRAMS = new LatePrograms<>(new ByTheLoader());
    /** Each as loaded and checked since the game last loaded its shaders. */
    private static final Map<Late, ShaderInstance> LOADED = new HashMap<>();

    private LateShaders() {
    }

    /** A shader by its name in {@code shaders/core}, placing its vertices itself, and the blocks it reads. */
    record Late(ResourceLocation name, Set<Block> blocks) {
        /** As the log names it. */
        @Override
        public String toString() {
            return name.toString();
        }
    }

    /** A shader {@link #PROGRAMS} has compiled, or null. */
    static ShaderInstance shader(Late late) {
        return LOADED.get(late);
    }

    /** The game has loaded its shaders again: loads those with them. */
    static void loaded(ResourceManager resources, List<Late> shaders) {
        LOADED.clear();
        ResourceProvider with = new MaskedSources(resources);
        PROGRAMS.forget(shaders, late -> load(with, late));
    }

    static ShaderWarmUp.Program program(ResourceManager resources, Late late) {
        return LightShaderLoader.program(new MaskedSources(resources), late.name(), LightShaders.FORMAT);
    }

    private static boolean load(ResourceProvider resources, Late late) {
        ShaderInstance shader = LightShaderLoader.current().make(resources, late.name(), LightShaders.FORMAT);
        boolean fits = LightShaders.checked(shader, late.blocks());
        if (fits) {
            LOADED.put(late, shader);
        }
        return fits;
    }

    /** Loads as the loader does, by the driver's own threads first where it has them. */
    private static final class ByTheLoader implements LatePrograms.Compiler<Late> {
        @Override
        public boolean aside() {
            return ShaderWarmUp.onDriversThreads();
        }

        @Override
        public CompletableFuture<BooleanSupplier> compile(Late late, Executor frames) {
            ResourceManager resources = Minecraft.getInstance().getResourceManager();
            BooleanSupplier build = () -> load(new MaskedSources(resources), late);
            return !aside() ? CompletableFuture.completedFuture(build)
                : ShaderWarmUp.ahead(() -> program(resources, late), true, Util.backgroundExecutor(), frames)
                    .thenApply(done -> build);
        }
    }
}
