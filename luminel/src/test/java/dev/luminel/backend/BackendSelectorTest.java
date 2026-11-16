package dev.luminel.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Which backend draws: the first available in order of preference, the player's settings putting one first or holding
 * the pick to "none"; and, held to one by its id as the command and the play tests hold it, that one alone while it is
 * available, nothing when held to "none" or to one unavailable, and the best again once let go; the best is still
 * told while the pick is held.
 * Under a shader pack none draws, held or not, nor is any told as the best, unless the lights are drawn under packs;
 * but a backend drawing inside the pack's own lighting draws under one whatever that setting says.
 */
class BackendSelectorTest {
    private final Backend own = new Candidate("depth", true);
    private final Backend other = new Candidate("veil", true);
    private final Backend gone = new Candidate("gone", false);

    @Test
    void theFirstAvailableBackendDraws() {
        assertSame(own, new BackendSelector(List.of(gone, own, other)).pick());
        assertSame(Backend.NONE, new BackendSelector(List.of(gone)).pick());
    }

    @Test
    void heldToNoneNothingDrawsThoughABackendCould() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.hold("none");
        assertSame(Backend.NONE, selector.pick());
        assertSame(own, selector.best());
    }

    @Test
    void heldToABackendThatOneDrawsOverABetter() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.hold("veil");
        assertSame(other, selector.pick());
    }

    @Test
    void heldToABackendUnavailableNothingDraws() {
        BackendSelector selector = new BackendSelector(List.of(own, gone));
        selector.hold("gone");
        assertSame(Backend.NONE, selector.pick());
    }

    @Test
    void letGoTheBestDrawsAgain() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.hold("none");
        selector.hold(null);
        assertSame(own, selector.pick());
    }

    @Test
    void underAShaderPackEveryBackendStandsDown() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.shaderPack(true);
        assertSame(Backend.NONE, selector.pick());
        assertSame(Backend.NONE, selector.best());
        selector.hold("depth");
        assertSame(Backend.NONE, selector.pick());
    }

    @Test
    void askedToDrawUnderShaderPacksTheBestDrawsUnderOne() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.drawUnderShaderPacks(true);
        selector.shaderPack(true);
        assertSame(own, selector.pick());
        assertSame(own, selector.best());
    }

    @Test
    void aBackendDrawingInsideThePackDrawsUnderOneWhereTheOthersStandDown() {
        Backend inside = new Candidate("shaderpack", true, true);
        BackendSelector selector = new BackendSelector(List.of(inside, own));
        selector.shaderPack(true);
        assertSame(inside, selector.pick());
        assertSame(inside, selector.best());
        selector.hold("depth");
        assertSame(Backend.NONE, selector.pick(), "held to a backend that stands down, nothing draws");
        assertSame(inside, selector.best());
    }

    @Test
    void askedToDrawOverPacksTheBackendDrawingInsideStillComesFirst() {
        Backend inside = new Candidate("shaderpack", true, true);
        BackendSelector selector = new BackendSelector(List.of(inside, own));
        selector.drawUnderShaderPacks(true);
        selector.shaderPack(true);
        assertSame(inside, selector.pick());
        selector.hold("depth");
        assertSame(own, selector.pick(), "held to the depth renderer, it draws over the pack's picture");
    }

    @Test
    void thePackGoneTheBestDrawsAgain() {
        BackendSelector selector = new BackendSelector(List.of(own, other));
        selector.shaderPack(true);
        selector.shaderPack(false);
        assertSame(own, selector.pick());
    }

    @Test
    void theSettingsPutTheBackendTheyNameFirst() {
        BackendSelector selector = new BackendSelector(List.of(own, other), "veil");
        assertSame(other, selector.pick());
        assertEquals(List.of("veil", "depth", "none"), selector.ids());
    }

    @Test
    void theSettingsNamingNoneHoldThePickToNone() {
        BackendSelector selector = new BackendSelector(List.of(own, other), "none");
        assertSame(Backend.NONE, selector.pick());
        assertEquals("none", selector.held());
        selector.hold(null);
        assertSame(own, selector.pick(), "let go by the command");
    }

    @Test
    void thePreferredBackendUnavailableTheNextDraws() {
        assertSame(own, new BackendSelector(List.of(own, gone), "gone").pick());
    }

    @Test
    void noPreferenceOrOneNoBackendHasKeepsTheVersionsOrder() {
        assertSame(own, new BackendSelector(List.of(own, other), null).pick());
        assertEquals(List.of("depth", "veil", "none"), new BackendSelector(List.of(own, other), "sky").ids());
    }

    @Test
    void itKnowsItsBackendsByIdWithNoneLast() {
        assertEquals(List.of("depth", "gone", "none"), new BackendSelector(List.of(own, gone)).ids());
    }

    /** A backend standing in for a real one: available or not, drawing inside a shader pack or not, drawing nothing. */
    private record Candidate(String id, boolean available, boolean drawsInsideShaderPack) implements Backend {
        Candidate(String id, boolean available) {
            this(id, available, false);
        }

        @Override
        public Capabilities capabilities() {
            return drawsInsideShaderPack ? Capabilities.PLAIN.andInsideShaderPack() : Capabilities.PLAIN;
        }

        @Override
        public int maxLights() {
            return 1;
        }

        @Override
        public Set<Class<? extends Light>> kinds() {
            return Set.of();
        }

        @Override
        public void draw(Frame frame, List<? extends DrawnLight> lights) {
        }
    }
}
