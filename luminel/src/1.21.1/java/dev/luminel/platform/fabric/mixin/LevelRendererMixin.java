package dev.luminel.platform.fabric.mixin;

import dev.luminel.StartedClient;
import dev.luminel.render.TranslucentTerrain;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.renderer.LevelRenderer;
//? if >=1.21.1 {
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
//?} else
/*import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;*/
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands the client ({@link StartedClient}) the moments just before and just after the translucent terrain is drawn,
 * as Fabric's event after it comes only once the particles are drawn too, and {@link TranslucentTerrain} the sections
 * it is drawn from. Not required: should the calls change, translucent terrain goes unlit.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    //? if >=1.21.1 {
    @Shadow
    @Final
    private ObjectArrayList<SectionRenderDispatcher.RenderSection> visibleSections;
    //?} else {
    /*@Shadow
    @Final
    private ObjectArrayList<TranslucentTerrain.VisibleChunk> renderChunksInFrustum;

    @Inject(method = "addRecentlyCompiledChunk", at = @At("HEAD"))
    private void luminel$shown(ChunkRenderDispatcher.RenderChunk chunk, CallbackInfo callback) {
        var origin = chunk.getOrigin();
        StartedClient.terrainShown(origin.getX() >> 4, origin.getY() >> 4, origin.getZ() >> 4);
    }
    *///?}

    /** The level renderer's draws of a layer of the terrain, the sixth of which is the translucent one's. */
    //? if >=1.21.1 {
    private static final String RENDER_LAYER = "Lnet/minecraft/client/renderer/LevelRenderer;renderSectionLayer("
        + "Lnet/minecraft/client/renderer/RenderType;DDDLorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V";
    //?} else {
    /*private static final String RENDER_LAYER = "Lnet/minecraft/client/renderer/LevelRenderer;renderChunkLayer("
        + "Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/PoseStack;DDDLorg/joml/Matrix4f;)V";
    *///?}
    private static final int TRANSLUCENT_LAYER = 5;
    /** With Fabulous graphics the fourth is, drawn into a target of its own. */
    private static final int FABULOUS_TRANSLUCENT_LAYER = 3;

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LAYER, ordinal = TRANSLUCENT_LAYER))
    private void luminel$beforeTranslucents(CallbackInfo callback) {
        //? if >=1.21.1 {
        TranslucentTerrain.drawing(visibleSections);
        //?} else
        /*TranslucentTerrain.drawing(renderChunksInFrustum);*/
        StartedClient.beforeTranslucents();
    }

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LAYER, ordinal = TRANSLUCENT_LAYER, shift = At.Shift.AFTER))
    private void luminel$afterTranslucents(CallbackInfo callback) {
        StartedClient.afterTranslucents();
    }

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LAYER, ordinal = FABULOUS_TRANSLUCENT_LAYER))
    private void luminel$beforeFabulousTranslucents(CallbackInfo callback) {
        //? if >=1.21.1 {
        TranslucentTerrain.drawing(visibleSections);
        //?} else
        /*TranslucentTerrain.drawing(renderChunksInFrustum);*/
        StartedClient.beforeTranslucents();
    }

    @Inject(method = "renderLevel", require = 0,
        at = @At(value = "INVOKE", target = RENDER_LAYER, ordinal = FABULOUS_TRANSLUCENT_LAYER, shift = At.Shift.AFTER))
    private void luminel$afterFabulousTranslucents(CallbackInfo callback) {
        StartedClient.afterTranslucents();
    }
}
