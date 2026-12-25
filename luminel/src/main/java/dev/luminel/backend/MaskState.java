package dev.luminel.backend;

/** How a light's mask fares with the backend drawing now, in a word for {@code /luminel lights}. */
public enum MaskState {
    /** Its image is up, so the light shines through it. */
    SHOWN("shown"),
    /** Its image is being read. */
    LOADING("loading"),
    /** No resource pack holds its image. */
    MISSING("missing"),
    /** Its image can't be read, for a reason the log gives. */
    BROKEN("broken, see the log"),
    /** The lights in view name more images than are drawn at once. */
    NO_ROOM("left out, too many at once"),
    /** The light has not been in view, so its image was never asked for. */
    NOT_SEEN("not in view yet"),
    /** The backend draws no masks. */
    NOT_DRAWN_HERE("not drawn here");

    private final String word;

    MaskState(String word) {
        this.word = word;
    }

    public String word() {
        return word;
    }
}
