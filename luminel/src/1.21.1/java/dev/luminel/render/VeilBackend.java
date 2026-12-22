package dev.luminel.render;

import dev.luminel.Luminel;
import dev.luminel.api.Light;
import dev.luminel.backend.Backend;
import dev.luminel.backend.Capabilities;
import dev.luminel.backend.Frame;
import dev.luminel.compat.Veil;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.LightKind;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Veil's lights as a backend, on 1.21.1: each frame's lights are handed to Veil's light renderer ({@link VeilLights}),
 * which draws them in its own deferred pass once the level is drawn, its shadows Veil's own occlusion, so the client
 * keeps no grid for it.
 *
 * <p>Available once {@link Veil} says Veil can draw and the player has first been in a world {@link #SETTLE_TICKS},
 * and from then on. Should Veil throw, the backend gives up for good, logged once, and our own renderer draws.
 */
public final class VeilBackend implements Backend {
    /**
     * How long the player must have been in a world before Veil first draws, in ticks: Skyliners crashed when Veil's
     * buffers went on while the player was still joining, never after this wait.
     */
    static final int SETTLE_TICKS = 200;

    private final Veil veil;
    /** The calls into Veil and the lights kept there, made on the first frame drawn; null until then. */
    private VeilLights lights;
    /** Whether the player has been in a world long enough once this session. */
    private boolean settled;
    /** Whether Veil threw, after which the backend draws no more. */
    private boolean broken;

    public VeilBackend(Veil veil) {
        this.veil = veil;
        Luminel.LOGGER.info("{}: its lights {}", veil.describe(), veil.usable() ? "can draw Luminel's"
            : "do not draw Luminel's");
    }

    @Override
    public String id() {
        return "veil";
    }

    @Override
    public boolean available() {
        return installed() && settled();
    }

    @Override
    public boolean installed() {
        return veil.usable() && !broken;
    }

    @Override
    public int maxLights() {
        return LightBlocks.MAX_LIGHTS;
    }

    @Override
    public Set<Class<? extends Light>> kinds() {
        return LightKind.all();
    }

    @Override
    public Capabilities capabilities() {
        return Capabilities.PLAIN.andShadows();
    }

    @Override
    public void draw(Frame frame, List<? extends DrawnLight> lights) {
        try {
            if (this.lights == null) {
                this.lights = new VeilLights(veil.hasSpotLights());
            }
            this.lights.draw(frame.target(), lights, frame.shadows());
        } catch (RuntimeException | LinkageError e) {
            giveUp(e);
        }
    }

    @Override
    public String report() {
        return lights == null ? veil.describe() : veil.describe() + ": " + lights.report();
    }

    @Override
    public void leaveLevel() {
        if (lights == null) {
            return;
        }
        try {
            lights.dropLights();
        } catch (RuntimeException | LinkageError e) {
            giveUp(e);
        }
    }

    @Override
    public void release() {
        if (lights == null) {
            return;
        }
        try {
            lights.release();
        } catch (RuntimeException | LinkageError e) {
            giveUp(e);
        }
    }

    /** Whether the player has been in a world {@link #SETTLE_TICKS} at least once this session. */
    private boolean settled() {
        if (!settled) {
            LocalPlayer player = Minecraft.getInstance().player;
            settled = player != null && player.tickCount >= SETTLE_TICKS;
        }
        return settled;
    }

    /** Stops drawing with Veil for good, taking away what lights it can, so that Veil draws none of them on. */
    private void giveUp(Throwable e) {
        broken = true;
        Luminel.LOGGER.error("Veil's lights failed; Luminel stops drawing with them", e);
        if (lights == null) {
            return;
        }
        try {
            lights.release();
        } catch (RuntimeException | LinkageError alsoFailed) {
            Luminel.LOGGER.warn("Luminel's lights could not be taken out of Veil's renderer", alsoFailed);
        }
    }
}
