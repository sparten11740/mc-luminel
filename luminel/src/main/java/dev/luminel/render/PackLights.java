package dev.luminel.render;

import dev.luminel.lightfiles.LightFileLoader;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

/**
 * The lights the resource packs' light files give (docs/light-files.md), read by their {@link LightFileLoader} and
 * kept for the level the player is in: those of blocks ({@link LevelBlockLights}) and of items and entities
 * ({@link LevelEntityLights}), each told what the client is told of the level.
 */
public final class PackLights {
    private final LightFileLoader files;
    private final LevelBlockLights blocks;
    private final LevelEntityLights entities;

    /** Reads the packs' files, warning of the first installed mod that {@code loaded} says lights entities too. */
    public PackLights(Predicate<String> loaded) {
        files = new LightFileLoader(loaded);
        blocks = new LevelBlockLights(files::blockRules);
        entities = new LevelEntityLights(files::entityRules);
    }

    /** A client tick, unless the game is paused. */
    public void tick() {
        entities.tick();
    }

    /** A frame seen from {@code camera} in {@code level}, with a backend {@code drawing} or none. */
    public void frame(boolean drawing, ClientLevel level, Vec3 camera) {
        blocks.frame(drawing, level, camera);
        entities.frame(drawing, level, camera);
    }

    /** Takes every light away and forgets the level, as the player leaves it. */
    public void leaveLevel() {
        blocks.leaveLevel();
        entities.leaveLevel();
    }

    /** Notes a block's new state, as the client level changes it. */
    public void blockChanged(BlockPos pos, BlockState state) {
        blocks.blockChanged(pos, state);
    }

    /** Notes a chunk arriving in the client level. */
    public void chunkArrived(ChunkAccess chunk) {
        blocks.chunkArrived(chunk);
    }

    /** Notes a chunk leaving the client level. */
    public void chunkLeft(ChunkAccess chunk) {
        blocks.chunkLeft(chunk);
    }

    /** What reads the files, which the loader's entry point has the game call. */
    public LightFileLoader files() {
        return files;
    }

    public LevelBlockLights blocks() {
        return blocks;
    }

    public LevelEntityLights entities() {
        return entities;
    }
}
