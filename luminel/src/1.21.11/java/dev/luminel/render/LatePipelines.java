package dev.luminel.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
//? if >=26.3 {
/*import dev.luminel.Luminel;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
*///?} else
import net.minecraft.server.packs.resources.ResourceManager;
//? if >=26.3 && <26.4 {
/*import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderSource;
*///?}

/**
 * Pipelines few worlds need, asked for once a light needs them ({@link LatePrograms}): none is among
 * {@link LightPipelines#all}, so the game does not load them with its shaders. Used on the render thread.
 */
public final class LatePipelines {
    static final LatePrograms<RenderPipeline> PROGRAMS = new LatePrograms<>(new ByTheGame());
    //? if >=26.3 {
    /*/^* The text the game worked out for OpenGL of each pipeline compiling, by its name; empty until it has. ^/
    private static final Map<String, ShaderWarmUp.Program> TEXTS = new ConcurrentHashMap<>();
    private static final ShaderWarmUp.Program NO_TEXT = new ShaderWarmUp.Program("", "", List.of(), ShaderStage.SKY);
    /^* Luminel's pipelines the game is loading with its shaders, each done once its worker has translated it. ^/
    private static final List<CompletableFuture<?>> TRANSLATED = new ArrayList<>();
    /^* The driver's own compile of all their texts; null while none are awaited. ^/
    private static CompletableFuture<ShaderWarmUp> ahead;
    /^* Whether a pipeline is compiling in play, whose text goes to the driver's threads by the frames' steps. ^/
    private static boolean inPlay;
    /^* Done once no worker reads the game's shader sources for a pipeline compiling in play. ^/
    private static CompletableFuture<?> reading = CompletableFuture.completedFuture(null);
    *///?}

    private LatePipelines() {
    }

    //? if >=26.3 && <26.4 {
    /*/^* The pipelines the game last took to compile with its own. ^/
    static List<RenderPipeline> taken = List.of();

    /^* Those pipelines and the ones to compile with the game's by now. ^/
    public static List<RenderPipeline> withThoseAtStart(List<RenderPipeline> pipelines) {
        taken = MaskedPrograms.atStart(LightPipelines::masked);
        List<RenderPipeline> with = new ArrayList<>(pipelines);
        with.addAll(taken);
        awaitTexts(with);
        return with;
    }

    *///?}
    //? if <26.3 {
    /** Those to compile with the game's shaders beside the others, for the mods' masks and the game's settings. */
    static List<RenderPipeline> atStart() {
        List<RenderPipeline> late = new ArrayList<>(MaskedPrograms.atStart(LightPipelines::masked));
        //? if <26.1
        late.addAll(forSettings());
        return late;
    }

    //?}
    //? if <26.1 {
    private static List<RenderPipeline> forSettings() {
        return Minecraft.useShaderTransparency() ? LightPipelines.items() : List.of();
    }

    /** How many the game's settings ask for that are still to compile, as after a change of them. */
    public static int missing() {
        return PROGRAMS.missing(forSettings()).size();
    }

    /** Builds one of those now, holding the render thread as long as the driver takes. */
    public static void build() {
        PROGRAMS.build(PROGRAMS.missing(forSettings()).get(0), LatePipelines::builds);
        Preparing.compiled(ShaderStage.ITEMS);
    }

    //?}
    //? if <26.3 {
    static boolean builds(RenderPipeline pipeline) {
        return RenderSystem.getDevice().precompilePipeline(pipeline).isValid();
    }

    //?}
    /** Whether the game draws by OpenGL, which from 26.2 may be Vulkan instead. */
    static boolean openGl() {
        //? if <26.2 {
        return true;
        //?} else
        /*return DepthLightRenderer.OPEN_GL.equals(RenderSystem.getDevice().getDeviceInfo().backendName());*/
    }

    /** Whether the driver compiles on threads of its own ({@link ShaderWarmUp#onDriversThreads}). */
    static boolean onDriversThreads() {
        return openGl() && ShaderWarmUp.onDriversThreads();
    }
    //? if <26.3 {

    /** Compiles as the game does with a pipeline it meets, by the driver's own threads first where it has them. */
    private static final class ByTheGame implements LatePrograms.Compiler<RenderPipeline> {
        @Override
        public boolean aside() {
            return onDriversThreads();
        }

        @Override
        public CompletableFuture<BooleanSupplier> compile(RenderPipeline pipeline, Executor frames) {
            BooleanSupplier build = () -> builds(pipeline);
            if (!onDriversThreads()) {
                return CompletableFuture.completedFuture(build);
            }
            ResourceManager resources = Minecraft.getInstance().getResourceManager();
            return ShaderWarmUp.ahead(() -> PipelineWarmUp.programs(resources, List.of(pipeline)).get(0), false,
                Util.backgroundExecutor(), frames).thenApply(done -> build);
        }
    }
    //?} else {

    /*/^* Takes the text of a pipeline's stages, the vertex's first, as the game hands it to OpenGL; on any thread. ^/
    public static void translated(String pipeline, List<String> stages) {
        TEXTS.computeIfPresent(pipeline, (name, none) -> new ShaderWarmUp.Program(stages.get(0), stages.get(1),
            List.of(), ShaderStage.of(name)));
    }

    /^* The game loads its shaders: takes the text of each of Luminel's pipelines, where the driver has threads. ^/
    static void awaitTexts(List<RenderPipeline> pipelines) {
        TRANSLATED.clear();
        ahead = null;
        if (!onDriversThreads()) {
            return;
        }
        List<String> names = pipelines.stream().map(pipeline -> pipeline.getLocation().toString())
            .filter(name -> name.startsWith(Luminel.MOD_ID + ":")).toList();
        names.forEach(name -> TEXTS.put(name, NO_TEXT));
        // Not before the game has handed out every pipeline, which it does in the one task running now.
        ahead = CompletableFuture.supplyAsync(
            () -> CompletableFuture.allOf(TRANSLATED.toArray(CompletableFuture[]::new)).handle((done, failed) -> null),
            CompletableFuture.delayedExecutor(1, TimeUnit.MILLISECONDS, ShaderWarmUp.GAME))
            .thenCompose(translated -> translated)
            .thenCompose(done -> ShaderWarmUp.prepare(() -> true, () -> texts(names), false, Util.backgroundExecutor(),
                ShaderWarmUp.GAME))
            .thenCompose(ShaderWarmUp::whenDone).exceptionally(ShaderWarmUp::skipped);
    }

    /^* The programs of those pipelines, but for one that did not translate, each once, as pipelines share them. ^/
    private static List<ShaderWarmUp.Program> texts(List<String> names) {
        return names.stream().map(TEXTS::remove).filter(text -> text != null && text != NO_TEXT).distinct().toList();
    }

    /^* The game has loaded its shaders: lets go of what was held for them. ^/
    static void loaded() {
        TRANSLATED.clear();
        ahead = null;
    }

    /^*
     * A pipeline the game loads with its shaders, held until the driver's own threads have compiled the texts of all of
     * Luminel's, so that linking it on the render thread finds it in the driver's cache; as it was where the driver has
     * none, or for one of the game's.
     ^/
    public static <T> CompletableFuture<T> atLoad(RenderPipeline pipeline, CompletableFuture<T> translated) {
        if (inPlay || ahead == null || !TEXTS.containsKey(pipeline.getLocation().toString())) {
            return translated;
        }
        TRANSLATED.add(translated);
        return translated.thenCombine(ahead, (pending, done) -> pending);
    }

    /^* Notes the worker reading the game's shader sources, which needs the background threads alone. ^/
    static <T> CompletableFuture<T> reads(CompletableFuture<T> worker) {
        reading = CompletableFuture.allOf(reading.handle((done, failed) -> null), worker);
        return worker;
    }

    /^*
     * The game is about to close its pipeline cache, for a new one or as it quits, and to free its sources' memory.
     * Waits for a worker still reading it, one pipeline's compile at most.
     ^/
    public static void closing() {
        if (!reading.isDone()) {
            long from = System.nanoTime();
            reading.handle((done, failed) -> null).join();
            Luminel.LOGGER.info("The game's shaders were kept {} ms longer for one compiling from them",
                (System.nanoTime() - from) / 1_000_000);
        }
    }

    /^*
     * Compiles as the game does, its worker first. On OpenGL that only translates the shaders, so the driver's own
     * threads then compile the text, where it has them, before the game links it on the render thread.
     ^/
    private static final class ByTheGame implements LatePrograms.Compiler<RenderPipeline> {
        @Override
        public boolean aside() {
            return onDriversThreads() || !openGl();
        }

        @Override
        public CompletableFuture<BooleanSupplier> compile(RenderPipeline pipeline, Executor frames) {
            if (!onDriversThreads()) {
                return reads(translate(pipeline));
            }
            String name = pipeline.getLocation().toString();
            TEXTS.put(name, NO_TEXT);
            return reads(translate(pipeline)).thenCompose(build -> {
                ShaderWarmUp.Program text = TEXTS.remove(name);
                return text == NO_TEXT ? CompletableFuture.completedFuture(build) : ShaderWarmUp.ahead(() -> text,
                    false, Util.backgroundExecutor(), frames).thenApply(done -> build);
            });
        }

        /^* The game's own compile, whose result links and installs the pipeline on the render thread. ^/
        private static CompletableFuture<BooleanSupplier> translate(RenderPipeline pipeline) {
            //? if >=26.4 {
            return PipelineLayouts.compile(pipeline, Util.backgroundExecutor());
            //?} else {
            PipelineCache cache = (PipelineCache) LoadedPipelines.active();
            ShaderSource source = ((Sources) cache).luminel$source();
            inPlay = true;
            CompletableFuture<CompiledRenderPipeline.Pending> translated =
                RenderSystem.getDevice().compilePipeline(pipeline, source, Util.backgroundExecutor());
            inPlay = false;
            return translated.thenApply(pending -> () -> {
                    CompiledRenderPipeline compiled = pending.finishCompile();
                    if (compiled != null) {
                        cache.insert(pipeline, compiled);
                    }
                    return compiled != null;
                });
            //?}
        }
    }
    *///?}
    //? if >=26.3 && <26.4 {

    /*/^* The game's pipeline cache, which keeps the shaders' sources to itself. ^/
    public interface Sources {
        ShaderSource luminel$source();
    }
    *///?}
}
