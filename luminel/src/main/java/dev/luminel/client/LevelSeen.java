package dev.luminel.client;

/**
 * The player's level as last seen by a tick or a frame, so leaving it is acted on once, by whichever sees it first:
 * after a portal the game often draws a frame in the new level before the next tick, and what that frame places must
 * outlast the tick.
 *
 * @param <L> a level, known by its object
 */
public final class LevelSeen<L> {
    private L level;

    /** Notes the level the player is in now, null for none; whether they have left the one seen before. */
    public boolean left(L now) {
        boolean left = level != null && now != level;
        level = now;
        return left;
    }
}
