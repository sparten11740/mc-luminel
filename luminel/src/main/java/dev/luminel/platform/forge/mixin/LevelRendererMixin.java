package dev.luminel.platform.forge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.luminel.StartedClient;
import dev.luminel.render.TranslucentTerrain;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge exposes the end of each layer as a stage. Capture its start by layer identity for both graphics modes. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Shadow
    @Final
    private ObjectArrayList<TranslucentTerrain.VisibleChunk> renderChunksInFrustum;

    @Inject(method = "addRecentlyCompiledChunk", at = @At("HEAD"))
    private void luminel$shown(ChunkRenderDispatcher.RenderChunk chunk, CallbackInfo callback) {
        var origin = chunk.getOrigin();
        StartedClient.terrainShown(origin.getX() >> 4, origin.getY() >> 4, origin.getZ() >> 4);
    }

    @Inject(method = "renderChunkLayer", at = @At("HEAD"))
    private void luminel$beforeLayer(RenderType layer, PoseStack stack, double x, double y, double z,
        Matrix4f projection, CallbackInfo callback) {
        if (layer == RenderType.translucent()) {
            TranslucentTerrain.drawing(renderChunksInFrustum);
            StartedClient.beforeTranslucents();
        }
    }
}
