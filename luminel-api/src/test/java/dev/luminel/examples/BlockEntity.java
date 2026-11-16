package dev.luminel.examples;

/**
 * A stand-in for Minecraft's block entity, with the members the examples call, named as the game names them: the level
 * it is in, its position, and {@code setRemoved()}, which the game calls as the block goes.
 */
class BlockEntity {
    private Level level;
    private BlockPos worldPosition = new BlockPos(0, 0, 0);

    public Level getLevel() {
        return level;
    }

    public BlockPos getBlockPos() {
        return worldPosition;
    }

    public void setRemoved() {
    }

    /** Puts it in a level at a position, as the game does as it loads the block. */
    void place(Level in, BlockPos at) {
        level = in;
        worldPosition = at;
    }
}
