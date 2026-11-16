package dev.luminel.render;

import dev.luminel.api.Light;
import dev.luminel.api.PoseSource;
import dev.luminel.lightfiles.EntityLightRules;
import dev.luminel.lightfiles.EntityLightRules.Given;
import dev.luminel.lights.RecentCost;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The lights resource packs give items and entities ({@link MovingLights}) as the client keeps them for the level the
 * player is in: once a client tick, while the packs in use list any and a backend draws, the entities within {@link
 * #RANGE} blocks of the camera are looked at, at most {@link #MOST_LOOKED_AT} of them, and each that is listed, holds
 * a listed item in a hand or is one dropped is lit with one light, the farthest reaching of those. The light follows
 * its entity every frame. Without such a pack nothing is looked at or kept.
 */
public final class LevelEntityLights {
    /** How far from the camera, in blocks, an entity is lit. */
    public static final double RANGE = 64;
    /** The most entities looked at a tick, in the order the level keeps them. */
    public static final int MOST_LOOKED_AT = 2048;
    /** How far up an entity, as a share of its height, the light of what it holds lies: about its hands. */
    private static final double HELD_HEIGHT = 0.6;
    /** How far over a dropped item's feet its light lies, in blocks: clear of the ground it rests on. */
    private static final double DROPPED_HEIGHT = 0.5;
    private static final Given[] NOTHING = {};

    /** The packs' lights of items and entities as last read. */
    private final Supplier<EntityLightRules> packs;
    private EntityLightRules rules = EntityLightRules.NONE;
    /** The entities lit, or null while nothing is kept. */
    private MovingLights<Entity> lights;
    private ClientLevel level;
    /** Whether a client tick has passed since the entities were last looked at. */
    private boolean ticked;
    private int lookedAt;
    /** How many of the nearest lights cast shadows, or below 0 for as many as {@link MovingLights} says. */
    private int mostShadowed = -1;
    /** What looking at the entities cost a frame of late. */
    private final RecentCost cost = new RecentCost();

    public LevelEntityLights(Supplier<EntityLightRules> packs) {
        this.packs = packs;
    }

    /** Takes its lights away and forgets the level left, so a frame in the next level places them afresh. */
    public void leaveLevel() {
        if (lights != null) {
            lights.clear();
            lights = null;
        }
        level = null;
    }

    /** A client tick: the entities are looked at again before the next frame. */
    public void tick() {
        ticked = true;
    }

    /** A frame seen from {@code camera} in {@code level}, with a backend {@code drawing} or none. */
    public void frame(boolean drawing, ClientLevel level, Vec3 camera) {
        EntityLightRules read = packs.get();
        boolean kept = drawing && level != null && !read.none();
        if (lights != null && (!kept || read != rules || level != this.level)) {
            lights.clear();
            lights = null;
        }
        if (level != this.level) {
            read.forgetResolved();
        }
        rules = read;
        this.level = level;
        if (!kept) {
            return;
        }
        long started = System.nanoTime();
        if (lights == null) {
            lights = new MovingLights<>(LevelEntityLights::pose);
            lights.mostShadowed(mostShadowed < 0 ? MovingLights.MOST_SHADOWED : mostShadowed);
            ticked = true;
        }
        if (ticked) {
            ticked = false;
            look(camera);
        }
        cost.add(System.nanoTime() - started);
    }

    /** Has that many of the nearest lights cast shadows, for measuring what they cost; below 0 for the usual. */
    public void mostShadowed(int most) {
        mostShadowed = most;
        if (lights != null) {
            lights.mostShadowed(most < 0 ? MovingLights.MOST_SHADOWED : most);
        }
    }

    /** What is listed, found and lit and what it cost a frame of late, for the status. */
    public String report() {
        String listed = rules.itemsListed() + " items and tags and " + rules.entitiesListed()
            + " entities and tags listed";
        return lights == null ? listed : String.format(Locale.ROOT, "%s, %d entities looked at, %d found lit, %d"
            + " lights placed, %s", listed, lookedAt, lights.found(), lights.placed(), cost);
    }

    private void look(Vec3 camera) {
        lights.begin();
        lookedAt = 0;
        for (Entity entity : level.entitiesForRendering()) {
            if (lookedAt == MOST_LOOKED_AT) {
                break;
            }
            lookedAt++;
            double distance = entity.distanceToSqr(camera);
            if (distance <= RANGE * RANGE) {
                consider(entity, distance);
            }
        }
        lights.place();
    }

    /** Offers an entity with its light if it has one: its own or that of what it holds or is, the farther reaching. */
    private void consider(Entity entity, double distance) {
        Given[] own = rules.of(entity.getType());
        Given[] held = NOTHING;
        Given[] other = NOTHING;
        if (entity instanceof LivingEntity living) {
            held = rules.of(living.getMainHandItem().getItem());
            other = rules.of(living.getOffhandItem().getItem());
        } else if (entity instanceof ItemEntity dropped) {
            held = rules.of(dropped.getItem().getItem());
        }
        if (own.length + held.length + other.length == 0 || entity.isSpectator()) {
            return;
        }
        int conditions = conditions(entity);
        Given ownLight = first(own, conditions);
        Given carried = farther(first(held, conditions), first(other, conditions));
        if (carried != null && farther(ownLight, carried) == carried) {
            double height = entity instanceof LivingEntity ? entity.getBbHeight() * HELD_HEIGHT : DROPPED_HEIGHT;
            lights.offer(entity, carried.light(), 0, height, 0, distance);
        } else if (ownLight != null) {
            double[] at = ownLight.at();
            lights.offer(entity, ownLight.light(), at == null ? 0 : at[0],
                at == null ? entity.getBbHeight() / 2 : at[1], at == null ? 0 : at[2], distance);
        }
    }

    private static int conditions(Entity entity) {
        return (entity.isOnFire() ? EntityLightRules.ON_FIRE : 0)
            | (entity.isUnderWater() ? EntityLightRules.IN_WATER : 0)
            | (entity.isCurrentlyGlowing() ? EntityLightRules.GLOWING : 0);
    }

    /** The first of those lights that holds for an entity of which those conditions are so, or null. */
    private static Given first(Given[] given, int conditions) {
        for (Given one : given) {
            if (one.holds(conditions)) {
                return one;
            }
        }
        return null;
    }

    /** The light reaching farther of two, either of which may be null. */
    private static Given farther(Given one, Given other) {
        if (one == null || other == null) {
            return one == null ? other : one;
        }
        return reach(other.light()) > reach(one.light()) ? other : one;
    }

    private static float reach(Light light) {
        return light.reach() * light.intensity();
    }

    /** An entity's group's pose: where the entity is drawn this frame, moved by the offset; hidden once it is gone. */
    private static PoseSource pose(Entity entity, double[] offset) {
        return (partialTick, into) -> {
            if (entity.isRemoved()) {
                return false;
            }
            Vec3 at = entity.getPosition(partialTick);
            into.translation(at.x + offset[0], at.y + offset[1], at.z + offset[2]);
            return true;
        };
    }
}
