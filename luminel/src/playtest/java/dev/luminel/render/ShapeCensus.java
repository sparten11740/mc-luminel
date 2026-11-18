package dev.luminel.render;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Every block state the game registers, named by shape as Luminel's grids name them, for the play tests: how many
 * shapes, the most open points any keeps, which blocks' open part wraps their shape, and why a block lets light through
 * whole. In the play tests' source set, beside the classes it reads, so the jar holds none of it.
 */
public final class ShapeCensus {
    /** A block some of whose states wrap their shape: how many do, of how many, and the values only those share. */
    public record Wrapping(String block, int wrapping, int states, String by) {
    }

    /**
     * What the walk found: states walked, shapes named and the most that can be, the most points a shape keeps and the
     * cap, wrapping blocks.
     */
    public record Census(int states, int shapes, int mostShapes, int mostPoints, int cap, List<Wrapping> wrapping) {
    }

    private ShapeCensus() {
    }

    /** Walks every registered block state through a grid's shapes of its own. */
    public static Census walk() {
        BlockShapes shapes = new BlockShapes();
        ShapedBlocks shaped = new ShapedBlocks(shapes);
        Map<String, List<BlockState>> wraps = new TreeMap<>();
        Set<Integer> named = new TreeSet<>();
        List<BlockState> states = BuiltInRegistries.BLOCK.stream()
            .flatMap(block -> block.getStateDefinition().getPossibleStates().stream()).toList();
        int most = 0;
        for (BlockState state : states) {
            int name = shaped.of(state);
            if (name != BlockShapes.NONE) {
                named.add(name);
                most = Math.max(most, mostPoints(shapes, name));
            }
            if (name != BlockShapes.NONE && shapes.wraps(name)) {
                wraps.computeIfAbsent(idOf(state.getBlock()), id -> new ArrayList<>()).add(state);
            }
        }
        List<Wrapping> wrapping = new ArrayList<>();
        wraps.forEach((id, wrapped) -> wrapping.add(wrappingOf(id, wrapped)));
        return new Census(states.size(), named.size(), BlockShapes.MOST, most, BlockShapes.MOST_POINTS, wrapping);
    }

    /**
     * Why every state of a block lets light through whole, in one line, or what stops it: a full or wholly dimming
     * block, a shape, or light dimmed in part.
     */
    public static String whyItPasses(Block block) {
        ShapedBlocks shaped = new ShapedBlocks(new BlockShapes());
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            if (Occluders.stopsLight(state) || shaped.of(state) != BlockShapes.NONE || LightRules.dims(state) > 0) {
                return "stops light: " + state;
            }
        }
        BlockState state = block.defaultBlockState();
        return "passes whole: " + (state.canOcclude() ? "it occludes, but the light engine asks no shape of it"
            : "it occludes nothing, so the light engine asks no shape of it") + ", and it dims light by none";
    }

    /** The most open points a shape keeps in any of its lists: its own and, for one that wraps, each side's. */
    private static int mostPoints(BlockShapes shapes, int name) {
        int most = shapes.openPoints(name).length;
        for (int side = 0; shapes.wraps(name) && side < BlockShapes.SIDES; side++) {
            most = Math.max(most, shapes.sidePoints(name, side).length);
        }
        return most;
    }

    /** A wrapping block's entry: its wrapping states and the property values they share that its other states lack. */
    private static Wrapping wrappingOf(String id, List<BlockState> wrapped) {
        Map<String, String> shared = new HashMap<>(valuesOf(wrapped.getFirst()));
        wrapped.forEach(state -> shared.entrySet().retainAll(valuesOf(state).entrySet()));
        List<BlockState> all = wrapped.getFirst().getBlock().getStateDefinition().getPossibleStates();
        shared.entrySet().removeIf(value -> all.stream()
            .allMatch(other -> value.getValue().equals(valuesOf(other).get(value.getKey()))));
        String by = String.join(",", new TreeMap<>(shared).entrySet().stream()
            .map(value -> value.getKey() + "=" + value.getValue()).toList());
        return new Wrapping(id, wrapped.size(), all.size(), by);
    }

    /** A state's property values by name, as text. */
    private static Map<String, String> valuesOf(BlockState state) {
        Map<String, String> values = new HashMap<>();
        for (Property<?> property : state.getProperties()) {
            values.put(property.getName(), valueOf(state, property));
        }
        return values;
    }

    /** A state's value of a property, as the game writes it. */
    private static <T extends Comparable<T>> String valueOf(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    /** A block's registry id, as text. */
    private static String idOf(Block block) {
        return String.valueOf(BuiltInRegistries.BLOCK.getKey(block));
    }
}
