// The checks of light on translucent geometry, which the game draws after the lights' first pass: stained glass and
// water, each lit by the second pass and left as it was with that pass held off.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, change, faceTheWall, FACE_CAMERA_HIGH, fillBlocks, layPad, LIT, onFace, onPad, over,
  photograph, pos, read, readPoints, SETTLE, SPOT, STILL, SURFACE, wallBlocks,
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

export const CHECKS = [
  { name: "glass", needs: ["drawing", "own-shading", "translucents"], run: checkGlass,
    about: "a red light tints stained glass, unless the pass over translucents is held off, and the pad once" },
  { name: "water", needs: ["drawing", "own-shading", "translucents"], run: checkWater,
    about: "a red light tints a pool's surface, over the floor it lights through the water" },
];
