package dev.luminel.examples;

/**
 * A stand-in for Minecraft's client, with the members the examples read, named as the game names them: the level the
 * player is in and the player, which the game holds as a {@code ClientLevel} and a {@code LocalPlayer}.
 */
class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();

    public Level level;
    public Entity player;

    public static Minecraft getInstance() {
        return INSTANCE;
    }
}
