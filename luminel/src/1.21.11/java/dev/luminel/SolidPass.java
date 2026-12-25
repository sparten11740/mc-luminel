//? if >=26.3 {
/*package dev.luminel;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.luminel.backend.Frame;
import dev.luminel.render.DepthLightRenderer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;

/^*
 * The moments inside 26.3's main render pass, which the loaders' mixins hand over: all but the translucent terrain
 * drawn, where the lights go on the opaque world and the entities, and that terrain drawn, where they go on that. With
 * the game's classic transparency both lie inside one open render pass, whose depth cannot be read, so the pass is
 * closed and one like it opened for the game to go on with. With its improved transparency, which draws blended
 * entities and that terrain in one, the first is the end of the solid pass, closed already.
 ^/
public final class SolidPass {
    private static LuminelClient client;
    /^* The frame handed over before the level was drawn, which these moments draw. ^/
    private static Frame frame;
    /^* Whether this frame was drawn before the translucent terrain, leaving the moment after the main pass nothing. ^/
    private static boolean drawn;
    /^* The pass opened in place of the game's, closed once its transparent part is drawn; null while none is. ^/
    private static RenderPass reopened;
    //? if >=26.4 {
    /^* The mask of the boats' hulls, which the water is left out of; the game binds it to its main pass once. ^/
    private static RenderTarget waterMask;
    //?}

    private SolidPass() {
    }

    static void frame(LuminelClient drawing, Frame handed) {
        client = drawing;
        frame = handed;
        drawn = false;
    }

    //? if >=26.4 {
    /^* Keeps the mask of the boats' hulls the game bound to its main pass, for the passes opened in its place. ^/
    public static void waterMask(RenderTarget mask) {
        waterMask = mask;
    }

    //?}
    /^* Whether this frame was drawn before the translucent terrain; asked once, after the main pass. ^/
    static boolean took() {
        boolean took = drawn;
        drawn = false;
        return took;
    }

    /^*
     * All but the translucent terrain drawn in the open main pass: draws the frame in its place and answers the pass
     * the game goes on with, the same one while there is nothing to draw.
     ^/
    public static RenderPass beforeTranslucentTerrain(RenderPass open) {
        DepthLightRenderer.drawnBeforeTranslucents();
        if (!draws()) {
            return open;
        }
        open.close();
        draw();
        return reopen();
    }
    //? if <26.4 || !fabric {
    /^* The solid part's end with the solid pass closed, as under improved transparency. ^/
    public static void atSolid() {
        DepthLightRenderer.drawnBeforeTranslucents();
        if (draws()) {
            draw();
        }
    }
    //?}
    /^* The translucent terrain drawn in the pass opened before it: lights it, in that pass's place. ^/
    public static RenderPass afterTranslucentTerrain(RenderPass open) {
        if (open != reopened || !client.awaitsTranslucents()) {
            return open;
        }
        open.close();
        client.afterTranslucents();
        return reopen();
    }

    //? if >=26.4 && fabric {
    /^* The pass other mods are to draw in: the one opened in place of the game's, or the game's while none is. ^/
    public static RenderPass inPlaceOf(RenderPass game) {
        return reopened == null ? game : reopened;
    }

    //?}
    /^* The transparent part drawn: closes the pass opened in the game's place, and lights what still waits. ^/
    public static void afterTransparency() {
        if (reopened != null) {
            reopened.close();
            reopened = null;
        }
        if (drawn) {
            client.afterTranslucents();
        }
    }

    private static boolean draws() {
        return client != null && frame != null && !client.shaderPackInUse() && client.mayDraw();
    }

    private static void draw() {
        drawn = true;
        client.drawFrame(frame);
    }

    /^*
     * Opens a pass onto the main target as the game's main pass is, clearing nothing, with all bound that the game
     * binds as it opens its own: the default uniforms, and from 26.4 the mask of the boats' hulls.
     ^/
    private static RenderPass reopen() {
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        reopened = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Main",
            //? if >=26.4
            /^net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH,^/
            target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(reopened);
        //? if >=26.4 {
        reopened.setUniform("WaterMaskSampler", waterMask.getColorTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.NEAREST));
        //?}
        return reopened;
    }
    //? if >=26.4 && fabric {

    /^*
     * Fabric's only chance to draw with Improved Transparency comes after the solid pass closes. Even an
     * empty registry needs a frame to discover the first light from a resource pack.
     ^/
    public static void atSolid() {
        DepthLightRenderer.drawnBeforeTranslucents();
        if (client != null && frame != null && !client.shaderPackInUse()) {
            draw();
        }
    }
    //?}
}
*///?}
