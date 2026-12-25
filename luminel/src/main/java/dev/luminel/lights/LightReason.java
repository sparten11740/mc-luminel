package dev.luminel.lights;

import dev.luminel.api.LightState;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * How a placed light stood in the last frame, for the debugging commands and overlay: drawn, or the one reason it was
 * not, the first that applies in the order listed after the drawn states; each one of the API's coarser states.
 */
public enum LightReason {
    DRAWN(Look.DRAWN, LightState.DRAWN, "drawn"),
    FADING_IN(Look.DRAWN, LightState.DRAWN, "fading in"),
    WAITING_FOR_SHADOWS(Look.WAITING, LightState.WAITING_FOR_SHADOW,
        "waiting for its first shadow volume or for room for it"),
    TAKEN_AWAY(Look.NOT_DRAWN, LightState.NONE, "taken away"),
    NOTHING_DRAWS(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "nothing draws"),
    SET_ASIDE(Look.CAPPED, LightState.PAST_CAP, "set aside among its owner's farthest, past its cap"),
    KIND_NOT_DRAWN(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "a kind the backend does not draw"),
    HIDDEN_BY_POSE(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "hidden by its pose"),
    NO_SHIP(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "no ship holds its plot"),
    NO_REACH(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "a reach of 0, so it lights nothing"),
    OUT_OF_REACH(Look.NOT_DRAWN, LightState.NOT_DRAWABLE, "beyond the render distance plus its reach and any box"),
    WAITING_FOR_PLACE(Look.CAPPED, LightState.WAITING_FOR_PLACE, "waiting for a place as others fade out"),
    PAST_CAP(Look.CAPPED, LightState.PAST_CAP, "ranked below the backend's cap"),
    OUT_OF_SIGHT_PAST_CAP(Look.CAPPED, LightState.PAST_CAP, "out of sight, ranked below the backend's cap");

    /** How the overlay and the debugging commands color a light: drawn, held back by a cap, waiting, or not drawn. */
    public enum Look {
        DRAWN(0x55FF55, "green drawn"),
        CAPPED(0xFFDD33, "yellow past the cap"),
        WAITING(0x55FFFF, "aqua waiting for shadows"),
        NOT_DRAWN(0xFF5555, "red not drawn");

        private final int rgb;
        /** The color's name and what it says, for the legend. */
        private final String meaning;

        Look(int rgb, String meaning) {
            this.rgb = rgb;
            this.meaning = meaning;
        }

        /** The color, as 0xRRGGBB. */
        public int rgb() {
            return rgb;
        }

        /** Each color and what it says, for the line turning the overlay on. */
        public static String legend() {
            return Arrays.stream(values()).map(look -> look.meaning).collect(Collectors.joining(", "));
        }
    }

    private final Look look;
    private final LightState state;
    private final String description;

    LightReason(Look look, LightState state, String description) {
        this.look = look;
        this.state = state;
        this.description = description;
    }

    /** The API's state it is one of, for a mod asking by key. */
    public LightState state() {
        return state;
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
