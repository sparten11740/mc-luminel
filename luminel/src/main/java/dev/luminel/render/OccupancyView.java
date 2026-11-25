package dev.luminel.render;

/**
 * Which blocks stop light, tint it or have shapes, as a visibility volume reads them ({@link VisibilityVolume}): a
 * grid itself on the render thread ({@link Occupancy}), or a copy of the part of one a volume's box touches
 * ({@link OccupancyCopy}) for a worker, which the grid may change under no longer.
 */
interface OccupancyView {
    /**
     * Which of a row of 16 blocks along x stop light, as the low 16 bits: the row of the section holding the block at
     * those coordinates, its block of least x the lowest bit; none where no section is held.
     */
    int stopsLightRow(int x, int y, int z);

    /**
     * The tints of the section holding the block at those coordinates, by each block's number in it
     * ({@link SectionSlots#inSection}); null for a section holding none, one not held, or a grid keeping none.
     */
    int[] tintsOf(int x, int y, int z);

    /**
     * The shapes' names of the section holding the block at those coordinates, by each block's number in it; null for
     * a section holding none, or one not held.
     */
    byte[] shapesOf(int x, int y, int z);

    /** Whether any section held between two blocks, given by their coordinates, holds a block that tints light. */
    boolean anyTints(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ);

    /** Whether any section held between two blocks, given by their coordinates, holds a block with a shape. */
    boolean anyShapes(int leastX, int leastY, int leastZ, int mostX, int mostY, int mostZ);

    /** The shapes the names stand for. */
    BlockShapes shapes();

    /** The grid's count of changes as it stands, or stood when copied: a mark to tell later changes by. */
    long changes();
}
