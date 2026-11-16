package dev.luminel.examples;

/**
 * A stand-in for Minecraft's client, with the level and player the examples read, which the game holds as a
 * {@code ClientLevel} and a {@code LocalPlayer}.
 */
class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();

    public Level level;
    public Entity player;

    public static Minecraft getInstance() {
        return INSTANCE;
    }
}
