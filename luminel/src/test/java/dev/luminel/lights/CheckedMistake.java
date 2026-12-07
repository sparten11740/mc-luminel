package dev.luminel.lights;

import java.io.IOException;

/** A checked exception thrown from code that declares none, as Kotlin's code and Lombok's sneaky throws do. */
final class CheckedMistake {
    private CheckedMistake() {
    }

    /** Throws an IOException; written {@code throw CheckedMistake.thrown()}, as it never returns. */
    static RuntimeException thrown() {
        return CheckedMistake.<RuntimeException>sneaked(new IOException("a mod's missing file"));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> T sneaked(Throwable checked) throws T {
        throw (T) checked;
    }
}
