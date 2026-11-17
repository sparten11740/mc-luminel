// The checks of how Luminel's renderer shades light on a surface: overlapping lights' headroom, a light's strength on
// a lit surface, the surface's own colour, and the game's fog over it.
import { must, send } from "../blockpilot.mjs";
import { renderDistance } from "./packs.mjs";
import {
  addLight, buildRoom, CAMERA_HEIGHT, change, fillBlocks, layPad, layPatch, LIGHT_HEIGHT, LIT, onPad, over, PAD_HALF,
  photograph, pos, read, readPoints, ROOM_CAMERA_HEIGHT, ROOM_HALF, STILL, SURFACE, tint,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// How many warm lights hang together, enough that adding them would clip every channel, and the least a channel must
// stay below 255 under them.
const STACKED = 3;
const HEADROOM = 5;
// The least share of what a red light adds to the dark room's white floor that it must add to the moonlit pad: grown,
// the pad keeps 91% (+100 against +110); screened alone it kept under 80%.
const KEEPS_ON_GREY = 0.85;
// The surface check: how far west of the centre its lime wool lies and east its black concrete, each patch's half
// width, in blocks; and the most of the pad's rise the lime's redness, and the black concrete's red, may show.
const SURFACE_OFF = 3;
const PATCH_HALF = 1;
const LIME_KEEPS = 0.7;
const BLACK_KEEPS = 0.35;
// The game-fog check's tank of water over the pad, in blocks, and the heights in it the pad is read from: with the
// player out of the water its fog ends at 24 blocks. From the far height the pool keeps at most this share of its tint.
const TANK_DEPTH = 14;
const WATER_HEIGHTS = [3, 12];
const WATER_KEEPS = 0.7;
// Blindness's black fog runs from 1.25 to 5 blocks: the heights the pad is read from, and the shares of its tint the
// pool keeps from the second, fogged once and not twice; from the third, past the fog's end, it shows nothing.
const BLIND_HEIGHTS = [2, 3, 10];
const BLIND_KEEPS = [0.5, 0.85];
// Noon, when the fog at the render distance's edge is pale; the share of that distance the pad is read from, where
// the fog hides about 70% and the camera is under the clouds at 12 or 16 chunks; the least the pool must tint the pad
// near by, and the most of that it keeps far off.
const NOON = 6000;
const NOON_SHARE = 0.97;
const NOON_LIT = 20;
const NOON_KEEPS = 0.5;
// A mod's glow: its height over the pad, how many squares of two blocks it is, wide enough to read from far off, and
// the least it must redden the pad seen near, for its fading to be read.
const GLOW_HEIGHT = 0.02;
const GLOW_SQUARES = 4;
const GLOW_LIT = 15;

// The dim wall check: the level of the light block at the foot of the closed room's west wall, which the game's light
// falls away from along the wall; the red light's reach; the heights over the floor the wall is read along, each the
// middle of a row of blocks; how far north and south of the room's middle, how far apart and how far round each
// place, in blocks; and the game's brightness settings it is played at.
const DIM_WALL_LEVEL = 5;
const DIM_WALL_REACH = 8;
const DIM_WALL_HEIGHTS = [1.5, 2.5];
const DIM_WALL_HALF = 3;
const DIM_WALL_APART = 1 / 8;
const DIM_WALL_SPOT = 1 / 40;
const DIM_WALL_BRIGHTNESS = { default: 0.5, Moody: 0 };
// The dark wall check's closed room of red wool: how far east of the start, its half width and height inside, in
// blocks, and the least a blue lamp must turn its floor bluer: with the wool's hue taken in the dark it read +25.
const DARK_WALL_EAST = 30;
const DARK_WALL_HALF = 4;
const DARK_WALL_HEIGHT = 5;
const DARK_WALL_LIT = 70;
// The least red the light must show on the wall, and the most its red may step between two places beyond its slope
// either side of them: read off the picture alone, its rounding divided by the game's light, it stepped 5 to 19.
const DIM_WALL_LIT = 30;
const DIM_WALL_STEP = 3.5;

/**
 * A blue lamp in a closed room of red wool, east of the start: how much bluer the floor under it turns, and its
 * colour there.
 */
function checkDarkWall(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const centre = [x + DARK_WALL_EAST + 0.5, y, z + 0.5];
  const [cx, , cz] = centre.map(Math.floor);
  const room = `${cx - DARK_WALL_HALF} ${y - 1} ${cz - DARK_WALL_HALF} ${cx + DARK_WALL_HALF} `
    + `${y + DARK_WALL_HEIGHT} ${cz + DARK_WALL_HALF}`;
  const spots = { floor: centre };
  try {
    must(node, `server fill ${room} minecraft:red_wool hollow; luminel:light clear; `
      + `camera at ${pos(over(centre, DARK_WALL_HEIGHT - 0.5))} look ${pos(centre)}`);
    const before = read(node, "", spots);
    const lit = read(node, addLight("lamp", over(centre, LIGHT_HEIGHT), "blue"), spots);
    photograph(node, "dark-wall");
    const bluer = change(before, lit, "floor", "b");
    expect(bluer >= DARK_WALL_LIT,
      "a blue lamp in a dark room of red wool keeps its own colour on the floor, as dark as the wool is",
      `blueness +${bluer}; the floor ${["r", "g", "b"].map((c) => Math.round(before.floor[c])).join(" ")} by the `
        + `game's light alone, ${["r", "g", "b"].map((c) => Math.round(lit.floor[c])).join(" ")} under the lamp`);
  } finally {
    send(node, "?luminel:light clear");
    send(node, `?server fill ${room} minecraft:air`);
  }
}

function checkOverlap(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const at = over(centre, LIGHT_HEIGHT);
  const one = read(node, addLight("warm0", at, "warm"), spots).lit;
  const more = Array.from({ length: STACKED - 1 }, (_, i) => addLight(`warm${i + 1}`, at, "warm"));
  const all = read(node, more.join("; "), spots).lit;
  const brightness = (region) => region.r + region.g + region.b;
  const colour = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  expect(brightness(all) >= brightness(one) + LIT && Math.max(all.r, all.g, all.b) <= 255 - HEADROOM,
    `${STACKED} warm lights together light the pad more than one, every channel short of white`,
    `one ${colour(one)}, ${STACKED} ${colour(all)}`);
}

function checkStrength(node, start) {
  const centre = layPad(node, start);
  const onPad = { pad: centre };
  const padBefore = read(node, "", onPad);
  const padLit = read(node, addLight("onPad", over(centre, LIGHT_HEIGHT), "red"), onPad);
  const room = buildRoom(node, start);
  const onFloor = { floor: room };
  must(node, `luminel:light clear; camera at ${pos(over(room, ROOM_CAMERA_HEIGHT))} look ${pos(room)}`);
  const floorBefore = read(node, "", onFloor);
  const floorLit = read(node, addLight("onFloor", over(room, LIGHT_HEIGHT), "red"), onFloor);
  const pad = Math.round(padLit.pad.r - padBefore.pad.r);
  const floor = Math.round(floorLit.floor.r - floorBefore.floor.r);
  expect(floor >= LIT && pad >= KEEPS_ON_GREY * floor,
    "a red light brightens the moonlit pad's red nearly as much as a dark room's white floor",
    `pad ${Math.round(padBefore.pad.r)} +${pad}, the closed room's floor ${Math.round(floorBefore.floor.r)} +${floor}`);
}

function checkSurface(node, start) {
  const centre = layPad(node, start);
  const spots = { pad: centre, lime: onPad(centre, -SURFACE_OFF), black: onPad(centre, SURFACE_OFF) };
  layPatch(node, spots.lime, PATCH_HALF, "lime_wool");
  layPatch(node, spots.black, PATCH_HALF, "black_concrete");
  const before = read(node, "", spots);
  const lit = read(node, [addLight("onPad", over(spots.pad, LIGHT_HEIGHT), "red"),
    addLight("onLime", over(spots.lime, LIGHT_HEIGHT), "red"),
    addLight("onBlack", over(spots.black, LIGHT_HEIGHT), "red")].join("; "), spots);
  const [pad, lime] = ["pad", "lime"].map((name) => change(before, lit, name, "r"));
  const [padRed, blackRed] = ["pad", "black"].map((name) => Math.round(lit[name].r - before[name].r));
  expect(pad >= LIT && lime <= LIME_KEEPS * pad && blackRed <= BLACK_KEEPS * padRed,
    "a red light reddens lime wool much less than the moonlit pad and barely reddens black concrete, taking on each"
      + " surface's own colour",
    `redness: pad ${Math.round(tint(before.pad, "r"))} +${pad}, lime wool ${Math.round(tint(before.lime, "r"))} `
      + `+${lime}; red: pad +${padRed}, black concrete ${Math.round(before.black.r)} +${blackRed}`);
}

/**
 * The places the dim wall is read at along each height, by name, a row a height, none on a whole coordinate, which
 * Blockpilot takes for the middle of a block.
 */
function dimWallSpots(x, y, z) {
  const count = Math.round(2 * DIM_WALL_HALF / DIM_WALL_APART);
  return DIM_WALL_HEIGHTS.map((height, row) => Object.fromEntries(Array.from({ length: count }, (_, at) =>
    [`w${row}_${at}`, [x, y + height, z + 0.5 - DIM_WALL_HALF + (at + 0.5) * DIM_WALL_APART]])));
}

/** The largest step of red between neighbouring places of a row beyond the middle slope of the four round them. */
function largestStep(reading, spots) {
  const reds = Object.keys(spots).map((name) => reading[name].r);
  const slopes = reds.slice(1).map((red, at) => red - reds[at]);
  const steps = slopes.slice(2, -2).map((slope, at) => {
    const round = [slopes[at], slopes[at + 1], slopes[at + 3], slopes[at + 4]].sort((a, b) => a - b);
    return Math.abs(slope - (round[1] + round[2]) / 2);
  });
  return { step: Math.max(...steps), most: Math.max(...reds) };
}

function checkDimWall(node, start) {
  const centre = buildRoom(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const face = x - ROOM_HALF;
  const lamp = `${face} ${y} ${z - DIM_WALL_HALF} ${face} ${y} ${z - DIM_WALL_HALF}`;
  const rows = dimWallSpots(face + SURFACE, y, z);
  try {
    fillBlocks(node, lamp, `light[level=${DIM_WALL_LEVEL}]`);
    must(node, `luminel:light clear; camera at ${pos([x + 2, y + 2, z + 0.5])} look ${pos([face, y + 2, z + 0.5])}; `
      + `luminel:light add red ${pos([face + 2, y + 2, z + 0.5])} colour=ff0000 reach=${DIM_WALL_REACH}`);
    for (const [brightness, gamma] of Object.entries(DIM_WALL_BRIGHTNESS)) {
      must(node, `option gamma ${gamma}`);
      const read = rows.map((spots) => largestStep(readPoints(node, "", spots, DIM_WALL_SPOT), spots));
      photograph(node, `dim-wall-${brightness.toLowerCase()}`);
      expect(read.every(({ step, most }) => most >= DIM_WALL_LIT && step <= DIM_WALL_STEP),
        `at ${brightness} brightness, a plain grey wall in a dim room reads smooth under a red light, no contours`,
        read.map(({ step, most }, row) => `${DIM_WALL_HEIGHTS[row]} blocks up: red up to ${Math.round(most)}, `
          + `largest step ${step.toFixed(1)}`).join("; "));
    }
  } finally {
    send(node, "?option reset");
    send(node, "?luminel:light clear");
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

/** What shows a red pool under a light over the pad's centre, and what takes it away again. */
function pool(centre) {
  return { show: addLight("red", over(centre, LIGHT_HEIGHT), "red"), hide: "luminel:light clear" };
}

/** What shows a mod's red glow lying on the pad's centre, as quads drawn after the lights, and what hides it. */
function glowOn(centre) {
  return { show: `luminel:glow over ${pos(over(centre, GLOW_HEIGHT))} quads=${GLOW_SQUARES}`,
    hide: "luminel:glow off" };
}

/** How much what is shown, a red pool unless given, tints the pad's centre, seen from each height over the pad. */
function poolFrom(node, centre, heights, shown = pool(centre)) {
  const spots = { lit: centre };
  return heights.map((height) => {
    const before = read(node, `${shown.hide}; camera at ${pos(over(centre, height))} look ${pos(centre)}`, spots);
    const lit = read(node, shown.show, spots);
    return change(before, lit, "lit", "r");
  });
}

/** The red pool under water, in a glass tank over the pad, from near and far; the tank is taken away again. */
function poolUnderWater(node, centre, shown, scene = "fog-water") {
  const [x, y, z] = centre.map(Math.floor);
  const low = `${x - PAD_HALF - 1} ${y} ${z - PAD_HALF - 1}`;
  const high = `${x + PAD_HALF + 1} ${y + TANK_DEPTH} ${z + PAD_HALF + 1}`;
  must(node, `server fill ${low} ${high} minecraft:glass hollow`);
  try {
    must(node, `server fill ${x - PAD_HALF} ${y} ${z - PAD_HALF} ${x + PAD_HALF} ${y + TANK_DEPTH - 1} `
      + `${z + PAD_HALF} minecraft:water; wait 60t`);
    const tints = poolFrom(node, centre, WATER_HEIGHTS, shown);
    photograph(node, scene);
    return tints;
  } finally {
    send(node, `?server fill ${low} ${high} minecraft:air`);
  }
}

/** The red pool through blindness's fog, from each of its heights; the effect is taken away again. */
function poolThroughBlindness(node, centre, shown) {
  must(node, "server effect give @p minecraft:blindness infinite 0 true; wait 40t");
  try {
    return poolFrom(node, centre, BLIND_HEIGHTS, shown);
  } finally {
    send(node, "?server effect clear @p");
  }
}

/** The red pool at noon from ten blocks and from near the render distance's edge, and that height. */
function poolAtNoon(node, centre, shown, scene = "fog-noon-far") {
  must(node, `server time set ${NOON}; wait 40t`);
  const far = Math.round(NOON_SHARE * renderDistance(node));
  const tints = poolFrom(node, centre, [CAMERA_HEIGHT, far], shown);
  photograph(node, scene);
  return [...tints, far];
}

function checkGameFog(node, start) {
  const centre = layPad(node, start);
  const [wet, deep] = poolUnderWater(node, centre);
  const [clear, dimmed, hidden] = poolThroughBlindness(node, centre);
  const [near, edge, far] = poolAtNoon(node, centre);
  const blindShare = dimmed / clear;
  expect(wet >= LIT && deep <= WATER_KEEPS * wet,
    `a red pool under water keeps at most ${WATER_KEEPS * 100}% of its tint seen through ${WATER_HEIGHTS[1]} blocks`
      + " of it",
    `from ${WATER_HEIGHTS[0]} blocks +${wet}, from ${WATER_HEIGHTS[1]} +${deep}`);
  expect(clear >= LIT && blindShare >= BLIND_KEEPS[0] && blindShare <= BLIND_KEEPS[1] && Math.abs(hidden) < STILL,
    "a red pool fades through blindness's fog once, and shows nothing past its end",
    `from ${BLIND_HEIGHTS.join(", ")} blocks +${clear}, +${dimmed}, ${hidden}`);
  expect(near >= NOON_LIT && edge <= NOON_KEEPS * near,
    `a red pool at noon seen through the game's fog from ${far} blocks keeps at most half the tint it shows near`,
    `near +${near}, from ${far} blocks +${edge}`);
}

/** A mod's glow, drawn as quads after the lights, through the same three fogs as the pool. */
function checkGlowFog(node, start) {
  const centre = layPad(node, start);
  const glow = glowOn(centre);
  const [wet, deep] = poolUnderWater(node, centre, glow, "glow-fog-water");
  const [clear, dimmed, hidden] = poolThroughBlindness(node, centre, glow);
  const [near, edge, far] = poolAtNoon(node, centre, glow, "glow-fog-noon-far");
  send(node, `?${glow.hide}`);
  const blindShare = dimmed / clear;
  expect(wet >= GLOW_LIT && deep <= WATER_KEEPS * wet && clear >= GLOW_LIT && blindShare >= BLIND_KEEPS[0]
    && blindShare <= BLIND_KEEPS[1] && Math.abs(hidden) < STILL && near >= GLOW_LIT && edge <= NOON_KEEPS * near,
    "a mod's glow drawn as quads after the lights fades through water, blindness and the render distance's fog as a"
      + " pool does",
    `water from ${WATER_HEIGHTS.join(", ")} blocks +${wet}, +${deep}; blindness from ${BLIND_HEIGHTS.join(", ")} `
      + `+${clear}, +${dimmed}, ${hidden}; noon near +${near}, from ${far} blocks +${edge}`);
}

export const CHECKS = [
  { name: "overlap", needs: ["drawing", "own-shading"], run: checkOverlap,
    about: "overlapping lights share the headroom the surface has left rather than clip to white" },
  { name: "strength", needs: ["drawing", "own-shading"], run: checkStrength,
    about: "a lone light keeps its strength on a surface the night already lights, as on a dark room's floor" },
  { name: "surface", needs: ["drawing", "own-shading"], run: checkSurface,
    about: "light takes on a surface's own colour: less on lime wool, little on black, all of it on the white pad" },
  { name: "dim-wall", needs: ["drawing", "own-shading"], run: checkDimWall,
    about: "a plain grey wall in a dim room reads smooth under a light, free of the picture's rounding contours" },
  { name: "dark-wall", needs: ["drawing", "own-shading"], run: checkDarkWall,
    about: "a lamp in a dark room keeps its own colour on a wall of another: blue on red wool" },
  { name: "game-fog", needs: ["drawing", "own-shading"], run: checkGameFog,
    about: "the game's own fog thins a pool with the surface under it: water, blindness, the render distance's edge" },
  { name: "glow-fog", needs: ["drawing", "after-lights", "own-shading"], run: checkGlowFog,
    about: "the game's own fog thins a mod's glow, drawn as quads after the lights, as it thins a pool" },
];
