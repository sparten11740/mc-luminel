package dev.luminel.playtest;

import net.minecraft.client.Minecraft;
//? if >=1.21.11 {
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryList;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
import net.minecraft.client.gui.components.debug.DebugScreenProfile;
//?} else
/*import net.minecraft.client.gui.components.DebugScreenOverlay;*/

/**
 * The debug screen as a script shows and hides it, with or without the game's figure for the GPU's use, which has the
 * game time each frame with a timer query of its own: from 1.21.11 that figure is shown only where the debug profile
 * lists it, and on 1.21.1 whenever the screen is.
 */
final class DebugScreen {
    //? if >=1.21.11 {
    /** The GPU's use in the debug profile before it was shown, put back as it is hidden; null meanwhile. */
    private DebugScreenEntryStatus gpuUseWas;
    /** Whether the game's default debug profile was in use then, which is loaded again as it is hidden. */
    private boolean defaultWas;
    //?}

    /** Shows the debug screen with the GPU's use or, where the game lets it, without; whether it times its frames. */
    boolean show(boolean gpuUse) {
        //? if >=1.21.11 {
        DebugScreenEntryList entries = Minecraft.getInstance().debugEntries;
        if (gpuUseWas == null) {
            gpuUseWas = entries.getStatus(DebugScreenEntries.GPU_UTILIZATION);
            defaultWas = entries.isUsingProfile(DebugScreenProfile.DEFAULT);
        }
        entries.setStatus(DebugScreenEntries.GPU_UTILIZATION,
            gpuUse ? DebugScreenEntryStatus.IN_OVERLAY : DebugScreenEntryStatus.NEVER);
        entries.setOverlayVisible(true);
        return entries.isCurrentlyEnabled(DebugScreenEntries.GPU_UTILIZATION);
        //?} else {
        /*return shown(true);
        *///?}
    }

    /** Hides the debug screen as it was before it was shown; whether the game still times its frames. */
    boolean hide() {
        //? if >=1.21.11 {
        DebugScreenEntryList entries = Minecraft.getInstance().debugEntries;
        entries.setOverlayVisible(false);
        if (gpuUseWas != null) {
            putBack(entries);
        }
        return entries.isCurrentlyEnabled(DebugScreenEntries.GPU_UTILIZATION);
        //?} else {
        /*return shown(false);
        *///?}
    }

    //? if >=1.21.11 {
    /** Puts the debug profile back as it was before the screen was shown, the default one saved as such. */
    private void putBack(DebugScreenEntryList entries) {
        if (defaultWas) {
            entries.loadProfile(DebugScreenProfile.DEFAULT);
            entries.save();
        } else {
            entries.setStatus(DebugScreenEntries.GPU_UTILIZATION, gpuUseWas);
        }
        gpuUseWas = null;
    }
    //?} else if >=1.21.1 {
    /*/^* Shows or hides the debug screen; whether it shows, as the game then times its frames. ^/
    private static boolean shown(boolean on) {
        DebugScreenOverlay overlay = Minecraft.getInstance().getDebugOverlay();
        if (overlay.showDebugScreen() != on) {
            overlay.toggleOverlay();
        }
        return overlay.showDebugScreen();
    }
    *///?} else {
    /*private static boolean shown(boolean on) {
        Minecraft.getInstance().options.renderDebug = on;
        return Minecraft.getInstance().options.renderDebug;
    }
    *///?}
}
