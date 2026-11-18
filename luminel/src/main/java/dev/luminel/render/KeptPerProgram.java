package dev.luminel.render;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.IntFunction;

/**
 * What was read from a shader's GL program, kept until the shader names another program: asking the driver every
 * draw makes the CPU wait for its thread on NVIDIA's threaded driver, and Veil, on 1.21.1, gives a game's shader a new
 * program each time it compiles it again. Shaders no longer drawn are forgotten with them.
 *
 * @param <T> what is read from a program
 */
public final class KeptPerProgram<T> {
    private final Map<Object, Kept<T>> kept = new WeakHashMap<>();

    /** What was read from a program, and which. */
    private record Kept<T>(int program, T read) {
    }

    /** What was read from the shader's program, read now if the shader is new or names another program than last. */
    public T get(Object shader, int program, IntFunction<T> read) {
        Kept<T> known = kept.get(shader);
        if (known == null || known.program() != program) {
            known = new Kept<>(program, read.apply(program));
            kept.put(shader, known);
        }
        return known.read();
    }
}
