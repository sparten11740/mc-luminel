package dev.luminel.render;

import dev.luminel.lights.DrawnLight;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * What the texture {@code luminel:lights} holds, by which a shader pack that declares Luminel's contract lights its
 * world with Luminel's lights itself, inside its own lighting (docs/shader-packs.md): the same bytes on every version,
 * which each version's tree only puts into a texture the game's texture manager holds. The texture is RGBA8, each texel
 * one 32-bit word, its bytes red to alpha from the least significant, so that every float keeps its bits exactly; the
 * words run along each row, {@link #WIDTH} to a row. A header comes first, then the lights, camera-relative in world
 * axes, then the tiles of the view ({@link LightTiles}), each listing the lights that reach it. Words are written in
 * little-endian order whatever the buffer's own, as the texture takes its bytes in memory order. One is kept from frame
 * to frame, so that what it works with is made once.
 */
public final class ShaderPackLights {
    /** The texture's namespace in the game's texture manager, as a pack's properties name it: luminel:lights. */
    public static final String TEXTURE_NAMESPACE = "luminel";
    /** The texture's path in its namespace. */
    public static final String TEXTURE_PATH = "lights";
    /** The name a pack gives the texture in its properties, which the include declares as its sampler. */
    public static final String SAMPLER = "luminelLights";
    /** The header's first word: the bytes L, M, N, L, red to alpha. */
    public static final int MAGIC = 0x4C4E4D4C;
    /** The contract's version, which says what the texture holds; the layout only grows within one texture name. */
    public static final int CONTRACT = 2;
    /** Texels a row of the texture. */
    public static final int WIDTH = 256;
    /** Words the header takes, some kept for later versions. */
    public static final int HEADER_WORDS = 32;
    /** Words a light takes: each end, its reach, intensity, colour, fade and facing, and its two cones. */
    public static final int LIGHT_WORDS = 17;
    /** The most lights the texture holds, as many as Luminel's own pass draws; a light's number fits a byte. */
    public static final int MAX_LIGHTS = LightBlocks.MAX_LIGHTS;
    /** The tile grid's columns. */
    public static final int TILE_COLUMNS = 32;
    /** The tile grid's rows. */
    public static final int TILE_ROWS = 18;
    /** The most lights a tile lists, so that a pack tests no more for a pixel; a multiple of four. */
    public static final int TILE_LIGHTS = 32;
    /** Words a tile takes: its count, then its lights' numbers a byte each, four to a word. */
    public static final int TILE_WORDS = 1 + TILE_LIGHTS / Integer.BYTES;
    /** The word the lights start at. */
    public static final int LIGHTS_AT = HEADER_WORDS;
    /** The word the tiles start at. */
    public static final int TILES_AT = LIGHTS_AT + MAX_LIGHTS * LIGHT_WORDS;
    /** Words the whole layout takes. */
    public static final int WORDS = TILES_AT + TILE_COLUMNS * TILE_ROWS * TILE_WORDS;
    /** The texture's rows, as many as the layout takes. */
    public static final int HEIGHT = (WORDS + WIDTH - 1) / WIDTH;
    /** The texture's bytes, four a texel. */
    public static final int BYTES = WIDTH * HEIGHT * Integer.BYTES;

    /** The header's word holding the magic. */
    public static final int AT_MAGIC = 0;
    /** The header's word holding the contract's version. */
    public static final int AT_CONTRACT = 1;
    /** The header's word holding how many lights follow. */
    public static final int AT_COUNT = 2;
    /** The header's word holding the word the lights start at. */
    public static final int AT_LIGHTS = 3;
    /** The header's word holding the words a light takes. */
    public static final int AT_LIGHT_WORDS = 4;
    /** The header's word holding the word the tiles start at. */
    public static final int AT_TILES = 5;
    /** The header's word holding the words a tile takes. */
    public static final int AT_TILE_WORDS = 6;
    /** The header's word holding the most lights a tile lists. */
    public static final int AT_TILE_LIGHTS = 7;
    /** The header's word holding the grid's columns. */
    public static final int AT_COLUMNS = 8;
    /** The header's word holding the grid's rows. */
    public static final int AT_ROWS = 9;
    /** The header's first word of the grid's rectangle of slopes: least x, least y, most x, most y. */
    public static final int AT_GRID = 10;
    /** The header's first word of the view: its rotation's three columns of three, then its translation. */
    public static final int AT_VIEW = 14;
    /** The header's word holding a frame number, one more each frame the texture is written. */
    public static final int AT_FRAME = 26;

    /** A light's first word of one end, x, y and z, from the light's first word. */
    public static final int LIGHT_FIRST = 0;
    /** A light's word holding its reach. */
    public static final int LIGHT_REACH = 3;
    /** A light's first word of its other end. */
    public static final int LIGHT_SECOND = 4;
    /** A light's word holding its intensity. */
    public static final int LIGHT_INTENSITY = 7;
    /** A light's first word of its colour, linear red, green and blue. */
    public static final int LIGHT_COLOUR = 8;
    /** A light's word holding its fade. */
    public static final int LIGHT_FADE = 11;
    /** A light's first word of the way it faces, zero when it faces every way. */
    public static final int LIGHT_FACING = 12;
    /** A light's word holding the cosine of a spot light's outer cone's half-angle, -1 for any other light. */
    public static final int LIGHT_OUTER_CONE = 15;
    /** A light's word holding the cosine of a spot light's inner cone's half-angle, -1 for any other light. */
    public static final int LIGHT_INNER_CONE = 16;

    /** Below this an sRGB channel is on the straight part of its curve, which it leaves divided by its slope there. */
    private static final float SRGB_LINEAR_BELOW = 0.04045F;
    private static final float SRGB_LINEAR_SLOPE = 12.92F;
    /** The sRGB curve's offset, scale and power above its straight part. */
    private static final float SRGB_OFFSET = 0.055F;
    private static final float SRGB_SCALE = 1.055F;
    private static final float SRGB_POWER = 2.4F;

    private final LightTiles tiles = new LightTiles(TILE_COLUMNS, TILE_ROWS, TILE_LIGHTS, MAX_LIGHTS);
    private final LightVolume volume = new LightVolume();
    private final Vector3f first = new Vector3f();
    private final Vector3f second = new Vector3f();
    private final Vector3f aim = new Vector3f();
    /** The lights written this frame, those reaching anything in front of the camera, in their order. */
    private final List<DrawnLight> written = new ArrayList<>(MAX_LIGHTS);

    /**
     * Writes the whole texture from the buffer's position on: the header, the lights with anything within reach in
     * front of the camera (at most {@link #MAX_LIGHTS}, in the order given, which is their rank) and the tiles
     * listing them; how many lights it wrote. {@code modelView} takes positions relative to the camera, at
     * {@code camera} in the world, into view space; each light's ends are taken relative to the camera in doubles
     * before they become floats, so a light far out keeps its place. {@code frame} goes into the header as the
     * frame's number.
     */
    public int write(ByteBuffer into, Matrix4fc modelView, Vec3 camera, List<? extends DrawnLight> lights, int frame) {
        Words words = new Words(into);
        measure(modelView, camera, lights);
        tiles.lay();
        words.clear();
        writeHeader(words, modelView, written.size(), frame);
        for (int light = 0; light < written.size(); light++) {
            writeLight(words, LIGHTS_AT + light * LIGHT_WORDS, written.get(light), camera);
        }
        writeTiles(words);
        return written.size();
    }

    /** Writes a texture holding no lights and no magic, so that a pack's include gives no light from it. */
    public static void writeNone(ByteBuffer into) {
        new Words(into).clear();
    }

    /**
     * Keeps the lights reaching anything in front of the camera, at most {@link #MAX_LIGHTS}, and hands the tiles the
     * part of the view each reaches, a spot light's held by its cone.
     */
    private void measure(Matrix4fc modelView, Vec3 camera, List<? extends DrawnLight> lights) {
        written.clear();
        tiles.clear();
        for (DrawnLight light : lights) {
            if (written.size() < MAX_LIGHTS
                && LightBlocks.measure(volume, light, modelView, camera, first, second, aim)) {
                written.add(light);
                tiles.add(volume);
            }
        }
    }

    private void writeHeader(Words words, Matrix4fc view, int count, int frame) {
        words.put(AT_MAGIC, MAGIC).put(AT_CONTRACT, CONTRACT).put(AT_COUNT, count);
        words.put(AT_LIGHTS, LIGHTS_AT).put(AT_LIGHT_WORDS, LIGHT_WORDS);
        words.put(AT_TILES, TILES_AT).put(AT_TILE_WORDS, TILE_WORDS).put(AT_TILE_LIGHTS, TILE_LIGHTS);
        words.put(AT_COLUMNS, tiles.columns()).put(AT_ROWS, tiles.rows());
        words.putFloat(AT_GRID, tiles.leastX()).putFloat(AT_GRID + 1, tiles.leastY())
            .putFloat(AT_GRID + 2, tiles.mostX()).putFloat(AT_GRID + 3, tiles.mostY());
        words.putFloats(AT_VIEW, view.m00(), view.m01(), view.m02());
        words.putFloats(AT_VIEW + 3, view.m10(), view.m11(), view.m12());
        words.putFloats(AT_VIEW + 6, view.m20(), view.m21(), view.m22());
        words.putFloats(AT_VIEW + 9, view.m30(), view.m31(), view.m32());
        words.put(AT_FRAME, frame);
    }

    /** One light's words from {@code at}: its ends relative to the camera, its reach, intensity, colour and cones. */
    private static void writeLight(Words words, int at, DrawnLight light, Vec3 camera) {
        words.putFloats(at + LIGHT_FIRST, (float) (light.x1() - camera.x), (float) (light.y1() - camera.y),
            (float) (light.z1() - camera.z));
        words.putFloat(at + LIGHT_REACH, light.reach());
        words.putFloats(at + LIGHT_SECOND, (float) (light.x2() - camera.x), (float) (light.y2() - camera.y),
            (float) (light.z2() - camera.z));
        words.putFloat(at + LIGHT_INTENSITY, light.intensity());
        words.putFloats(at + LIGHT_COLOUR, linear(light.red()), linear(light.green()), linear(light.blue()));
        words.putFloat(at + LIGHT_FADE, light.fade());
        words.putFloats(at + LIGHT_FACING, (float) light.facingX(), (float) light.facingY(), (float) light.facingZ());
        words.putFloat(at + LIGHT_OUTER_CONE, LightBlocks.coneCosine(light, light.coneOuter()));
        words.putFloat(at + LIGHT_INNER_CONE, LightBlocks.coneCosine(light, light.coneInner()));
    }

    /** Every tile's words: its count, then its lights' numbers, a byte each, four to a word. */
    private void writeTiles(Words words) {
        for (int tile = 0; tile < tiles.columns() * tiles.rows(); tile++) {
            int at = TILES_AT + tile * TILE_WORDS;
            words.put(at, tiles.count(tile));
            for (int listed = 0; listed < tiles.count(tile); listed++) {
                words.putByte(at + 1 + listed / Integer.BYTES, listed % Integer.BYTES, tiles.light(tile, listed));
            }
        }
    }

    /** An sRGB channel, 0 to 1, with the sRGB curve taken off: linear light, as packs light in. */
    private static float linear(float srgb) {
        if (srgb <= SRGB_LINEAR_BELOW) {
            return srgb / SRGB_LINEAR_SLOPE;
        }
        return (float) Math.pow((srgb + SRGB_OFFSET) / SRGB_SCALE, SRGB_POWER);
    }

    /** The texture's words in a buffer, from where its position was, written in little-endian order. */
    private static final class Words {
        private final ByteBuffer bytes;
        private final int start;

        Words(ByteBuffer into) {
            bytes = into.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            start = into.position();
        }

        /** Sets every word of the texture to 0. */
        void clear() {
            for (int word = 0; word < BYTES / Integer.BYTES; word++) {
                put(word, 0);
            }
        }

        Words put(int word, int value) {
            bytes.putInt(start + word * Integer.BYTES, value);
            return this;
        }

        Words putFloat(int word, float value) {
            return put(word, Float.floatToRawIntBits(value));
        }

        /** Three floats in a row from that word. */
        Words putFloats(int word, float x, float y, float z) {
            return putFloat(word, x).putFloat(word + 1, y).putFloat(word + 2, z);
        }

        /** Sets one byte of a word, 0 its least significant, to a value from 0 to 255, keeping the rest. */
        void putByte(int word, int place, int value) {
            bytes.put(start + word * Integer.BYTES + place, (byte) value);
        }
    }
}
