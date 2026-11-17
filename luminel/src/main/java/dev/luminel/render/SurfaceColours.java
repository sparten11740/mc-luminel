package dev.luminel.render;

import com.mojang.blaze3d.platform.NativeImage;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.io.IOException;
import java.io.InputStream;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The palette entry of each block's surface colours ({@link SurfacePalette}), by its state: the faces' mean colours
 * are worked out once a state from its model's quads and their sprites, as the version's {@link BlockSurfaces} hands
 * them over, and a state the game tints takes an entry for each tint it is found with. Only blocks one can run into
 * have colours: a plant or a torch shares its place with whatever stands in it. All is forgotten when the game loads
 * its models again.
 */
final class SurfaceColours {
    /** Takes a model's quads: the face each lies on, its sprite and its tint index, {@link #UNTINTED} for none. */
    interface Quads {
        void quad(Direction facing, TextureAtlasSprite sprite, int tintIndex);
    }

    /** The tint index of a quad the game does not tint. */
    static final int UNTINTED = -1;
    private static final int RGB = 0xFFFFFF;
    /** What a sprite whose pixels cannot be read is kept as. */
    private static final float[] UNREADABLE = new float[0];
    /** A state without colours. */
    private static final State NONE = new State(null, UNTINTED);

    private final SurfacePalette palette;
    private final Map<BlockState, State> states = new IdentityHashMap<>();
    private final Map<TextureAtlasSprite, float[]> sprites = new IdentityHashMap<>();
    private final int[] faces = new int[SurfacePalette.FACES];
    /** The game's models when the states were worked out ({@link BlockSurfaces#models}). */
    private Object models;
    /** Until when this frame may work out states not met before, in nanoseconds, and whether it has worked out one. */
    private long learnUntil;
    private boolean learnt;
    /** Whether a block was of a state not worked out yet ({@link #takeWaiting}). */
    private boolean waiting;

    /** A state's colours, and the entries they have taken in the palette as it is now. */
    private static final class State {
        private final FaceColours colours;
        private final int tintIndex;
        private final Int2IntOpenHashMap entries = new Int2IntOpenHashMap();
        private int generation = -1;

        State(FaceColours colours, int tintIndex) {
            this.colours = colours;
            this.tintIndex = tintIndex;
            entries.defaultReturnValue(-1);
        }
    }

    /** A model's quads gathered into its faces' colours. */
    private final class Gathered implements Quads {
        private final FaceColours colours = new FaceColours();
        private int tintIndex = UNTINTED;
        private boolean unreadable;

        @Override
        public void quad(Direction facing, TextureAtlasSprite sprite, int index) {
            float[] mean = sprites.computeIfAbsent(sprite, SurfaceColours::meanOf);
            if (mean == UNREADABLE) {
                unreadable = true;
                return;
            }
            colours.quad(facing.get3DDataValue(), mean, index != UNTINTED);
            tintIndex = index != UNTINTED && tintIndex == UNTINTED ? index : tintIndex;
        }
    }

    SurfaceColours(SurfacePalette palette) {
        this.palette = palette;
    }

    /**
     * Starts a frame, which may work out states not met before until {@code learnUntil}, in nanoseconds, and at least
     * one; true when the game has loaded its models again and every state is forgotten, for the palette to be cleared.
     */
    boolean frame(long learnUntil) {
        this.learnUntil = learnUntil;
        learnt = false;
        waiting = false;
        Object now = BlockSurfaces.models();
        boolean reloaded = models != null && now != models;
        models = now;
        if (reloaded) {
            states.clear();
            sprites.clear();
        }
        return reloaded;
    }

    /** Whether a block since last asked had a state still to be worked out, so its section is to be read again. */
    boolean takeWaiting() {
        boolean was = waiting;
        waiting = false;
        return was;
    }

    /** The palette entry of a block in that state at that place, {@link SurfacePalette#NONE} for one without. */
    int entry(BlockState state, ClientLevel level, BlockPos pos) {
        State known = states.get(state);
        if (known == null) {
            if (learnt && System.nanoTime() >= learnUntil) {
                waiting = true;
                return SurfacePalette.NONE;
            }
            learnt = true;
            known = workedOut(state);
            states.put(state, known);
        }
        if (known.colours == null) {
            return SurfacePalette.NONE;
        }
        if (known.generation != palette.generation()) {
            known.generation = palette.generation();
            known.entries.clear();
        }
        int tint = known.tintIndex == UNTINTED ? RGB : BlockSurfaces.tint(state, level, pos, known.tintIndex) & RGB;
        int entry = known.entries.get(tint);
        if (entry < 0) {
            known.colours.colours(tint, faces);
            entry = palette.entry(faces);
            known.entries.put(tint, entry);
        }
        return entry;
    }

    /** A state's colours from its model, or {@link #NONE}: a model that fails is another mod's, and has none. */
    private State workedOut(BlockState state) {
        try {
            if (state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty()) {
                return NONE;
            }
            Gathered gathered = new Gathered();
            BlockSurfaces.quads(state, gathered);
            if (gathered.colours.none()) {
                return gathered.unreadable ? ofMapColour(state) : NONE;
            }
            return new State(gathered.colours, gathered.tintIndex);
        } catch (RuntimeException failed) {
            return NONE;
        }
    }

    /** A state whose sprites cannot be read takes the colour the game's maps show it in, on every face. */
    private static State ofMapColour(BlockState state) {
        int colour = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
        if (colour == 0) {
            return NONE;
        }
        float[] mean = FaceColours.mean(new int[] {0xFF000000 | colour});
        FaceColours colours = new FaceColours();
        for (int face = 0; face < SurfacePalette.FACES; face++) {
            colours.quad(face, mean, false);
        }
        return new State(colours, UNTINTED);
    }

    /**
     * A sprite's mean, from the pixels of its texture's file, every frame of an animated one; {@link #UNREADABLE} for
     * a sprite that comes from no such file or shows nothing.
     */
    private static float[] meanOf(TextureAtlasSprite sprite) {
        var file = sprite.contents().name().withPath(path -> "textures/" + path + ".png");
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return UNREADABLE;
        }
        try (InputStream stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
            float[] mean = FaceColours.mean(BlockSurfaces.pixels(image));
            return mean == null ? UNREADABLE : mean;
        } catch (IOException unreadable) {
            return UNREADABLE;
        }
    }
}
