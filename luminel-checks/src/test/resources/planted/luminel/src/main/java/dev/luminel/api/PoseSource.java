package dev.luminel.api;

/** Planted: the interface mods implement, given a second abstract method. */
public interface PoseSource { // planted: api-pose-source
    boolean pose(float partialTick);

    void another();

    /** A default, as a method mods need not write comes. */
    default void third() {
    }

    /** Static, as a factory may be. */
    static PoseSource none() {
        return null;
    }
}
