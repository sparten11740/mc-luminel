package dev.luminel.examples;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LightPriority;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;

/** A gun's muzzle flash: a light lit for a moment at the muzzle, with nothing to keep or take away. */
final class MuzzleFlash {
    /** How long a flash stays lit, in client ticks, before it fades out over three more. */
    private static final int FLASH_TICKS = 2;

    private final LightGroup flashes = LuminelApi.owner("mymod").group().priority(LightPriority.HIGH);

    /** As a shot is fired, on the client, at the muzzle, in world blocks. */
    void fired(double x, double y, double z) {
        flashes.flash(PointLight.at(x, y, z).colour(0xFFC46B).reach(12), FLASH_TICKS);
    }
}
