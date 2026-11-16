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
 * The occlusion grid ({@link OcclusionGrid}) and the ships' grids ({@link ShipGrids}) as the client keeps them for the
 * level the player is in: made as a frame's lights first need shadows, read within a budget a frame, told of chunks
 * and block changes, and kept while needed ({@link KeptWhileNeeded}), so lights that come and go find them read rather
 * than shine through walls meanwhile. Which blocks stop light is the version's own question ({@link Occluders}).
 */
public final class LevelOcclusion implements OcclusionGrid.Sections {
    /** The time a frame may spend reading sections into the grid, in nanoseconds: half a millisecond. */
    private static final long READ_BUDGET_NANOS = 500_000L;
    /** A section's bits all set, for a section of nothing but blocks that stop light. */
    private static final long ALL_STOP = -1L;
    /** The grid, kept while lights need it and for a while after. */
    private final KeptWhileNeeded<OcclusionGrid> grid = new KeptWhileNeeded<>();
    /** The grids of the ships whose blocks may shadow the frame's lights. */
    private final ShipGrids ships = new ShipGrids();
    /** The level the grid is read from, as last drawn. */
    private ClientLevel level;

    /**
     * The grid round {@code camera} for this frame, made if {@code needed}, moved and read; null when the frame needs
     * no shadows, though a grid kept is still read so it is ready when it does. The {@code shadowing} ships' grids are
     * kept and read too while shadows are needed.
     */
    public OcclusionGrid frame(boolean needed, Collection<Ship> shadowing, ClientLevel level, Vec3 camera) {
        long now = System.nanoTime();
        if (level != this.level) {
            leaveLevel();
            this.level = level;
        }
        if (needed && level != null) {
            grid.need(now, OcclusionGrid::new);
        }
        OcclusionGrid kept = grid.at(now);
        if (kept != null) {
            kept.follow(camera.x, camera.y, camera.z);
            kept.update(this, READ_BUDGET_NANOS, System::nanoTime);
        }
        if (level != null) {
            ships.frame(needed ? shadowing : List.of(), this, now + READ_BUDGET_NANOS, System::nanoTime);
        }
        return needed ? kept : null;
    }

    /** Drops the grid, the ships' grids and the level, as the player leaves it. */
    public void leaveLevel() {
        grid.drop();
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
        OcclusionGrid kept = grid.get();
        if (kept == null && ships.count() == 0) {
            return;
        }
        boolean stopsLight = Occluders.stopsLight(state);
        if (kept != null) {
            kept.set(pos.getX(), pos.getY(), pos.getZ(), stopsLight);
        }
        ships.blockChanged(pos.getX(), pos.getY(), pos.getZ(), stopsLight);
    }

    /** Has a chunk's sections read again, as it arrives in the client level, a ship's plot chunks among them. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkArrived(chunkX(chunk), chunkZ(chunk));
        }
        ships.chunkChanged(chunkX(chunk), chunkZ(chunk));
    }

    /** Clears a chunk's sections, as it leaves the client level; a ship's grid reads them again instead. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkLeft(chunkX(chunk), chunkZ(chunk));
        }
        ships.chunkChanged(chunkX(chunk), chunkZ(chunk));
    }

    /** A chunk's coordinates, as whole chunks, by its corner's blocks, which every version names alike. */
    static int chunkX(ChunkAccess chunk) {
        return SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX());
    }

    static int chunkZ(ChunkAccess chunk) {
        return SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ());
    }

    /**
     * Reads a section of the level into the grid's bits: none where its palette holds no block that stops light, all
     * where it holds nothing else, and otherwise block by block.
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
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            BlockState state = section.getBlockState(block & SectionSlots.IN_SECTION, block >> SectionSlots.Y_SHIFT,
                block >> SectionSlots.Z_SHIFT & SectionSlots.IN_SECTION);
            if (Occluders.stopsLight(state)) {
                bits[block >> 6] |= 1L << block;
            }
        }
    }
}
