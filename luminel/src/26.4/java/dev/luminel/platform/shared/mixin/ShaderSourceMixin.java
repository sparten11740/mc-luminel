package dev.luminel.platform.shared.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.ShaderSource;
import dev.luminel.render.PipelineLayouts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access the shader sources installed on this reload. */
@Mixin(PipelineCache.class)
interface ShaderSourceMixin extends PipelineLayouts.Sources {
    @Override
    @Accessor("shaderSource")
    ShaderSource luminel$source();
}
