package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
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
 * than shine through walls meanwhile. Which blocks stop light, and which tint it, is the version's own question
 * ({@link Occluders}); a tint's color comes from the block's sprites ({@link GlassTints}), and the shape a block
 * stopping light only in part stops it with from the block's shapes ({@link ShapedBlocks}).
 */
public final class LevelOcclusion implements OcclusionGrid.Sections {
    /** The time a frame may spend reading sections into the grid, in nanoseconds: half a millisecond. */
    private static final long READ_BUDGET_NANOS = 500_000L;
    /** A section's bits all set, for a section of nothing but blocks that stop light. */
    private static final long ALL_STOP = -1L;
    /** The grid, kept while lights need it and for a while after. */
    private final KeptWhileNeeded<OcclusionGrid> grid = new KeptWhileNeeded<>();
    /** The grids of the ships whose blocks may shadow the frame's lights. */
    private final ShipGrids ships;
    /** The grids of the far lights' cones. */
    private final FarGrids far;
    /** The tints of the blocks that tint light, by state. */
    private final GlassTints glass;
    /** The shapes the grids name blocks' shapes by, and each state's. */
    private final BlockShapes shapes = new BlockShapes();
    private final ShapedBlocks shaped = new ShapedBlocks(shapes);
    /** Where a block read from a section stands, for its glass's tint there. */
    private final BlockPos.MutableBlockPos reading = new BlockPos.MutableBlockPos();
    /** The level the grid is read from, as last drawn. */
    private ClientLevel level;

    /** The grids, glass's tints worked out from the sprites' means it shares with the surfaces' colors. */
    LevelOcclusion(SpriteMeans sprites) {
        glass = new GlassTints(sprites);
        ships = new ShipGrids(shapes);
        far = new FarGrids(shapes);
    }

    /**
     * The grid round {@code camera} for this frame, made if {@code needed}, moved and read; null when the frame needs
     * no shadows, though a grid kept is still read so it is ready when it does. The grids of the {@code shadowing}
     * ships and of the far ones among {@code lights} are kept and read too while shadows are needed.
     */
    public OcclusionGrid frame(boolean needed, Collection<Ship> shadowing, List<? extends DrawnLight> lights,
        ClientLevel level, Vec3 camera) {
        long now = System.nanoTime();
        if (level != this.level) {
            leaveLevel();
            this.level = level;
        }
        if (needed && level != null) {
            grid.need(now, () -> new OcclusionGrid(shapes));
        }
        OcclusionGrid kept = grid.at(now);
        if (kept != null) {
            if (glass.frame()) {
                kept.readAllAgain();
                far.readAllAgain();
            }
            kept.follow(camera.x, camera.y, camera.z);
            kept.update(this, READ_BUDGET_NANOS, System::nanoTime);
        }
        if (level != null) {
            ships.frame(needed ? shadowing : List.of(), this, now + READ_BUDGET_NANOS, System::nanoTime);
            far.frame(needed ? lights : List.of(), this::readOrShut, now + READ_BUDGET_NANOS, System::nanoTime);
        }
        return needed ? kept : null;
    }

    /** Drops the grid, the ships' grids and the level, as the player leaves it. */
    public void leaveLevel() {
        grid.drop();
        ships.clear();
        far.clear();
        level = null;
    }

    /** The grids of the far lights' cones, as kept. */
    FarGrids far() {
        return far;
    }

    /** The grids of the ships whose blocks may shadow the frame's lights, as kept. */
    public ShipGrids ships() {
        return ships;
    }

    /**
     * Notes a block's new state, as the client level changes it, in the grid round the camera, the far lights' grids
     * and the ships', which a block aboard reaches at its place in its ship's plot.
     */
    public void blockChanged(BlockPos pos, BlockState state) {
        OcclusionGrid kept = grid.get();
        if (kept == null && ships.count() == 0 && far.isEmpty()) {
            return;
        }
        boolean stopsLight = Occluders.stopsLight(state);
        int shape = shaped.of(state);
        int tint = glass.of(state, level, pos);
        if (kept != null) {
            kept.blockChanged(pos.getX(), pos.getY(), pos.getZ(), stopsLight, tint, shape);
        }
        far.blockChanged(pos.getX(), pos.getY(), pos.getZ(), stopsLight, tint, shape);
        ships.blockChanged(pos.getX(), pos.getY(), pos.getZ(), stopsLight, shape);
    }

    /** Has a chunk's sections read again, as it arrives in the client level, a ship's plot chunks among them. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkArrived(chunkX(chunk), chunkZ(chunk));
        }
        far.chunkChanged(chunkX(chunk), chunkZ(chunk));
        ships.chunkChanged(chunkX(chunk), chunkZ(chunk));
    }

    /** Clears a chunk's sections, as it leaves the client level; ships' and far lights' grids read them again. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid.get() != null) {
            grid.get().chunkLeft(chunkX(chunk), chunkZ(chunk));
        }
        far.chunkChanged(chunkX(chunk), chunkZ(chunk));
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
     * where it holds nothing else, and otherwise block by block, with each other block's tint where the palette holds
     * one that tints and the grid keeps tints, and its shape where the palette holds a block with one.
     */
    @Override
    public boolean read(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        LevelChunkSection section = section(sectionX, sectionY, sectionZ);
        if (section == null || section.hasOnlyAir()) {
            return false;
        }
        boolean stops = section.maybeHas(Occluders::stopsLight);
        boolean tinting = tints != null && section.maybeHas(Occluders::tints);
        boolean anyShaped = section.maybeHas(state -> shaped.of(state) != BlockShapes.NONE);
        if (!stops && !tinting && !anyShaped) {
            return false;
        }
        if (!tinting && !anyShaped && !section.maybeHas(state -> !Occluders.stopsLight(state))) {
            Arrays.fill(bits, ALL_STOP);
            return false;
        }
        boolean tinted = false;
        for (int block = 0; block < SectionSlots.SECTION_VOLUME; block++) {
            BlockState state = section.getBlockState(block & SectionSlots.IN_SECTION, block >> SectionSlots.Y_SHIFT,
                block >> SectionSlots.Z_SHIFT & SectionSlots.IN_SECTION);
            if (Occluders.stopsLight(state)) {
                bits[block >> 6] |= 1L << block;
            } else if (tinting && Occluders.tints(state)) {
                tints[block] = tintOf(state, sectionX, sectionY, sectionZ, block);
                tinted |= tints[block] != GlassTints.NONE;
            } else if (anyShaped) {
                names[block] = (byte) shaped.of(state);
            }
        }
        return tinted;
    }

    /** Reads a section for a far light, all of which stops it where no chunk is loaded, as it may hold a wall. */
    private boolean readOrShut(int sectionX, int sectionY, int sectionZ, long[] bits, int[] tints, byte[] names) {
        if (level.getChunkSource().getChunkNow(sectionX, sectionZ) != null) {
            return read(sectionX, sectionY, sectionZ, bits, tints, names);
        }
        Arrays.fill(bits, ALL_STOP);
        return false;
    }

    /** The tint of a block that tints light, by its section's coordinates and its number in the section. */
    private int tintOf(BlockState state, int sectionX, int sectionY, int sectionZ, int block) {
        int shift = SectionSlots.SECTION_SHIFT;
        reading.set((sectionX << shift) + (block & SectionSlots.IN_SECTION), (sectionY << shift)
            + (block >> SectionSlots.Y_SHIFT), (sectionZ << shift) + (block >> SectionSlots.Z_SHIFT
            & SectionSlots.IN_SECTION));
        return glass.of(state, level, reading);
    }

    /** The section of the level at those section coordinates, or null where none is loaded or the level ends. */
    private LevelChunkSection section(int sectionX, int sectionY, int sectionZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
        if (chunk == null) {
            return null;
        }
        int index = chunk.getSectionIndexFromSectionY(sectionY);
        return index < 0 || index >= chunk.getSectionsCount() ? null : chunk.getSection(index);
    }
}
