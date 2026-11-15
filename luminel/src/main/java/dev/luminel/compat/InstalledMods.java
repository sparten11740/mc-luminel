package dev.luminel.compat;

/**
 * What the loader says of the mods installed beside Luminel, so that shared code can ask about another mod (Veil,
 * Iris) without naming a loader: each loader's entry point hands one over, asking its own mod list.
 */
@FunctionalInterface
public interface InstalledMods {
    /** The version of the mod with that id as its metadata gives it, or null when it is not loaded. */
    String version(String modId);

    /** Whether the mod with that id is loaded. */
    default boolean loaded(String modId) {
        return version(modId) != null;
    }
}
