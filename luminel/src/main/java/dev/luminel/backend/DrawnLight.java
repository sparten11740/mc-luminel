package dev.luminel.backend;

/**
 * One light as a backend draws it this frame: the stretch it shines from in world coordinates, a group's pose already
 * applied (a point light's two ends are the same point), its colour, intensity, reach and facing, the fade it is
 * drawn at, from 0 to 1, and whether solid blocks stop it. A backend multiplies the intensity by the fade, so that
 * lights come and go over a few ticks instead of popping in and out. A light is handed over as the same object every
 * frame while it is placed, so a backend may keep what it works out for a light, such as its shadows, by that object.
 */
public interface DrawnLight {
    /** The first end, in world blocks. */
    double x1();

    double y1();

    double z1();

    /** The second end, in world blocks; the first again for a point light. */
    double x2();

    double y2();

    double z2();

    /** The colour, 0xRRGGBB. */
    int colour();

    /** How strong the light is, from 0 to 1, before its fade. */
    float intensity();

    /** How far it reaches from the nearest point of its stretch, in blocks. */
    float reach();

    /** Whether it lights only what is before its facing. */
    boolean hasFacing();

    /** The facing normal in world coordinates, of unit length, or zero when it faces every way. */
    double facingX();

    double facingY();

    double facingZ();

    /** How far it has faded in, from 0 (not yet, or gone) to 1 (fully drawn). */
    float fade();

    /** Whether solid blocks stop it, as its group asks; a backend drawing no shadows passes it through them. */
    boolean shadows();

    /** The colour's red, from 0 to 1. */
    default float red() {
        return (colour() >> 16 & 0xFF) / 255F;
    }

    /** The colour's green, from 0 to 1. */
    default float green() {
        return (colour() >> 8 & 0xFF) / 255F;
    }

    /** The colour's blue, from 0 to 1. */
    default float blue() {
        return (colour() & 0xFF) / 255F;
    }
}
