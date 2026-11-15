package dev.luminel.compat;

/**
 * Whether Veil's lights can draw Luminel's on this client, as the loader's mod list tells it: Veil installed, in a
 * version whose light renderer Luminel was built against, and Iris not installed at all. Veil leaves out the mixins
 * that add its buffers (each pixel's own colour and the way its surface faces) whenever the mod id {@code iris} is
 * loaded, shader pack or not, and its lights would then be drawn from nothing; so with Iris installed Luminel's own
 * renderer draws. Only Minecraft 1.21.1 has a backend that asks; the answer and its reason go to the log and the
 * status.
 *
 * @param version    Veil's version as its metadata gives it, or null when Veil is not loaded
 * @param irisLoaded whether Iris is loaded
 */
public record Veil(String version, boolean irisLoaded) {
    /** Veil's mod id, by which the loader says whether it is there. */
    public static final String MOD_ID = "veil";
    /**
     * The first Veil version whose lights Luminel draws with: the 4.3 line, which Sable carries, has every call the
     * backend makes, and the backend is compiled against 4.3.0 so that it makes no call a newer one added.
     */
    static final int FIRST_MAJOR = 4;
    static final int FIRST_MINOR = 3;
    /** The first major version Luminel does not draw with: Veil 5 changes the light data's return types. */
    static final int LAST_MAJOR_EXCLUDED = 5;

    /** What the mod list says of Veil and Iris. */
    public static Veil of(InstalledMods mods) {
        return new Veil(mods.version(MOD_ID), mods.loaded(Iris.MOD_ID));
    }

    /** Whether Veil's lights can draw Luminel's: installed in a supported version, and Iris absent. */
    public boolean usable() {
        return version != null && supported(version) && !irisLoaded;
    }

    /** Why Veil's lights can or cannot draw, for the log and the status. */
    public String describe() {
        if (version == null) {
            return "Veil absent";
        }
        if (!supported(version)) {
            return "Veil " + version + " not supported (Luminel draws with Veil " + FIRST_MAJOR + "." + FIRST_MINOR
                + " up to " + LAST_MAJOR_EXCLUDED + ")";
        }
        if (irisLoaded) {
            return "Veil " + version + " off, as Iris is installed and Veil then adds no buffers to light from";
        }
        return "Veil " + version;
    }

    /** Whether Luminel draws with that version of Veil: from 4.3 up to, not including, 5. */
    static boolean supported(String version) {
        return ModVersions.between(version, FIRST_MAJOR, FIRST_MINOR, LAST_MAJOR_EXCLUDED);
    }
}
