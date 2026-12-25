//? if <26.2 {
package dev.luminel.platform.neoforge;

import dev.luminel.render.Preparing;
import java.util.concurrent.TimeUnit;
import net.neoforged.fml.loading.progress.ProgressMeter;
import net.neoforged.fml.loading.progress.StartupNotificationManager;

/**
 * Says on the loading screen of NeoForge's or Forge's own how far Luminel's shaders have compiled: it takes nothing
 * drawn, but shows a bar for each work it is told of, and messages that fade after three seconds. One line alone: past
 * twenty messages it keeps none of the later but the last.
 */
public final class LoadingMeter {
    private static final int STEPS = 1000;
    private static final long SAID_FOR_NANOS = TimeUnit.SECONDS.toNanos(2);

    /** The bar, null while there is nothing to tell. */
    private static ProgressMeter meter;
    private static long said;

    private LoadingMeter() {
    }

    public static void show() {
        if (Preparing.shown()) {
            tell();
        } else if (meter != null) {
            meter.complete();
            meter = null;
        }
    }

    private static void tell() {
        if (meter == null) {
            meter = StartupNotificationManager.addProgressBar("Luminel", STEPS);
        }
        meter.label(Preparing.NAME + Preparing.stage(Preparing::text));
        meter.setAbsolute((int) (Preparing.share() * STEPS));
        if (System.nanoTime() - said > SAID_FOR_NANOS) {
            said = System.nanoTime();
            // It shows the last two: an empty one takes the place of the note's fading copy. It goes among the
            // loader's own messages, which are all kept, while twenty of the mods' would push it out.
            StartupNotificationManager.modLoaderConsumer().ifPresent(loader -> loader.accept(""));
            StartupNotificationManager.addModMessage(Preparing.text("startShort"));
        }
    }
}
//?}
