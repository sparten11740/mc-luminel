package dev.luminel.render;

import dev.luminel.lights.Ship;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * The occlusion grid ({@link OcclusionGrid}) as the client keeps it for the level the player is in: made as a frame's
 * lights first need shadows, moved with the camera and read from the level within a budget each frame, told of
 * chunks arriving and leaving and of blocks changing, and dropped once no light has needed it for half a minute, or
 * as the level changes. Kept that long, lights that come and go, such as a leased strip the player turns
 * away from and back to, find it read already rather than letting light through walls while it is read again. Beside
 * it the grids of the ships that may shadow the frame's lights ({@link ShipGrids}, {@link ShipShadows}) are kept alike,
 * read in what is left of the same budget, a ship's plot sections read from the level as any other. Which blocks stop
 * light is the version's own question ({@link Occluders}).
 */
public final class LevelOcclusion implements OcclusionGrid.Sections {
    /** The time a frame may spend reading sections into the grid, in nanoseconds: half a millisecond. */
    private static final long READ_BUDGET_NANOS = 500_000L;
    /**
     * How long the grid is kept after the last frame whose lights needed it, in nanoseconds: half a minute; the grid of
     * the game's light ({@link LevelGameLight}) is kept as long.
     */
    static final long KEPT_NANOS = 30_000_000_000L;
    /** A section's bits all set, for a section of nothing but blocks that stop light. */
    private static final long ALL_STOP = -1L;
    /** A section's edge in blocks, less one: a block's coordinates within its section are its number's bits. */
    private static final int IN_SECTION = OcclusionGrid.SECTION_BLOCKS - 1;
    /** How far a block's number is shifted to give its z and its y within its section: 16 blocks a row. */
    private static final int Z_SHIFT = 4;
    private static final int Y_SHIFT = 8;
    /** The grid, or null while no light has needed one lately. */
    private OcclusionGrid grid;
    /** The grids of the ships whose blocks may shadow the frame's lights. */
    private final ShipGrids ships = new ShipGrids();
    /** The level the grid is read from, as last drawn. */
    private ClientLevel level;
    /** When a frame's lights last needed the grid, by {@link System#nanoTime()}. */
    private long lastNeeded;

    /**
     * The grid for a frame seen from {@code camera} in {@code level}, moved and read for it: made if {@code needed}
     * and there is none, kept for a while after, and dropped as the level changes; null when the frame's lights need
     * no shadows, though a grid kept is still moved and read so it is ready when they do. The grids of the ships that
     * may shadow the frame's lights ({@code shadowing}) are kept and read too while shadows are needed
     * ({@link ShipGrids}).
     */
    public OcclusionGrid frame(boolean needed, Collection<Ship> shadowing, ClientLevel level, Vec3 camera) {
        long now = System.nanoTime();
        if (needed) {
            lastNeeded = now;
        }
        if (level != this.level) {
            ships.clear();
        }
        if (level != this.level || !needed && now - lastNeeded > KEPT_NANOS) {
            grid = null;
            this.level = level;
        }
        if (needed && grid == null && level != null) {
            grid = new OcclusionGrid();
        }
        if (grid != null) {
            grid.follow(camera.x, camera.y, camera.z);
            grid.update(this, READ_BUDGET_NANOS, System::nanoTime);
        }
        if (level != null) {
            ships.frame(needed ? shadowing : List.of(), this, now + READ_BUDGET_NANOS, System::nanoTime);
        }
        return needed ? grid : null;
    }

    /** Drops the grid, the ships' grids and the level, as the player leaves it. */
    public void leaveLevel() {
        grid = null;
        ships.clear();
        level = null;
    }

    /** The grids of the ships whose blocks may shadow the frame's lights, as kept. */
    public ShipGrids ships() {
        return ships;
    }

    /**
     * Notes a block's new state, as the client level changes it, in the grid round the camera and the ships' grids,
     * which a block aboard reaches at its place in its ship's plot.
     */
    public void blockChanged(BlockPos pos, BlockState state) {
        if (grid == null && ships.count() == 0) {
            return;
        }
        boolean stopsLight = Occluders.stopsLight(state);
        if (grid != null) {
            grid.set(pos.getX(), pos.getY(), pos.getZ(), stopsLight);
        }
        ships.blockChanged(pos.getX(), pos.getY(), pos.getZ(), stopsLight);
    }

    /** Has a chunk's sections read again, as it arrives in the client level, a ship's plot chunks among them. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkArrived(chunkX(chunk), chunkZ(chunk));
        }
        ships.chunkChanged(chunkX(chunk), chunkZ(chunk));
    }

    /** Clears a chunk's sections, as it leaves the client level; a ship's grid reads them again instead. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid != null) {
            grid.chunkLeft(chunkX(chunk), chunkZ(chunk));
        }
        ships.chunkChanged(chunkX(chunk), chunkZ(chunk));
    }

    /** A chunk's coordinates, as whole chunks, by its corner's blocks, which every version names alike. */
    private static int chunkX(ChunkAccess chunk) {
        return SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX());
    }

    private static int chunkZ(ChunkAccess chunk) {
        return SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ());
    }

    /**
     * Reads a section of the level into the grid's bits: none for a section of air, or one whose palette holds no
     * block that stops light, all for one whose palette holds nothing else, and otherwise block by block, in the
     * grid's order of bits. (The section's own walk over its states, getAll, hands each different state over once,
     * not each block.)
     */
    @Override
    public void read(int sectionX, int sectionY, int sectionZ, long[] bits) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
        if (chunk == null) {
            return;
        }
        int index = chunk.getSectionIndexFromSectionY(sectionY);
        if (index < 0 || index >= chunk.getSectionsCount()) {
            return;
        }
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir() || !section.maybeHas(Occluders::stopsLight)) {
            return;
        }
        if (!section.maybeHas(state -> !Occluders.stopsLight(state))) {
            Arrays.fill(bits, ALL_STOP);
            return;
        }
        for (int block = 0; block < OcclusionGrid.SECTION_BITS; block++) {
            BlockState state = section.getBlockState(block & IN_SECTION, block >> Y_SHIFT,
                block >> Z_SHIFT & IN_SECTION);
            if (Occluders.stopsLight(state)) {
                bits[block >> 6] |= 1L << block;
            }
        }
    }
}
