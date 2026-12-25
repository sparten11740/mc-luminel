package dev.luminel.playtest.platform;

import dev.luminel.api.SpotMask;
//? if neoforge {
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
//?}
//? if forge {
/*import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
*///?}

/**
 * A mask first made as a mod sets up its client, for the check of the game's start (mask-setup): in the setup event, or
 * in the work it queues, as the run's environment asks; none unless it does, so that other runs meet their first late.
 */
public final class SetupMask {
    /** {@code event} or {@code queued}. */
    private static final String ASKED = System.getenv("LUMINEL_SETUP_MASK");

    private SetupMask() {
    }

    /** Called as Luminel's own client starts: on Fabric that is a mod's client setup. */
    public static void register() {
        if (ASKED == null) {
            return;
        }
        //? if neoforge
        ModLoadingContext.get().getActiveContainer().getEventBus().addListener(SetupMask::setUp);
        //? if forge
        /*FMLJavaModLoadingContext.get().getModEventBus().addListener(SetupMask::setUp);*/
        //? if fabric
        /*make();*/
    }
    //? if !fabric {

    private static void setUp(FMLClientSetupEvent event) {
        if (ASKED.equals("queued")) {
            event.enqueueWork(SetupMask::make);
        } else {
            make();
        }
    }
    //?}

    private static void make() {
        SpotMask.of("luminel_test:textures/mask/letter.png");
    }
}
