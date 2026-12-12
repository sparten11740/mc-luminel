package dev.luminel.render;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.apache.commons.io.IOUtils;

/**
 * Loads Luminel's shaders on 1.21.1 as the game loads its resources, outside the game's core shaders, which Veil
 * compiles again for each set of its buffers. Their programs compile ahead ({@link ShaderWarmUp}) while the other
 * resources load, so loading them finds them in the driver's cache.
 */
public final class LightShaderLoader implements PreparableReloadListener {
    /** The core shaders' folder. */
    private static final String CORE = "shaders/core/";

    private final Factory factory;
    /** The shaders last loaded, closed as the next load. */
    private final List<ShaderInstance> loaded = new ArrayList<>();

    /** Makes the shaders by the factory, which makes them as the loader makes mods' core shaders. */
    public LightShaderLoader(Factory factory) {
        this.factory = factory;
    }

    /** Makes a shader as the loader makes the game's, by the name of its file in {@code shaders/core}. */
    @FunctionalInterface
    public interface Factory {
        /** The shader, compiled and linked. */
        ShaderInstance make(ResourceProvider resources, ResourceLocation name, VertexFormat format) throws IOException;
    }

    @Override
    public CompletableFuture<Void> reload(PreparationBarrier barrier, ResourceManager resources,
        ProfilerFiller preparing, ProfilerFiller applying, Executor background, Executor renderThread) {
        CompletableFuture<List<LightShaders.Program>> selected = CompletableFuture.supplyAsync(
            () -> LightShaders.programs(StockShaders.match(resources::open)), background);
        return selected.thenCompose(list -> ShaderWarmUp.prepare(() -> true, () -> programs(resources, list), true,
            background, renderThread))
            .thenCompose(barrier::wait)
            .thenCompose(warmUp -> ShaderWarmUp.whenDone(warmUp, Minecraft.getInstance()))
            .thenAcceptBothAsync(selected, (warmUp, list) -> load(resources, warmUp, list), renderThread);
    }

    /** Closes the shaders last loaded and loads them anew, once the driver has their programs. */
    private void load(ResourceManager resources, ShaderWarmUp warmUp, List<LightShaders.Program> selected) {
        long started = System.nanoTime();
        loaded.forEach(ShaderInstance::close);
        loaded.clear();
        LightShaders.forget();
        for (LightShaders.Program program : selected) {
            if (!program.core()) {
                ShaderInstance shader = make(resources, program);
                loaded.add(shader);
                program.loaded().accept(shader);
            }
        }
        if (warmUp != null) {
            warmUp.logLoaded(System.nanoTime() - started);
        }
    }

    private ShaderInstance make(ResourceManager resources, LightShaders.Program program) {
        try {
            return factory.make(resources, program.name(), program.format());
        } catch (IOException e) {
            throw new UncheckedIOException("Luminel's shader " + program.name() + " could not be loaded", e);
        }
    }

    /** Each shader's program as the game will compile it, read on a background thread. */
    private static List<ShaderWarmUp.Program> programs(ResourceManager resources,
        List<LightShaders.Program> selected) {
        List<ShaderWarmUp.Program> programs = new ArrayList<>();
        for (LightShaders.Program program : selected) {
            ResourceLocation name = program.name();
            JsonObject json = GsonHelper.parse(read(resources, name.withPath(CORE + name.getPath() + ".json")));
            programs.add(new ShaderWarmUp.Program(text(resources, GsonHelper.getAsString(json, "vertex"), ".vsh"),
                text(resources, GsonHelper.getAsString(json, "fragment"), ".fsh"),
                program.format().getElementAttributeNames()));
        }
        return programs;
    }

    /** A shader's text as the game hands it to the driver: its imports pasted in as NeoForge and Fabric find them. */
    private static String text(ResourceManager resources, String name, String extension) {
        ResourceLocation shader = ResourceLocation.parse(name);
        String path = CORE + shader.getPath() + extension;
        String folder = FileUtil.getFullResourcePath(path);
        GlslPreprocessor preprocessor = new GlslPreprocessor() {
            private final Set<ResourceLocation> imported = new HashSet<>();

            @Override
            public String applyImport(boolean relative, String imports) {
                ResourceLocation named = ResourceLocation.parse(imports);
                ResourceLocation file = named.withPath(FileUtil.normalizeResourcePath(
                    (relative ? folder : "shaders/include/") + named.getPath()));
                return imported.add(file) ? read(resources, file) : null;
            }
        };
        return String.join("", preprocessor.process(read(resources, shader.withPath(path))));
    }

    private static String read(ResourceManager resources, ResourceLocation file) {
        try (Reader reader = resources.openAsReader(file)) {
            return IOUtils.toString(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
