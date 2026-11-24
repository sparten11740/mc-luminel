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
 * The debug screen as a script shows and hides it, with the game's figure for the GPU's use, which has the game time
 * each frame with a timer query of its own: from 1.21.11 that figure is shown only where the debug profile lists it.
 */
final class DebugScreen {
    //? if >=1.21.11 {
    /** The GPU's use in the debug profile before it was shown so, put back as it is hidden; null meanwhile. */
    private DebugScreenEntryStatus gpuUseWas;
    /** Whether the game's default debug profile was in use then, which is loaded again as it is hidden. */
    private boolean defaultWas;
    //?}

    /** Shows the debug screen with the GPU's use, or hides it as it was; whether the game now times its frames. */
    boolean show(boolean on) {
        //? if >=1.21.11 {
        DebugScreenEntryList entries = Minecraft.getInstance().debugEntries;
        if (on && gpuUseWas == null) {
            gpuUseWas = entries.getStatus(DebugScreenEntries.GPU_UTILIZATION);
            defaultWas = entries.isUsingProfile(DebugScreenProfile.DEFAULT);
            entries.setStatus(DebugScreenEntries.GPU_UTILIZATION, DebugScreenEntryStatus.IN_OVERLAY);
        }
        entries.setOverlayVisible(on);
        if (!on && gpuUseWas != null) {
            putBack(entries);
        }
        return entries.isCurrentlyEnabled(DebugScreenEntries.GPU_UTILIZATION);
        //?} else {
        /*DebugScreenOverlay overlay = Minecraft.getInstance().getDebugOverlay();
        if (overlay.showDebugScreen() != on) {
            overlay.toggleOverlay();
        }
        return overlay.showDebugScreen();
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
    //?}
}
