package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What a shader's program is asked, as 1.21.1's renderer asks for its blocks' indices: once at first use and again
 * only as the shader names another program, never every draw.
 */
class KeptPerProgramTest {
    private final List<Integer> asked = new ArrayList<>();
    private final KeptPerProgram<String> kept = new KeptPerProgram<>();

    private String read(int program) {
        asked.add(program);
        return "indices of " + program;
    }

    @Test
    void aProgramIsAskedOnceHoweverOftenItsShaderDraws() {
        Object shader = new Object();
        for (int draw = 0; draw < 1000; draw++) {
            assertEquals("indices of 7", kept.get(shader, 7, this::read));
        }
        assertEquals(List.of(7), asked);
    }

    @Test
    void aShaderGivenAnotherProgramIsAskedAgainAndBackAgain() {
        Object shader = new Object();
        kept.get(shader, 7, this::read);
        assertEquals("indices of 12", kept.get(shader, 12, this::read), "compiled again, as Veil does, a new program");
        kept.get(shader, 12, this::read);
        assertEquals("indices of 7", kept.get(shader, 7, this::read), "swapped back to the first");
        assertEquals(List.of(7, 12, 7), asked);
    }

    @Test
    void eachShaderKeepsItsOwn() {
        Object lights = new Object();
        Object hand = new Object();
        kept.get(lights, 7, this::read);
        kept.get(hand, 9, this::read);
        kept.get(lights, 7, this::read);
        kept.get(hand, 9, this::read);
        assertEquals(List.of(7, 9), asked);
    }
}
