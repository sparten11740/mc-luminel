package dev.luminel.lightfiles;

import dev.luminel.Luminel;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * Reads the light files of the resource packs in use, every {@code assets/<namespace>/luminel/lights/*.json}
 * (docs/light-files.md), each time the game loads its resources (as it starts, and on F3+T), logging each mistake
 * once with its file and line; and LambDynamicLights' files where one of them says to. The loader's entry point has
 * the game call it.
 */
public final class LightFileLoader implements ResourceManagerReloadListener {
    /** Where in a pack's namespace the files lie, and where they lay while they listed only blocks. */
    static final List<String> FOLDERS = List.of("luminel/lights", "luminel/block_lights");
    private static final String SUFFIX = ".json";
    /** The listener's name among the game's, under Luminel's namespace, where the loader asks for one. */
    public static final String NAME = "light_files";

    /** The mod installed that lights the same items and entities in the game's own light, by id, or null. */
    private final String dynamicLightsMod;
    private BlockLightRules rules = BlockLightRules.NONE;
    private EntityLightRules entityRules = EntityLightRules.NONE;
    private int timesRead;

    public LightFileLoader(String dynamicLightsMod) {
        this.dynamicLightsMod = dynamicLightsMod;
    }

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

    /** The lights of items and entities as last read; another object once they are read again. */
    public EntityLightRules entityRules() {
        return entityRules;
    }

    /** How often the packs have been read, for the play tests to wait on. */
    public int timesRead() {
        return timesRead;
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        timesRead++;
        List<LightFile> files = new ArrayList<>();
        listed(manager, FOLDERS).forEach((id, resource) -> read(id, resource, files));
        files.sort(Comparator.comparingInt((LightFile file) -> file.priority).reversed());
        rules = files.isEmpty() ? BlockLightRules.NONE : new BlockLightRules(files);
        entityRules = files.isEmpty() ? EntityLightRules.NONE : entityRules(manager, files);
        if (files.isEmpty()) {
            return;
        }
        Set<String> unknown = rules.unknown();
        Luminel.LOGGER.info("Light files: {} of the resource packs in use list {} blocks and tags ({} name no block of"
            + " this game), {} items and tags and {} entities and tags", files.size(), rules.listed(), unknown.size(),
            entityRules.itemsListed(), entityRules.entitiesListed());
        Luminel.LOGGER.debug("Block lights naming no block of this game: {}", unknown);
        if (dynamicLightsMod != null && !entityRules.none()) {
            Luminel.LOGGER.warn("Light files: {} is installed and lights held items and entities too, in the game's"
                + " own light, so those the resource packs in use list are lit twice: turn its entity and item"
                + " lights off, or the packs that list them for Luminel", dynamicLightsMod);
        }
    }

    /** The files of those folders in every namespace, by id in the order of their ids. */
    private static TreeMap<String, Resource> listed(ResourceManager manager, List<String> folders) {
        TreeMap<String, Resource> found = new TreeMap<>();
        for (String folder : folders) {
            manager.listResources(folder, id -> id.getPath().endsWith(SUFFIX))
                .forEach((id, resource) -> found.put(id.toString(), resource));
        }
        return found;
    }

    /**
     * The lights of items and entities of those files, with LambDynamicLights' files' where the first of them to say
     * how those are lit says so.
     */
    private static EntityLightRules entityRules(ResourceManager manager, List<LightFile> files) {
        Map<String, List<EntityLightRule>> items = new LinkedHashMap<>();
        Map<String, List<EntityLightRule>> entities = new LinkedHashMap<>();
        EntityLightRule lit = files.stream().map(file -> file.dynamicLights).filter(Objects::nonNull).findFirst()
            .orElse(null);
        if (lit != null) {
            int passedOver = readDynamicLights(manager, DynamicLightsFile.ITEM_FOLDER, true, lit, items)
                + readDynamicLights(manager, DynamicLightsFile.ENTITY_FOLDER, false, lit, entities);
            Luminel.LOGGER.info("Light files: LambDynamicLights' files list {} items and tags and {} entities and"
                + " tags; {} files ask for more than Luminel reads and are passed over", items.size(), entities.size(),
                passedOver);
        }
        return new EntityLightRules(files, items, entities);
    }

    /** Reads LambDynamicLights' files of a folder into {@code into}; how many were passed over. */
    private static int readDynamicLights(ResourceManager manager, String folder, boolean items, EntityLightRule lit,
        Map<String, List<EntityLightRule>> into) {
        int passedOver = 0;
        for (Map.Entry<String, Resource> file : listed(manager, List.of(folder)).entrySet()) {
            if (!readDynamicLights(file.getValue(), items, lit, into)) {
                passedOver++;
                Luminel.LOGGER.debug("Light files: {} of the pack {} is passed over", file.getKey(),
                    file.getValue().sourcePackId());
            }
        }
        return passedOver;
    }

    private static boolean readDynamicLights(Resource resource, boolean items, EntityLightRule lit,
        Map<String, List<EntityLightRule>> into) {
        try (Reader in = resource.openAsReader()) {
            return DynamicLightsFile.read(in, items, lit, into);
        } catch (IOException failure) {
            return false;
        }
    }

    private static void read(String id, Resource resource, List<LightFile> files) {
        String file = id + " of the pack " + resource.sourcePackId();
        try (Reader in = resource.openAsReader()) {
            LightFile read = LightFile.read(in, (line, problem) -> warn(file, line, problem));
            if (read != null) {
                files.add(read);
            }
        } catch (IOException failure) {
            Luminel.LOGGER.warn("Light files: {} could not be read: {}", file, failure.toString());
        }
    }

    private static void warn(String file, int line, String problem) {
        Luminel.LOGGER.warn("Light files: {}, line {}: {}", file, line, problem);
    }
}
