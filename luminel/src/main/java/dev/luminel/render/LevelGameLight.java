package dev.luminel.render;

import java.util.Collection;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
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
    static final long READ_BUDGET_NANOS = 250_000L;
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
     * The game's light without the blocks lights stand in for, or null while no light has stood in lately, and when
     * one last did.
     */
    private StandIns standIns;
    private long lastStoodIn;
    /** The level as the stand-ins read it, made with them. */
    private LevelBlocks blocks;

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
            standIns = null;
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

    /**
     * The game's light without the blocks lights stand in for, for a frame {@link #frame} gave a grid: kept and worked
     * on while {@code drawn}, the backend drawing stand-ins, and a placed light lies in a block ({@code candidates},
     * the registry's, with its count of their changes), and for a while after, as the grid is; null when the frame
     * has none to draw with.
     */
    public StandIns standIns(boolean drawn, Collection<Long> candidates, int version, Vec3 camera) {
        long now = System.nanoTime();
        boolean needed = drawn && grid != null && !candidates.isEmpty();
        if (needed) {
            lastStoodIn = now;
        }
        if (grid == null || !needed && now - lastStoodIn > LevelOcclusion.KEPT_NANOS) {
            standIns = null;
        }
        if (needed && standIns == null) {
            standIns = new StandIns();
            blocks = new LevelBlocks(this, level);
        }
        if (standIns != null) {
            standIns.frame(candidates, version, blocks, camera.x, camera.y, camera.z, now, System::nanoTime);
        }
        return needed ? standIns : null;
    }

    /** Drops the grid, the stand-ins and the level, as the player leaves it. */
    public void leaveLevel() {
        grid = null;
        standIns = null;
        blocks = null;
        level = null;
    }

    /** The stand-ins as last kept, for the status and the play tests, or null while there are none. */
    public StandIns standIns() {
        return standIns;
    }

    /** Has a section read again, as the game's light in it has changed. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (grid != null) {
            grid.sectionChanged(sectionX, sectionY, sectionZ);
        }
        if (standIns != null) {
            standIns.lightChanged(sectionX, sectionY, sectionZ);
        }
    }

    /** Has a chunk's sections read again, as it arrives in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkArrived(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
        if (standIns != null) {
            standIns.chunkArrived(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
    }

    /** Clears a chunk's sections, as it leaves the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkLeft(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
        if (standIns != null) {
            standIns.chunkLeft(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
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

    /**
     * The level's blocks and light as the stand-ins read them ({@link StandIns.Level}), by the version's rules for
     * how the light engine lets light through blocks ({@link LightRules}).
     */
    private static final class LevelBlocks implements StandIns.Level {
        private final LevelGameLight light;
        private final ClientLevel level;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        private final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();

        LevelBlocks(LevelGameLight light, ClientLevel level) {
            this.light = light;
            this.level = level;
        }

        @Override
        public int stored(int x, int y, int z) {
            return level.getBrightness(LightLayer.BLOCK, at.set(x, y, z));
        }

        @Override
        public int traits(int x, int y, int z) {
            BlockState state = level.getBlockState(at.set(x, y, z));
            return LightWithout.traits(LightRules.dims(state), LightRules.emission(state), LightRules.shaped(state));
        }

        @Override
        public boolean passes(int x, int y, int z, int way) {
            Direction direction = Direction.from3DDataValue(way);
            BlockState from = level.getBlockState(at.set(x, y, z));
            return LightRules.passes(from, level.getBlockState(beside.setWithOffset(at, direction)), direction);
        }

        @Override
        public boolean loaded(int x, int z) {
            return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x),
                SectionPos.blockToSectionCoord(z)) != null;
        }

        @Override
        public void read(int sectionX, int sectionY, int sectionZ, byte[] into) {
            light.read(sectionX, sectionY, sectionZ, into);
        }
    }
}
