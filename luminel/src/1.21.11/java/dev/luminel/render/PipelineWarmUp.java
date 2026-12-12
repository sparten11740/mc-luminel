//? if <26.3 {
package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.shaders.ShaderType;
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
/*import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
*///?}

/**
 * Luminel's pipelines compiled ahead as the game loads its resources ({@link ShaderWarmUp}), on OpenGL before 26.3.
 * Preparing waits for the driver, so the game's compile, on NeoForge as the shaders load, finds them in its cache.
 * From 26.3 the game compiles through SPIR-V, out of reach.
 */
public final class PipelineWarmUp implements PreparableReloadListener {
    /** The name it goes by among the game's reload listeners. */
    public static final Identifier ID = Identifier.fromNamespaceAndPath(Luminel.MOD_ID, "pipeline_warm_up");

    @Override
    public CompletableFuture<Void> reload(SharedState state, Executor background, PreparationBarrier barrier,
        Executor renderThread) {
        ResourceManager resources = state.resourceManager();
        return ShaderWarmUp.prepare(PipelineWarmUp::openGl, () -> programs(resources), false, background, renderThread)
            .thenComposeAsync(warmUp -> ShaderWarmUp.whenDone(warmUp, Minecraft.getInstance()), renderThread)
            .thenCompose(barrier::wait)
            .thenAccept(PipelineWarmUp::log);
    }

    private static boolean openGl() {
        //? if <26.2 {
        return true;
        //?} else
        /*return DepthLightRenderer.OPEN_GL.equals(RenderSystem.getDevice().getDeviceInfo().backendName());*/
    }

    private static void log(ShaderWarmUp warmUp) {
        if (warmUp != null) {
            warmUp.logLoaded(-1);
        }
    }

    /** Each pipeline's program as the game will compile it, read on a background thread. */
    private static List<ShaderWarmUp.Program> programs(ResourceManager resources) {
        List<ShaderWarmUp.Program> programs = new ArrayList<>();
        Sources sources = new Sources(file -> read(resources, file));
        for (RenderPipeline pipeline : LightPipelines.all()) {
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
