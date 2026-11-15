package dev.luminel.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.phys.Vec3;

/**
 * The game's light round the camera ({@link GameLightGrid}) as the client keeps it for the level the player is in:
 * made as our renderer first draws a frame's lights, moved with the camera and read from the level's light engine
 * within a budget each frame, told of chunks arriving and leaving and of the game's light changing in a section, and
 * dropped once no frame has drawn lights for half a minute, as the occlusion grid is, or as the level changes. Kept
 * that long, lights that come and go find it read already rather than taking the game's light where they hang while it
 * is read again.
 */
public final class LevelGameLight implements GameLightGrid.Sections {
    /**
     * The time a frame may spend reading sections into the grid, in nanoseconds: a quarter of a millisecond, at least
     * a section, which reads in some tens of microseconds, so the window round a camera arriving is read within some
     * tens of frames.
     */
    private static final long READ_BUDGET_NANOS = 250_000L;
    /** A section's edge in blocks, less one: a block's coordinates within its section are its number's bits. */
    private static final int IN_SECTION = GameLightGrid.SECTION_BLOCKS - 1;
    /** How far a block's number is shifted to give its z and its y within its section: 16 blocks a row. */
    private static final int Z_SHIFT = 4;
    private static final int Y_SHIFT = 8;
    /** A layer of a section, in blocks: 16 by 16. */
    private static final int LAYER = GameLightGrid.SECTION_BLOCKS * GameLightGrid.SECTION_BLOCKS;

    /** The grid, or null while no frame has drawn lights lately. */
    private GameLightGrid grid;
    /** The level the grid is read from, as last drawn. */
    private ClientLevel level;
    /** When a frame last drew lights, by {@link System#nanoTime()}. */
    private long lastNeeded;

    /**
     * The grid for a frame seen from {@code camera} in {@code level}, moved and read for it: made if {@code needed}
     * and there is none, kept for a while after, and dropped as the level changes; null when the frame needs none,
     * though a grid kept is still moved and read so it is ready when one does.
     */
    public GameLightGrid frame(boolean needed, ClientLevel level, Vec3 camera) {
        long now = System.nanoTime();
        if (needed) {
            lastNeeded = now;
        }
        if (level != this.level || !needed && now - lastNeeded > LevelOcclusion.KEPT_NANOS) {
            grid = null;
            this.level = level;
        }
        if (needed && grid == null && level != null) {
            grid = new GameLightGrid();
        }
        if (grid != null) {
            grid.follow(camera.x, camera.y, camera.z);
            grid.update(this, READ_BUDGET_NANOS, System::nanoTime);
        }
        return needed ? grid : null;
    }

    /** Has a section read again, as the game's light in it has changed. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (grid != null) {
            grid.sectionChanged(sectionX, sectionY, sectionZ);
        }
    }

    /** Has a chunk's sections read again, as it arrives in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkArrived(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
    }

    /** Clears a chunk's sections, as it leaves the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkLeft(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
    }

    /**
     * Reads a section's light from the level's light engine: its block light and sky light as the engine stores them,
     * a nibble a block, where it stores them; block light it stores nowhere is none, and sky light it stores nowhere is
     * the same down every column of the section, which the engine says for each column at the section's foot.
     */
    @Override
    public void read(int sectionX, int sectionY, int sectionZ, byte[] into) {
        if (level.getChunkSource().getChunkNow(sectionX, sectionZ) == null) {
            return;
        }
        SectionPos section = SectionPos.of(sectionX, sectionY, sectionZ);
        DataLayer blockLight = level.getLightEngine().getLayerListener(LightLayer.BLOCK).getDataLayerData(section);
        LayerLightEventListener skyListener = level.getLightEngine().getLayerListener(LightLayer.SKY);
        DataLayer skyLight = skyListener.getDataLayerData(section);
        if (skyLight == null) {
            readSkyColumns(skyListener, section, into);
        }
        for (int block = 0; block < GameLightGrid.SECTION_BYTES; block++) {
            int x = block & IN_SECTION;
            int y = block >> Y_SHIFT;
            int z = block >> Z_SHIFT & IN_SECTION;
            int blockLevel = blockLight == null ? 0 : blockLight.get(x, y, z);
            int skyLevel = skyLight == null ? into[block] : skyLight.get(x, y, z);
            into[block] = GameLightGrid.packed(blockLevel, skyLevel);
        }
    }

    /** Fills a section's sky light where the engine stores none, from each column's light at the section's foot. */
    private static void readSkyColumns(LayerLightEventListener sky, SectionPos section, byte[] into) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int column = 0; column < LAYER; column++) {
            int x = column & IN_SECTION;
            int z = column >> Z_SHIFT;
            byte level = (byte) sky.getLightValue(at.set(section.minBlockX() + x, section.minBlockY(),
                section.minBlockZ() + z));
            for (int y = 0; y < GameLightGrid.SECTION_BLOCKS; y++) {
                into[y * LAYER + column] = level;
            }
        }
    }
}
