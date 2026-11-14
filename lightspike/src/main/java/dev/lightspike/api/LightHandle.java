package dev.lightspike.api;

/**
 * A light the library is drawing, given to the mod that added it. The mod moves or recolours the light by setting a new
 * value and takes it away by removing it; a removed handle does nothing more.
 */
public interface LightHandle {
    /** The light as it is now. */
    PointLight light();

    /** Replaces the light: a moved, recoloured or dimmed light is set this way. */
    void set(PointLight light);

    /** Takes the light out of the world. Setting a removed light does nothing. */
    void remove();

    /** Whether the light has been removed. */
    boolean removed();
}
