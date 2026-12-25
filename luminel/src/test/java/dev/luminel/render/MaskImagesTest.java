package dev.luminel.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.luminel.api.SpotMask;
import dev.luminel.api.engine.EngineSide;
import dev.luminel.backend.MaskState;
import dev.luminel.lights.DrawnLight;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The masks' images in their slots: read once on a worker and shared by content or ID, a slot given away only where no
 * light written needs it, a light keeping the image it shone through until its new one is up, but not through a reload.
 */
class MaskImagesTest {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int RED = 0xFFFF0000;

    /** The resource packs' images by ID, a broken one null; how often each was read; and the reloads so far. */
    private final Map<String, MaskLevels.Pixels> packs = new HashMap<>();
    private final List<String> read = new ArrayList<>();
    private int reloads;
    /** What the next read throws in place of answering, or null. */
    private Error failing;
    private final HeldJobs jobs = new HeldJobs();
    private final MaskImages images = new MaskImages(new MaskImages.Files() {
        @Override
        public MaskLevels.Pixels read(String id) throws IOException {
            read.add(id);
            if (failing != null) {
                Error failed = failing;
                failing = null;
                throw failed;
            }
            if (packs.containsKey(id) && packs.get(id) == null) {
                throw new IOException("broken");
            }
            return packs.get(id);
        }

        @Override
        public int reloads() {
            return reloads;
        }
    }, jobs.workers(1));
    private final Written texture = new Written();

    /** The texture's first level's texels as written, 0xRRGGBBAA, and how many writes any level took. */
    private static final class Written implements DepthGpu.Texture {
        final int[] first = new int[MaskImages.TEXTURE_SIDE * MaskImages.TEXTURE_SIDE];
        int writes;

        @Override
        public void write(int level, int x, int y, int width, int height, ByteBuffer texels) {
            assertEquals(MaskLevels.SIDE >> level, width);
            assertEquals(width * height * Integer.BYTES, texels.remaining());
            for (int at = 0; level == 0 && at < width * height; at++) {
                first[(y + at / width) * MaskImages.TEXTURE_SIDE + x + at % width] = texels.getInt();
            }
            writes++;
        }

        @Override
        public void close() {
        }

        /** How many images were written whole. */
        int images() {
            assertEquals(0, writes % MaskLevels.COUNT, "every level of each");
            return writes / MaskLevels.COUNT;
        }

        /** The first texel of a slot. */
        int corner(int slot) {
            return first[slot / 4 * MaskLevels.SIDE * MaskImages.TEXTURE_SIDE + slot % 4 * MaskLevels.SIDE];
        }
    }

    /** A light whose mask a test changes. */
    private static final class Lamp {
        SpotMask mask;
        DrawnLight tookOver;
        final DrawnLight light = (DrawnLight) Proxy.newProxyInstance(DrawnLight.class.getClassLoader(),
            new Class<?>[] {DrawnLight.class}, this::answer);

        Lamp(SpotMask mask) {
            this.mask = mask;
        }

        private Object answer(Object proxy, Method method, Object[] args) {
            return switch (method.getName()) {
                case "mask" -> mask;
                case "tookOver" -> tookOver;
                case "hashCode" -> System.identityHashCode(proxy);
                default -> proxy == args[0];
            };
        }
    }

    /** Writes a frame of those lamps: the color at the corner of each one's image, or -1 for the plain beam. */
    private List<Integer> frame(Lamp... lamps) {
        images.frame(() -> texture);
        int[] places = Arrays.stream(lamps).mapToInt(lamp -> images.place(lamp.light)).toArray();
        images.written();
        return Arrays.stream(places).mapToObj(place -> place < 0 ? -1 : texture.corner(place & 63) >>> 8).toList();
    }

    private static SpotMask plain(int argb) {
        return SpotMask.draw(4, 4, (x, y) -> argb);
    }

    private static Lamp[] lamps(int count) {
        return IntStream.range(0, count).mapToObj(at -> new Lamp(plain(0xFF000100 + at))).toArray(Lamp[]::new);
    }

    private static MaskLevels.Pixels pixels(int argb) {
        return new MaskLevels.Pixels(1, 1, new int[] {argb});
    }

    @Test
    void aFrameWithoutMasksReadsAndWritesNothing() {
        frame();
        frame();
        assertEquals(0, texture.writes);
    }

    @Test
    void anImageIsReadOnAWorkerAndShinesOnceItIsUp() {
        Lamp lamp = new Lamp(plain(RED));
        jobs.holding = true;
        assertEquals(List.of(-1), frame(lamp));
        assertEquals(List.of(-1), frame(lamp), "the plain beam while it is read");
        assertEquals(1, jobs.waiting(), "asked for once");
        jobs.letGo();
        assertEquals(List.of(0xFF0000), frame(lamp));
        frame();
    }

    @Test
    void lightsShareAnImageByIdOrContentWhateverTheirSettings() {
        packs.put("mymod:bat.png", pixels(WHITE));
        Lamp[] lamps = {new Lamp(SpotMask.of("mymod:bat.png")), new Lamp(SpotMask.of("mymod:bat.png").angle(20)),
            new Lamp(plain(RED)), new Lamp(plain(RED).up(1, 0, 0))};
        frame(lamps);
        assertEquals(List.of(0xFFFFFF, 0xFFFFFF, 0xFF0000, 0xFF0000), frame(lamps));
        frame(lamps);
        assertEquals(2, texture.images());
        assertEquals(List.of("mymod:bat.png"), read, "and read it once");
    }

    @Test
    void onlyImagesOfLightsWrittenCountAndOneUnseenStaysUntilItsSlotIsNeeded() {
        Lamp[] all = lamps(17);
        Lamp[] first = Arrays.copyOf(all, 16);
        frame(first);
        assertFalse(frame(first).contains(-1));
        frame(all[16]);
        assertEquals(List.of(0x000110), frame(all[16]), "the seventeenth, the others out of sight");
        int written = texture.images();
        assertEquals(1, frame(first).stream().filter(color -> color == -1).count(), "one gave its slot");
        frame(first);
        assertEquals(written + 1, texture.images(), "the others never read again");
    }

    @Test
    void pastSixteenInViewOneShinesPlainAndNothingIsReadOverAndOver() {
        Lamp[] all = lamps(17);
        for (int round = 0; round < 4; round++) {
            frame(all);
            Collections.reverse(Arrays.asList(all));
        }
        assertEquals(1, frame(all).stream().filter(color -> color == -1).count());
        assertEquals(16, texture.images());
        all[0].mask = null;
        Lamp[] fewer = Arrays.copyOfRange(all, 1, 17);
        frame(fewer);
        frame(fewer);
        assertFalse(frame(fewer).contains(-1), "until one goes");
    }

    @Test
    void aLightKeepsItsImageUntilItsNewOneIsUpHoweverManyChange() {
        Lamp[] all = lamps(16);
        frame(all);
        frame(all);
        for (Lamp lamp : all) {
            lamp.mask = plain(EngineSide.maskImage(lamp.mask).argb()[0] | 0xFF0000);
        }
        List<Integer> changing = frame(all);
        assertEquals(IntStream.range(0x100, 0x110).boxed().toList(), changing, "each its old one");
        assertEquals(IntStream.range(0xFF0100, 0xFF0110).boxed().toList(), frame(all));
        Lamp taking = new Lamp(plain(WHITE));
        taking.tookOver = all[3].light;
        assertEquals(List.of(0xFF0103), frame(taking), "so does a light taking another's place");
    }

    @Test
    void theLightsAreLetGoAsTheirLevelIsLeftAndTheImagesStay() {
        packs.put("mymod:kept.png", pixels(WHITE));
        packs.put("mymod:next.png", pixels(RED));
        Lamp lamp = new Lamp(SpotMask.of("mymod:kept.png"));
        frame(lamp);
        frame(lamp);
        lamp.mask = SpotMask.of("mymod:next.png");
        assertEquals(List.of(0xFFFFFF), frame(lamp), "its image before, while the next is read");
        images.forgetLights();
        assertEquals(List.of(0xFF0000), frame(lamp), "the next is taken all the same");
        images.forgetLights();
        lamp.mask = SpotMask.of("mymod:missing.png");
        assertEquals(List.of(-1), frame(lamp), "nothing knows what it shone through");
        assertEquals(List.of(0xFFFFFF), frame(new Lamp(SpotMask.of("mymod:kept.png"))));
        assertEquals(List.of("mymod:kept.png", "mymod:next.png", "mymod:missing.png"), read, "each read once");
    }

    @Test
    void anImageChangingEveryFrameKeepsMoving() {
        Lamp lamp = new Lamp(plain(0xFF000001));
        frame(lamp);
        frame(lamp);
        for (int step = 2; step < 40; step++) {
            lamp.mask = plain(0xFF000000 + step);
            assertEquals(List.of(step - 1), frame(lamp), "a frame behind");
        }
    }

    @Test
    void aMissingOrBrokenImageShinesPlainAndIsReadAgainOnlyAfterAReload() {
        packs.put("mymod:broken.png", null);
        Lamp broken = new Lamp(SpotMask.of("mymod:broken.png"));
        Lamp missing = new Lamp(SpotMask.of("mymod:missing.png"));
        for (int round = 0; round < 3; round++) {
            assertEquals(List.of(-1, -1), frame(broken, missing));
        }
        assertEquals(List.of("mymod:broken.png", "mymod:missing.png"), read);
        packs.put("mymod:broken.png", pixels(WHITE));
        reloads++;
        frame(broken, missing);
        assertEquals(List.of(0xFFFFFF, -1), frame(broken, missing));
    }

    @Test
    void aReadDyingOfAnErrorFreesItsSlotAndShinesPlain() {
        failing = new OutOfMemoryError("a test's");
        Lamp huge = new Lamp(SpotMask.of("mymod:huge.png"));
        frame(huge);
        assertEquals(List.of(-1), frame(huge));
        Lamp[] all = lamps(16);
        frame(all);
        assertFalse(frame(all).contains(-1), "all sixteen slots free");
        assertEquals(List.of("mymod:huge.png"), read);
    }

    @Test
    void anImageReadFromResourcesSinceReplacedIsReadAgain() {
        Lamp lamp = new Lamp(SpotMask.of("mymod:one.png"));
        packs.put("mymod:one.png", pixels(WHITE));
        frame(lamp);
        frame(lamp);
        packs.put("mymod:one.png", pixels(RED));
        reloads++;
        assertEquals(List.of(-1), frame(lamp));
        assertEquals(List.of(0xFF0000), frame(lamp));
    }

    @Test
    void eachMasksStateIsToldAsLongAsItLasts() {
        packs.put("mymod:broken.png", null);
        Lamp broken = new Lamp(SpotMask.of("mymod:broken.png"));
        Lamp missing = new Lamp(SpotMask.of("mymod:missing.png"));
        Lamp made = new Lamp(plain(RED));
        assertEquals(MaskState.NOT_SEEN, images.state(made.light));
        jobs.holding = true;
        frame(broken, missing, made);
        assertEquals(MaskState.LOADING, images.state(made.light));
        jobs.letGo();
        frame(broken, missing, made);
        frame();
        frame();
        assertEquals(List.of(MaskState.BROKEN, MaskState.MISSING, MaskState.SHOWN), List.of(broken, missing, made)
            .stream().map(lamp -> images.state(lamp.light)).toList(), "asked long after, out of view");
        Lamp[] all = lamps(17);
        frame(all);
        frame(all);
        assertEquals(1, Arrays.stream(all).filter(lamp -> images.state(lamp.light) == MaskState.NO_ROOM).count());
    }
}
