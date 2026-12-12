package dev.luminel.render;

import dev.luminel.api.BlockBox;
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
 * The game's light round the camera ({@link GameLightGrid}) kept for the level the player is in, with the stand-ins
 * that mirror its uploads: made as our renderer first draws lights, read from the light engine within a budget a frame
 * ({@link #READ_BUDGET_NANOS}, shared with the surface grid), and dropped half a minute after the last frame with
 * lights or as the level changes, so lights that come and go find it read already. Its window is the
 * {@link SectionWindow}. Both take a change of light or of a block as the game's terrain shows it
 * ({@link TerrainShown}).
 */
public final class LevelGameLight implements GameLightGrid.Sections {
    /**
     * The time a frame may spend reading sections into the grid and the surface grid ({@link LevelSurfaces}), in
     * nanoseconds; at least a section of each is read.
     */
    static final long READ_BUDGET_NANOS = 250_000L;
    /** A layer of a section, in blocks: 16 by 16. */
    private static final int LAYER = SectionSlots.SECTION_BLOCKS * SectionSlots.SECTION_BLOCKS;

    /** When the game's terrain shows each change, told of its builds from any thread. */
    private final TerrainShown terrain = new TerrainShown();
    /** The grid, kept while frames draw lights and for a while after. */
    private final KeptWhileNeeded<GameLightGrid> grid = new KeptWhileNeeded<>();
    /** The level the grid is read from, as last drawn, and as the stand-ins read it. */
    private ClientLevel level;
    private LevelBlocks blocks;
    /** The game's light without the blocks lights stand in for, kept while lights stand in and for a while after. */
    private final KeptWhileNeeded<StandIns> standIns = new KeptWhileNeeded<>();

    /**
     * The grid for a frame, moved and read within {@code budgetNanos}: made if {@code needed}, kept a while after and
     * dropped as the level changes; null when the frame needs none, though a grid kept is still read so it is ready
     * when one does.
     */
    public GameLightGrid frame(boolean needed, ClientLevel level, Vec3 camera, long budgetNanos) {
        long now = System.nanoTime();
        if (level != this.level) {
            leaveLevel();
            this.level = level;
            blocks = level == null ? null : new LevelBlocks(level);
        }
        terrain.frame(now);
        if (needed && level != null) {
            grid.need(now, () -> new GameLightGrid(terrain));
        }
        GameLightGrid kept = grid.at(now);
        terrain.listen(kept != null);
        if (kept == null) {
            standIns.drop();
        } else {
            kept.follow(camera.x, camera.y, camera.z);
            kept.update(this, budgetNanos, System::nanoTime);
        }
        return needed ? kept : null;
    }

    /**
     * The game's light without the blocks lights stand in for, for a frame {@link #frame} gave a grid: kept while the
     * backend draws stand-ins ({@code drawn}) and a placed light lies in a block ({@code candidates}, with the stand-in
     * boxes among them and the registry's count of their changes), and a while after; null when the frame has none to
     * draw with.
     */
    public StandIns standIns(boolean drawn, Collection<Long> candidates, Collection<BlockBox> boxes, int version,
        Vec3 camera) {
        long now = System.nanoTime();
        boolean needed = drawn && grid.get() != null && !candidates.isEmpty();
        if (needed) {
            standIns.need(now, () -> new StandIns(grid.get()));
        }
        StandIns kept = standIns.at(now);
        if (kept != null) {
            kept.frame(candidates, boxes, version, blocks, camera.x, camera.y, camera.z, now, System::nanoTime);
        }
        return needed ? kept : null;
    }

    /** The grid that still owns its uploaded data, including the grace period after the last light. */
    GameLightGrid kept() {
        return grid.get();
    }

    /** Drops the grid, the stand-ins and the level, as the player leaves it. */
    public void leaveLevel() {
        grid.drop();
        standIns.drop();
        terrain.listen(false);
        terrain.leaveLevel();
        blocks = null;
        level = null;
    }

    /** How the grids take a change, as the terrain shows it or a frame later, for the status. */
    public String terrainSummary() {
        return terrain.summary();
    }

    /** How many sections have a build in hand, for the play tests' watch. */
    public int buildsInHand() {
        return terrain.buildsInHand();
    }

    /** The stand-ins as last kept, for the status and the play tests, or null while there are none. */
    public StandIns standIns() {
        return standIns.get();
    }

    /** Has a section read again once its terrain shows it, as the game's light in it has changed. */
    public void lightChanged(int sectionX, int sectionY, int sectionZ) {
        if (grid.get() != null) {
            grid.get().lightChanged(sectionX, sectionY, sectionZ);
        }
        if (standIns.get() != null) {
            standIns.get().lightChanged(sectionX, sectionY, sectionZ);
        }
    }

    /** Tells the stand-ins of a block the client level changed, by its block coordinates, its state before and now. */
    public void blockChanged(int x, int y, int z, BlockState before, BlockState after) {
        if (standIns.get() != null) {
            standIns.get().blockChanged(x, y, z, LevelBlocks.traitsOf(before), LevelBlocks.traitsOf(after));
        }
    }

    /** Notes the game beginning to build a section of the terrain again, by its section coordinates, on any thread. */
    public void terrainBuilding(int sectionX, int sectionY, int sectionZ) {
        terrain.building(sectionX, sectionY, sectionZ);
    }

    /** Notes the game swapping a section's built mesh in, by its section coordinates, on any thread. */
    public void terrainShown(int sectionX, int sectionY, int sectionZ) {
        terrain.shown(sectionX, sectionY, sectionZ);
    }

    /** Has a chunk's sections read again, as it arrives in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkArrived(LevelOcclusion.chunkX(chunk), LevelOcclusion.chunkZ(chunk));
        }
        if (standIns.get() != null) {
            standIns.get().chunkArrived(LevelOcclusion.chunkX(chunk), LevelOcclusion.chunkZ(chunk));
        }
    }

    /** Clears a chunk's sections, as it leaves the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkLeft(LevelOcclusion.chunkX(chunk), LevelOcclusion.chunkZ(chunk));
        }
    }

    /**
     * Reads a section's block and sky light from the light engine's stored nibbles; where it stores none, block light
     * is 0 and sky light is each column's at the section's foot.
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
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            int x = block & SectionSlots.IN_SECTION;
            int y = block >> SectionSlots.Y_SHIFT;
            int z = block >> SectionSlots.Z_SHIFT & SectionSlots.IN_SECTION;
            int blockLevel = blockLight == null ? 0 : blockLight.get(x, y, z);
            int skyLevel = skyLight == null ? into[block] : skyLight.get(x, y, z);
            into[block] = GameLightGrid.packed(blockLevel, skyLevel);
        }
    }

    /** Fills a section's sky light where the engine stores none, from each column's light at the section's foot. */
    private static void readSkyColumns(LayerLightEventListener sky, SectionPos section, byte[] into) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int column = 0; column < LAYER; column++) {
            int x = column & SectionSlots.IN_SECTION;
            int z = column >> SectionSlots.Z_SHIFT;
            byte level = (byte) sky.getLightValue(at.set(section.minBlockX() + x, section.minBlockY(),
                section.minBlockZ() + z));
            for (int y = 0; y < SectionSlots.SECTION_BLOCKS; y++) {
                into[y * LAYER + column] = level;
            }
        }
    }

    /** The level as the stand-ins read it, by the version's {@link LightRules}. */
    private static final class LevelBlocks implements StandIns.Level {
        private final ClientLevel level;
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        private final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();

        LevelBlocks(ClientLevel level) {
            this.level = level;
        }

        @Override
        public int stored(int x, int y, int z) {
            return level.getBrightness(LightLayer.BLOCK, at.set(x, y, z));
        }

        @Override
        public int traits(int x, int y, int z) {
            return traitsOf(level.getBlockState(at.set(x, y, z)));
        }

        /** A block state's traits for the light without blocks, by the version's {@link LightRules}. */
        static int traitsOf(BlockState state) {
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
            int chunkX = SectionPos.blockToSectionCoord(x);
            int chunkZ = SectionPos.blockToSectionCoord(z);
            return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null
                && LightRules.lightOn(level, chunkX, chunkZ);
        }
    }
}
