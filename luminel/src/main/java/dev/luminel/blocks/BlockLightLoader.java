package dev.luminel.blocks;

import dev.luminel.Luminel;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * Reads the block lights of the resource packs in use, every {@code assets/<namespace>/luminel/block_lights/*.json}
 * (docs/block-lights.md), each time the game loads its resources (as it starts, and on F3+T), logging each mistake
 * once with its file and line. The loader's entry point has the game call it.
 */
public final class BlockLightLoader implements ResourceManagerReloadListener {
    /** Where in a pack's namespace the files lie. */
    static final String FOLDER = "luminel/block_lights";
    private static final String SUFFIX = ".json";
    /** The listener's name among the game's, under Luminel's namespace, where the loader asks for one. */
    public static final String NAME = "block_lights";

    private BlockLightRules rules = BlockLightRules.NONE;
    private int timesRead;

    /**
     * Reads the packs in use now, and from now on whenever the game loads its resources: for a loader that lets the
     * game's resource manager be told of a listener once the client has started.
     */
    public void start() {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        if (manager instanceof ReloadableResourceManager reloaded) {
            reloaded.registerReloadListener(this);
        }
        onResourceManagerReload(manager);
    }

    /** The block lights as last read; another object once they are read again. */
    public BlockLightRules rules() {
        return rules;
    }

    /** How often the packs have been read, for the play tests to wait on. */
    public int timesRead() {
        return timesRead;
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        timesRead++;
        TreeMap<String, Resource> found = new TreeMap<>();
        manager.listResources(FOLDER, id -> id.getPath().endsWith(SUFFIX))
            .forEach((id, resource) -> found.put(id.toString(), resource));
        List<BlockLightFile> files = new ArrayList<>();
        found.forEach((id, resource) -> read(id, resource, files));
        files.sort(Comparator.comparingInt((BlockLightFile file) -> file.priority).reversed());
        rules = files.isEmpty() ? BlockLightRules.NONE : new BlockLightRules(files);
        if (!files.isEmpty()) {
            Set<String> unknown = rules.unknown();
            Luminel.LOGGER.info("Block lights: {} blocks and tags listed by {} files of the resource packs in use; {}"
                + " name no block of this game", rules.listed(), files.size(), unknown.size());
            Luminel.LOGGER.debug("Block lights naming no block of this game: {}", unknown);
        }
    }

    private static void read(String id, Resource resource, List<BlockLightFile> files) {
        String file = id + " of the pack " + resource.sourcePackId();
        try (Reader in = resource.openAsReader()) {
            BlockLightFile read = BlockLightFile.read(in, (line, problem) -> warn(file, line, problem));
            if (read != null) {
                files.add(read);
            }
        } catch (IOException failure) {
            Luminel.LOGGER.warn("Block lights: {} could not be read: {}", file, failure.toString());
        }
    }

    private static void warn(String file, int line, String problem) {
        Luminel.LOGGER.warn("Block lights: {}, line {}: {}", file, line, problem);
    }
}
