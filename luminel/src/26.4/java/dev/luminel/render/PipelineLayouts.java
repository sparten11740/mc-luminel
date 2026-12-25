package dev.luminel.render;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.ParticleRenderPipelineVariant;

/** 26.4 compiles a pipeline for a specific subpass. Keep the game's required shader list independent of our draws. */
public final class PipelineLayouts {
    private static final RenderPassLayout HALF = RenderPassLayout.simple("Luminel half", LightPipelines.HALF_FORMAT);
    private static final RenderPassLayout MARKED = RenderPassLayout.simple("Luminel half with marks",
        LightPipelines.HALF_FORMAT, GpuFormat.D32_FLOAT);

    /** The game's pipeline cache as last loaded, and Luminel's builds in it. */
    private static PipelineCache current;
    private static Map<RenderPipeline, CompiledRenderPipeline> builds = Map.of();

    private PipelineLayouts() {
    }

    /** The two level particles we replace, leaving weather and the game's OIT variants alone. */
    static RenderPipeline particle(boolean translucent) {
        return translucent ? Particles.TRANSLUCENT : Particles.OPAQUE;
    }

    /** Resolve the particle variants once, after the renderer has initialized its target formats. */
    private static final class Particles {
        static final RenderPipeline OPAQUE = original(ParticleRenderPipelineVariant.OPAQUE);
        static final RenderPipeline TRANSLUCENT = original(ParticleRenderPipelineVariant.TRANSLUCENT);
    }

    private static RenderPipeline original(ParticleRenderPipelineVariant variant) {
        return RenderPipelines.particle(new RenderPipelines.ParticleParameters(variant, null));
    }

    static RenderPipeline.Builder particleBuilder(boolean translucent) {
        var original = particle(translucent);
        RenderPipeline.Builder builder = RenderPipeline.builder().withFragmentShader("core/particle")
            .withCull(original.isCull()).withVertexBinding(0, original.getVertexFormatBinding(0))
            .withPrimitiveTopology(original.getPrimitiveTopology())
            .withDepthStencilState(original.getDepthStencilState());
        original.getBindGroupLayouts().forEach(builder::withBindGroupLayout);
        return builder;
    }

    static RenderPipeline.Builder matricesAndFog() {
        return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET).withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS).withBindGroupLayout(BindGroupLayouts.FOG);
    }

    static RenderPassLayout layout(RenderPipeline pipeline) {
        if (LightPipelines.keepsHalf(pipeline)) {
            return pipeline.wantsDepthTexture() ? MARKED : HALF;
        }
        return pipeline.wantsDepthTexture() ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.COLOR_ONLY;
    }

    /** The shader sources are valid for the lifetime of the game's pipeline cache. */
    public interface Sources {
        ShaderSource luminel$source();
    }

    /** Compile on the reload workers and install each successful build on the render thread. */
    public static CompletableFuture<Void> compile(PipelineCache cache, Executor workers, Executor render) {
        LoadedPipelines.install(null);
        if (!(cache instanceof Sources)) {
            return CompletableFuture.completedFuture(null);
        }
        current = cache;
        Map<RenderPipeline, CompiledRenderPipeline> loaded = new IdentityHashMap<>();
        builds = loaded;
        var jobs = new ArrayList<CompletableFuture<Void>>();
        List<RenderPipeline> late = MaskedPrograms.atStart(LightPipelines::masked);
        var pipelines = new ArrayList<>(LightPipelines.all());
        pipelines.addAll(late);
        LatePipelines.awaitTexts(pipelines);
        for (RenderPipeline pipeline : pipelines) {
            jobs.add(LatePipelines.atLoad(pipeline, compile(pipeline, workers))
                .thenAcceptAsync(BooleanSupplier::getAsBoolean, render)
                .exceptionally(failure -> skipped(pipeline, failure)));
        }
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture<?>[]::new)).thenRunAsync(
            () -> install(loaded, late), render);
    }

    private static void install(Map<RenderPipeline, CompiledRenderPipeline> loaded, List<RenderPipeline> late) {
        LoadedPipelines.install((LoadedPipelines.Cache) () -> loaded);
        LatePipelines.PROGRAMS.forget(late, loaded::containsKey);
    }

    /** Compiles a pipeline on a worker; what that gives installs it on the render thread and says whether it could. */
    static CompletableFuture<BooleanSupplier> compile(RenderPipeline pipeline, Executor workers) {
        PipelineCache cache = current;
        Map<RenderPipeline, CompiledRenderPipeline> loaded = builds;
        var key = new PipelineCache.Key(pipeline, layout(pipeline).subpass(0));
        return RenderSystem.getPipelineBuilder().compilePipeline(pipeline, key.subpass(),
            ((Sources) cache).luminel$source(), workers).thenApply(pending -> () -> {
                CompiledRenderPipeline compiled = pending.finishCompile();
                if (compiled != null) {
                    cache.insert(key, compiled);
                    loaded.put(pipeline, compiled);
                }
                return compiled != null;
            });
    }

    private static Void skipped(RenderPipeline pipeline, Throwable failure) {
        Luminel.LOGGER.warn("Skipping optional pipeline {}", pipeline.getLocation(), failure);
        return null;
    }
}
