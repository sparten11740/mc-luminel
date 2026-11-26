// The checks of light on translucent geometry, which the game draws after the lights' first pass: stained glass and
// water, each lit by the second pass and left as it was with that pass held off; and of a mod's overlay quads, drawn
// once that geometry is.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, mustAll, send } from "../blockpilot.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import { loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import {
  addLight, CAMERA_HEIGHT, change, faceTheWall, FACE_CAMERA_HIGH, fillBlocks, layPad, LIT, litShare, onFace, onPad,
  over, photograph, pos, read, readPicture, readPoints, SETTLE, SPOT, STILL, stillApart, SURFACE, WALL_EAST,
  wallBlocks,
} from "./pad.mjs";
import { plainPng } from "./shading.mjs";
import { expect, skip } from "./run.mjs";

// A block of white stained glass a sticky piston pushes east, held as its push begins by freezing the game's ticks in
// the tick the piston is powered: the piston's place west of the pad's centre, the light's height and how far south
// of the glass it hangs, its reach, and the camera's height and distance south of the glass, in blocks.
const PUSHED_PISTON_WEST = 2;
const PUSHED_LIGHT_HIGH = 1.6;
const PUSHED_LIGHT_SOUTH = 1.1;
const PUSHED_REACH = 4;
const PUSHED_CAMERA_HIGH = 1.5;
const PUSHED_CAMERA_SOUTH = 3;
// The light before the glass wall: how far west of its face it hangs and its reach, in blocks.
const GLASS_LIGHT_OFF = 1.5;
const GLASS_REACH = 8;
// The pool: a square of water one deep in a rim of white concrete on the pad, its half width inside the rim, how far
// west of the pad's centre it lies, and how high over the pad its surface is, in blocks.
const POOL_HALF = 2;
const POOL_WEST = 3;
const WATER_SURFACE = 8 / 9;
// The light over the pool: its height over the pad and its reach, in blocks, so the floor under the water is lit too.
const POOL_LIGHT_HEIGHT = 2.5;
const POOL_REACH = 16;
// The least the water's surface adds to the redness the lit floor shows through it, and the least that floor shows: 15
// and 15 before the falloff of 19 November, times the least share of its strength a light keeps there (the pool's
// surface 0.70, the deep pool's floor 0.61, at reach 16 of 5 and 6).
const WATER_LIT = 10;
const FLOOR_LIT = 9;
// The deep pool: its depth in blocks, and the strip lying on its floor, facing up: half its length, how far over the
// floor it lies, its reach, and how far beside it the floor is read.
const DEEP = 3;
const SUNK_HALF = 1;
const SUNK_OVER = 1 / 16;
const SUNK_REACH = 16;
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
// The window the flush overlay check resizes to mid-check, in screen points, which makes the depth's copy again.
const RESIZED_WINDOW = [800, 450];
// How long the flush overlay check leaves every frame unlit, past the renderer's five seconds after which it frees its
// copies, and how far from the pad's centre the dim light that lights frames before hangs, in blocks.
const UNLIT_FOR = "140t";
const DIM_LIGHT_OFF = 6;
// How far the flush overlay check lifts its second square off the pad, in blocks, as a mod's halo stands off a face.
const FACE_LIFT = 0.002;
// The half-resolution check's scene round the pad's centre, in blocks: a white wall so far north, so wide each way and
// so high, a window of white stained glass in it so wide each way and so high off the pad, and before it a column of
// glass and one of red panes so far north, east and west, as high as the window's top; a pool one deep south of the
// centre, its water so wide each way, in a rim of white concrete.
const HALF_WALL_NORTH = 3;
const HALF_WALL_HALF = 4;
const HALF_WALL_HIGH = 4;
const HALF_WINDOW_HALF = 1;
const HALF_WINDOW_LOW = 1;
const HALF_COLUMN_NORTH = 1;
const HALF_COLUMN_OFF = 3;
const HALF_POOL_SOUTH = 2;
const HALF_POOL_HALF = 1;
// Its lights, each a place east, south and up from the centre and a colour, at the pad's reach.
const HALF_LIGHTS = [[[-0.5, -1.5, 2], "red"], [[2.5, -0.5, 1.5], "3050ff"], [[-2.5, 0, 2], "30ff60"],
  [[-0.5, 2, 2], "white"]];
// The camera: so far south of the centre and so high, looking at a point so far north and so high.
const HALF_CAMERA = [0, 6, 3];
const HALF_LOOK = [0, -2, 0.5];
// The middle of the frame read, as Blockpilot's screenshot crops it, narrower than the 1280 pixels a shot keeps.
const HALF_CROP = "0.15,0.05,0.85,0.95";
// How many frames are read each way, the game held still by its ticks frozen.
const HALF_READS = 3;
// The first pass's bar at half the resolution (docs/plan.md, 22 November), held over the pixels the second lights:
// at most this share of them differs from full resolution, and by more than this step in a channel.
const HALF_APART_SHARE = 0.002;
const HALF_APART_BY = 4;
// The least share of the frame the second pass lights, and of it holding still, so the scene shows the pass.
const HALF_LIT_SHARE = 0.1;
const HALF_STILL = 0.9;
// A resource pack giving water one plain frame, as its animation moves even with the game's ticks frozen: its folder's
// name, its description, its texture's side and texel (red, green, blue, alpha, the game tinting it blue).
const STILL_WATER_PACK = "luminel-still-water";
const STILL_WATER_DESCRIPTION = "Luminel's play tests: water of one plain frame";
const STILL_WATER_SIDE = 16;
const STILL_WATER_TEXEL = [176, 176, 176, 180];
// The version from which the second pass stays at full resolution, a line by water's near edge lost at half.
const TRANSLUCENTS_AT_FULL_FROM = "26.2";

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

/**
 * Stained glass a piston pushes beside a light, no translucent terrain within its reach, reads alike with the second
 * pass left out of such a frame and drawn in it: what is drawn between the depth's copy and that pass is the terrain's
 * translucent layer alone, and a moving block, which Veil flushes after the pass and the game later still, is not.
 */
function checkPushedGlass(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const piston = [x - PUSHED_PISTON_WEST, y, z];
  const glass = [piston[0] + 1, y, z];
  const middle = [glass[0] + 0.5, y + 0.5, z + 0.5];
  const spots = { glass: [middle[0], middle[1], z + 1 - 0.01] };
  try {
    send(node, `?server setblock ${piston.join(" ")} minecraft:sticky_piston[facing=east]; `
      + `?server setblock ${glass.join(" ")} minecraft:white_stained_glass; `
      + `camera at ${pos([middle[0], y + PUSHED_CAMERA_HIGH, z + 0.5 + PUSHED_CAMERA_SOUTH])} look ${pos(middle)}; `
      + `${addLight("pushed", [middle[0], y + PUSHED_LIGHT_HIGH, z + 0.5 + PUSHED_LIGHT_SOUTH], "red",
        PUSHED_REACH)}; wait ${SETTLE}`);
    must(node, `server setblock ${piston[0]} ${y} ${z - 1} minecraft:redstone_block; server tick freeze`);
    const moving = must(node, `block ${glass.join(",")}`).id;
    const skipped = readPoints(node, "luminel:translucentskip on", spots, SPOT);
    photograph(node, "pushed-glass");
    const drawn = readPoints(node, "luminel:translucentskip off", spots, SPOT);
    const apart = Math.max(...["r", "g", "b"].map((channel) => Math.abs(drawn.glass[channel]
      - skipped.glass[channel])));
    expect(moving === "moving_piston" && apart < STILL,
      "stained glass a piston pushes beside a light, no translucent terrain in its reach, reads alike with the second"
        + " pass left out of the frame and drawn in it",
      `the glass's place ${moving}; red ${skipped.glass.r} left out, ${drawn.glass.r} drawn, ${apart} apart at most`);
  } finally {
    send(node, "?server tick unfreeze; ?luminel:translucentskip on; ?luminel:light remove pushed; "
      + `?server fill ${piston[0]} ${y} ${z - 1} ${glass[0] + 1} ${y} ${z} minecraft:air`);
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
 * An overlay square lying exactly on the pad's face, one lifted 0.002 off it and one exactly on a pool's surface, as a
 * mod's glow lies on a block face: each shows there, drawn a hair nearer than it lies (QuadDepthPull), with Fabulous
 * graphics too, where overlay quads are tested against the copy of the translucents' depth. Then glass hangs over the
 * pad's spot while the square is drawn there,
 * and that copy is made again, freed once no frame has been lit for a while, before the glass is taken away; and the
 * window is resized, which makes the copy and the target's colour again: each time the square shows as before, not
 * tested against the copy that held the glass, nor drawn into the colour before the resize.
 */
function checkOverlayFlush(node, start) {
  const centre = layPad(node, start);
  const pool = onPad(centre, -POOL_WEST);
  const blocks = poolBlocks(pool);
  const face = onPad(centre, POOL_WEST);
  const lifted = over(face, FACE_LIFT);
  const water = over(pool, WATER_SURFACE);
  const points = { pad: over(face, SURFACE), water: over(water, SURFACE) };
  const [x, y, z] = face.map(Math.floor);
  const shade = `${x - 1} ${y + 1} ${z - 1} ${x + 1} ${y + 1} ${z + 1}`;
  let window = null;
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${WATER_SETTLE}`);
    const bare = readPoints(node, "luminel:glow off", points, SPOT);
    const onFace = change(bare, readPoints(node, square(face, "overlay", "up"), points, SPOT), "pad", "r");
    const raised = change(bare, readPoints(node, square(lifted, "overlay", "up"), points, SPOT), "pad", "r");
    const onWater = change(bare, readPoints(node, square(water, "overlay", "up"), points, SPOT), "water", "r");
    fillBlocks(node, shade, "white_stained_glass");
    readPoints(node, `${addLight("dim", over(onPad(centre, 0, DIM_LIGHT_OFF), 1), "white", 1)}; `
      + square(face, "overlay", "up"), points, SPOT);
    must(node, `luminel:light remove dim; wait ${UNLIT_FOR}`);
    fillBlocks(node, shade, "air");
    const freed = change(bare, readPoints(node, square(face, "overlay", "up"), points, SPOT), "pad", "r");
    fillBlocks(node, shade, "white_stained_glass");
    readPoints(node, square(face, "overlay", "up"), points, SPOT);
    window = mustAll(node, `luminel:window ${RESIZED_WINDOW.join(" ")}; wait ${SETTLE}`)[0];
    fillBlocks(node, shade, "air");
    const resized = change(bare, readPoints(node, square(face, "overlay", "up"), points, SPOT), "pad", "r");
    expect([onFace, raised, onWater, freed, resized].every((shown) => shown >= OVERLAY_SHOWN),
      "a mod's overlay square lying exactly on a block's face shows there, on the pad and on a pool's surface, as does"
        + " one lifted off the pad, and on the pad again once glass hung over it and the depth's copy was freed and"
        + " made again, or the window resized",
      `on the pad +${onFace}, lifted +${raised}, on the water +${onWater}; copy made again +${freed}, resized`
        + ` +${resized}`);
  } finally {
    const back = window ? `?luminel:window ${window.was_width} ${window.was_height}; ` : "";
    send(node, `${back}?luminel:glow off; ?luminel:light remove dim; ?server fill ${shade} minecraft:air; `
      + `?server fill ${blocks.rim} minecraft:air`);
  }
}

/** Writes the still-water pack into its folder: water still and flowing given one plain frame each. */
function writeStillWaterPack(folder) {
  const textures = join(folder, "assets", "minecraft", "textures", "block");
  mkdirSync(textures, { recursive: true });
  writePackMeta(folder, STILL_WATER_DESCRIPTION);
  for (const texture of ["water_still.png", "water_flow.png"]) {
    writeFileSync(join(textures, texture), plainPng(STILL_WATER_SIDE, STILL_WATER_TEXEL));
  }
}

/** The half-resolution check's blocks round the pad's centre, as fills take them: corners and block, in order. */
function halfBlocks(centre) {
  const [x, y, z] = centre.map(Math.floor);
  const wall = z - HALF_WALL_NORTH;
  const column = z - HALF_COLUMN_NORTH;
  const top = y + HALF_WINDOW_LOW + 1;
  const pool = z + HALF_POOL_SOUTH;
  const rim = HALF_POOL_HALF + 1;
  return [[`${x - HALF_WALL_HALF} ${y} ${wall} ${x + HALF_WALL_HALF} ${y + HALF_WALL_HIGH - 1} ${wall}`,
    "white_concrete"],
    [`${x - HALF_WINDOW_HALF} ${y + HALF_WINDOW_LOW} ${wall} ${x + HALF_WINDOW_HALF} ${top} ${wall}`,
      "white_stained_glass"],
    [`${x + HALF_COLUMN_OFF} ${y} ${column} ${x + HALF_COLUMN_OFF} ${top} ${column}`, "white_stained_glass"],
    [`${x - HALF_COLUMN_OFF} ${y} ${column} ${x - HALF_COLUMN_OFF} ${top} ${column}`, "red_stained_glass_pane"],
    [`${x - rim} ${y} ${pool - rim} ${x + rim} ${y} ${pool + rim}`, "white_concrete"],
    [`${x - HALF_POOL_HALF} ${y} ${pool - HALF_POOL_HALF} ${x + HALF_POOL_HALF} ${y} ${pool + HALF_POOL_HALF}`,
      "water"]];
}

/** Reads the middle of the frame once the steps have settled, and the status's word on the second pass at half. */
function halfPicture(node, steps) {
  const { file } = must(node, `${steps}; wait ${SETTLE}; screenshot 1280 hud=off crop=${HALF_CROP}`);
  const status = must(node, "luminel:status");
  return { picture: readPicture(file), half: status.translucents_half, firstPass: status.half_res };
}

/**
 * Glass set in a wall, a column of glass and one of red panes before it and a pool of still water, lit, read with the
 * first pass at half the resolution and the second at full and at half in turn, the game held still: the second at
 * half keeps the picture as the first did at half (docs/plan.md, 22 November), along glass's edges against the wall in
 * its plane and the world behind it too.
 */
function checkTranslucentHalf(node, start) {
  if (minecraftAtLeast(node, TRANSLUCENTS_AT_FULL_FROM)) {
    skip("translucent-half", `from ${TRANSLUCENTS_AT_FULL_FROM} the second pass is shaded at full resolution`);
    return;
  }
  const centre = layPad(node, start);
  const blocks = halfBlocks(centre);
  const pack = testPackFolder(node, STILL_WATER_PACK, STILL_WATER_DESCRIPTION);
  writeStillWaterPack(pack);
  try {
    loadingResources(node, `luminel:packs on ${STILL_WATER_PACK}`);
    blocks.forEach(([corners, block]) => fillBlocks(node, corners, block));
    const lights = HALF_LIGHTS.map(([[east, south, up], colour], at) =>
      addLight(`half${at}`, over(onPad(centre, east, south), up), colour));
    must(node, `${lights.join("; ")}; camera at ${pos(over(onPad(centre, 0, HALF_CAMERA[1]), HALF_CAMERA[2]))} `
      + `look ${pos(over(onPad(centre, 0, HALF_LOOK[1]), HALF_LOOK[2]))}; luminel:halfres on; `
      + "luminel:translucenthalf off; server tick freeze; wait 40t");
    const unlit = halfPicture(node, "luminel:translucents off");
    const reads = (setting) => Array.from({ length: HALF_READS },
      () => halfPicture(node, `luminel:translucents on; luminel:translucenthalf ${setting}`));
    const [full, half] = [reads("off"), reads("on")];
    photograph(node, "translucents-half");
    const pictures = (frames) => frames.map((frame) => frame.picture);
    const compared = stillApart(pictures(full), pictures(half), HALF_APART_BY);
    const lit = litShare(unlit.picture, full[0].picture);
    const share = compared.apart / Math.max(1, lit * compared.width * compared.height);
    const said = (frames, key) => [...new Set(frames.map((frame) => frame[key]))].join("/");
    expect(said(full, "half") === "false" && said(half, "half") === "true" && said(half, "firstPass") === "on, drawn"
      && lit >= HALF_LIT_SHARE && compared.still >= HALF_STILL && share <= HALF_APART_SHARE,
      "glass in a wall, glass and panes before it and a pool, their second pass at half the resolution, read as at"
        + ` full: at most ${HALF_APART_SHARE * 100}% of the pixels it lights apart by more than ${HALF_APART_BY}`,
      `second pass at half ${said(full, "half")} then ${said(half, "half")}, the first ${said(half, "firstPass")}; it `
        + `lights ${(lit * 100).toFixed(1)}% of ${compared.width} by ${compared.height}, `
        + `${(compared.still * 100).toFixed(1)}% holding still; ${compared.apart} apart by more than `
        + `${HALF_APART_BY}, ${(share * 100).toFixed(3)}% of those it lights, by ${compared.most} at most`);
  } finally {
    send(node, "?server tick unfreeze; ?luminel:translucenthalf on; ?luminel:translucents on; ?luminel:light clear; "
      + "?luminel:halfres auto; ?camera reset");
    [...blocks].reverse().forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
    loadingResources(node, `luminel:packs off ${STILL_WATER_PACK}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

export const CHECKS = [
  { name: "glass", needs: ["drawing", "own-shading", "translucents"], run: checkGlass,
    about: "a red light tints stained glass, unless the pass over translucents is held off, and the pad once" },
  { name: "pushed-glass", needs: ["drawing", "own-shading", "translucents"], run: checkPushedGlass,
    about: "glass a piston pushes beside a light reads alike with the second pass left out and drawn" },
  { name: "water", needs: ["drawing", "own-shading", "translucents"], run: checkWater,
    about: "a red light tints a pool's surface, over the floor it lights through the water" },
  { name: "translucent-half", needs: ["drawing", "own-shading", "translucents"], run: checkTranslucentHalf,
    about: "glass set in a wall, glass and panes before it and a pool read alike with the second pass at half the"
      + " resolution and at full" },
  { name: "overlay", needs: ["drawing", "after-lights", "no-pack"], run: checkOverlay,
    about: "a mod's overlay quads are hidden behind stained glass and show over water, its other quads under it" },
  { name: "overlay-flush", needs: ["drawing", "after-lights", "no-pack"], run: checkOverlayFlush,
    about: "a mod's overlay square lying exactly on a block's face shows there, on the pad and on a pool's surface" },
];
