package dev.luminel.render;

import dev.luminel.blocks.BlockLightRules;
import dev.luminel.blocks.StateLight;
import java.util.function.Supplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * The lights resource packs give blocks ({@link BlockLightSections}) as the client keeps them for the level the player
 * is in: kept while the packs in use list any block and a backend draws, read from the level's sections, told of
 * chunks arriving and leaving and of blocks changing, and started afresh as the level changes or the packs are read
 * again. Without such a pack nothing is read or kept.
 */
public final class LevelBlockLights implements BlockLightSections.Sections {
    private static final int SECTION_BLOCKS = 16;
    private static final int IN_SECTION = SECTION_BLOCKS - 1;
    private static final int SECTION_VOLUME = SECTION_BLOCKS * SECTION_BLOCKS * SECTION_BLOCKS;
    /** How far a block's number is shifted to give its z and its y within its section: 16 blocks a row. */
    private static final int Z_SHIFT = 4;
    private static final int Y_SHIFT = 8;
    /** The six blocks beside a block, as steps along x, y and z. */
    private static final int[][] BESIDE = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}};

    /** The packs' block lights as last read. */
    private final Supplier<BlockLightRules> packs;
    private BlockLightRules rules = BlockLightRules.NONE;
    /** The blocks found and their lights, or null while nothing is kept. */
    private BlockLightSections sections;
    private ClientLevel level;

    public LevelBlockLights(Supplier<BlockLightRules> packs) {
        this.packs = packs;
    }

    /** A frame seen from {@code camera} in {@code level}, with a backend {@code drawing} or none. */
    public void frame(boolean drawing, ClientLevel level, Vec3 camera) {
        BlockLightRules read = packs.get();
        boolean kept = drawing && level != null && !read.none();
        if (sections != null && (!kept || read != rules || level != this.level)) {
            sections.clear();
            sections = null;
        }
        if (level != this.level) {
            read.forgetStates();
        }
        rules = read;
        this.level = level;
        if (!kept) {
            return;
        }
        if (sections == null) {
            sections = new BlockLightSections();
        }
        sections.frame(this, camera.x, camera.y, camera.z, System::nanoTime);
    }

    /** Notes a block's new state, as the client level changes it. */
    public void blockChanged(BlockPos pos, BlockState state) {
        if (sections != null) {
            sections.blockChanged(pos.getX(), pos.getY(), pos.getZ(), rules.of(state) != null);
        }
    }

    /** Has a chunk's sections read again, as it arrives in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        if (sections != null) {
            sections.chunkArrived(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
    }

    /** Takes a chunk's lights away, as it leaves the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        if (sections != null) {
            sections.chunkLeft(SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockX()),
                SectionPos.blockToSectionCoord(chunk.getPos().getMinBlockZ()));
        }
    }

    /** What is listed, found and placed and what it cost a frame of late, for the status. */
    public String report() {
        String listed = rules.listed() + " blocks and tags listed";
        return sections == null ? listed : listed + ", " + sections.report();
    }

    /**
     * Reads a section's blocks that packs give a light: none where its palette holds no such state. A solid block shut
     * in by solid blocks on every side within its section, as inside a wall of glowstone, is given none.
     */
    @Override
    public void read(int sectionX, int sectionY, int sectionZ, BlockLightSections.Found into) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
        int index = chunk == null ? -1 : chunk.getSectionIndexFromSectionY(sectionY);
        if (index < 0 || index >= chunk.getSectionsCount()) {
            return;
        }
        LevelChunkSection section = chunk.getSection(index);
        if (section.hasOnlyAir() || !section.maybeHas(state -> rules.of(state) != null)) {
            return;
        }
        int[] origin = {sectionX * SECTION_BLOCKS, sectionY * SECTION_BLOCKS, sectionZ * SECTION_BLOCKS};
        BlockState last = null;
        StateLight light = null;
        for (int block = 0; block < SECTION_VOLUME; block++) {
            int x = block & IN_SECTION;
            int y = block >> Y_SHIFT;
            int z = block >> Z_SHIFT & IN_SECTION;
            BlockState state = section.getBlockState(x, y, z);
            if (state != last) {
                last = state;
                light = rules.of(state);
            }
            if (light != null) {
                add(section, x, y, z, state, light, origin, into);
            }
        }
    }

    private static void add(LevelChunkSection section, int x, int y, int z, BlockState state, StateLight light,
        int[] origin, BlockLightSections.Found into) {
        if (Occluders.stopsLight(state) && shutIn(section, x, y, z)) {
            into.shutIn();
        } else {
            into.add(origin[0] + x, origin[1] + y, origin[2] + z, light);
        }
    }

    /** Whether the six blocks beside a block all lie in its section and stop light. */
    private static boolean shutIn(LevelChunkSection section, int x, int y, int z) {
        for (int[] step : BESIDE) {
            int besideX = x + step[0];
            int besideY = y + step[1];
            int besideZ = z + step[2];
            if (((besideX | besideY | besideZ) & ~IN_SECTION) != 0
                || !Occluders.stopsLight(section.getBlockState(besideX, besideY, besideZ))) {
                return false;
            }
        }
        return true;
    }
}
