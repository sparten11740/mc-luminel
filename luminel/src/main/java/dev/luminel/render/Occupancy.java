package dev.luminel.render;

/**
 * Which blocks stop light, one bit a block, as a visibility volume reads them ({@link VisibilityVolume}): the blocks
 * round the camera ({@link OcclusionGrid}), or a ship's blocks in its plot ({@link ShipGrid}). Each is kept a section
 * to a slot, laid out alike, and counts its slots' changes, so that a volume can tell whether a block in its box has
 * changed since it was worked out.
 */
public interface Occupancy {
    /**
     * Which of a row of 16 blocks along x stop light, as held now, as the low 16 bits: the row of the section holding
     * the block at those coordinates, its block of least x the lowest bit; none where no section is held.
     */
    int stopsLightRow(int x, int y, int z);

    /** How many times a slot has changed since the grid was made: a mark to ask {@link #changedSince} by later. */
    long changes();

    /**
     * Whether the section at those section coordinates has changed since the grid counted {@code mark} changes
     * ({@link #changes}): its blocks read, cleared or flipped, or its slot taken by another section.
     */
    boolean changedSince(int sectionX, int sectionY, int sectionZ, long mark);
}
