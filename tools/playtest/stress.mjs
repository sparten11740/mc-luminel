// The stress run's scene: a dense base lit by the built-in pack's light blocks at midnight, more of them round the
// camera than a frame draws, several to a screen tile and one just above the camera, and far and mixed enough in their
// game light that the stand-in shader draws the far pixels light by light, as a heavily lit modded base does. Its
// blocks have still textures: an animated one stops at another frame in every run.
import { must, send } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import { VANILLA_PACK } from "./light-files.mjs";
import { pos, volumesAtWork } from "./pad.mjs";

// The base's middle west of the start, clear of every other scene; its half width, and a cell's, which holds a lamp
// post at its corner, a glowing pillar at its middle and four lights in the floor, in blocks.
const BASE_WEST = 112;
const BASE_HALF = 32;
const CELL = 8;
const FLOOR_STEP = 4;
// The wall round the base: its height, and the heights of its rows of glowstone and copper bulbs, FLOOR_STEP apart.
const WALL_HIGH = 5;
const BULB = "waxed_copper_bulb[lit=true]";
const WALL_ROWS = [[1, "glowstone"], [3, BULB]];
// The camera's place from the base's middle, high as on a walkway, looking at that middle, with a light out of sight
// just above it, so its reach covers the whole screen; the player behind it, outside.
const CAMERA = [-25.8, 6.62, 26.8];
const NEAR_LIGHT = [-26, 8, 26];
const PLAYER = [-44, 0, 44];
// The floor's lights by quarter, the posts' bulbs by half (levels of 12 and 8 against the others' 15 hang them in
// other game light) and the pillars' tops by half, the cell's own first; east is +x, south +z.
const FLOOR_LIGHTS = { northWest: "verdant_froglight", northEast: "ochre_froglight",
  southWest: "pearlescent_froglight", southEast: "shroomlight" };
const POST_LIGHTS = { west: "waxed_exposed_copper_bulb[lit=true]", east: "waxed_weathered_copper_bulb[lit=true]" };
const PILLAR_TOPS = { north: "glowstone", south: "jack_o_lantern" };
// An item frame's Facing towards west and south.
const [FACING_WEST, FACING_SOUTH] = [4, 3];
// How long the lights may take to be placed, their volumes built and their blocks' light worked out, in seconds.
const SETTLE_SECONDS = 120;
// The most blocks a fill may change.
const FILL_MOST = 32768;

/** A block from the base's middle, as a command names it. */
const at = (middle, offset) => offset.map((v, axis) => middle[axis] + v).join(" ");

/** A box from the base's middle, as a fill or clone names it. */
const box = (middle, least, most) => `${at(middle, least)} ${at(middle, most)}`;

/** The base's middle, from the run's start. */
const baseMiddle = (start) => [Math.floor(start[0]) - BASE_WEST, Math.floor(start[1]), Math.floor(start[2])];

/**
 * Hangs entities on lamps in the base withStressBase builds from `start` and has `read` do its readings. An armor stand
 * stands on a floor light and an item frame hangs on the west face of that cell's glowing pillar, a few blocks from the
 * camera. Another item frame hangs on the north wall's westmost glowstone, across the base. Then takes them away.
 */
export function withLampEntities(node, start, read) {
  const middle = baseMiddle(start);
  const [west, south] = [-BASE_HALF + CELL, -BASE_HALF + 6 * CELL];
  const frame = (offset, facing) => `server summon minecraft:item_frame ${at(middle, offset)} `
    + `{Facing:${facing}b,Fixed:1b,Item:{id:"minecraft:apple",count:1}}`;
  try {
    must(node, [`server summon minecraft:armor_stand ${at(middle, [west + FLOOR_STEP / 2 + 0.5, 0,
      south + 3 * FLOOR_STEP / 2 + 0.5])} {NoGravity:1b}`,
    frame([west + CELL / 2 - 1, 0, south + CELL / 2], FACING_WEST),
    frame([-BASE_HALF + FLOOR_STEP / 2, WALL_ROWS[0][0], -BASE_HALF], FACING_SOUTH), "wait 40t"].join("; "));
    read();
  } finally {
    send(node, "?server kill @e[type=minecraft:armor_stand]; ?server kill @e[type=minecraft:item_frame]");
  }
}

/** One cell at the base's north-west corner, then copies of it doubling east and then south till the base is full. */
function buildCells(node, middle) {
  const [floor, top, least] = [-1, 2, -BASE_HALF];
  const cell = (x, y, z) => at(middle, [least + x, y, least + z]);
  const steps = [`server fill ${cell(0, floor, 0)} ${cell(CELL - 1, floor, CELL - 1)} minecraft:smooth_stone`];
  for (let x = FLOOR_STEP / 2; x < CELL; x += FLOOR_STEP) {
    for (let z = FLOOR_STEP / 2; z < CELL; z += FLOOR_STEP) {
      steps.push(`server setblock ${cell(x, floor, z)} minecraft:${FLOOR_LIGHTS.northWest}`);
    }
  }
  steps.push(`server fill ${cell(0, 0, 0)} ${cell(0, 1, 0)} minecraft:spruce_fence`,
    `server setblock ${cell(0, 2, 0)} minecraft:${POST_LIGHTS.west}`,
    `server setblock ${cell(CELL / 2, 0, CELL / 2)} minecraft:glowstone`,
    `server setblock ${cell(CELL / 2, 1, CELL / 2)} minecraft:${PILLAR_TOPS.north}`);
  for (let span = CELL; span < 2 * BASE_HALF; span *= 2) {
    steps.push(`server clone ${cell(0, floor, 0)} ${cell(span - 1, top, CELL - 1)} ${cell(span, floor, 0)}`);
  }
  for (let span = CELL; span < 2 * BASE_HALF; span *= 2) {
    steps.push(`server clone ${cell(0, floor, 0)} ${cell(2 * BASE_HALF - 1, top, span - 1)} ${cell(0, floor, span)}`);
  }
  must(node, steps.join("; "), 60);
}

/** Recolors the cells' lights by quarter and half, as a base built over time mixes them. */
function mixLights(node, middle) {
  const [west, east, all] = [[-BASE_HALF, -1], [0, BASE_HALF - 1], [-BASE_HALF, BASE_HALF - 1]];
  const [north, south] = [west, east];
  const replace = ([x1, x2], [z1, z2], y, block, was) =>
    `server fill ${box(middle, [x1, y, z1], [x2, y, z2])} minecraft:${block} replace minecraft:${was}`;
  must(node, [replace(east, north, -1, FLOOR_LIGHTS.northEast, FLOOR_LIGHTS.northWest),
    replace(west, south, -1, FLOOR_LIGHTS.southWest, FLOOR_LIGHTS.northWest),
    replace(east, south, -1, FLOOR_LIGHTS.southEast, FLOOR_LIGHTS.northWest),
    replace(east, all, 2, POST_LIGHTS.east, POST_LIGHTS.west),
    replace(all, south, 1, PILLAR_TOPS.south, PILLAR_TOPS.north)].join("; "), 60);
}

/** The wall round the base, a side at a time, with its rows of lights. */
function buildWall(node, middle) {
  const [near, far] = [-BASE_HALF - 1, BASE_HALF];
  const sides = [(along) => [along, near], (along) => [along, far], (along) => [near, along], (along) => [far, along]];
  const steps = sides.map((side) => {
    const [[x1, z1], [x2, z2]] = [side(near), side(far)];
    return `server fill ${box(middle, [x1, 0, z1], [x2, WALL_HIGH - 1, z2])} minecraft:stone_bricks`;
  });
  for (let along = -BASE_HALF + FLOOR_STEP / 2; along < BASE_HALF; along += FLOOR_STEP) {
    for (const [y, block] of WALL_ROWS) {
      sides.forEach((side) => {
        const [x, z] = side(along);
        steps.push(`server setblock ${at(middle, [x, y, z])} minecraft:${block}`);
      });
    }
  }
  must(node, steps.join("; "), 120);
}

/** Takes the wall and the outer ring of cells away, leaving fewer lights than a frame draws. */
function thin(node, middle) {
  const [near, far, inner] = [-BASE_HALF - 1, BASE_HALF, BASE_HALF - CELL];
  // North and south whole, then west and east between them, as [x, z] corners.
  const sides = [[[near, near], [far, -inner - 1]], [[near, inner], [far, far]],
    [[near, -inner], [-inner - 1, inner - 1]], [[inner, -inner], [far, inner - 1]]];
  const steps = sides.flatMap(([[x1, z1], [x2, z2]]) => [
    `server fill ${box(middle, [x1, 0, z1], [x2, WALL_HIGH - 1, z2])} minecraft:air`,
    `server fill ${box(middle, [x1, -1, z1], [x2, -1, z2])} minecraft:smooth_stone`]);
  must(node, steps.join("; "), 60);
}

/**
 * Waits for the lights to settle: so many drawn, by the shader expected where any are, no volume still being built.
 */
function settle(node, drawn, shader) {
  let status;
  for (const started = Date.now(); Date.now() - started < SETTLE_SECONDS * 1000; sleep(2)) {
    status = must(node, "wait 20t; luminel:status");
    if (status.drawn === drawn && (!drawn || status.shader === shader) && !volumesAtWork(status.pass)) {
      return status;
    }
  }
  throw new Error(`the base did not settle to ${drawn} lights drawn by ${shader}: ${status.drawn} drawn of `
    + `${status.lights}, ${status.shader}, ${status.pass}; ${status.block_lights}`);
}

/** Takes the base away, a fill at a time, and lays the grass back. */
function clear(node, middle) {
  const [least, most] = [-BASE_HALF - 1, BASE_HALF];
  const rows = Math.floor(FILL_MOST / ((most - least + 1) * (WALL_HIGH + 4)));
  for (let z = least; z <= most; z += rows) {
    send(node, `?server fill ${box(middle, [least, 0, z], [most, WALL_HIGH + 3, Math.min(z + rows - 1, most)])} `
      + "minecraft:air");
  }
  send(node, `?server fill ${box(middle, [least, -1, least], [most, -1, most])} minecraft:grass_block`);
}

/**
 * Builds the base and turns the built-in pack on, then runs `measure` with the status once `drawn` lights draw by
 * `shader`. Its steps thin the base till `thinned` draws and turn the pack off; the base goes after.
 */
export function withStressBase(node, start, { drawn, shader, thinned }, measure) {
  const middle = baseMiddle(start);
  try {
    must(node, `server tp @p ${at(middle, PLAYER)}; wait 100t`);
    buildCells(node, middle);
    mixLights(node, middle);
    buildWall(node, middle);
    must(node, `server setblock ${at(middle, NEAR_LIGHT)} minecraft:${BULB}`);
    const camera = CAMERA.map((v, axis) => middle[axis] + v);
    const looked = [middle[0] + 0.5, middle[1], middle[2] + 0.5];
    must(node, `camera at ${pos(camera)} look ${pos(looked)}; luminel:packs on ${VANILLA_PACK}`);
    send(node, "?option renderClouds off");
    measure(settle(node, drawn, shader), {
      thin: () => {
        thin(node, middle);
        return settle(node, thinned.lights, thinned.shader);
      },
      unlit: () => {
        must(node, `luminel:packs off ${VANILLA_PACK}`);
        return settle(node, 0, null);
      },
    });
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?camera reset; ?option renderClouds on`);
    clear(node, middle);
  }
}
