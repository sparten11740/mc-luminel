package dev.luminel.examples;

/**
 * A stand-in for what Create hands a block's movement behaviour each tick, with the members the examples read, named
 * as Create names them.
 */
class MovementContext {
    public Level world;
    public BlockPos localPos;
    public Contraption contraption;
    public Object temporaryData;
}
