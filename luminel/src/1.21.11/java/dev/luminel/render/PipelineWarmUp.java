//? if <26.3 {
package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.ShaderType;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.Luminel;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FileUtil;
import org.apache.commons.io.IOUtils;
//? if >=26.2 {
/*import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
*///?}

/**
 * Luminel's pipelines compiled ahead as the game loads its resources ({@link ShaderWarmUp}), those for masks once all
 * mods have set up, on OpenGL before 26.3.
 * Preparing waits for the driver, so the game's compile, as the shaders load, finds them in its cache.
 * From 26.3 the game compiles through SPIR-V, out of reach.
 */
public final class PipelineWarmUp implements PreparableReloadListener {
    /** The name it goes by among the game's reload listeners. */
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline_warm_up");

    @Override
    public CompletableFuture<Void> reload(SharedState state, Executor background, PreparationBarrier barrier,
        Executor renderThread) {
        ResourceManager resources = state.resourceManager();
        CompletableFuture<ShaderWarmUp> done = ShaderWarmUp.prepare(LatePipelines::openGl,
            () -> programs(resources, LightPipelines.all()), false, background, renderThread)
            .thenComposeAsync(warmUp -> ShaderWarmUp.whenDone(warmUp, Minecraft.getInstance()), renderThread)
            .thenCompose(barrier::wait);
        // Only past the barrier have all mods set up, on a worker beside this, so that each mask made there is known.
        CompletableFuture<List<RenderPipeline>> late = done.thenApply(
            warmUp -> MaskedPrograms.atStart(LightPipelines::masked));
        return late.thenCompose(pipelines -> ShaderWarmUp.prepare(
            () -> !pipelines.isEmpty() && LatePipelines.onDriversThreads(), () -> programs(resources, pipelines), false,
            background, renderThread))
            .thenComposeAsync(warmUp -> ShaderWarmUp.whenDone(warmUp, Minecraft.getInstance()), renderThread)
            .thenRunAsync(() -> loaded(done.join(), late.join()), renderThread);
    }

    /** The game has loaded its shaders, after those listening before: builds those pipelines too. */
    private static void loaded(ShaderWarmUp warmUp, List<RenderPipeline> late) {
        LatePipelines.PROGRAMS.forget(late,
            pipeline -> RenderSystem.getDevice().precompilePipeline(pipeline).isValid());
        if (warmUp != null) {
            warmUp.logLoaded(-1);
        }
    }

    /** Each pipeline's program as the game will compile it, read on a background thread. */
    static List<ShaderWarmUp.Program> programs(ResourceManager resources, List<RenderPipeline> pipelines) {
        List<ShaderWarmUp.Program> programs = new ArrayList<>();
        Sources sources = new Sources(file -> read(resources, file));
        for (RenderPipeline pipeline : pipelines) {
            ShaderDefines defines = pipeline.getShaderDefines();
            programs.add(new ShaderWarmUp.Program(
                sources.text(pipeline.getVertexShader(), ShaderType.VERTEX, defines),
                sources.text(pipeline.getFragmentShader(), ShaderType.FRAGMENT, defines), attributes(pipeline)));
        }
        // Depth state can differ (split, fill) while both stages and all attribute bindings are identical.
        return programs.stream().distinct().toList();
    }

    /** The vertex attributes by location as the game binds them as it links a pipeline's program. */
    private static List<String> attributes(RenderPipeline pipeline) {
        //? if <26.2 {
        return pipeline.getVertexFormat().getElementAttributeNames();
        //?} else {
        /*List<String> attributes = new ArrayList<>();
        String previous = null;
        for (VertexFormat format : pipeline.getVertexFormatBindings()) {
            if (format == null) {
                continue;
            }
            for (VertexFormatElement element : format.getElements()) {
                attributes.add(element.name().equals(previous) ? null : element.name());
                previous = element.name();
            }
        }
        return attributes;
        *///?}
    }

    /** Imports expanded once per stage file in this reload, before injecting each pipeline's own defines. */
    static final class Sources {
        private final Function<Identifier, String> read;
        private final Map<Identifier, String> expanded = new HashMap<>();

        Sources(Function<Identifier, String> read) {
            this.read = read;
        }

        String text(Identifier id, ShaderType type, ShaderDefines defines) {
            Identifier file = type.idConverter().idToFile(id);
            return GlslPreprocessor.injectDefines(expanded.computeIfAbsent(file, this::expand), defines);
        }

        private String expand(Identifier file) {
            Identifier folder = file.withPath(FileUtil::getFullResourcePath);
            GlslPreprocessor preprocessor = new GlslPreprocessor() {
                private final Set<Identifier> imported = new HashSet<>();

                @Override
                public String applyImport(boolean relative, String path) {
                    Identifier location = relative ? folder.withPath(at -> FileUtil.normalizeResourcePath(at + path))
                        : Identifier.parse(path).withPrefix("shaders/include/");
                    return imported.add(location) ? read.apply(location) : null;
                }
            };
            return String.join("", preprocessor.process(read.apply(file)));
        }
    }

    private static String read(ResourceManager resources, Identifier file) {
        try (Reader reader = resources.openAsReader(file)) {
            return IOUtils.toString(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
//?}
