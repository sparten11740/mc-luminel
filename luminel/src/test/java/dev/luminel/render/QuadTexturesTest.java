package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.junit.jupiter.api.Test;

/** Mods' quads in runs by texture: each id looked up once a draw, the quads of one found nowhere left out. */
class QuadTexturesTest {
    private final List<String> asked = new ArrayList<>();
    private final QuadTextures textures = new QuadTextures(this::noted);

    /** Notes an id asked for, and finds it nowhere. */
    private AbstractTexture noted(String id) {
        asked.add(id);
        return null;
    }

    @Test
    void aMissingTexturesRunDroppedInTheMiddleLeavesLaterRunsWhereTheyStart() {
        List<QuadRun> runs = textures.runs(Arrays.asList(null, null, "mod:gone", "mod:gone", "mod:gone", null));
        assertEquals(List.of(new QuadRun(0, 2, null), new QuadRun(5, 1, null)), runs);
    }

    @Test
    void eachIdIsLookedUpOnceADraw() {
        List<String> named = Arrays.asList("mod:a", null, "mod:a", "mod:b", "mod:a");
        textures.runs(named);
        assertEquals(List.of("mod:a", "mod:b"), asked, "once each, in the order first named");
        textures.runs(named);
        assertEquals(List.of("mod:a", "mod:b", "mod:a", "mod:b"), asked, "and again the next draw");
    }
}
