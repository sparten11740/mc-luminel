package dev.luminel.render;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.chunk.SectionMesh;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.SimpleGizmoCollector;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
//? if <26.1
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

/**
 * Whether anything the second pass lights may be drawn within the lights' reach between the depth's copy, which this
 * tree takes at the first pass, and that pass: the translucent terrain (and on 1.21.11 tripwire, which Fabric's pass
 * follows), what entities and block entities draw after the opaque world (translucent layers, glass items and blocks,
 * name tags, text, boats' water masks, blocks a piston moves), the outline of the block looked at and debug gizmos.
 * Read from the sections the game draws this frame, the block entities it draws whatever is in view, the level's
 * entities, the block looked at and the gizmos gathered; anything else a mod draws with depth between the two moments
 * is not known to it.
 *
 * <p>From 26.1 what entities and block entities draw, and from 26.2 the outline and the gizmos too, comes before the
 * first pass. In reach they still keep the second, which finds nothing of them to light.
 */
public final class TranslucentDraws {
    /**
     * How far past its hitbox an entity may draw what the second pass lights, in blocks: past the most vanilla's
     * culling allows, an illusioner's images 3.5 past it, and a name tag of some 50 letters over it.
     */
    private static final double ENTITY_MARGIN = 4;
    /** How far past its block a block entity draws what the second pass lights, in blocks: a piston's moving block. */
    private static final double BLOCK_ENTITY_MARGIN = 1;
    /** How far past its block the outline of the block looked at reaches, in blocks: a fence's shape, half a block. */
    private static final double OUTLINE_MARGIN = 1;

    private TranslucentDraws() {
    }

    /** Whether anything the second pass lights may be drawn within reach; true where the renderer tells nothing. */
    static boolean near(Reaches reaches) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.levelRenderer instanceof LevelDraws draws) || minecraft.level == null) {
            return true;
        }
        return gizmosDrawn(draws.luminel$gizmos(), minecraft)
            || sectionsNear(draws.luminel$visibleSections(), reaches)
            || offScreenDrawn(minecraft)
            || movedNear(draws.luminel$movedBlocks(), reaches)
            || lookedAtNear(minecraft.hitResult, reaches)
            || entitiesNear(minecraft, reaches);
    }

    /** Whether a section the game draws holds translucent terrain in reach, or block entities near enough. */
    private static boolean sectionsNear(List<SectionRenderDispatcher.RenderSection> sections, Reaches reaches) {
        return anyOf(sections, (mesh, box) -> drawsNear(mesh, box, reaches));
    }

    /** Whether a section the game draws holds water or stained glass, in any light's reach or none. */
    static boolean terrainInView() {
        return !(Minecraft.getInstance().levelRenderer instanceof LevelDraws draws)
            || anyOf(draws.luminel$visibleSections(), (mesh, box) -> mesh.hasTranslucentGeometry());
    }

    /**
     * Whether a section passes, by its mesh and its box; true while none is compiled, as where another mod draws the
     * terrain: the sections then tell nothing.
     */
    private static boolean anyOf(List<SectionRenderDispatcher.RenderSection> sections,
        BiPredicate<SectionMesh, AABB> passes) {
        boolean compiled = false;
        for (SectionRenderDispatcher.RenderSection section : sections) {
            SectionMesh mesh = section.getSectionMesh();
            compiled |= mesh.hasRenderableLayers();
            if (passes.test(mesh, section.getBoundingBox())) {
                return true;
            }
        }
        return !compiled;
    }

    /** Whether a section's mesh draws what the second pass lights within reach of its box. */
    private static boolean drawsNear(SectionMesh mesh, AABB box, Reaches reaches) {
        return translucent(mesh) && meets(box, 0, reaches)
            || !mesh.getRenderableBlockEntities().isEmpty() && meets(box, BLOCK_ENTITY_MARGIN, reaches);
    }

    /** Whether a section's mesh holds terrain drawn after the opaque world. */
    private static boolean translucent(SectionMesh mesh) {
        //? if <26.1
        return mesh.hasTranslucentGeometry() || !mesh.isEmpty(ChunkSectionLayer.TRIPWIRE);
        //? if >=26.1
        /*return mesh.hasTranslucentGeometry();*/
    }

    /**
     * Whether the game draws a block entity this frame whatever section is in view (a beacon, a structure block, a
     * mod's renderer reaching far): nothing bounds where it draws, so it may draw within reach.
     */
    private static boolean offScreenDrawn(Minecraft minecraft) {
        Vec3 seen = camera(minecraft).position();
        BlockEntityRenderDispatcher renderers = minecraft.getBlockEntityRenderDispatcher();
        for (BlockEntity entity : minecraft.level.getGloballyRenderedBlockEntities()) {
            BlockEntityRenderer<BlockEntity, ?> renderer = renderers.getRenderer(entity);
            if (!entity.isRemoved() && renderer != null && renderer.shouldRender(entity, seen)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a block a piston has just moved lies within reach. */
    private static boolean movedNear(LongSet moved, Reaches reaches) {
        LongIterator blocks = moved.iterator();
        while (blocks.hasNext()) {
            if (meets(new AABB(BlockPos.of(blocks.nextLong())), BLOCK_ENTITY_MARGIN, reaches)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the block looked at, whose outline the game draws, lies within reach. */
    private static boolean lookedAtNear(HitResult looked, Reaches reaches) {
        return looked instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
            && meets(new AABB(block.getBlockPos()), OUTLINE_MARGIN, reaches);
    }

    /**
     * Whether an entity of the level may draw within reach, the camera's own left out while the game hides it, as it
     * does seen from its own eyes unless asleep.
     */
    private static boolean entitiesNear(Minecraft minecraft, Reaches reaches) {
        Entity seeing = minecraft.getCameraEntity();
        boolean hidden = !camera(minecraft).isDetached() && !(seeing instanceof LivingEntity living
            && living.isSleeping());
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if ((entity != seeing || !hidden) && drawsNear(entity, reaches)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether an entity may draw what the second pass lights within reach: one the game draws without culling (a
     * dragon, a bolt of lightning, a display entity) may draw it anywhere, and a fishing hook's line runs to its owner.
     */
    private static boolean drawsNear(Entity entity, Reaches reaches) {
        if (entity instanceof EnderDragon || entity instanceof LightningBolt
            || entity instanceof Display display && !display.affectedByCulling()) {
            return true;
        }
        AABB drawn = entity.getBoundingBox().expandTowards(entity.xOld - entity.getX(), entity.yOld - entity.getY(),
            entity.zOld - entity.getZ());
        Player owner = entity instanceof FishingHook hook ? hook.getPlayerOwner() : null;
        return meets(owner == null ? drawn : drawn.minmax(owner.getBoundingBox()), ENTITY_MARGIN, reaches);
    }

    /**
     * Whether the frame may draw gizmos: as the level renderer last drained them into a frame's (this frame's from
     * 26.2, the frame before's until then, as it drains them after the first pass), or as it holds them now with the
     * game's and its server's of this tick; true where the collection tells nothing.
     */
    private static boolean gizmosDrawn(SimpleGizmoCollector gizmos, Minecraft minecraft) {
        if (!(gizmos instanceof HeldGizmos held)) {
            return true;
        }
        IntegratedServer server = minecraft.getSingleplayerServer();
        return held.luminel$drainedAny() || held.luminel$holdsAny() || !minecraft.getPerTickGizmos().isEmpty()
            || server != null && !server.getPerTickGizmos().isEmpty();
    }

    /** Whether a box grown by {@code margin} blocks meets a light's reach. */
    private static boolean meets(AABB box, double margin, Reaches reaches) {
        return reaches.meet(box.minX - margin, box.minY - margin, box.minZ - margin, box.maxX + margin,
            box.maxY + margin, box.maxZ + margin);
    }

    private static Camera camera(Minecraft minecraft) {
        //? if <26.2
        return minecraft.gameRenderer.getMainCamera();
        //? if >=26.2
        /*return minecraft.gameRenderer.mainCamera();*/
    }
}
