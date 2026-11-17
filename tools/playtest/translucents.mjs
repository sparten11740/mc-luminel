// The checks of light on translucent geometry, which the game draws after the lights' first pass: stained glass and
// water, each lit by the second pass and left as it was with that pass held off; and of a mod's overlay quads, drawn
// once that geometry is.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, CAMERA_HEIGHT, change, faceTheWall, FACE_CAMERA_HIGH, fillBlocks, layPad, LIT, onFace, onPad, over,
  photograph, pos, read, readPoints, SETTLE, SPOT, STILL, SURFACE, WALL_EAST, wallBlocks,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// The light before the glass wall: how far west of its face it hangs and its reach, in blocks.
const GLASS_LIGHT_OFF = 1.5;
const GLASS_REACH = 4;
// The pool: a square of water one deep in a rim of white concrete on the pad, its half width inside the rim, how far
// west of the pad's centre it lies, and how high over the pad its surface is, in blocks.
const POOL_HALF = 2;
const POOL_WEST = 3;
const WATER_SURFACE = 8 / 9;
// The light over the pool: its height over the pad and its reach, in blocks, so the floor under the water is lit too.
const POOL_LIGHT_HEIGHT = 2.5;
const POOL_REACH = 5;
// The least the water's surface adds to the redness the lit floor shows through it, and the least that floor shows.
const WATER_LIT = 15;
const FLOOR_LIT = 15;
// The deep pool: its depth in blocks, and the strip lying on its floor, facing up: half its length, how far over the
// floor it lies, its reach, and how far beside it the floor is read.
const DEEP = 3;
const SUNK_HALF = 1;
const SUNK_OVER = 1 / 16;
const SUNK_REACH = 6;
const SUNK_BESIDE = 1;
// How long laid water takes to lie still.
const WATER_SETTLE = "40t";
// The camera the pool is photographed from: how far south of it and how high over the pad, in blocks.
const POOL_CAMERA_SOUTH = 7;
const POOL_CAMERA_HIGH = 4;
// A mod's overlay: a red square two blocks wide at full strength. Standing upright, how far east of the glass wall's
// far face or west of its near one its middle lies; lying flat, how far over the water's surface, in blocks.
const OVERLAY = "strength=1";
const OVERLAY_OFF = 1;
const OVERLAY_OVER_WATER = 0.1;
// The least an overlay in full view reddens its spot, and the most of that a square under the water keeps.
const OVERLAY_SHOWN = 150;
const UNDER_WATER_KEEPS = 0.8;
// Stained glass as items in invisible frames on the pad, before water held by a barrier in the frame's block and
// before a block of stained glass: the glass in them and the block behind the second; how far east of the pad's
// centre block the frames hang and how far apart; where their middles are read, west of the blocks behind, and how
// far round; the camera's distance west of those blocks, and how far west of the pad a light is drawn, past the
// frames, in blocks.
const GLASS_ITEM = "white_stained_glass";
const GLASS_BEHIND = "light_blue_stained_glass";
const GLASS_ITEM_EAST = 1;
const GLASS_ITEM_APART = 2;
const GLASS_ITEM_READ_OFF = 0.35;
const GLASS_ITEM_SPOT = 0.06;
const GLASS_ITEM_CAMERA_OFF = 2.2;
const FAR_LIGHT_WEST = 12;

function checkGlass(node, start) {
  const centre = layPad(node, start);
  const face = onFace(centre, FACE_CAMERA_HIGH);
  const lamp = [face[0] - GLASS_LIGHT_OFF, face[1], face[2]];
  const points = { glass: face, pad: [lamp[0], centre[1] + SURFACE, lamp[2]] };
  try {
    faceTheWall(node, centre, "white_stained_glass");
    const before = readPoints(node, "", points, SPOT);
    const lit = readPoints(node, addLight("lamp", lamp, "red", GLASS_REACH), points, SPOT);
    photograph(node, "window");
    const unlit = readPoints(node, "luminel:translucents off", points, SPOT);
    photograph(node, "window-translucents-off");
    const [on, off] = [change(before, lit, "glass", "r"), change(before, unlit, "glass", "r")];
    const pad = [change(before, lit, "pad", "r"), change(before, unlit, "pad", "r")];
    expect(on >= LIT && Math.abs(off) < STILL && pad[1] >= LIT && Math.abs(pad[0] - pad[1]) < STILL,
      "a red light tints the stained glass before it and the pad under it; with the pass over translucents held off"
        + " the pad alone, as much",
      `glass +${on}, pad +${pad[0]}; held off glass ${off}, pad +${pad[1]}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

/** The corners of the pool's rim and of its water, as a fill takes them, round a point of the pad. */
function poolBlocks(at) {
  const [x, y, z] = at.map(Math.floor);
  const rim = POOL_HALF + 1;
  return { rim: `${x - rim} ${y} ${z - rim} ${x + rim} ${y} ${z + rim}`,
    water: `${x - POOL_HALF} ${y} ${z - POOL_HALF} ${x + POOL_HALF} ${y} ${z + POOL_HALF}` };
}

/**
 * A strip on the floor of a pool three deep, read from above: the floor beside it is lit under the water, and the
 * water takes the light from below.
 */
function checkSunkLight(node, start) {
  const pool = onPad(layPad(node, start), -POOL_WEST);
  const [x, y, z] = pool.map(Math.floor);
  const rim = POOL_HALF + 1;
  const top = y + DEEP - 1;
  const spots = { floor: onPad(pool, 0, SUNK_BESIDE) };
  const strip = `luminel:light add sunk ${pos(over(onPad(pool, -SUNK_HALF), SUNK_OVER))} `
    + `${pos(over(onPad(pool, SUNK_HALF), SUNK_OVER))} colour=red reach=${SUNK_REACH} facing=0,1,0`;
  try {
    fillBlocks(node, `${x - rim} ${y} ${z - rim} ${x + rim} ${top} ${z + rim}`, "white_concrete");
    fillBlocks(node, `${x - POOL_HALF} ${y} ${z - POOL_HALF} ${x + POOL_HALF} ${top} ${z + POOL_HALF}`, "water");
    must(node, `wait ${WATER_SETTLE}`);
    const before = read(node, "", spots);
    const lit = read(node, strip, spots);
    photograph(node, "pool-sunk");
    const unlit = read(node, "luminel:translucents off", spots);
    const [on, off] = [change(before, lit, "floor", "r"), change(before, unlit, "floor", "r")];
    expect(off >= FLOOR_LIT && on - off >= WATER_LIT,
      `a red strip on the floor of a pool ${DEEP} deep tints the floor beside it through the water, and from below`
        + " the water over it",
      `seen from above +${on}; with the pass over translucents held off +${off}, the floor's light alone`);
  } finally {
    send(node, "?luminel:translucents on; ?luminel:light remove sunk; "
      + `?server fill ${x - rim} ${y} ${z - rim} ${x + rim} ${top} ${z + rim} minecraft:air`);
  }
}

function checkWater(node, start) {
  const centre = layPad(node, start);
  const pool = onPad(centre, -POOL_WEST);
  const blocks = poolBlocks(pool);
  const spots = { water: over(pool, WATER_SURFACE) };
  const light = addLight("lamp", over(pool, POOL_LIGHT_HEIGHT), "red", POOL_REACH);
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `wait ${WATER_SETTLE}`);
    const before = read(node, "", spots);
    const lit = read(node, light, spots);
    const unlit = read(node, "luminel:translucents off", spots);
    photographPool(node, pool, "pool-translucents-off");
    must(node, "luminel:translucents on");
    photographPool(node, pool, "pool");
    const [on, off] = [change(before, lit, "water", "r"), change(before, unlit, "water", "r")];
    expect(off >= FLOOR_LIT && on - off >= WATER_LIT,
      "a red light over a pool tints the water's surface, over the floor it lights through the water",
      `water +${on}; with the pass over translucents held off +${off}, the floor's light alone`);
  } finally {
    send(node, `?server fill ${blocks.rim} minecraft:air`);
  }
  must(node, "luminel:light clear; luminel:translucents on");
  checkSunkLight(node, start);
}

/** Keeps a screenshot of the pool from the south, looking down on its water. */
function photographPool(node, pool, scene) {
  must(node, `camera at ${pos(over(onPad(pool, 0, POOL_CAMERA_SOUTH), POOL_CAMERA_HIGH))} look ${pos(pool)}; `
    + `wait ${SETTLE}`);
  photograph(node, scene);
}

/** What draws the play tests' square at a place, as overlay quads or as the frame's other quads. */
function square(at, blend, facing) {
  return `luminel:glow over ${pos(at)} blend=${blend} facing=${facing} ${OVERLAY}`;
}

/**
 * An upright square behind a wall of stained glass and before it, seen through the wall from the west: as overlay
 * quads the glass hides the one behind it, as any block would, where the frame's other quads show through it.
 */
function overlayAtGlass(node, centre) {
  const face = onFace(centre, FACE_CAMERA_HIGH);
  const behind = [Math.floor(centre[0]) + WALL_EAST + 1 + OVERLAY_OFF, face[1], face[2]];
  const before = [Math.floor(centre[0]) + WALL_EAST - OVERLAY_OFF, face[1], face[2]];
  const points = { glass: face };
  try {
    faceTheWall(node, centre, "white_stained_glass");
    const bare = readPoints(node, "luminel:glow off", points, SPOT);
    const reads = (steps) => change(bare, readPoints(node, steps, points, SPOT), "glass", "r");
    const hidden = reads(square(behind, "overlay", "west"));
    photograph(node, "overlay-behind-glass");
    const through = reads(square(behind, "alpha", "west"));
    photograph(node, "quads-behind-glass");
    const shown = reads(square(before, "overlay", "west"));
    photograph(node, "overlay-before-glass");
    return { hidden, through, shown };
  } finally {
    send(node, `?luminel:glow off; ?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

/** A flat square just over a pool's surface, seen from above: as overlay quads over the water, else under it. */
function overlayAtWater(node, centre) {
  const pool = onPad(centre, -POOL_WEST);
  const blocks = poolBlocks(pool);
  const at = over(pool, WATER_SURFACE + OVERLAY_OVER_WATER);
  const points = { water: over(at, SURFACE) };
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${WATER_SETTLE}`);
    const bare = readPoints(node, "luminel:glow off", points, SPOT);
    const reads = (steps) => change(bare, readPoints(node, steps, points, SPOT), "water", "r");
    const under = reads(square(at, "alpha", "up"));
    photographPool(node, pool, "quads-under-water");
    const overWater = reads(`camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; `
      + square(at, "overlay", "up"));
    photographPool(node, pool, "overlay-over-water");
    return { under, over: overWater };
  } finally {
    send(node, `?luminel:glow off; ?server fill ${blocks.rim} minecraft:air`);
  }
}

function checkOverlay(node, start) {
  const centre = layPad(node, start);
  const glass = overlayAtGlass(node, centre);
  const water = overlayAtWater(node, centre);
  expect(Math.abs(glass.hidden) < STILL && glass.through >= LIT && glass.shown >= OVERLAY_SHOWN
    && water.over >= OVERLAY_SHOWN && water.under <= UNDER_WATER_KEEPS * water.over,
    "a mod's overlay square is hidden behind stained glass, where its other quads show through, and shows before"
      + " it; over a pool it shows over the water, where its other quads show under it",
    `behind glass ${glass.hidden}, as quads +${glass.through}, before it +${glass.shown}; over water `
      + `+${water.over}, as quads +${water.under}`);
}

/**
 * Stained glass in frames before water and before stained glass: as the game draws it alone, and with a light drawn
 * elsewhere, so the items drawn before the lights in a frame that draws them show what lies behind them as before.
 */
function checkGlassItem(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const frame = x + GLASS_ITEM_EAST;
  const behind = frame + 1;
  const [water, glass] = [z, z - GLASS_ITEM_APART];
  const cells = `${frame} ${y} ${glass - 1} ${behind + 1} ${y + 1} ${water + 1}`;
  const points = { water: [behind - GLASS_ITEM_READ_OFF, y + 0.5, water + 0.5],
    glass: [behind - GLASS_ITEM_READ_OFF, y + 0.5, glass + 0.5] };
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  const moved = (one, other) => Math.max(...Object.keys(points).flatMap((name) => ["r", "g", "b"]
    .map((channel) => Math.abs(one[name][channel] - other[name][channel]))));
  const middle = [behind, y + 0.5, (water + glass) / 2 + 0.5];
  try {
    fillBlocks(node, `${behind + 1} ${y} ${glass - 1} ${behind + 1} ${y + 1} ${water + 1}`, "white_concrete");
    fillBlocks(node, `${behind} ${y} ${water - 1} ${behind} ${y} ${water + 1}`, "white_concrete");
    fillBlocks(node, `${frame} ${y} ${water} ${frame} ${y} ${water}`, "barrier");
    fillBlocks(node, `${behind} ${y} ${water} ${behind} ${y} ${water}`, "water");
    fillBlocks(node, `${behind} ${y} ${glass} ${behind} ${y} ${glass}`, GLASS_BEHIND);
    [water, glass].forEach((row) => must(node, `server summon minecraft:item_frame ${frame} ${y} ${row} `
      + `{Facing:4b,Fixed:1b,Invisible:1b,Item:{id:"minecraft:${GLASS_ITEM}",count:1}}`));
    must(node, `camera at ${pos([behind - GLASS_ITEM_CAMERA_OFF, middle[1], middle[2]])} look ${pos(middle)}`);
    const alone = readPoints(node, "", points, GLASS_ITEM_SPOT);
    const far = readPoints(node, addLight("far", onPad(centre, -FAR_LIGHT_WEST), "red"), points, GLASS_ITEM_SPOT);
    photograph(node, "glass-items");
    expect(moved(alone, far) < STILL,
      "stained glass in a frame before water and before stained glass shows what lies behind it as the game does,"
        + " with a light drawn elsewhere",
      `before water ${shown(alone.water)} by the game alone, ${shown(far.water)} with a light drawn; before glass `
        + `${shown(alone.glass)}, ${shown(far.glass)}`);
  } finally {
    send(node, "?luminel:light remove far; ?server kill @e[type=minecraft:item_frame]");
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

export const CHECKS = [
  { name: "glass", needs: ["drawing", "own-shading", "translucents"], run: checkGlass,
    about: "a red light tints stained glass, unless the pass over translucents is held off, and the pad once" },
  { name: "water", needs: ["drawing", "own-shading", "translucents"], run: checkWater,
    about: "a red light tints a pool's surface, over the floor it lights through the water" },
  { name: "glass-item", needs: ["drawing"], run: checkGlassItem,
    about: "stained glass in a frame shows the water or glass behind it as the game does, a light drawn elsewhere" },
  { name: "overlay", needs: ["drawing", "after-lights", "no-pack"], run: checkOverlay,
    about: "a mod's overlay quads are hidden behind stained glass and show over water, its other quads under it" },
];
