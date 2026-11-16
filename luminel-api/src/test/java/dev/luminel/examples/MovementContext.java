package dev.luminel.examples;

/**
 * A stand-in for what Create hands a block's movement behaviour each tick, with the members the examples read, named
 * as Create names them: the level the contraption is in, the block's place in the contraption, the contraption, and a
 * slot for whatever the behaviour keeps.
 */
class MovementContext {
    public Level world;
    public BlockPos localPos;
    public Contraption contraption;
    public Object temporaryData;
}
