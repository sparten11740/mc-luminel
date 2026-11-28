package dev.luminel.backend;

import static org.junit.jupiter.api.Assertions.assertSame;

import dev.luminel.api.Light;
import dev.luminel.lights.DrawnLight;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The frame's pick: made before the level is drawn and kept as the frame is drawn, whatever the selector says then. */
class FramePickTest {
    private final Backend own = new Candidate("depth");
    private final BackendSelector selector = new BackendSelector(List.of(own));
    private final FramePick pick = new FramePick(selector);

    @Test
    void theFrameIsDrawnWithThePickMadeBeforeItsLevel() {
        assertSame(own, pick.beforeLevel());
        selector.hold("none");
        assertSame(own, pick.drawing(), "the selector answers otherwise mid-frame, and the frame keeps its pick");
        assertSame(Backend.NONE, pick.beforeLevel(), "the next frame picks afresh");
        assertSame(Backend.NONE, pick.drawing());
    }

    @Test
    void aFrameNothingToldOfBeforeItsLevelPicksAsItIsDrawn() {
        assertSame(own, pick.drawing());
        pick.beforeLevel();
        pick.drawing();
        selector.hold("none");
        assertSame(Backend.NONE, pick.drawing(), "the last frame's pick is not kept for the next");
    }

    /** A backend always available, known by its id alone. */
    private record Candidate(String id) implements Backend {
        @Override
        public boolean available() {
            return true;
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
