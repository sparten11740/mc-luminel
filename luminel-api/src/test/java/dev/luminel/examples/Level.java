package dev.luminel.examples;

/** A stand-in for Minecraft's level, which the examples compare and read the game time of; a test sets that time. */
class Level {
    private long gameTime;

    public long getGameTime() {
        return gameTime;
    }

    /** Sets the game time, as the server's time moves it. */
    void setGameTime(long ticks) {
        gameTime = ticks;
    }
}
