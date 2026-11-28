package dev.luminel.api;

/** Planted: the API's types closed to mods, as they may be. */
public final class Closed {
    /** A sealed class and what it permits. */
    public abstract static sealed class Shape permits Round {
    }

    /** Final, as a sealed class's subclass is here. */
    public static final class Round extends Shape {
    }

    /** An enum is final. */
    public enum Kind { POINT }

    /** So is a record. */
    public record Pair(int first, int second) {
    }

    /**
     * A deprecation saying since when and linking its replacement.
     *
     * @deprecated Use {@link #now()}.
     */
    @Deprecated(since = "0.1.0-alpha.1", forRemoval = true)
    public static void then() {
    }

    /** What replaces {@link #then()}. */
    public static void now() {
    }

    /**
     * No link to what replaces it.
     *
     * @deprecated Do not.
     */
    @Deprecated(since = "0.1.0-alpha.1") // planted: api-deprecation
    public static void unlinked() {
    }

    /**
     * No since.
     *
     * @deprecated Use {@link #now()}.
     */
    @Deprecated // planted: api-deprecation
    public static void undated() {
    }
}
