package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Whose particle shaders are in use, read from the pack each file comes from. */
class ParticleShadersTest {
    @Test
    void theGamesOwnFilesAreItsOwn() {
        assertTrue(ParticleShaders.fromGame(file -> Optional.of("vanilla")));
    }

    @Test
    void aFileAPackReplacesIsNot() {
        Map<String, String> packs = Map.of("shaders/core/particle.vsh", "vanilla",
            "shaders/core/particle.fsh", "file/glowing-particles.zip");
        assertFalse(ParticleShaders.fromGame(file -> Optional.ofNullable(packs.get(file))));
    }

    @Test
    void aFileTheVersionLacksCountsForNothing() {
        Map<String, String> packs = Map.of("shaders/core/particle.vsh", "vanilla",
            "shaders/core/particle.fsh", "vanilla");
        assertTrue(ParticleShaders.fromGame(file -> Optional.ofNullable(packs.get(file))));
    }
}
