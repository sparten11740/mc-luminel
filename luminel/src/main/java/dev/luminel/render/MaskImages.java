package dev.luminel.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.luminel.Luminel;
import dev.luminel.api.SpotMask;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.api.engine.MaskImage;
import dev.luminel.backend.MaskState;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.Resource;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
//?} else
/*import net.minecraft.resources.ResourceLocation;*/

/**
 * The images lights shine through ({@link SpotMask}), each in a slot of one texture. Slots go by the image, so lights
 * share one, and an image stays, asked for or not, until another needs its slot or the game loads its resources again;
 * no slot is taken from an image a light written last frame shone through.
 *
 * <p>Workers read an image and work out its levels ({@link MaskLevels}); the render thread uploads them at the start
 * of a frame. Until then a light whose image has changed keeps the one it shone through before, and any other shines
 * plain.
 */
final class MaskImages implements LightBlocks.Masks {
    /** The slots a row and in all; the shader's LUMINEL_MASK_SLOTS. */
    static final int SLOTS_A_ROW = 4;
    static final int SLOTS = SLOTS_A_ROW * SLOTS_A_ROW;
    /** The texture's side in texels. */
    static final int TEXTURE_SIDE = MaskLevels.SIDE * SLOTS_A_ROW;

    /** Where images named by ID come from; read on a worker. */
    interface Files {
        /** The pixels of the PNG of that id; null where no resource pack holds it. */
        MaskLevels.Pixels read(String id) throws IOException;

        /** How often the game has loaded its resources again ({@link Reloads}). */
        int reloads();
    }

    /** A place in the texture and the image it holds, or null. */
    private static final class Slot {
        final int at;
        MaskImage image;
        /** The slot and its image's size as the shader reads them ({@link LightBlocks.Masks#place}). */
        int place;
        /** The frames in which a light last asked for its image, and last kept it while its own was read. */
        long askedIn = -1;
        long lentIn = -1;

        Slot(int at) {
            this.at = at;
        }
    }

    /** An image as a worker left it: its levels, or how it failed and why. */
    private record Outcome(MaskLevels levels, MaskState failed, String problem) {
    }

    /** An image being read, the lights waiting for it and the frame they last asked. */
    private final class Reading implements Workers.Job {
        final MaskImage image;
        final Map<DrawnLight, Boolean> waiting = new IdentityHashMap<>();
        long askedIn;
        volatile Outcome outcome;

        Reading(MaskImage image) {
            this.image = image;
        }

        @Override
        public void run() {
            try {
                MaskLevels.Pixels pixels = image.texture() == null
                    ? new MaskLevels.Pixels(image.width(), image.height(), image.argb()) : files.read(image.texture());
                outcome = pixels == null ? new Outcome(null, MaskState.MISSING, "is in no resource pack")
                    : new Outcome(MaskLevels.of(pixels), null, null);
            } catch (Throwable broken) {
                // Errors too: one without an outcome, as out of memory, would keep its slot for good.
                outcome = new Outcome(null, MaskState.BROKEN, "can't be read (" + broken + ")");
            }
        }

        /** Where the other's kind puts itself against this one's. */
        @Override
        public int compareTo(Workers.Job other) {
            return other instanceof Reading ? 0 : -Integer.signum(other.compareTo(this));
        }
    }

    private final Files files;
    private final Workers workers;
    private final Slot[] slots = new Slot[SLOTS];
    private final Map<MaskImage, Slot> held = new HashMap<>();
    private final Map<MaskImage, Reading> underWay = new LinkedHashMap<>();
    /** The images this frame's lights asked for in vain, with the lights, and those last refused for want of a slot. */
    private final Map<MaskImage, List<DrawnLight>> awaited = new LinkedHashMap<>();
    private final Set<MaskImage> refused = new HashSet<>();
    /** The image each light shone through, in this frame and the one before. */
    private Map<DrawnLight, MaskImage> shone = new IdentityHashMap<>();
    private Map<DrawnLight, MaskImage> shoneBefore = new IdentityHashMap<>();
    /** The images failed as the game's resources are loaded now, and how; and what has been logged, once each. */
    private final Map<MaskImage, MaskState> unreadable = new HashMap<>();
    private final Set<String> logged = new HashSet<>();
    private int reloads;
    private long frame;
    /** Room for a slot's texels, made as the first image is written. */
    private ByteBuffer texels;

    /** Reading images from the game's resource packs. */
    MaskImages(Reloads reloads) {
        this(new GameFiles(reloads), Workers.shared());
    }

    MaskImages(Files files, Workers workers) {
        this.files = files;
        this.workers = workers;
        Arrays.setAll(slots, Slot::new);
    }

    /** Starts a frame, putting the images read since the last into the texture, asked for only as one is written. */
    void frame(Supplier<DepthGpu.Texture> texture) {
        frame++;
        Map<DrawnLight, MaskImage> before = shoneBefore;
        shoneBefore = shone;
        shone = before;
        shone.clear();
        if (files.reloads() != reloads) {
            reloads = files.reloads();
            forget();
        }
        for (Reading reading : List.copyOf(underWay.values())) {
            if (reading.outcome != null) {
                underWay.remove(reading.image);
                take(reading, texture);
            }
        }
    }

    @Override
    public int place(DrawnLight light) {
        MaskImage image = EngineSide.maskImage(light.mask());
        Slot slot = held.get(image);
        if (slot != null) {
            slot.askedIn = frame;
            shone.put(light, image);
            return slot.place;
        }
        if (unreadable.containsKey(image)) {
            return NOT_HELD;
        }
        awaited.computeIfAbsent(image, asked -> new ArrayList<>()).add(light);
        return refused.contains(image) ? NOT_HELD : lent(light);
    }

    /** The image a light, or the one whose place it took, shone through last frame, while its own is on its way. */
    private int lent(DrawnLight light) {
        DrawnLight gone = light.tookOver();
        MaskImage image = shoneBefore.get(shoneBefore.containsKey(light) || gone == null ? light : gone);
        Slot slot = image == null ? null : held.get(image);
        if (slot == null) {
            return NOT_HELD;
        }
        slot.lentIn = frame;
        shone.put(light, image);
        return slot.place;
    }

    /**
     * Once the frame's lights are written, has the images they asked for in vain read, as many as slots are free of
     * images they shine through.
     */
    void written() {
        refused.clear();
        int taken = (int) Arrays.stream(slots).filter(slot -> slot.askedIn == frame).count() + underWay.size();
        for (Map.Entry<MaskImage, List<DrawnLight>> asked : awaited.entrySet()) {
            Reading reading = underWay.get(asked.getKey());
            if (reading == null && taken == SLOTS) {
                refused.add(asked.getKey());
                logOnce("full", "Lights in view shine through more than " + SLOTS + " masks, so some shine plain");
                continue;
            }
            if (reading == null) {
                reading = new Reading(asked.getKey());
                underWay.put(asked.getKey(), reading);
                workers.hand(reading);
                taken++;
            }
            reading.askedIn = frame;
            for (DrawnLight light : asked.getValue()) {
                reading.waiting.put(light, true);
            }
        }
        awaited.clear();
    }

    /** How a light's mask fares, for the debugging commands. */
    MaskState state(DrawnLight light) {
        MaskImage image = EngineSide.maskImage(light.mask());
        if (held.containsKey(image)) {
            return MaskState.SHOWN;
        }
        if (unreadable.containsKey(image)) {
            return unreadable.get(image);
        }
        return refused.contains(image) ? MaskState.NO_ROOM
            : underWay.containsKey(image) ? MaskState.LOADING : MaskState.NOT_SEEN;
    }

    /** Takes an image as a worker left it into a slot, unless no light asks for it any more. */
    private void take(Reading reading, Supplier<DepthGpu.Texture> texture) {
        MaskImage image = reading.image;
        MaskLevels levels = reading.outcome.levels();
        if (levels == null) {
            unreadable.put(image, reading.outcome.failed());
            logOnce(image.toString(), "The mask " + image + " " + reading.outcome.problem()
                + ", so its lights shine plain");
            return;
        }
        Slot slot = reading.askedIn == frame - 1 ? freeSlot() : null;
        if (slot != null) {
            fill(slot, image, levels, texture.get());
            reading.waiting.keySet().forEach(light -> shoneBefore.put(light, image));
        }
    }

    /**
     * The slot whose image was asked for longest ago, one lent last frame only where every other was asked for; null
     * where all were.
     */
    private Slot freeSlot() {
        Slot free = null;
        for (Slot slot : slots) {
            if (slot.askedIn < frame - 1 && (free == null || rank(slot) < rank(free))) {
                free = slot;
            }
        }
        return free;
    }

    private long rank(Slot slot) {
        return slot.lentIn == frame - 1 ? frame : slot.askedIn;
    }

    /** Lets go of the lights drawn, which hold their level; the images stay. */
    void forgetLights() {
        shone.clear();
        shoneBefore.clear();
        underWay.values().forEach(reading -> reading.waiting.clear());
    }

    /** Forgets every image, as the game has loaded its resources again or the texture is freed. */
    void forget() {
        Arrays.setAll(slots, Slot::new);
        held.clear();
        underWay.clear();
        unreadable.clear();
        awaited.clear();
        refused.clear();
        shone.clear();
        shoneBefore.clear();
    }

    private void logOnce(String about, String message) {
        if (logged.add(about)) {
            Luminel.LOGGER.warn("{}; this is said once", message);
        }
    }

    private void fill(Slot slot, MaskImage image, MaskLevels levels, DepthGpu.Texture into) {
        if (levels.dark()) {
            logOnce(image.toString(), "The mask " + image + " lets no light through: it is black or transparent all"
                + " over");
        }
        if (texels == null) {
            texels = ByteBuffer.allocateDirect(MaskLevels.SIDE * MaskLevels.SIDE * Integer.BYTES);
        }
        for (int level = 0; level < MaskLevels.COUNT; level++) {
            int side = MaskLevels.SIDE >> level;
            int[] written = levels.texels()[level];
            texels.clear().asIntBuffer().put(written);
            into.write(level, slot.at % SLOTS_A_ROW * side, slot.at / SLOTS_A_ROW * side, side, side,
                texels.limit(written.length * Integer.BYTES));
        }
        held.remove(slot.image);
        slot.image = image;
        slot.place = slot.at | levels.width() - 1 << LightBlocks.MASK_WIDTH_SHIFT
            | levels.height() - 1 << LightBlocks.MASK_HEIGHT_SHIFT;
        slot.askedIn = frame - 1;
        held.put(image, slot);
    }

    /** The PNGs of the game's resource packs. */
    private record GameFiles(Reloads counted) implements Files {
        @Override
        public MaskLevels.Pixels read(String id) throws IOException {
            //? if >=1.21.11 {
            Identifier file = Identifier.parse(id);
            //?} else
            /*ResourceLocation file = ResourceLocation.parse(id);*/
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
                return new MaskLevels.Pixels(image.getWidth(), image.getHeight(), BlockSurfaces.pixels(image));
            }
        }

        @Override
        public int reloads() {
            return counted.count();
        }
    }
}
