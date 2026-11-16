package dev.luminel.playtest;

import dev.luminel.api.LightGroup;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;

/**
 * Smooth quartz as a lamp on Create's moving contraptions, lit as the guide tells mods to light theirs: a movement
 * behaviour of Create's, registered for the block, whose client tick sets a leased group following the contraption's
 * pose, the group kept in the tick's context. The play tests build a contraption with one and check its light moves
 * with it. Create is reached by reflection, its behaviour a proxy, as nothing here is compiled against it.
 */
final class ContraptionLamps implements InvocationHandler {
    private static final String BEHAVIOUR = "com.simibubi.create.api.behaviour.movement.MovementBehaviour";
    private static final String REGISTRY = "com.simibubi.create.api.registry.SimpleRegistry";
    private static final String CONTEXT = "com.simibubi.create.content.contraptions.behaviour.MovementContext";
    private static final String CONTRAPTION = "com.simibubi.create.content.contraptions.Contraption";
    /** How far over the middle of its block a lamp's light hangs, in blocks: 1.5 over the block's top. */
    private static final double LIGHT_OVER = 2;
    private static final int LIGHT_COLOUR = 0xFF0000;
    private static final float LIGHT_REACH = 3;
    /** How many ticks a lamp's light outlasts the last tick of its contraption. */
    private static final int LEASE_TICKS = 20;

    /** The context's fields a lamp reads: its level, its block in the contraption, the contraption, and a slot. */
    private final Field world;
    private final Field localPos;
    private final Field contraption;
    private final Field kept;
    private final Field entity;
    /** Whether the lamps are lit; read by the server's tick too, which lights nothing. */
    private volatile boolean lit;

    private ContraptionLamps() throws ReflectiveOperationException {
        Class<?> context = Class.forName(CONTEXT);
        world = context.getField("world");
        localPos = context.getField("localPos");
        contraption = context.getField("contraption");
        kept = context.getField("temporaryData");
        entity = Class.forName(CONTRAPTION).getField("entity");
    }

    /** Registers smooth quartz with Create as a lamp, unlit; once in a game, before a contraption is assembled. */
    static ContraptionLamps register() throws ReflectiveOperationException {
        Class<?> behaviour = Class.forName(BEHAVIOUR);
        ContraptionLamps lamps = new ContraptionLamps();
        Object registry = behaviour.getField("REGISTRY").get(null);
        Class.forName(REGISTRY).getMethod("register", Object.class, Object.class).invoke(registry, Blocks.SMOOTH_QUARTZ,
            Proxy.newProxyInstance(behaviour.getClassLoader(), new Class<?>[] {behaviour}, lamps));
        return lamps;
    }

    /** Lights the lamps from their next tick, or puts them out. */
    void lit(boolean on) {
        lit = on;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
        if (method.getName().equals("tick")) {
            tick(arguments[0]);
            return null;
        }
        if (method.isDefault()) {
            return InvocationHandler.invokeDefault(proxy, method, arguments);
        }
        return switch (method.getName()) {
            case "equals" -> proxy == arguments[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> "the play tests' contraption lamp";
        };
    }

    /** A lamp's tick, as Create calls it on the server and the client: on the client it sets its light, or clears. */
    private void tick(Object context) throws ReflectiveOperationException {
        if (world.get(context) != Minecraft.getInstance().level) {
            return;
        }
        Object before = kept.get(context);
        if (!lit) {
            clear(before);
            return;
        }
        LightGroup light = before instanceof LightGroup group ? group : LuminelApi.owner(ScriptLights.OWNER).group()
            .lease(LEASE_TICKS).follow(new ContraptionPose((Entity) entity.get(contraption.get(context))));
        kept.set(context, light);
        BlockPos pos = (BlockPos) localPos.get(context);
        light.set(List.of(PointLight.at(pos.getX() + 0.5, pos.getY() + 0.5 + LIGHT_OVER, pos.getZ() + 0.5)
            .colour(LIGHT_COLOUR).reach(LIGHT_REACH)));
    }

    private static void clear(Object kept) {
        if (kept instanceof LightGroup light) {
            light.clear();
        }
    }
}
