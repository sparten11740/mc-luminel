package dev.luminel.lights;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * How a placed light stood in the last frame, for the debugging commands and overlay: drawn, or the one reason it was
 * not, the first that applies in the order listed after the drawn states.
 */
public enum LightReason {
    DRAWN(Look.DRAWN, "drawn"),
    FADING_IN(Look.DRAWN, "fading in"),
    WAITING_FOR_SHADOWS(Look.WAITING, "waiting for its first shadow volume"),
    TAKEN_AWAY(Look.NOT_DRAWN, "taken away"),
    NOTHING_DRAWS(Look.NOT_DRAWN, "nothing draws"),
    SET_ASIDE(Look.CAPPED, "set aside among its owner's farthest, past its cap"),
    KIND_NOT_DRAWN(Look.NOT_DRAWN, "a kind the backend does not draw"),
    HIDDEN_BY_POSE(Look.NOT_DRAWN, "hidden by its pose"),
    NO_SHIP(Look.NOT_DRAWN, "no ship holds its plot"),
    OUT_OF_REACH(Look.NOT_DRAWN, "beyond the render distance plus its reach"),
    WAITING_FOR_PLACE(Look.CAPPED, "waiting for a place as others fade out"),
    PAST_CAP(Look.CAPPED, "ranked below the backend's cap"),
    OUT_OF_SIGHT_PAST_CAP(Look.CAPPED, "out of sight, ranked below the backend's cap");

    /** How the overlay and the debugging commands colour a light: drawn, held back by a cap, waiting, or not drawn. */
    public enum Look {
        DRAWN(0x55FF55, "green drawn"),
        CAPPED(0xFFDD33, "yellow past the cap"),
        WAITING(0x55FFFF, "aqua waiting for shadows"),
        NOT_DRAWN(0xFF5555, "red not drawn");

        private final int rgb;
        /** The colour's name and what it says, for the legend. */
        private final String meaning;

        Look(int rgb, String meaning) {
            this.rgb = rgb;
            this.meaning = meaning;
        }

        /** The colour, as 0xRRGGBB. */
        public int rgb() {
            return rgb;
        }

        /** Each colour and what it says, for the line turning the overlay on. */
        public static String legend() {
            return Arrays.stream(values()).map(look -> look.meaning).collect(Collectors.joining(", "));
        }
    }

    private final Look look;
    private final String description;

    LightReason(Look look, String description) {
        this.look = look;
        this.description = description;
    }

    public Look look() {
        return look;
    }

    /** What the state says in a line of the debugging commands. */
    public String description() {
        return description;
    }

    /** Whether the light was drawn in the last frame, at some fade. */
    public boolean drawn() {
        return look == Look.DRAWN;
    }
}
