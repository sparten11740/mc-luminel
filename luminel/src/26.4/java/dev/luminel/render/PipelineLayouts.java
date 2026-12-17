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
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.ParticleRenderPipelineVariant;

/** 26.4 compiles a pipeline for a specific subpass. Keep the game's required shader list independent of our draws. */
public final class PipelineLayouts {
    private static final RenderPassLayout HALF = RenderPassLayout.simple("Luminel half", LightPipelines.HALF_FORMAT);
    private static final RenderPassLayout MARKED = RenderPassLayout.simple("Luminel half with marks",
        LightPipelines.HALF_FORMAT, GpuFormat.D32_FLOAT);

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
        if (!(cache instanceof Sources sources)) {
            return CompletableFuture.completedFuture(null);
        }
        var builder = RenderSystem.getPipelineBuilder();
        ShaderSource source = sources.luminel$source();
        Map<RenderPipeline, CompiledRenderPipeline> loaded = new IdentityHashMap<>();
        var jobs = new ArrayList<CompletableFuture<Void>>();
        for (RenderPipeline pipeline : LightPipelines.all()) {
            var key = new PipelineCache.Key(pipeline, layout(pipeline).subpass(0));
            jobs.add(builder.compilePipeline(pipeline, key.subpass(), source, workers)
                .thenAcceptAsync(pending -> finish(cache, loaded, key, pending), render)
                .exceptionally(failure -> skipped(pipeline, failure)));
        }
        return CompletableFuture.allOf(jobs.toArray(CompletableFuture<?>[]::new)).thenRunAsync(
            () -> LoadedPipelines.install((LoadedPipelines.Cache) () -> loaded), render);
    }

    private static void finish(PipelineCache cache, Map<RenderPipeline, CompiledRenderPipeline> loaded,
        PipelineCache.Key key, CompiledRenderPipeline.Pending pending) {
        CompiledRenderPipeline compiled = pending.finishCompile();
        if (compiled != null) {
            cache.insert(key, compiled);
            loaded.put(key.pipeline(), compiled);
        }
    }

    private static Void skipped(RenderPipeline pipeline, Throwable failure) {
        Luminel.LOGGER.warn("Skipping optional pipeline {}", pipeline.getLocation(), failure);
        return null;
    }
}
