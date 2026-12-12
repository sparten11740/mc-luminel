package dev.luminel.render;

import dev.luminel.lights.RecentCost;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.Locale;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * The surface grid: the own colors of the blocks round the camera, kept for the level the player is in, from which
 * our renderer's shader knows a surface's color where the picture is too dim to tell it. A grid laid out as the
 * game's light ({@link GameLightGrid}, in the same window of sections) holds a byte a block, its entry in the
 * {@link SurfacePalette}; it is made as lights are first drawn, read within a budget a frame, told of chunks and of
 * each block the level changes, and kept while needed ({@link KeptWhileNeeded}).
 */
public final class LevelSurfaces implements GameLightGrid.Sections {
    /**
     * How long a palette that has filled is kept before it is cleared of colors gone and the grid read again, in
     * nanoseconds: five minutes, as surfaces are read off the picture alone until it is.
     */
    private static final long FULL_PALETTE_KEPT_NANOS = 300_000_000_000L;
    /** The least a section is read for, whatever the frame has left, in nanoseconds: one read before takes less. */
    private static final long LEAST_SECTION_NANOS = 100_000L;
    /** A layer of a section, in blocks. */
    private static final int LAYER = SectionSlots.SECTION_BLOCKS * SectionSlots.SECTION_BLOCKS;
    /** The low bits of a column's coordinates within its patch of four by four, and the patch's middle. */
    private static final int TINT_PATCH = 3;
    private static final int TINT_MIDDLE = 2;

    private final KeptWhileNeeded<GameLightGrid> grid = new KeptWhileNeeded<>();
    private final SurfacePalette palette = new SurfacePalette();
    private final SurfaceColors colors;
    private final BlockPos.MutableBlockPos tintAt = new BlockPos.MutableBlockPos();
    /** What reading the grid cost the last frames. */
    private final RecentCost cost = new RecentCost();
    /** The level the grid is read from, as last drawn. */
    private ClientLevel level;
    /** When the palette was last cleared, in nanoseconds. */
    private long clearedAt;
    /** The sections read this frame that are to be read again, as SectionPos packs them. */
    private final LongArrayList unfinished = new LongArrayList();
    /** Until when this frame reads, in nanoseconds, and progress through a section cut short. */
    private long readUntil;
    private final SurfaceLayers layers = new SurfaceLayers();

    /** The surface grid, its colors worked out from the sprites' means it shares with the glass's tints. */
    LevelSurfaces(SpriteMeans sprites) {
        colors = new SurfaceColors(palette, sprites);
    }

    /**
     * The grid for a frame, moved and read within {@code budgetNanos}: made if {@code needed}, kept a while after and
     * dropped as the level changes or the game loads its models again; null when the frame needs none.
     */
    public GameLightGrid frame(boolean needed, ClientLevel level, Vec3 camera, long budgetNanos) {
        long now = System.nanoTime();
        readUntil = now + budgetNanos;
        if (level != this.level) {
            leaveLevel();
            this.level = level;
        }
        if (needed && level != null) {
            grid.need(now, GameLightGrid::new);
        }
        GameLightGrid kept = grid.at(now);
        if (kept == null) {
            layers.reset();
        } else if (stale(now, budgetNanos)) {
            layers.reset();
            grid.drop();
            kept = needed ? grid.need(now, GameLightGrid::new) : null;
        }
        if (kept != null) {
            kept.follow(camera.x, camera.y, camera.z);
            layers.retainIn(kept);
            kept.update(this, budgetNanos, System::nanoTime);
            readAgain(kept);
            cost.add(System.nanoTime() - now);
        }
        return needed ? kept : null;
    }

    /**
     * Starts the colors' frame, and clears the palette when the grid's bytes no longer name its colors: the game
     * has loaded its models again, or the palette has filled and may hold colors long gone.
     */
    private boolean stale(long now, long budgetNanos) {
        boolean reloaded = colors.frame(now + budgetNanos);
        if (!reloaded && !(palette.overflowed() && now - clearedAt > FULL_PALETTE_KEPT_NANOS)) {
            return false;
        }
        palette.clear();
        clearedAt = now;
        return true;
    }

    /** Whether every section of the grid is read, or none is kept, so the game's light may take the whole budget. */
    public boolean caughtUp() {
        return grid.get() == null || grid.get().sectionsRead() == SectionWindow.SLOTS;
    }

    /** The colors the grid's bytes name. */
    public SurfacePalette palette() {
        return palette;
    }

    /** The grid that still owns its uploaded data, including the grace period after the last light. */
    GameLightGrid kept() {
        return grid.get();
    }

    /** Drops the grid and the level, as the player leaves it. */
    public void leaveLevel() {
        grid.drop();
        layers.reset();
        level = null;
    }

    /** Has a block's section read again, as the client level changes the block. */
    public void blockChanged(BlockPos pos) {
        if (grid.get() != null) {
            int x = SectionPos.blockToSectionCoord(pos.getX());
            int y = SectionPos.blockToSectionCoord(pos.getY());
            int z = SectionPos.blockToSectionCoord(pos.getZ());
            layers.changed(x, y, z);
            grid.get().sectionChanged(x, y, z);
        }
    }

    /** Has a chunk's sections read again, as it arrives in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        if (grid.get() != null) {
            int x = LevelOcclusion.chunkX(chunk);
            int z = LevelOcclusion.chunkZ(chunk);
            layers.columnChanged(x, z);
            grid.get().chunkArrived(x, z);
        }
    }

    /** Clears a chunk's sections, as it leaves the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        if (grid.get() != null) {
            int x = LevelOcclusion.chunkX(chunk);
            int z = LevelOcclusion.chunkZ(chunk);
            layers.columnChanged(x, z);
            grid.get().chunkLeft(x, z);
        }
    }

    /** What reading the surfaces' sections cost the processor a frame of late, in milliseconds. */
    public double frameMillis() {
        return cost.averageMillis();
    }

    /** What reading the grid cost the CPU a frame, and the sections read, for the renderer's report. */
    public String report() {
        GameLightGrid kept = grid.get();
        return String.format(Locale.ROOT, "surfaces %.3f ms avg, %.3f ms worst a frame, %d sections read",
            cost.averageMillis(), cost.mostMillis(), kept == null ? 0 : kept.sectionsRead());
    }

    /** Has the sections noted read again next frame. */
    private void readAgain(GameLightGrid kept) {
        for (int n = 0; n < unfinished.size(); n++) {
            long section = unfinished.getLong(n);
            kept.sectionChanged(SectionPos.x(section), SectionPos.y(section), SectionPos.z(section));
        }
        unfinished.clear();
    }

    /**
     * Reads each block's palette entry: 0 for air, a block without colors and a section whose chunk is not loaded.
     * A section cut short resumes with its first unfinished layer next frame.
     */
    @Override
    public void read(int sectionX, int sectionY, int sectionZ, byte[] into) {
        int start = layers.resume(sectionX, sectionY, sectionZ);
        LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
        if (chunk == null) {
            return;
        }
        int index = chunk.getSectionIndexFromSectionY(sectionY);
        if (index < 0 || index >= chunk.getSectionsCount()) {
            return;
        }
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir()) {
            return;
        }
        long until = Math.max(readUntil, System.nanoTime() + LEAST_SECTION_NANOS);
        int minX = SectionPos.sectionToBlockCoord(sectionX);
        int minY = SectionPos.sectionToBlockCoord(sectionY);
        int minZ = SectionPos.sectionToBlockCoord(sectionZ);
        if (start > 0) {
            grid.get().copySlot(SectionWindow.slot(sectionX, sectionY, sectionZ), into);
        }
        for (int y = start; y < SectionSlots.SECTION_BLOCKS; y++) {
            readLayer(section, y, minX, minY + y, minZ, into);
            if (layers.pause(y, colors.takeWaiting(), System.nanoTime() >= until)) {
                unfinished.add(SectionPos.asLong(sectionX, sectionY, sectionZ));
                return;
            }
        }
    }

    /**
     * Reads a layer of a section, whose least corner lies at those block coordinates. A block's tint is asked at the
     * middle of its four by four columns: the game blends each column's from the biomes round it, which costs most of
     * a first reading, and a biome's tint changes little in four blocks.
     */
    private void readLayer(LevelChunkSection section, int y, int minX, int blockY, int minZ, byte[] into) {
        for (int column = 0; column < LAYER; column++) {
            int x = column & SectionSlots.IN_SECTION;
            int z = column >> SectionSlots.Z_SHIFT;
            BlockState state = section.getBlockState(x, y, z);
            if (state.isAir()) {
                into[y * LAYER + column] = 0;
            } else {
                tintAt.set(minX + (x & ~TINT_PATCH) + TINT_MIDDLE, blockY, minZ + (z & ~TINT_PATCH) + TINT_MIDDLE);
                into[y * LAYER + column] = (byte) colors.entry(state, level, tintAt);
            }
        }
    }
}
