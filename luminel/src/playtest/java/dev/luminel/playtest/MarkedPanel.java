package dev.luminel.playtest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.luminel.Luminel;
import dev.luminel.api.LuminelApi;
import java.lang.reflect.Field;
import java.util.Map;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
//? if >=1.21.11 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
*///?}
//? if >=1.21.11 && <26.1
import net.minecraft.client.renderer.state.CameraRenderState;
//? if >=26.1
/*import net.minecraft.client.renderer.state.level.CameraRenderState;*/
//? if <26.2 {
import net.minecraft.world.level.block.entity.BlockEntityType;
//?} else
/*import net.minecraft.world.level.block.entity.BlockEntityTypes;*/

/**
 * The play tests' full-bright panel, drawn as a sign mod draws its panels' faces: a block entity renderer laying a
 * square of the game's white concrete texture over a jukebox's west face, entityCutout at full brightness, its
 * color in its vertices, their alpha the full-bright mark unless told. It joins the game's block entity renderers by
 * reflection, so it is made at the next resource reload.
 */
//? if >=1.21.11 {
final class MarkedPanel implements BlockEntityRenderer<JukeboxBlockEntity, BlockEntityRenderState> {
//?} else
/*final class MarkedPanel implements BlockEntityRenderer<JukeboxBlockEntity> {*/
    /** The square's texture, the game's own on every version. */
    private static final String WHITE_PATH = "textures/block/white_concrete.png";
    //? if >=1.21.11 {
    private static final Identifier WHITE = Identifier.withDefaultNamespace(WHITE_PATH);
    //?} else
    /*private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace(WHITE_PATH);*/
    /** The game's packed light at full brightness: block and sky light 15. */
    private static final int FULL_BRIGHT = 0xF000F0;
    /** How far west of the face the square lies, in blocks: well within half resolution's plane tolerance. */
    private static final float OFF_FACE = 1 / 512F;
    /** The square's corners on the face, z and y within the block, counterclockwise as seen from the west. */
    private static final float[][] CORNERS = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
    /** A channel's bits. */
    private static final int CHANNEL = 0xFF;

    /** The color the square is drawn in unless told, rrggbb: a cream, as a sign mod's swatch shows. */
    static final int CREAM = 0xF0E0C0;

    /** The square's color, rrggbb, and its vertices' alpha, 0 to 255. */
    private static volatile int rgb = CREAM;
    private static volatile int alpha = LuminelApi.FULL_BRIGHT_ALPHA;
    /** Whether the game has made the renderer, which it does at a resource reload once it joined. */
    private static volatile boolean made;

    private MarkedPanel() {
        made = true;
    }

    /** Joins the game's block entity renderers for jukeboxes, made at the next resource reload. */
    @SuppressWarnings("unchecked")
    static void register() {
        //? if >=1.21.11 {
        BlockEntityRendererProvider<JukeboxBlockEntity, BlockEntityRenderState> made = context -> new MarkedPanel();
        //?} else
        /*BlockEntityRendererProvider<JukeboxBlockEntity> made = context -> new MarkedPanel();*/
        try {
            Field providers = BlockEntityRenderers.class.getDeclaredField("PROVIDERS");
            providers.setAccessible(true);
            //? if <26.2 {
            ((Map<Object, Object>) providers.get(null)).put(BlockEntityType.JUKEBOX, made);
            //?} else
            /*((Map<Object, Object>) providers.get(null)).put(BlockEntityTypes.JUKEBOX, made);*/
        } catch (ReflectiveOperationException | RuntimeException e) {
            Luminel.LOGGER.warn("The play tests' full-bright panel is not drawn: its renderer joined none", e);
        }
    }

    /** Whether the game has made the renderer, so that jukeboxes show the square. */
    static boolean joined() {
        return made;
    }

    /** Draws the square from the next frame in that color, rrggbb, and at that alpha in its vertices, 0 to 255. */
    static void look(int color, int vertexAlpha) {
        rgb = color & 0xFFFFFF;
        alpha = Math.clamp(vertexAlpha, 0, CHANNEL);
    }

    //? if >=1.21.11 {
    @Override
    public BlockEntityRenderState createRenderState() {
        return new BlockEntityRenderState();
    }

    @Override
    public void submit(BlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
        CameraRenderState camera) {
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WHITE), MarkedPanel::square);
    }
    //?} else {
    /*@Override
    public void render(JukeboxBlockEntity jukebox, float partialTick, PoseStack poseStack, MultiBufferSource buffers,
        int light, int overlay) {
        square(poseStack.last(), buffers.getBuffer(RenderType.entityCutout(WHITE)));
    }
    *///?}

    /** The square, both ways round, so culling keeps whichever faces the camera; its normal up, as a sign mod's. */
    private static void square(PoseStack.Pose pose, VertexConsumer consumer) {
        int color = rgb;
        int shownAlpha = alpha;
        for (int way = 0; way < 2; way++) {
            for (int at = 0; at < CORNERS.length; at++) {
                float[] corner = CORNERS[way == 0 ? at : CORNERS.length - 1 - at];
                //? if >=1.21.1 {
                consumer.addVertex(pose, -OFF_FACE, corner[1], corner[0])
                    .setColor(color >> 16 & CHANNEL, color >> 8 & CHANNEL, color & CHANNEL, shownAlpha)
                    .setUv(corner[0], 1 - corner[1]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
                    .setNormal(pose, 0, 1, 0);
                //?} else {
                /*consumer.vertex(pose.pose(), -OFF_FACE, corner[1], corner[0])
                    .color(color >> 16 & CHANNEL, color >> 8 & CHANNEL, color & CHANNEL, shownAlpha)
                    .uv(corner[0], 1 - corner[1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL_BRIGHT)
                    .normal(pose.normal(), 0, 1, 0).endVertex();
                *///?}
            }
        }
    }
}
