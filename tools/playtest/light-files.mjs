// The checks of light files (docs/light-files.md): resource packs giving blocks, held and dropped items and entities
// lights, read again as the game loads its resources, and the lights coming back after a portal.
import { existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, REPLY_SECONDS, send } from "../blockpilot.mjs";
import { minecraftAtLeast, runDir, TREE } from "../nodes.mjs";
import {
  CAMERA_HEIGHT, change, layPad, onPad, over, PAD_HALF, photograph, pos, read, SETTLE, STILL,
} from "./pad.mjs";
import { expect, logMark, loggedSince, RUN, WORLD_SECONDS } from "./run.mjs";

// Luminel's built-in pack, by part of its id, and the checks' own pack, outranking it, known by its description.
export const VANILLA_PACK = "colored_vanilla_lights";
const TEST_PACK = "luminel-test-lights";
const TEST_PACK_DESCRIPTION = "Luminel's play tests";
// The block read, a soul lantern on the pad's center, and how far east of it the pad is read, in blocks.
const LISTED_BLOCK = "soul_lantern";
const LISTED_SPOT_EAST = 1.5;
// How much bluer than red a pack's blue light must leave a spot (cyan raises green too, so tint says little), and how
// much redder its red one, 0-255.
const BLUER = 30;
const REDDER = 20;
// How long the game may take to load its resources again, in tries a second apart.
const RELOAD_TRIES = 60;
// How long shaders loaded again may take to be drawn by.
const SHADERS_SETTLE = "40t";
// How long what a pack lists may take to be found round the camera and drawn.
const FOUND_SETTLE = "80t";
// What the entity-lights pack lists, an item lit blue and an entity red, of a reach leaving the far spot dark; how
// far east of the thing lit the pad is read; how far east the armor stand is moved, in blocks; and the tag the
// checks' entities carry. The least each light must tint its spot is LIT's 40 before the falloff of 19 November times
// the least share of its strength a light keeps there since (0.25, the held item's), as the far spot holds the reach.
const LISTED_ITEM = "stick";
const LISTED_ENTITY = "armor_stand";
const MOVING_REACH = 5;
const MOVING_LIT = 10;
const MOVING_SPOT_EAST = 1.2;
const ENTITY_MOVE = 7;
const TEST_TAG = "luminel_test";
// Where the level-change check takes the player in the nether: onto its bedrock roof, clear of every block.
const NETHER_ROOF = "8 128 8";

// The glowing blocks the screenshots show, in two rows across the pad, so far apart and so far north and south of its
// center, and where the camera stands for them, east, up and south of the center.
const GLOWING_ROWS = [
  ["torch", "soul_lantern", "glowstone", "sea_lantern", "end_rod", "verdant_froglight", "redstone_torch"],
  ["pearlescent_froglight", "amethyst_cluster", "soul_campfire", "candle[candles=4,lit=true]", "shroomlight",
    "crying_obsidian", "copper_bulb[lit=true]"],
];
const GLOWING_APART = 2;
const GLOWING_ROW_OFF = 3;
const GLOWING_CAMERA = [0, 7, 13];
// The night scene the screenshots show round the pad's center: the mobs (hostile ones need a difficulty above
// peaceful), the pool the glow squid floats in, one block deep over the pad's concrete, the dropped items, the camera.
const NIGHT_MOBS = [
  { mob: "blaze", at: [-5, 1, -3], nbt: "NoAI:1b" },
  { mob: "magma_cube", at: [5, 0, -4], nbt: "NoAI:1b,Size:1" },
  { mob: "zombie", at: [5, 0, 2], nbt: "NoAI:1b,HasVisualFire:1b" },
  { mob: "allay", at: [0, 2, -5], nbt: "NoAI:1b,NoGravity:1b" },
  { mob: "glow_squid", at: [-4.5, -0.9, 2.5], nbt: "NoAI:1b,NoGravity:1b" },
];
const NIGHT_POOL = [[-6, -1, 1], [-4, -1, 3]];
const NIGHT_DROPPED = [["torch", [1.5, 0.2, 3]], ["soul_torch", [2.5, 0.2, 4]], ["glowstone", [-1.5, 0.2, 4]]];
const NIGHT_CAMERA = [0, 5, 11];

/** How much bluer than red a reading is, 0-255. */
function blueOverRed(region) {
  return Math.round(region.b - region.r);
}

/** A pack of the checks' own, by its folder in the run folder; refused where a pack of its name there is not theirs. */
export function testPackFolder(node, name = TEST_PACK, description = TEST_PACK_DESCRIPTION) {
  const folder = join(runDir(node), "resourcepacks", name);
  const meta = join(folder, "pack.mcmeta");
  if (existsSync(folder) && !(existsSync(meta) && readFileSync(meta, "utf8").includes(description))) {
    throw new Error(`${folder} is not the checks' own pack, and they would replace it and then delete it: move it `
      + "out of the run folder first");
  }
  return folder;
}

/** Writes a pack's pack.mcmeta into its folder, for every version the nodes play. */
export function writePackMeta(folder, description) {
  mkdirSync(folder, { recursive: true });
  writeFileSync(join(folder, "pack.mcmeta"), JSON.stringify({ pack: { description,
    pack_format: 15, supported_formats: [15, 999], min_format: 15, max_format: 999 } }));
}

/**
 * Has `read` do its readings with a shader's include changed by a pack of that name, each `from` in it to `to`; the
 * pack gone after.
 */
export function withShader(node, { pack, file, from, to }, read) {
  const about = "Luminel's play tests: a shader changed";
  const folder = testPackFolder(node, pack, about);
  const include = join("assets", "luminel", "shaders", "include");
  const shader = readFileSync(join(TREE, "src", "main", "resources", include, file), "utf8");
  if (!shader.includes(from)) {
    throw new Error(`${file} no longer holds ${from}, which the pack ${pack} changes`);
  }
  mkdirSync(join(folder, include), { recursive: true });
  writePackMeta(folder, about);
  writeFileSync(join(folder, include, file), shader.replaceAll(from, () => to));
  try {
    loadingResources(node, `luminel:packs on ${pack}`);
    must(node, `wait ${SHADERS_SETTLE}`);
    read();
  } finally {
    loadingResources(node, `luminel:packs off ${pack}`);
    send(node, `wait ${SHADERS_SETTLE}`);
    rmSync(folder, { recursive: true, force: true });
  }
}

/** Writes the checks' pack into its folder with a light file of that name and text. */
function writePack(folder, file, text) {
  const lights = join(folder, "assets", "luminel_test", "luminel", "lights");
  mkdirSync(lights, { recursive: true });
  writePackMeta(folder, TEST_PACK_DESCRIPTION);
  writeFileSync(join(lights, file), text);
}

/** Writes the block-lights pack, giving the listed block a light as written. */
function writeTestPack(folder, light) {
  writePack(folder, "test.json", `{\n  "format_version": 1,\n  "priority": 10,\n`
    + `  "luminel:block_lights": {\n    "minecraft:${LISTED_BLOCK}": ${light}\n  }\n}\n`);
}

/** Writes the entity-lights pack, giving the listed item and entity a light each. */
function writeMovingPack(folder) {
  writePack(folder, "moving.json", JSON.stringify({ format_version: 1, priority: 10,
    "luminel:item_lights": { [`minecraft:${LISTED_ITEM}`]: { light_color: "#2040FF", reach: MOVING_REACH } },
    "luminel:entity_lights": { [`minecraft:${LISTED_ENTITY}`]: { light_color: "#FF2020", reach: MOVING_REACH } },
  }, null, 2));
}

/** How many lights a status report says are placed. */
function lightsPlaced(report) {
  return Number(/(\d+) lights placed/.exec(report)?.[1] ?? 0);
}

/** Waits until luminel:status says of the block lights what is asked, as the game loads its resources; whether so. */
function blockLightsSay(node, asked) {
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    if (asked(must(node, "wait 20t; luminel:status").block_lights)) {
      return true;
    }
  }
  return false;
}

/** Waits until luminel:status says so many lights are placed for items and entities; whether it does. */
function movingLightsPlaced(node, count) {
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    if (lightsPlaced(must(node, "wait 5t; luminel:status").entity_lights) === count) {
      return true;
    }
  }
  return false;
}

/** Runs a step that has the game load its resources, and waits until the packs' lights are read again. */
export function loadingResources(node, step) {
  const before = must(node, "luminel:status").block_lights_read;
  must(node, step);
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    if (must(node, "wait 20t; luminel:status").block_lights_read > before) {
      return;
    }
  }
  throw new Error(`the game did not load its resources again after ${step}`);
}

/** A step putting an item of the game's, or air, in the player's hand. */
function holds(hand, item) {
  return `server item replace entity @p weapon.${hand} with minecraft:${item}`;
}

/** A step summoning something at a place from the pad's center, tagged so that the check can take it away. */
function summon(center, entity, at, nbt) {
  const [x, y, z] = at.map((off, axis) => Number((center[axis] + off).toFixed(2)));
  return `server summon minecraft:${entity} ${x} ${y} ${z} {${nbt ? `${nbt},` : ""}Tags:["${TEST_TAG}"]}`;
}

/** Item stacks used a byte called Count before the component format. */
export function itemStack(node, item) {
  const count = minecraftAtLeast(node, "1.20.5") ? "count:1" : "Count:1b";
  return `{id:"minecraft:${item}",${count}}`;
}

/** A dropped item that stays where it is, as an item entity's data. */
function droppedItem(node, item) {
  return `Item:${itemStack(node, item)},PickupDelay:32767,Age:-32768,NoGravity:1b`;
}

/** Keeps screenshots, when the run keeps them, of vanilla's glowing blocks on the pad, the built-in pack off and on. */
function photographGlowingBlocks(node, center) {
  if (!RUN.shots) {
    return;
  }
  const [x, y, z] = center.map(Math.floor);
  const south = (row) => (row === 0 ? -GLOWING_ROW_OFF : GLOWING_ROW_OFF);
  const places = GLOWING_ROWS.flatMap((blocks, row) => blocks.map((block, along) => ({ block,
    at: [x + (along - (blocks.length - 1) / 2) * GLOWING_APART, y, z + south(row)] })));
  try {
    places.forEach(({ block, at }) => send(node, `?server setblock ${at.join(" ")} minecraft:${block}`));
    must(node, `camera at ${pos(GLOWING_CAMERA.map((off, axis) => center[axis] + off))} look ${pos(center)}; `
      + `wait ${FOUND_SETTLE}`);
    photograph(node, "block-lights-off");
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    blockLightsSay(node, (report) => lightsPlaced(report) === places.length);
    must(node, `wait ${FOUND_SETTLE}`);
    console.log(`    ${must(node, "luminel:status").block_lights}`);
    photograph(node, "block-lights-on");
  } finally {
    places.forEach(({ at }) => send(node, `?server setblock ${at.join(" ")} minecraft:air`));
  }
}

/**
 * Keeps screenshots, when the run keeps them, of a night scene on the pad (the player with a torch, mobs that glow or
 * burn, a glow squid in a pool, dropped torches): the built-in pack off, on, and seen as the player, torch in hand.
 */
function photographNightScene(node, center) {
  if (!RUN.shots) {
    return;
  }
  const [x, y, z] = center.map(Math.floor);
  const pool = NIGHT_POOL.map(([east, up, south]) => `${x + east} ${y + up} ${z + south}`).join(" ");
  const floor = NIGHT_POOL.map(([east, up, south]) => `${x + east} ${y + up - 1} ${z + south}`).join(" ");
  try {
    must(node, `server difficulty easy; server fill ${floor} minecraft:white_concrete; `
      + `server fill ${pool} minecraft:water`);
    NIGHT_MOBS.forEach(({ mob, at, nbt }) => must(node, summon(center, mob, at, nbt)));
    NIGHT_DROPPED.forEach(([item, at]) => must(node, summon(center, "item", at, droppedItem(node, item))));
    must(node, `server tp @p ${pos(center).replaceAll(",", " ")} 180 0; ${holds("mainhand", "torch")}; `
      + `camera at ${pos(NIGHT_CAMERA.map((off, axis) => center[axis] + off))} look ${pos(over(center, 1))}; `
      + `wait ${FOUND_SETTLE}`);
    photograph(node, "entity-lights-off");
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    movingLightsPlaced(node, NIGHT_MOBS.length + NIGHT_DROPPED.length + 1);
    must(node, `wait ${FOUND_SETTLE}`);
    console.log(`    ${must(node, "luminel:status").entity_lights}`);
    photograph(node, "entity-lights-on");
    must(node, `camera reset; wait ${SETTLE}`);
    photograph(node, "entity-lights-held");
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?server kill @e[tag=${TEST_TAG}]; ?${holds("mainhand", "air")}`);
    send(node, `?server kill @e[type=item,distance=..64]; ?server difficulty peaceful; `
      + `?server fill ${pool} minecraft:white_concrete`);
  }
}

function checkBlockLights(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const spots = { beside: onPad(center, LISTED_SPOT_EAST, 0) };
  const placed = (count) => (report) => lightsPlaced(report) === count;
  const pack = testPackFolder(node);
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    must(node, `server setblock ${x} ${y} ${z} minecraft:${LISTED_BLOCK}`);
    const off = read(node, `wait ${FOUND_SETTLE}`, spots);
    expect(lightsPlaced(must(node, "luminel:status").block_lights) === 0,
      "with no pack listing blocks, no light is placed for one", must(node, "luminel:status").block_lights);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(blockLightsSay(node, placed(1)), "the built-in pack on, the soul lantern is given a light",
      must(node, "luminel:status").block_lights);
    const on = read(node, `wait ${FOUND_SETTLE}`, spots);
    expect(blueOverRed(on.beside) - blueOverRed(off.beside) >= BLUER,
      "the built-in pack on, a soul lantern turns the pad beside it blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(on.beside)} with it`);
    writeTestPack(pack, `{ "light_color": "#FF2020" }`);
    loadingResources(node, `luminel:packs on ${TEST_PACK}`);
    const red = read(node, `wait ${FOUND_SETTLE}`, spots);
    expect(change(off, red, "beside", "r") >= REDDER, "a pack outranking the built-in one turns the pad red",
      `redness ${change(off, red, "beside", "r")} over the game's light alone`);
    writeTestPack(pack, `{ "light_color": "#2040FF" }`);
    loadingResources(node, "luminel:packs reload");
    const blue = read(node, `wait ${FOUND_SETTLE}`, spots);
    expect(blueOverRed(blue.beside) - blueOverRed(off.beside) >= BLUER,
      "its file changed and the resources loaded again, blue", `blue over red ${blueOverRed(blue.beside)}`);
    writeTestPack(pack, `{\n      "light_color": "no color"\n    }`);
    const mark = logMark(node);
    loadingResources(node, "luminel:packs reload");
    const told = loggedSince(node, mark)
      .some((line) => line.includes(`${TEST_PACK}, line 6:`) && line.includes("light_color"));
    expect(told, "a mistake in a pack's file is logged with the file and its line");
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    expect(blockLightsSay(node, placed(0)), "with the packs off again, no light is placed",
      must(node, "luminel:status").block_lights);
    const back = read(node, `wait ${FOUND_SETTLE}`, spots);
    expect(Math.abs(blueOverRed(back.beside) - blueOverRed(off.beside)) <= STILL,
      "with the packs off again, the pad is as the game lights it",
      `blue over red ${blueOverRed(back.beside)}, ${blueOverRed(off.beside)} before`);
    photographGlowingBlocks(node, center);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    send(node, `?server setblock ${x} ${y} ${z} minecraft:air`);
    rmSync(pack, { recursive: true, force: true });
  }
}

function checkEntityLights(node, start) {
  const center = layPad(node, start);
  const spots = { beside: onPad(center, MOVING_SPOT_EAST, 0),
    moved: onPad(center, ENTITY_MOVE - MOVING_SPOT_EAST, 0) };
  const [x, y, z] = pos(center).split(",");
  const home = start.join(" ");
  const pack = testPackFolder(node);
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    const off = read(node, `server tp @p ${x} ${y} ${z} 0 0; ${holds("mainhand", "soul_torch")}; wait ${SETTLE}`,
      spots);
    expect(movingLightsPlaced(node, 0), "with no pack listing items, no light is placed for a held one",
      must(node, "luminel:status").entity_lights);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(movingLightsPlaced(node, 1), "the built-in pack on, the soul torch the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const torch = read(node, "", spots);
    expect(blueOverRed(torch.beside) - blueOverRed(off.beside) >= BLUER,
      "the built-in pack on, a held soul torch turns the pad round the player blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(torch.beside)} with it`);
    must(node, `luminel:packs off ${VANILLA_PACK}; ${holds("mainhand", LISTED_ITEM)}`);
    writeMovingPack(pack);
    loadingResources(node, `luminel:packs on ${TEST_PACK}`);
    expect(movingLightsPlaced(node, 1), "a pack listing an item, the one the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const held = read(node, "", spots);
    expect(change(off, held, "beside", "b") >= MOVING_LIT && Math.abs(change(off, held, "moved", "b")) <= STILL,
      "a listed item in the player's hand lights the pad round them in its color, and not past its reach",
      `blueness ${change(off, held, "beside", "b")} beside, ${change(off, held, "moved", "b")} far off`);
    const other = read(node, `${holds("mainhand", "air")}; ${holds("offhand", LISTED_ITEM)}`, spots);
    expect(change(off, other, "beside", "b") >= MOVING_LIT, "held in the other hand, it lights the pad as well",
      `blueness ${change(off, other, "beside", "b")}`);
    must(node, `${holds("offhand", "air")}; server tp @p ${home} 0 0`);
    expect(movingLightsPlaced(node, 0), "the item put away, its light is taken away",
      must(node, "luminel:status").entity_lights);
    const stand = read(node, summon(center, LISTED_ENTITY, [0, 0, 0], "NoGravity:1b,Invisible:1b"), spots);
    expect(change(off, stand, "beside", "r") >= MOVING_LIT && Math.abs(change(off, stand, "moved", "r")) <= STILL,
      "a listed entity lights the pad round it in its color",
      `redness ${change(off, stand, "beside", "r")} beside, ${change(off, stand, "moved", "r")} far off`);
    const moved = read(node, `server tp @e[tag=${TEST_TAG}] ${Number(x) + ENTITY_MOVE} ${y} ${z}`, spots);
    expect(change(off, moved, "moved", "r") >= MOVING_LIT && Math.abs(change(off, moved, "beside", "r")) <= STILL,
      "moved, its light goes with it", `redness ${change(off, moved, "moved", "r")} where it is now, `
      + `${change(off, moved, "beside", "r")} where it was`);
    must(node, `server kill @e[tag=${TEST_TAG}]`);
    const dropped = read(node, summon(center, "item", [0, 0.2, 0], droppedItem(node, LISTED_ITEM)), spots);
    expect(change(off, dropped, "beside", "b") >= MOVING_LIT,
      "a listed item dropped on the pad lights it in its color",
      `blueness ${change(off, dropped, "beside", "b")}`);
    must(node, `luminel:packs off ${TEST_PACK}`);
    expect(movingLightsPlaced(node, 0), "with the packs off again, no light is placed",
      must(node, "luminel:status").entity_lights);
    const back = read(node, "", spots);
    expect(Math.abs(change(off, back, "beside", "b")) <= STILL, "with the packs off again, the pad is as it was",
      `blueness ${change(off, back, "beside", "b")}`);
    must(node, `server kill @e[tag=${TEST_TAG}]`);
    photographNightScene(node, center);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    send(node, `?server kill @e[tag=${TEST_TAG}]; ?${holds("mainhand", "air")}; ?${holds("offhand", "air")}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

/** Takes the player into a dimension at a place, and waits until the client has the level and its chunks round them. */
function travel(node, dimension, place) {
  must(node, `camera reset; server execute in minecraft:${dimension} run tp @p ${place} 0 0; wait 40t; `
    + `settle timeout=${WORLD_SECONDS}s`, WORLD_SECONDS + REPLY_SECONDS);
}

/**
 * The trip from the overworld to the nether and back, which alone turns the sky's yield off and on in a session, the
 * pad shut in from the moon, whose light would yield to the torch's.
 */
function checkLevelChange(node, start) {
  const center = layPad(node, start);
  const spots = { beside: onPad(center, MOVING_SPOT_EAST, 0) };
  const pad = pos(center).replaceAll(",", " ");
  const camera = `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${SETTLE}`;
  const [x, y, z] = center.map(Math.floor);
  const shut = (block, from) => `?server fill ${x - PAD_HALF - 1} ${y + from} ${z - PAD_HALF - 1} ${x + PAD_HALF + 1} `
    + `${y + CAMERA_HEIGHT + 2} ${z + PAD_HALF + 1} minecraft:${block}${from < 0 ? " hollow" : ""}`;
  send(node, shut("white_concrete", -1));
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}`);
    const off = read(node, `server tp @p ${pad} 0 0; ${holds("mainhand", "soul_torch")}; wait ${SETTLE}`, spots);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(movingLightsPlaced(node, 1), "the built-in pack on, the soul torch the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const before = read(node, "", spots);
    expect(blueOverRed(before.beside) - blueOverRed(off.beside) >= BLUER,
      "before the trip, a held soul torch turns the pad round the player blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(before.beside)} with it`);
    travel(node, "the_nether", NETHER_ROOF);
    travel(node, "overworld", pad);
    must(node, camera);
    expect(movingLightsPlaced(node, 1), "back from the nether, the soul torch is given a light again",
      must(node, "luminel:status").entity_lights);
    const after = read(node, "", spots);
    expect(blueOverRed(after.beside) - blueOverRed(off.beside) >= BLUER,
      "back from the nether, the held soul torch turns the pad blue again",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(after.beside)} back from the nether`);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?${holds("mainhand", "air")}`);
    send(node, shut("air", 0));
  }
}

export const CHECKS = [
  { name: "block-lights", needs: ["drawing"], run: checkBlockLights,
    about: "a resource pack gives a block a light in its color, read again as the game loads its resources" },
  { name: "entity-lights", needs: ["drawing"], moonWhole: true, run: checkEntityLights,
    about: "a resource pack gives a held item, an entity and a dropped item lights in its colors, which follow them" },
  { name: "level-change", needs: ["drawing"], run: checkLevelChange,
    about: "a held item's light from a resource pack comes back after a trip to the nether and back" },
];
