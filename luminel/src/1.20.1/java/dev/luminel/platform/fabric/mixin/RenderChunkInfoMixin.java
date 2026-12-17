package dev.luminel.platform.fabric.mixin;

import dev.luminel.render.TranslucentTerrain;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes the section inside each private entry in the older renderer's visible list. */
@Mixin(targets = "net.minecraft.client.renderer.LevelRenderer$RenderChunkInfo")
abstract class RenderChunkInfoMixin implements TranslucentTerrain.VisibleChunk {
    @Shadow
    @Final
    private ChunkRenderDispatcher.RenderChunk chunk;

    @Override
    public ChunkRenderDispatcher.RenderChunk luminel$chunk() {
        return chunk;
    }
}
