package dev.lightspike.api;

/**
 * One point of coloured light in the world: where it is, its colour, how far it reaches and how strong it is. A light
 * is a value; to change a placed light, hand its handle a new one.
 *
 * @param x          the light's position in world coordinates, in blocks
 * @param y          the light's position in world coordinates, in blocks
 * @param z          the light's position in world coordinates, in blocks
 * @param red        the colour's red, from 0 to 1
 * @param green      the colour's green, from 0 to 1
 * @param blue       the colour's blue, from 0 to 1
 * @param radius     how far the light reaches, in blocks: nothing beyond it is lit
 * @param brightness how strong the light is at its source, where 1 adds the colour itself to a surface facing it
 */
public record PointLight(double x, double y, double z, float red, float green, float blue, float radius,
    float brightness) {

    /** The same light at another position. */
    public PointLight at(double x, double y, double z) {
        return new PointLight(x, y, z, red, green, blue, radius, brightness);
    }

    /** The same light in another colour. */
    public PointLight coloured(float red, float green, float blue) {
        return new PointLight(x, y, z, red, green, blue, radius, brightness);
    }

    /** The same light with another reach and strength. */
    public PointLight shining(float radius, float brightness) {
        return new PointLight(x, y, z, red, green, blue, radius, brightness);
    }

    /** The light's colour as the game packs colours, 0xRRGGBB, for messages and pictures of it. */
    public int rgb() {
        return channel(red) << 16 | channel(green) << 8 | channel(blue);
    }

    private static int channel(float value) {
        return Math.round(Math.clamp(value, 0F, 1F) * 255F);
    }
}
