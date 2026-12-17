package dev.luminel.render;

import dev.luminel.Luminel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
//? if >=1.21.11 {
//? if <26.4
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.resources.Identifier;
//?} else {
/*import net.minecraft.client.renderer.texture.HttpTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
*///?}

/**
 * The textures mods' quads name, each looked up once a draw, as a mod may register or release its own at any time:
 * one the game's texture manager holds, or else one a resource pack holds, loaded into it as the game loads any. One
 * loaded from a pack is drawn only while a pack holds it, and the game's checkerboard never; quads naming a texture
 * found nowhere draw nothing, and the first few such ids are logged.
 */
final class QuadTextures {
    /** How many ids found nowhere are logged, each once, before one line says no more are. */
    private static final int LOGGED_MISSING = 8;
    private final Function<String, AbstractTexture> lookup;
    /** Each id the quads drawn now name, and its texture, null where found nowhere. */
    private final Map<String, AbstractTexture> thisDraw = new HashMap<>();
    /** The ids found nowhere that were logged, and one more once no more are. */
    private final Set<String> logged = new HashSet<>();
    /** Whether the game's texture manager was found shut to Luminel, which is logged once. */
    private boolean shut;

    /** Looking textures up in the game. */
    QuadTextures() {
        lookup = this::inGame;
    }

    /** Looking textures up by that function, which gives null for one found nowhere. */
    QuadTextures(Function<String, AbstractTexture> lookup) {
        this.lookup = lookup;
    }

    /** The quads, by each one's texture, in runs sharing one; those whose texture is found nowhere are left out. */
    List<QuadRun> runs(List<String> textures) {
        thisDraw.clear();
        List<QuadRun> runs = new ArrayList<>();
        int first = 0;
        while (first < textures.size()) {
            String id = textures.get(first);
            int end = runEnd(textures, first);
            AbstractTexture texture = id == null ? null : found(id);
            if (id == null || texture != null) {
                runs.add(new QuadRun(first, end - first, texture));
            }
            first = end;
        }
        return runs;
    }

    /** Where the run of quads sharing the first's texture ends. */
    private static int runEnd(List<String> textures, int first) {
        int end = first + 1;
        while (end < textures.size() && Objects.equals(textures.get(end), textures.get(first))) {
            end++;
        }
        return end;
    }

    /** The texture of that id in this draw, looked up as first named; null, and logged, where found nowhere. */
    private AbstractTexture found(String id) {
        if (!thisDraw.containsKey(id)) {
            AbstractTexture texture = lookup.apply(id);
            thisDraw.put(id, texture);
            if (texture == null) {
                logMissing(id);
            }
        }
        return thisDraw.get(id);
    }

    /** Logs an id found nowhere, once, for the first {@link #LOGGED_MISSING} such ids; then that no more are. */
    private void logMissing(String id) {
        if (shut || logged.size() > LOGGED_MISSING || !logged.add(id)) {
            return;
        }
        if (logged.size() > LOGGED_MISSING) {
            Luminel.LOGGER.warn("Quads mods draw name more textures that neither the game's texture manager nor a"
                + " resource pack holds; further ones aren't logged");
        } else {
            Luminel.LOGGER.warn("Quads a mod draws name the texture {}, which neither the game's texture manager nor a"
                + " resource pack holds, so they're left out; this is said once for the id", id);
        }
    }

    /**
     * The texture the game holds under that id, or else the one a resource pack holds, loaded; null for neither, for
     * the checkerboard, and for one loaded from a pack none holds any more.
     */
    private AbstractTexture inGame(String id) {
        //? if >=1.21.11 {
        Identifier key = Identifier.parse(id);
        //?} else
        /*ResourceLocation key = ResourceLocation.parse(id);*/
        Minecraft game = Minecraft.getInstance();
        TextureManager manager = game.getTextureManager();
        AbstractTexture held = registered(manager, key);
        if (held == null || fromPacks(held)) {
            if (game.getResourceManager().getResource(key).isEmpty()) {
                return null;
            }
            held = held == null ? manager.getTexture(key) : held;
        }
        return held == registered(manager, MissingTextureAtlasSprite.getLocation()) ? null : held;
    }

    /**
     * Whether the game loaded the texture from resource packs, as it does no mod's own and no skin: on 1.21.1 a skin is
     * a SimpleTexture too, downloaded.
     */
    private static boolean fromPacks(AbstractTexture held) {
        //? if >=26.4 {
        /*// TextureManagerMixin leaves pack providers for inGame to resolve.
        return false;
        *///?} else {
        //? if >=1.21.11 {
        return held instanceof ReloadableTexture;
        //?} else
        /*return held instanceof SimpleTexture && !(held instanceof HttpTexture);*/
        //?}
    }

    /** What the texture manager holds under an id, loading nothing; null where it is shut, which is logged once. */
    //? if >=1.21.11 {
    private AbstractTexture registered(TextureManager manager, Identifier key) {
    //?} else
    /*private AbstractTexture registered(TextureManager manager, ResourceLocation key) {*/
        if (manager instanceof RegisteredTextures opened) {
            return opened.luminel$registered(key);
        }
        if (!shut) {
            shut = true;
            Luminel.LOGGER.warn("Luminel can't read the game's texture manager, as its mixin didn't apply, so mods'"
                + " quads find only textures in resource packs, and those they don't find aren't logged");
        }
        return null;
    }
}
