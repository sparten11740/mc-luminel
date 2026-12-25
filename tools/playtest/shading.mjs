// The checks of how Luminel's renderer shades light on a surface: overlapping lights' headroom, a light's strength on
// a lit surface, the surface's own color, the game's fog over it, and the normal it is shaded by.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { crc32, deflateSync } from "node:zlib";
import { must, send } from "../blockpilot.mjs";
import { minecraftAtLeast, sleep } from "../nodes.mjs";
import { loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import { renderDistance } from "./packs.mjs";
import {
  addLight, buildRoom, CAMERA_HEIGHT, change, displayState, fillBlocks, gateScene, layPad, layPatch, letTheSkyIn,
  LIGHT_HEIGHT, LIT, litShare, onPad, over, PAD_HALF, photograph, pos, read, readPicture, readPoints,
  ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, shutTheSky, SPOT, STILL, stillApart, STRIP_BLOCK_LIGHT, SURFACE, tint,
  untilDark,
} from "./pad.mjs";
import { detailStep, expect, loggedSince, logMark, RUN, skip } from "./run.mjs";

// How many warm lights hang together, enough that adding them would clip every channel, and the least a channel must
// stay below 255 under them.
const STACKED = 3;
const HEADROOM = 5;
// The least share of what a red light adds to the dark room's white floor that it must add to the moonlit pad: grown,
// the pad keeps 91% (+100 against +110); screened alone it kept under 80%.
const KEEPS_ON_GRAY = 0.85;
// The surface check: how far west of the center its lime wool lies and east its black concrete, each patch's half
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
// near by (20 before the falloff of 19 November, times the 0.59 of its strength the light keeps there), and the most
// of that it keeps far off.
const NOON = 6000;
const NOON_SHARE = 0.97;
const NOON_LIT = 12;
const NOON_KEEPS = 0.5;
// A mod's glow: its height over the pad, how many squares of two blocks it is, wide enough to read from far off, and
// the least it must redden the pad seen near, for its fading to be read.
const GLOW_HEIGHT = 0.02;
const GLOW_SQUARES = 4;
const GLOW_LIT = 15;

// The dim wall check: the level of the light block at the foot of the closed room's west wall, which the game's light
// falls away from along the wall; the red light's reach (16, keeping 0.56 of the strength 8 gave the wall before the
// falloff of 19 November); the heights over the floor the wall is read along, each the middle of a row of blocks; how
// far north and south of the room's middle, how far apart and how far round each place, in blocks; and the game's
// brightness settings it is played at.
const DIM_WALL_LEVEL = 5;
const DIM_WALL_REACH = 16;
const DIM_WALL_HEIGHTS = [1.5, 2.5];
const DIM_WALL_HALF = 3;
const DIM_WALL_APART = 1 / 8;
const DIM_WALL_SPOT = 1 / 40;
const DIM_WALL_BRIGHTNESS = { default: 0.5, Moody: 0 };
// The dark wall check's closed room of red wool: how far east of the start, its half width and height inside, in
// blocks, and the least a blue lamp must turn its floor bluer: 70 before the falloff of 19 November, times the share of
// its strength the standard light keeps at the floor (0.59); with the wool's hue taken in the dark it read +25 then.
const DARK_WALL_EAST = 30;
const DARK_WALL_HALF = 4;
const DARK_WALL_HEIGHT = 5;
const DARK_WALL_LIT = 41;
// The least red the light must show on the wall, and the most its red may step between two places beyond its slope
// either side of them: read off the picture alone, its rounding divided by the game's light, it stepped 5 to 19.
const DIM_WALL_LIT = 30;
const DIM_WALL_STEP = 3.5;
// The hatching check's wall of white concrete, west of the start, its half length north and south and its height; a
// strip lying a 32nd off its face, so high up it, reaching so far north and south and so far out; and the camera, so
// far east, up and south of the place it looks at, 3.5 blocks under the strip, about 23 blocks off, in blocks.
const HATCH_WALL_WEST = 40;
const HATCH_WALL_HALF = 40;
const HATCH_WALL_HIGH = 10;
const HATCH_STRIP_HIGH = 8;
const HATCH_STRIP_OFF = 1 / 32;
const HATCH_STRIP_HALF = 20;
const HATCH_REACH = 32;
const HATCH_LOOK_HIGH = 4.5;
const HATCH_CAMERA = [20, 7.5, 10];
// The hatching check's far views, near the edge of the grid that tells blocks from entities: the place looked at so
// far north of the wall's middle, and the camera so far east, up and south of it, about 45 blocks off at 60 degrees
// to the wall's face and at a graze, 82 degrees, where the view ray reaches a 16th of a block only 0.009 deep.
const HATCH_FAR_NORTH = 15;
const HATCH_FAR_CAMERA = [22.2, 7.5, 38.5];
const HATCH_GRAZE_CAMERA = [6.3, 7.5, 44.6];
// How long a check of block faces' normals waits once its scene is lit: the grids round the camera, made afresh for the
// first light after half a minute without, read the blocks in view within a share of each frame (at 20 ticks the wall
// hatched 5.7% with its faces' normals, its blocks not read yet).
const GRIDS_READ = "100t";
// The middle of the frame read, at its own resolution, as Blockpilot's crop takes it; how far a channel must move
// between the depth as it is and as coarse as a 24-bit buffer's at 3840 by 2054 for a pixel to be hatched, 0-255; the
// most of the middle so hatched with faces' normals, 0.00 to 0.02% played, where 0.13 and 0.37% were with the block
// looked for a 4096th along the view ray, short of the depth's error; and the least with every normal rebuilt, where
// 5.3 to 5.7% of it was.
const HATCH_CROP = "0.4,0.4,0.6,0.6";
const HATCH_STEP = 3;
const HATCH_MOST = 0.001;
const HATCH_SHOWN = 0.02;
// The turned-entity check: a white block display so far west and south of the start, turned this far about the
// vertical, its cube's half side, a light so far from the cube's middle at 45 degrees to the face read, of this reach,
// the camera, so far out from that face and up, and the half side of the spot read on the face, in blocks.
const TURNED_WEST = 20;
const TURNED_SOUTH = 40;
const TURNED_DEGREES = 30;
const TURNED_HALF = 0.3;
const TURNED_LIGHT_OFF = 1.5;
const TURNED_REACH = 6;
const TURNED_CAMERA_OFF = 3.3;
const TURNED_CAMERA_HIGH = 1;
const TURNED_SPOT = 0.1;
// The tilted-entity check: a white block display, a cube so wide, turned so few degrees, within the depth's noise of
// an axis, standing so far west and north of the start, with a strip lying on its face as on the hatching check's wall,
// the camera as far off and as askew; and the most of the frame's middle its face's normals may move a channel by
// HATCH_STEP: 0.01% played, where 31.6% moved as the angle alone took the face for flat.
const TILTED_DEGREES = 6;
const TILTED_SIDE = 10;
const TILTED_WEST = 30;
const TILTED_NORTH = 40;
const TILTED_MOVED = 0.005;
// The alpha check's pack, giving white concrete a yellow texture whose alpha is 254 of 255, as a cutout entity's texel
// or a pack's may be, and the share of the pad's blue that texture must leave, showing the pack in use.
const ALPHA_PACK = "luminel-test-alpha";
const ALPHA_PACK_DESCRIPTION = "Luminel's play tests: white concrete at alpha 254";
const ALPHA_TEXEL = [255, 255, 0, 254];
const ALPHA_TEXTURE_SIDE = 16;
const ALPHA_BLUE_KEPT = 0.5;
// From 26.1 the game draws a block whose texture's alpha falls short of 255 as translucent terrain.
const LAYERS_BY_TEXTURE = "26.1";
// What the game logs where it cannot read a summoned entity's data, leaving it unset: a block display then holds air.
const DATA_REFUSED = "Serialization errors";
// The texels check: the camera this high over its patch's south edge, looking at the patch this far north of it, and
// the player this far south of the dark box's camera, in blocks; the middle of the frame read so many times each with
// every texel of the game light's grids read once a block and once for the blocks sharing it, in turn; the least share
// of its pixels that must hold still in every frame each way, of which none may differ from one way to the other, and
// the least share the lights must move; how long the strip standing in is, over no light block, whose game light
// would flicker from frame to frame.
const TEXELS_HIGH = 4;
const TEXELS_AHEAD = 6;
const TEXELS_PLAYER_SOUTH = 10;
const TEXELS_CROP = "0.25,0.1,0.75,0.9";
const TEXELS_READS = 2;
const TEXELS_STILL = 0.5;
const TEXELS_LIT_SHARE = 0.05;
const TEXELS_STRIP = 5;
// The surfaces check's glowstone, with a light standing in inside it, lies this far east and south of the center.
const OWN_BLOCK = [-1, 1];
// The surfaces check's second strip, fading in: its color, the seconds a frame is given to settle with the game
// paused, as waits in ticks cannot run then, and the game to go on once let go, and how many times it is placed to
// catch its fade, which a stall as its shader is first compiled can let get away before the pause.
const FADING_COLOR = "ff8040";
const PAUSED_SETTLE_SECONDS = 1;
const FADE_CATCH_TRIES = 3;
// How long the programs drawing masks may take to compile, a second a try.
const COMPILE_TRIES = 60;
// Its far patch, lit past where the grid's light fades by two lights hanging in other light whose reach meets: how far
// north of the pad's center it lies and its half width; the camera's height over the pad's south edge, looking at it;
// the light block of level 15 one light hangs in, and how far east of it the other hangs, in 11, and their reach.
const FAR_NORTH = 38;
const FAR_HALF = 4;
const FAR_CAMERA_HIGH = 2.5;
const FAR_LEVEL = 15;
const FAR_APART = 4;
const FAR_REACH = 8;
// The own-blocks scene's far wall of glowstone has a light standing in inside each row. These give its half width and
// height, and how far in front of it the far lights hang, in blocks.
const OWN_WALL_HALF = 6;
const OWN_WALL_HIGH = 7;
const OWN_WALL_OUT = 3;
// Its near glowstone, with a light standing in inside, lies this far east and south of the pad's center. The plain
// light lighting it hangs this far south of it.
const OWN_NEAR = [2, 0];
const OWN_NEAR_OUT = 1.5;
// The part of the frame farOwnBlocks reads, the wall's face alone.
const OWN_WALL_CROP = "0.47,0.47,0.53,0.53";

/**
 * A blue lamp in a closed room of red wool, east of the start: how much bluer the floor under it turns, and its
 * color there.
 */
function checkDarkWall(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const center = [x + DARK_WALL_EAST + 0.5, y, z + 0.5];
  const [cx, , cz] = center.map(Math.floor);
  const room = `${cx - DARK_WALL_HALF} ${y - 1} ${cz - DARK_WALL_HALF} ${cx + DARK_WALL_HALF} `
    + `${y + DARK_WALL_HEIGHT} ${cz + DARK_WALL_HALF}`;
  const spots = { floor: center };
  try {
    must(node, `server fill ${room} minecraft:red_wool hollow; luminel:light clear; `
      + `camera at ${pos(over(center, DARK_WALL_HEIGHT - 0.5))} look ${pos(center)}`);
    const before = read(node, "", spots);
    const lit = read(node, addLight("lamp", over(center, LIGHT_HEIGHT), "blue"), spots);
    photograph(node, "dark-wall");
    const bluer = change(before, lit, "floor", "b");
    expect(bluer >= DARK_WALL_LIT,
      "a blue lamp in a dark room of red wool keeps its own color on the floor, as dark as the wool is",
      `blueness +${bluer}; the floor ${["r", "g", "b"].map((c) => Math.round(before.floor[c])).join(" ")} by the `
        + `game's light alone, ${["r", "g", "b"].map((c) => Math.round(lit.floor[c])).join(" ")} under the lamp`);
  } finally {
    send(node, "?luminel:light clear");
    send(node, `?server fill ${room} minecraft:air`);
  }
}

function checkOverlap(node, start) {
  const center = layPad(node, start);
  const spots = { lit: center };
  const at = over(center, LIGHT_HEIGHT);
  const one = read(node, addLight("warm0", at, "warm"), spots).lit;
  const more = Array.from({ length: STACKED - 1 }, (_, i) => addLight(`warm${i + 1}`, at, "warm"));
  const all = read(node, more.join("; "), spots).lit;
  const brightness = (region) => region.r + region.g + region.b;
  const color = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  expect(brightness(all) >= brightness(one) + LIT && Math.max(all.r, all.g, all.b) <= 255 - HEADROOM,
    `${STACKED} warm lights together light the pad more than one, every channel short of white`,
    `one ${color(one)}, ${STACKED} ${color(all)}`);
}

function checkStrength(node, start) {
  const center = layPad(node, start);
  const onPad = { pad: center };
  const padBefore = read(node, "", onPad);
  const padLit = read(node, addLight("onPad", over(center, LIGHT_HEIGHT), "red"), onPad);
  const room = buildRoom(node, start);
  const onFloor = { floor: room };
  must(node, `luminel:light clear; camera at ${pos(over(room, ROOM_CAMERA_HEIGHT))} look ${pos(room)}`);
  const floorBefore = read(node, "", onFloor);
  const floorLit = read(node, addLight("onFloor", over(room, LIGHT_HEIGHT), "red"), onFloor);
  const pad = Math.round(padLit.pad.r - padBefore.pad.r);
  const floor = Math.round(floorLit.floor.r - floorBefore.floor.r);
  expect(floor >= LIT && pad >= KEEPS_ON_GRAY * floor,
    "a red light brightens the moonlit pad's red nearly as much as a dark room's white floor",
    `pad ${Math.round(padBefore.pad.r)} +${pad}, the closed room's floor ${Math.round(floorBefore.floor.r)} +${floor}`);
}

function checkSurface(node, start) {
  const center = layPad(node, start);
  const spots = { pad: center, lime: onPad(center, -SURFACE_OFF), black: onPad(center, SURFACE_OFF) };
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
      + " surface's own color",
    `redness: pad ${Math.round(tint(before.pad, "r"))} +${pad}, lime wool ${Math.round(tint(before.lime, "r"))} `
      + `+${lime}; red: pad +${padRed}, black concrete ${Math.round(before.black.r)} +${blackRed}`);
}

/** A chunk of a PNG file: its length, type, data and checksum. */
function pngChunk(type, data) {
  const body = Buffer.concat([Buffer.from(type), data]);
  const framed = Buffer.alloc(body.length + 8);
  framed.writeUInt32BE(data.length, 0);
  body.copy(framed, 4);
  framed.writeUInt32BE(crc32(body), body.length + 4);
  return framed;
}

/** A PNG image of that side, every pixel the texel given as red, green, blue and alpha. */
export function plainPng(side, texel) {
  return paintedPng(side, side, () => texel);
}

/** A PNG image of that size, each pixel the texel, red, green, blue and alpha, given for its x and y. */
export function paintedPng(width, height, texelAt) {
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header.set([8, 6], 8);
  const rows = Array.from({ length: height }, (_, y) =>
    Buffer.from([0, ...Array.from({ length: width }, (_, x) => texelAt(x, y)).flat()]));
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), pngChunk("IHDR", header),
    pngChunk("IDAT", deflateSync(Buffer.concat(rows))), pngChunk("IEND", Buffer.alloc(0))]);
}

/** Writes the alpha check's pack into its folder. */
function writeAlphaPack(folder) {
  const textures = join(folder, "assets", "minecraft", "textures", "block");
  mkdirSync(textures, { recursive: true });
  writePackMeta(folder, ALPHA_PACK_DESCRIPTION);
  writeFileSync(join(textures, "white_concrete.png"), plainPng(ALPHA_TEXTURE_SIDE, ALPHA_TEXEL));
}

/**
 * The pad given a texture whose alpha is 254, which Luminel's particle shader marks particles with: lit as any other
 * surface, in a frame drawing no such particle.
 */
function checkAlpha(node, start) {
  if (minecraftAtLeast(node, LAYERS_BY_TEXTURE)) {
    skip("alpha", "from 26.1 a block whose texture's alpha is under 255 is translucent terrain");
    return;
  }
  const center = layPad(node, start);
  const spots = { pad: center };
  const pack = testPackFolder(node, ALPHA_PACK, ALPHA_PACK_DESCRIPTION);
  writeAlphaPack(pack);
  try {
    const plain = read(node, "", spots);
    loadingResources(node, `luminel:packs on ${ALPHA_PACK}`);
    const before = read(node, "", spots);
    expect(before.pad.b <= ALPHA_BLUE_KEPT * plain.pad.b, "the alpha check's pack yellows the pad",
      `blue ${Math.round(plain.pad.b)} without it, ${Math.round(before.pad.b)} with it`);
    const lit = read(node, addLight("alpha", over(spots.pad, LIGHT_HEIGHT), "red"), spots);
    const redder = change(before, lit, "pad", "r");
    expect(redder >= LIT, "a red light lights a surface whose texture's alpha is 254", `redness +${redder}`);
  } finally {
    send(node, "?luminel:light remove alpha");
    loadingResources(node, `luminel:packs off ${ALPHA_PACK}`);
    rmSync(pack, { recursive: true, force: true });
  }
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

/** The largest step of red between neighboring places of a row beyond the middle slope of the four round them. */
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
  const center = buildRoom(node, start);
  const [x, y, z] = center.map(Math.floor);
  const face = x - ROOM_HALF;
  const lamp = `${face} ${y} ${z - DIM_WALL_HALF} ${face} ${y} ${z - DIM_WALL_HALF}`;
  const rows = dimWallSpots(face + SURFACE, y, z);
  try {
    fillBlocks(node, lamp, `light[level=${DIM_WALL_LEVEL}]`);
    must(node, `luminel:light clear; camera at ${pos([x + 2, y + 2, z + 0.5])} look ${pos([face, y + 2, z + 0.5])}; `
      + `luminel:light add red ${pos([face + 2, y + 2, z + 0.5])} color=ff0000 reach=${DIM_WALL_REACH}`);
    for (const [brightness, gamma] of Object.entries(DIM_WALL_BRIGHTNESS)) {
      must(node, `option gamma ${gamma}`);
      const read = rows.map((spots) => largestStep(readPoints(node, "", spots, DIM_WALL_SPOT), spots));
      photograph(node, `dim-wall-${brightness.toLowerCase()}`);
      expect(read.every(({ step, most }) => most >= DIM_WALL_LIT && step <= DIM_WALL_STEP),
        `at ${brightness} brightness, a plain gray wall in a dim room reads smooth under a red light, no contours`,
        read.map(({ step, most }, row) => `${DIM_WALL_HEIGHTS[row]} blocks up: red up to ${Math.round(most)}, `
          + `largest step ${step.toFixed(1)}`).join("; "));
    }
  } finally {
    send(node, "?option reset");
    send(node, "?luminel:light clear");
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

/** The middle of the frame shown now, at its own resolution, once the picture has settled. */
function middle(node, steps) {
  return readPicture(must(node, `${steps}; wait ${SETTLE}; screenshot 1280 hud=off crop=${HATCH_CROP}`).file);
}

/** The share of two pictures' pixels in which a channel moves by HATCH_STEP or more from one to the other. */
function hatchedShare(first, second) {
  let hatched = 0;
  for (let at = 0; at < first.bytes.length; at += first.channels) {
    const moved = [0, 1, 2].some((channel) => Math.abs(first.bytes[at + channel] - second.bytes[at + channel])
      >= HATCH_STEP);
    hatched += moved ? 1 : 0;
  }
  return hatched / (first.width * first.height);
}

/** How much of the frame's middle hatches as the depth turns as coarse as a 24-bit buffer's at 4K, after steps. */
function hatchingAfter(node, steps = "") {
  const exact = middle(node, `${steps ? `${steps}; ` : ""}luminel:coarsedepth off`);
  const coarse = middle(node, "luminel:coarsedepth on");
  return hatchedShare(exact, coarse);
}

/**
 * Reads the hatching check's wall from a camera so far east, up and south of a place looked at: how much of the frame's
 * middle hatches as the depth turns coarse with faces' normals, and with every normal rebuilt.
 */
function hatchingFrom(node, look, camera, scene) {
  must(node, `camera at ${pos(look.map((at, axis) => at + camera[axis]))} look ${pos(look)}; wait ${GRIDS_READ}`);
  const own = hatchingAfter(node);
  photograph(node, scene);
  const rebuilt = hatchingAfter(node, "luminel:facenormals off");
  send(node, `?luminel:facenormals ${RUN.faceNormals}`);
  return { own, rebuilt, seen: `hatched ${(own * 100).toFixed(2)}% of the middle, ${(rebuilt * 100).toFixed(2)}% with`
    + " every normal rebuilt" };
}

function checkHatching(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const wall = x - HATCH_WALL_WEST;
  const face = wall + 1;
  const corners = `${wall} ${y} ${z - HATCH_WALL_HALF} ${wall} ${y + HATCH_WALL_HIGH - 1} ${z + HATCH_WALL_HALF}`;
  const look = [face, y + HATCH_LOOK_HIGH, z + 0.5];
  const strip = (south) => pos([face + HATCH_STRIP_OFF, y + HATCH_STRIP_HIGH, z + 0.5 + south]);
  try {
    fillBlocks(node, corners, "white_concrete");
    must(node, `luminel:light add strip ${strip(-HATCH_STRIP_HALF)} ${strip(HATCH_STRIP_HALF)} color=ffffff `
      + `reach=${HATCH_REACH} facing=1,0,0`);
    const near = hatchingFrom(node, look, HATCH_CAMERA, "hatching");
    expect(near.own <= HATCH_MOST && near.rebuilt >= HATCH_SHOWN,
      "a wall a strip lies on, seen from 23 blocks, reads with the depth as coarse as NVIDIA's at 4K as with it as it"
        + " is, block faces taking their axis for their normal", near.seen);
    const farLook = [face, look[1], look[2] - HATCH_FAR_NORTH];
    const far = hatchingFrom(node, farLook, HATCH_FAR_CAMERA, "hatching-far");
    expect(far.own <= HATCH_MOST && far.rebuilt >= HATCH_SHOWN,
      "so does it seen from 45 blocks, near the edge of the grid that tells blocks from entities", far.seen);
    const graze = hatchingFrom(node, farLook, HATCH_GRAZE_CAMERA, "hatching-graze");
    expect(graze.own <= HATCH_MOST, "and seen at a graze from there", graze.seen);
  } finally {
    send(node, `?luminel:coarsedepth off; ?luminel:facenormals ${RUN.faceNormals}; ?luminel:light clear; `
      + `?server fill ${corners} minecraft:air`);
  }
}

/** A place so far out from a point along a direction turned this many degrees from east towards north, so high. */
function turnedFrom([x, y, z], degrees, out, high = 0) {
  const angle = degrees * Math.PI / 180;
  return [x + out * Math.cos(angle), y + high, z - out * Math.sin(angle)];
}

/**
 * The summoning on a node of a white cube, its half side so long, turned so many degrees about its middle and standing
 * on a place: the display turns its cube about the cube's corner, which is moved back by the turned half sides east and
 * south (north turned, negated).
 */
function turnedCube(node, at, degrees, half) {
  const quarter = degrees * Math.PI / 360;
  const [ax, , az] = turnedFrom([0, 0, 0], degrees, half);
  const [bx, , bz] = turnedFrom([0, 0, 0], degrees + 90, half);
  const transformation = `{left_rotation:[0f,${Math.sin(quarter).toFixed(5)}f,0f,${Math.cos(quarter).toFixed(5)}f],`
    + `right_rotation:[0f,0f,0f,1f],translation:[${(bx - ax).toFixed(4)}f,0f,${(bz - az).toFixed(4)}f],`
    + `scale:[${2 * half}f,${2 * half}f,${2 * half}f]}`;
  return `server summon block_display ${at.map((coordinate) => coordinate.toFixed(3)).join(" ")} `
    + `{block_state:${displayState(node, "white_concrete")},`
    + `transformation:${transformation}}`;
}

/** Throws where the game has logged since the mark that it could not read a summoned entity's data, and why. */
function mustHaveRead(node, mark) {
  const logged = loggedSince(node, mark);
  const refused = logged.findIndex((line) => line.includes(DATA_REFUSED));
  if (refused >= 0) {
    throw new Error(`the game could not read the summoned cube's data${logged[refused + 1] ?? ""}`);
  }
}

/** How far apart two readings of a spot lie, in their most different channel, 0-255. */
function apartAtMost(first, second) {
  return Math.max(...["r", "g", "b"].map((channel) => Math.abs(first[channel] - second[channel])));
}

function checkTurnedEntity(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const standing = [x - TURNED_WEST + 0.5, y, z + TURNED_SOUTH + 0.5];
  const middleAt = over(standing, TURNED_HALF);
  const faceAt = turnedFrom(middleAt, TURNED_DEGREES, TURNED_HALF + SURFACE);
  const spots = { face: faceAt };
  const mark = logMark(node);
  try {
    must(node, `${turnedCube(node, standing, TURNED_DEGREES, TURNED_HALF)}; camera at `
      + `${pos(turnedFrom(middleAt, TURNED_DEGREES, TURNED_CAMERA_OFF, TURNED_CAMERA_HIGH))} look ${pos(faceAt)}`);
    const dark = readPoints(node, "", spots, TURNED_SPOT);
    mustHaveRead(node, mark);
    const lit = `luminel:light add side ${pos(turnedFrom(middleAt, TURNED_DEGREES + 45, TURNED_LIGHT_OFF))} `
      + `color=ffffff reach=${TURNED_REACH}`;
    const own = readPoints(node, lit, spots, TURNED_SPOT);
    const rebuilt = readPoints(node, "luminel:facenormals off", spots, TURNED_SPOT);
    const apart = apartAtMost(own.face, rebuilt.face);
    const lifted = Math.round(own.face.r - dark.face.r);
    expect(lifted >= LIT && apart <= STILL,
      `an entity's face turned ${TURNED_DEGREES} degrees keeps the normal rebuilt from the depth`,
      `the light lifts its red +${lifted}; with faces' normals ${Math.round(apart)} from every normal rebuilt`);
  } finally {
    send(node, `?luminel:facenormals ${RUN.faceNormals}; ?luminel:light clear; ?server kill @e[type=block_display]`);
  }
}

function checkTiltedEntity(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const standing = [x - TILTED_WEST + 0.5, y, z - TILTED_NORTH + 0.5];
  const half = TILTED_SIDE / 2;
  const look = turnedFrom(standing, TILTED_DEGREES, half, HATCH_LOOK_HIGH);
  const strip = (along) => pos(turnedFrom(turnedFrom(standing, TILTED_DEGREES, half + HATCH_STRIP_OFF,
    HATCH_STRIP_HIGH), TILTED_DEGREES + 90, along));
  const facing = turnedFrom([0, 0, 0], TILTED_DEGREES, 1).map((axis) => axis.toFixed(4)).join(",");
  const [east, high, south] = HATCH_CAMERA;
  const camera = turnedFrom(look, TILTED_DEGREES - Math.atan2(south, east) * 180 / Math.PI, Math.hypot(east, south),
    high);
  const mark = logMark(node);
  try {
    must(node, `${turnedCube(node, standing, TILTED_DEGREES, half)}; luminel:light add strip ${strip(half - 1)} `
      + `${strip(1 - half)} color=ffffff reach=${HATCH_REACH} facing=${facing}; camera at ${pos(camera)} `
      + `look ${pos(look)}; wait ${GRIDS_READ}`);
    mustHaveRead(node, mark);
    const own = middle(node, "luminel:coarsedepth off");
    const rebuilt = middle(node, "luminel:facenormals off");
    const moved = hatchedShare(own, rebuilt);
    photograph(node, "tilted-entity");
    expect(moved <= TILTED_MOVED,
      `an entity's face turned ${TILTED_DEGREES} degrees, in the air, keeps the normal rebuilt from the depth: a strip`
        + " lying on it lights it as with every normal rebuilt",
      `${(moved * 100).toFixed(2)}% of the middle moved by its faces' normals`);
  } finally {
    send(node, `?luminel:facenormals ${RUN.faceNormals}; ?luminel:light clear; ?server kill @e[type=block_display]`);
  }
}

/** What shows a red pool under a light over the pad's center, and what takes it away again. */
function pool(center) {
  return { show: addLight("red", over(center, LIGHT_HEIGHT), "red"), hide: "luminel:light clear" };
}

/** What shows a mod's red glow lying on the pad's center, as quads drawn after the lights, and what hides it. */
function glowOn(center) {
  return { show: `luminel:glow over ${pos(over(center, GLOW_HEIGHT))} quads=${GLOW_SQUARES}`,
    hide: "luminel:glow off" };
}

/** How much what is shown, a red pool unless given, tints the pad's center, seen from each height over the pad. */
function poolFrom(node, center, heights, shown = pool(center)) {
  const spots = { lit: center };
  return heights.map((height) => {
    const before = read(node, `${shown.hide}; camera at ${pos(over(center, height))} look ${pos(center)}`, spots);
    const lit = read(node, shown.show, spots);
    return change(before, lit, "lit", "r");
  });
}

/** The red pool under water, in a glass tank over the pad, from near and far; the tank is taken away again. */
function poolUnderWater(node, center, shown, scene = "fog-water") {
  const [x, y, z] = center.map(Math.floor);
  const low = `${x - PAD_HALF - 1} ${y} ${z - PAD_HALF - 1}`;
  const high = `${x + PAD_HALF + 1} ${y + TANK_DEPTH} ${z + PAD_HALF + 1}`;
  must(node, `server fill ${low} ${high} minecraft:glass hollow`);
  try {
    must(node, `server fill ${x - PAD_HALF} ${y} ${z - PAD_HALF} ${x + PAD_HALF} ${y + TANK_DEPTH - 1} `
      + `${z + PAD_HALF} minecraft:water; wait 60t`);
    const tints = poolFrom(node, center, WATER_HEIGHTS, shown);
    photograph(node, scene);
    return tints;
  } finally {
    send(node, `?server fill ${low} ${high} minecraft:air`);
  }
}

/** The red pool through blindness's fog, from each of its heights; the effect is taken away again. */
function poolThroughBlindness(node, center, shown) {
  must(node, "server effect give @p minecraft:blindness infinite 0 true; wait 40t");
  try {
    return poolFrom(node, center, BLIND_HEIGHTS, shown);
  } finally {
    send(node, "?server effect clear @p");
  }
}

/** The red pool at noon from ten blocks and from near the render distance's edge, and that height. */
function poolAtNoon(node, center, shown, scene = "fog-noon-far") {
  must(node, `server time set ${NOON}; wait 40t`);
  const far = Math.round(NOON_SHARE * renderDistance(node));
  const tints = poolFrom(node, center, [CAMERA_HEIGHT, far], shown);
  photograph(node, scene);
  return [...tints, far];
}

function checkGameFog(node, start) {
  const center = layPad(node, start);
  const [wet, deep] = poolUnderWater(node, center);
  const [clear, dimmed, hidden] = poolThroughBlindness(node, center);
  const [near, edge, far] = poolAtNoon(node, center);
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
  const center = layPad(node, start);
  const glow = glowOn(center);
  const [wet, deep] = poolUnderWater(node, center, glow, "glow-fog-water");
  const [clear, dimmed, hidden] = poolThroughBlindness(node, center, glow);
  const [near, edge, far] = poolAtNoon(node, center, glow, "glow-fog-noon-far");
  send(node, `?${glow.hide}`);
  const blindShare = dimmed / clear;
  expect(wet >= GLOW_LIT && deep <= WATER_KEEPS * wet && clear >= GLOW_LIT && blindShare >= BLIND_KEEPS[0]
    && blindShare <= BLIND_KEEPS[1] && Math.abs(hidden) < STILL && near >= GLOW_LIT && edge <= NOON_KEEPS * near,
    "a mod's glow drawn as quads after the lights fades through water, blindness and the render distance's fog as a"
      + " pool does",
    `water from ${WATER_HEIGHTS.join(", ")} blocks +${wet}, +${deep}; blindness from ${BLIND_HEIGHTS.join(", ")} `
      + `+${clear}, +${dimmed}, ${hidden}; noon near +${near}, from ${far} blocks +${edge}`);
}

/**
 * Draws a scene of blocks facing every way round its lights with every texel of the game light's grids read once a
 * block and once for the blocks sharing it, under the moon and in the dark, with and without a light standing in, at
 * full and half the resolution: sharing a texel's read moves no pixel holding still both ways.
 */
function checkTexels(node, start) {
  underTheMoonAndInTheDark(node, start, texelsJudged);
}

/**
 * Draws the texels check's scene with a light standing in, under the moon and in the dark, at full and half the
 * resolution, with a stand-in pixel's surface worked out once and for each light in turn: working it out once, as the
 * lights there show on every surface alike, moves no pixel holding still both ways. A light's own block holds so near
 * the camera; past where the grid's light fades, its faces lit by lights hanging in other light read apart.
 */
function checkSurfaces(node, start) {
  underTheMoonAndInTheDark(node, start, surfacesJudged);
  farSurfaces(node, start);
  farOwnBlocks(node, start);
}

/**
 * Draws the texels check's scene, no light in it shining through a mask, by the programs drawing masks and by the
 * others in turn, so the light of a scene doesn't change as a masked lamp comes into view, but for a step of a
 * pixel's color, as a driver may round other code: under the moon, in the dark, there with a light standing in too,
 * fading and not, and a frame the others draw split by distance.
 */
function checkMaskPrograms(node, start) {
  try {
    underTheMoonAndInTheDark(node, start, maskProgramsJudged);
    withFarSurfaces(node, start, (unlit) => maskProgramsRead(node, "a far patch in other light", unlit,
      ["stand-in per light split", "stand-in per light"], true));
  } finally {
    send(node, "?luminel:masks asked; ?luminel:detail auto");
  }
}

function maskProgramsJudged(node, center, where, shaders) {
  texelsScene(node, center, (unlit) => {
    maskProgramsRead(node, `${where}, ${shaders[0]}`, unlit, [shaders[0], shaders[0]]);
    if (shaders[0] === "sky") {
      return;
    }
    standInTexelsScene(node, center);
    maskProgramsRead(node, `${where}, a light standing in`, unlit, [shaders[1], shaders[1]]);
    pausedFading(node, center, () => maskProgramsRead(node, `${where}, a light standing in fading in`, unlit,
      ["stand-in fading", "stand-in fading"], true));
  });
}

/** Has the programs drawing masks draw every frame, and waits until those of this one are compiled. */
export function awaitMaskPrograms(node, scene) {
  let drawn = false;
  for (let tries = 0; !drawn && tries < COMPILE_TRIES; tries++) {
    sleep(PAUSED_SETTLE_SECONDS);
    ({ drawn } = must(node, "luminel:masks always"));
  }
  expect(drawn, `${scene}, the programs drawing masks are compiled`, `drawn ${drawn}`);
}

/** Has the programs drawing masks compiled at both details, then reads the frame drawn by the others and by them. */
function maskProgramsRead(node, scene, unlit, [asked, always], paused = false) {
  for (const detail of ["full", "half"]) {
    send(node, detailStep(detail));
    awaitMaskPrograms(node, `${scene}, at ${detail} resolution`);
  }
  readBothWays(node, scene, unlit, { command: "masks", paused, within: 1, ways: [["asked", asked], ["always", always]],
    claim: "the programs drawing masks draw the frame as those without" });
}

/**
 * Lights a glowstone on the pad under the moon by a light standing in inside it, the game paused, at full and half the
 * resolution, with luminel:ownskip off and on: skipping the lights standing in on a light's own block moves no pixel
 * holding still both ways, with that light alone, where the half-resolution pass lets the block's pixels go as shown,
 * and with a light not standing in reaching the block too, where it must not. That light must redden the block's top
 * face, or the second reading would show nothing the first did not.
 */
function checkOwnSkip(node, start) {
  const center = layPad(node, start);
  const [east, south] = OWN_BLOCK;
  const top = over(onPad(center, east, south), 1 + SURFACE);
  try {
    must(node, `${texelsCamera(center)}; wait ${SETTLE}`);
    const unlit = settledPicture(node, "ownskip", "on").picture;
    const way = { command: "ownskip", paused: true, ways: [["off", "stand-in"], ["on", "stand-in"]],
      claim: "skipping the lights standing in on a light's own block draws the frame as shading it with them" };
    const read = (scene) => pausedOwnBlock(node, center, () => {
      readBothWays(node, scene, unlit, way);
      must(node, "luminel:detail whole");
      sleep(PAUSED_SETTLE_SECONDS);
      return tint(must(node, `pixels top=@${pos(top)} r=${SPOT}`).top, "r");
    });
    const alone = read("a light's own block lit by its light standing in alone");
    must(node, `${addLight("near", over(onPad(center, east - 1, south), LIGHT_HEIGHT), "ff3030")}; wait ${SETTLE}`);
    const near = read("a light's own block lit by a light not standing in too");
    expect(near - alone > STILL, "the light not standing in reaches the light's own block",
      `its top face's red tint ${Math.round(alone)} without it, ${Math.round(near)} with it`);
  } finally {
    send(node, "?luminel:light clear; ?luminel:ownskip on; ?luminel:detail auto; ?camera reset");
  }
}

/**
 * Lights the pad under the moon and a far patch past where the grid's light fades, in other light, seen low over the
 * pad, the game paused so the far patch's game light holds still: drawn split by distance, the frame's near pixels by
 * the once variant, it draws as worked out for each light, pixel by pixel; drawn once throughout it draws the far
 * patch apart, as a split letting the once variant draw that far would.
 */
function farSurfaces(node, start) {
  withFarSurfaces(node, start, (unlit) => {
    readBothWays(node, "a far patch in other light", unlit, { command: "surfaces", paused: true,
      ways: [["each", "stand-in per light"], ["once", "stand-in per light split"]],
      claim: "a frame split by distance draws as worked out for each light" });
    readApart(node, "a far patch in other light", { command: "surfaces",
      ways: [["each", "stand-in per light"], ["whole", "stand-in"]],
      claim: "the once variant drawing the whole frame draws the far patch apart" });
  });
}

/**
 * Reads the own-blocks scene's far wall per light and whole once, paused: its faces must read apart, since the lights
 * there hang in other light.
 */
function farOwnBlocks(node, start) {
  withOwnBlocks(node, start, () => readApart(node, "a far light's own blocks in other light", { command: "surfaces",
    crop: OWN_WALL_CROP, ways: [["each", "stand-in per light"], ["whole", "stand-in"]],
    claim: "worked out for each light, their faces read apart from the once variant's" }));
}

/**
 * Builds the own-blocks scene and pauses the game for read. Plain lights light the faces of blocks lights stand in
 * inside: a glowstone wall past where the grid's light fades, lit by two lights hanging in other light, and a near
 * glowstone. It throws, reading nothing, where the scene doesn't hold. It all goes after.
 */
export function withOwnBlocks(node, start, read) {
  const center = layPad(node, start);
  const [x, y, z] = onPad(center, 0, -FAR_NORTH).map(Math.floor);
  const [nearX, , nearZ] = onPad(center, ...OWN_NEAR).map(Math.floor);
  const wall = `${x - OWN_WALL_HALF} ${y} ${z} ${x + OWN_WALL_HALF} ${y + OWN_WALL_HIGH - 1} ${z}`;
  const near = `${nearX} ${y} ${nearZ} ${nearX} ${y} ${nearZ}`;
  const middle = Math.floor(OWN_WALL_HIGH / 2);
  const out = z + OWN_WALL_OUT;
  const lamp = `${x - FAR_APART / 2} ${y + middle} ${out} ${x - FAR_APART / 2} ${y + middle} ${out}`;
  const rows = [...Array(OWN_WALL_HIGH).keys()];
  try {
    fillBlocks(node, wall, "glowstone");
    fillBlocks(node, near, "glowstone");
    fillBlocks(node, lamp, `light[level=${FAR_LEVEL}]`);
    send(node, "?luminel:light clear");
    const face = [x + 0.5, y + OWN_WALL_HIGH / 2, z + 1];
    const camera = [face[0], face[1], center[2] + PAD_HALF + 0.4];
    must(node, `camera at ${pos(camera)} look ${pos(face)}; wait ${SETTLE}`);
    const inRow = (row, east) => pos([x + east + 0.5, y + row + 0.5, z + 0.5]);
    must(node, [...rows.map((row) => `luminel:light add own${row} ${inRow(row, -OWN_WALL_HALF)} `
      + `${inRow(row, OWN_WALL_HALF)} color=60c8ff reach=${STRIP_BLOCK_LIGHT} standin=on`),
    addLight("farA", [x - FAR_APART / 2 + 0.5, y + middle + 0.5, out + 0.5], "ffa040", FAR_REACH),
    addLight("farB", [x + FAR_APART / 2 + 0.5, y + middle + 0.5, out + 0.5], "40a0ff", FAR_REACH),
    `luminel:light add nearOwn ${pos([nearX + 0.5, y + 0.5, nearZ + 0.5])} color=60c8ff reach=${STRIP_BLOCK_LIGHT} `
      + "standin=on",
    addLight("near", [nearX + 0.5, y + 1, nearZ + 1 + OWN_NEAR_OUT], "ff3030")].join("; "));
    const { paused } = must(node, `wait ${SETTLE}; luminel:pause on`);
    const lights = must(node, "luminel:lights").rows;
    const standing = [...rows.map((row) => `own${row}`), "nearOwn"]
      .map((name) => lights.find((light) => light.name === name)?.stands_in_for);
    const blocks = [...rows.map(() => 2 * OWN_WALL_HALF + 1), 1];
    if (!paused || standing.some((count, at) => count !== blocks[at])) {
      throw new Error(`the own-blocks scene doesn't hold: paused ${paused}, standing in for ${standing.join(", ")} `
        + `blocks, wanted ${blocks.join(", ")}`);
    }
    read({ camera, look: face });
  } finally {
    send(node, "?luminel:pause off");
    sleep(PAUSED_SETTLE_SECONDS);
    send(node, "?luminel:light clear; ?luminel:surfaces once; ?luminel:detail auto; ?camera reset");
    send(node, `?server fill ${wall} minecraft:air`);
    send(node, `?server fill ${near} minecraft:air`);
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

/** Holds the near and far patches still for the reader, with the game paused; throws, reading nothing, if not. */
export function withFarSurfaces(node, start, read) {
  const center = layPad(node, start);
  const far = onPad(center, 0, -FAR_NORTH);
  const [x, y, z] = far.map(Math.floor);
  const lamp = `${x - FAR_APART / 2} ${y} ${z} ${x - FAR_APART / 2} ${y} ${z}`;
  try {
    layPatch(node, far, FAR_HALF, "white_concrete");
    fillBlocks(node, lamp, `light[level=${FAR_LEVEL}]`);
    send(node, "?luminel:light clear");
    must(node, `camera at ${pos(over(onPad(center, 0, PAD_HALF + 0.4), FAR_CAMERA_HIGH))} look ${pos(far)}; `
      + `wait ${SETTLE}`);
    const unlit = settledPicture(node, "surfaces", "once").picture;
    must(node, [standingStrip(center, "standing", 2.5, "60c8ff"),
      addLight("red", over(onPad(center, -2, -1), LIGHT_HEIGHT), "ff3030"),
      addLight("farA", [x - FAR_APART / 2 + 0.5, y + 0.5, z + 0.5], "ffa040", FAR_REACH),
      addLight("farB", [x + FAR_APART / 2 + 0.5, y + 0.5, z + 0.5], "40a0ff", FAR_REACH)].join("; "));
    const { paused } = must(node, `wait ${SETTLE}; luminel:pause on`);
    if (!paused) {
      throw new Error("the game did not pause, so the far patch's game light is not held still");
    }
    read(unlit);
  } finally {
    send(node, "?luminel:pause off");
    sleep(PAUSED_SETTLE_SECONDS);
    send(node, "?luminel:light clear; ?luminel:surfaces once; ?luminel:detail auto; ?camera reset");
    send(node, `?server fill ${lamp} minecraft:air`);
    send(node, `?server fill ${x - FAR_HALF} ${y - 1} ${z - FAR_HALF} ${x + FAR_HALF} ${y - 1} ${z + FAR_HALF} `
      + "minecraft:grass_block");
  }
}

/**
 * Has a judge build its scene and read it round the center of a white patch under the moon, then in a box shut from
 * the sky with a white light over it: the judge is handed the center, where it is and the shaders that draw the frame
 * there without and with a light standing in.
 */
function underTheMoonAndInTheDark(node, start, judged) {
  const moonlit = layPad(node, start);
  judged(node, moonlit, "under the moon", ["sky", "stand-in"]);
  const scene = gateScene(start);
  const [x, , z] = scene.camera;
  const dark = [Math.floor(x) + 0.5, scene.floor, Math.floor(z) - PAD_HALF + 0.5];
  try {
    shutTheSky(node, scene);
    layPatch(node, dark, PAD_HALF, "white_concrete");
    must(node, `server tp @p ${x} ${scene.floor} ${z + TEXELS_PLAYER_SOUTH}; ${texelsCamera(dark)}; `
      + addLight("dark", over(dark, LIGHT_HEIGHT), "ffffff"));
    const sky = untilDark(node);
    expect(sky.startsWith("no sky"), "the dark box shuts the sky out of the game light's window", sky);
    judged(node, dark, "in the dark", ["plain", "stand-in"]);
  } finally {
    letTheSkyIn(node, scene);
    const [px, py, pz] = dark.map(Math.floor);
    send(node, `?server fill ${px - PAD_HALF} ${py - 1} ${pz - PAD_HALF} ${px + PAD_HALF} ${py - 1} ${pz + PAD_HALF} `
      + "minecraft:grass_block");
    send(node, `?server tp @p ${start.join(" ")}`);
  }
}

/**
 * Builds the texels scene round the center of a white patch and reads it with every texel read once a block and once
 * for the blocks sharing it, without and then with a light standing in, each drawn by the shader named; the blocks and
 * lights taken away after.
 */
function texelsJudged(node, center, where, shaders) {
  texelsScene(node, center, (unlit) => {
    texelsRead(node, `${where}, ${shaders[0]}`, shaders[0], unlit);
    standInTexelsScene(node, center);
    texelsRead(node, `${where}, a light standing in`, shaders[1], unlit);
  });
}

/**
 * Builds the texels scene with a light standing in round the center of a white patch and reads it with a stand-in
 * pixel's surface worked out once and for each light; the blocks and lights taken away after.
 */
function surfacesJudged(node, center, where, shaders) {
  texelsScene(node, center, (unlit) => {
    standInTexelsScene(node, center);
    readBothWays(node, `${where}, a light standing in`, unlit, { command: "surfaces",
      ways: [["each", `${shaders[1]} per light`], ["once", shaders[1]]],
      claim: "a stand-in pixel's surface worked out once draws the frame as worked out for each light" });
    pausedFading(node, center, () => readBothWays(node, `${where}, a light standing in fading in`, unlit,
      { command: "surfaces", paused: true, ways: [["each", "stand-in fading per light"], ["once", "stand-in fading"]],
        claim: "a stand-in pixel's surface worked out once while a light standing in fades draws the frame as worked"
          + " out for each light" }));
    pausedOwnBlock(node, center, () => readBothWays(node, `${where}, a light's own block near the camera`, unlit,
      { command: "surfaces", paused: true, ways: [["each", `${shaders[1]} per light`], ["once", shaders[1]]],
        claim: "a stand-in pixel's surface worked out once draws a light's own block, lit by lights standing in for"
          + " none, as worked out for each light" }));
  });
}

/**
 * Places the surfaces check's glowstone with a light standing in inside it, lit by the texels scene's lights, and
 * pauses the game for read, giving back what it read. Its check holds both variants alike there but can't tell which
 * of growEach's loops ran.
 */
function pausedOwnBlock(node, center, read) {
  const [x, y, z] = center.map(Math.floor);
  const [east, south] = OWN_BLOCK;
  const block = `${x + east} ${y} ${z + south}`;
  try {
    fillBlocks(node, `${block} ${block}`, "glowstone");
    const { paused } = must(node, `luminel:light add own ${pos([x + east + 0.5, y + 0.5, z + south + 0.5])} `
      + `color=60c8ff reach=${STRIP_BLOCK_LIGHT} standin=on; wait ${SETTLE}; luminel:pause on`);
    const standsIn = must(node, "luminel:lights").rows.find((row) => row.name === "own")?.stands_in_for;
    expect(paused && standsIn === 1, "the game pauses, holding still the light block a light stands in for",
      `paused ${paused}, standing in for ${standsIn} blocks`);
    return read();
  } finally {
    send(node, "?luminel:pause off");
    sleep(PAUSED_SETTLE_SECONDS);
    send(node, "?luminel:light remove own");
    send(node, `?server fill ${block} ${block} minecraft:air`);
  }
}

/**
 * Adds a second strip standing in over no light block and pauses the game a tick into its fade, so frames hold still
 * with it fading, for read to do its readings, placing it again where the fade got away; the game going on and the
 * strip taken away after.
 */
function pausedFading(node, center, read) {
  try {
    let caught = catchFading(node, center);
    let tries = 1;
    for (; !caught.fading && tries < FADE_CATCH_TRIES; tries++) {
      must(node, `luminel:pause off; luminel:light remove fading; wait ${SETTLE}`);
      caught = catchFading(node, center);
    }
    expect(caught.paused && caught.fading, "the game pauses a tick into the strip's fade, holding it",
      `paused ${caught.paused}, drawn by ${caught.shader}, placed ${tries} times`);
    read();
  } finally {
    must(node, "luminel:pause off");
    send(node, "?luminel:light remove fading");
    sleep(PAUSED_SETTLE_SECONDS);
  }
}

/** Places the fading strip and pauses the game a tick later: whether it paused, and the shader then and if it fades. */
function catchFading(node, center) {
  const { paused } = must(node, `${standingStrip(center, "fading", -2.5, FADING_COLOR)}; wait 1t; luminel:pause on`);
  sleep(PAUSED_SETTLE_SECONDS);
  const { shader } = must(node, "luminel:status");
  return { paused, shader, fading: shader.startsWith("stand-in fading") };
}

/**
 * Builds the texels scene's blocks round the center of a white patch, reads the frame unlit, places its lights and has
 * read do its readings, handed that unlit frame; the blocks and lights taken away after.
 */
function texelsScene(node, center, read) {
  const [x, y, z] = center.map(Math.floor);
  const blocks = [[`${x + 1} ${y} ${z - 1} ${x + 1} ${y + 1} ${z - 1}`, "white_concrete"],
    [`${x - 3} ${y} ${z + 4} ${x + 3} ${y} ${z + 4}`, "smooth_quartz_slab[type=bottom]"],
    [`${x - 3} ${y} ${z} ${x - 3} ${y} ${z}`, "stone_stairs[facing=east]"],
    [`${x + 4} ${y} ${z - 1} ${x + 4} ${y} ${z - 1}`, "lectern[facing=south]"],
    [`${x - 5} ${y} ${z - 2} ${x - 5} ${y + 2} ${z - 2}`, "red_stained_glass_pane"]];
  try {
    blocks.forEach(([corners, block]) => fillBlocks(node, corners, block));
    send(node, "?luminel:light clear");
    must(node, `${texelsCamera(center)}; wait ${SETTLE}`);
    const unlit = settledPicture(node, "texels", "once").picture;
    must(node, [addLight("red", over(onPad(center, -2, -1), LIGHT_HEIGHT), "ff3030"),
      addLight("blue", over(onPad(center, 2, 1), LIGHT_HEIGHT), "3050ff"),
      `luminel:light add run ${pos(over(onPad(center, -2, -3.5), 3 * SURFACE))} `
        + `${pos(over(onPad(center, 2, -3.5), 3 * SURFACE))} color=ff3030 endcolor=3050ff reach=6 facing=0,1,0`]
      .join("; "));
    read(unlit);
  } finally {
    send(node, "?luminel:light clear; ?luminel:texels once; ?luminel:surfaces once; ?luminel:detail auto; "
      + "?camera reset");
    blocks.forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
  }
}

/** Adds the texels scene's strip standing in, over no light block, whose game light would flicker. */
function standInTexelsScene(node, center) {
  must(node, standingStrip(center, "standing", 2.5, "60c8ff"));
}

/**
 * The step adding a strip of the texels scene standing in over no light block, by name, that far south of the center's
 * block and in that color.
 */
function standingStrip(center, name, south, color) {
  const [x, y, z] = center.map(Math.floor);
  return `luminel:light add ${name} ${pos([x - 2, y + 1 / 32, z + south])} `
    + `${pos([x - 2 + TEXELS_STRIP, y + 1 / 32, z + south])} color=${color} reach=${STRIP_BLOCK_LIGHT} `
    + "facing=0,1,0 standin=on";
}

/** The step putting the camera over the patch's south edge, looking down at the patch north of it. */
function texelsCamera(center) {
  const edge = PAD_HALF + 0.4;
  return `camera at ${pos(over(onPad(center, 0, edge), TEXELS_HIGH))} `
    + `look ${pos(onPad(center, 0, edge - TEXELS_AHEAD))}`;
}

/**
 * Reads the frame with every texel read once a block and once for the blocks sharing it in turn, at full and half the
 * resolution, and holds the two alike, pixel by pixel, each drawn by the shader named: unlit, the frame without the
 * lights.
 */
function texelsRead(node, scene, shader, unlit) {
  readBothWays(node, scene, unlit, { command: "texels", ways: [["each", shader], ["once", shader]],
    claim: "a texel of the game light's grids read once for the blocks sharing it draws the frame as read once a"
      + " block" });
}

/**
 * Reads the frame each of two ways in turn, set by a play-test command, at full and half the resolution, and holds
 * the two alike, pixel by pixel, each drawn by the shader named: way.command the command, way.ways its two settings
 * each with its shader, way.claim what is held, way.paused whether the game is paused, way.within how far a pixel may
 * differ, 0 of 255 by default; unlit, the frame without the lights.
 */
function readBothWays(node, scene, unlit, way) {
  const [first, second] = way.ways;
  for (const detail of ["full", "half"]) {
    send(node, detailStep(detail));
    const frames = [[], []];
    for (let at = 0; at < TEXELS_READS; at++) {
      way.ways.forEach(([setting], index) => frames[index].push(settledPicture(node, way.command, setting,
        way.paused)));
    }
    const pictures = (index) => frames[index].map((frame) => frame.picture);
    const compared = stillApart(pictures(0), pictures(1), way.within);
    const lit = litShare(unlit, pictures(1)[0]);
    const drawn = frames.map((each) => [...new Set(each.map((frame) => frame.shader))].join("/"));
    const held = drawn[0] === first[1] && drawn[1] === second[1] && compared.apart === 0
      && compared.still >= TEXELS_STILL && lit >= TEXELS_LIT_SHARE;
    expect(held, `${scene}, at ${detail} resolution, ${way.claim}, pixel by pixel`,
      `drawn by ${drawn.join(" and ")}; of the ${(compared.still * 100).toFixed(1)}% of pixels holding still each way, `
        + `${compared.apart} differ, by ${compared.most} at most; the lights move ${(lit * 100).toFixed(0)}% of `
        + `${compared.width} by ${compared.height}`);
  }
}

/**
 * Reads the frame each of two ways in turn at full resolution, the game paused, and holds that some of the pixels
 * holding still each way differ from one way to the other: way as readBothWays's, way.crop what of the frame is read.
 */
function readApart(node, scene, way) {
  send(node, "luminel:detail whole");
  const frames = [[], []];
  for (let at = 0; at < TEXELS_READS; at++) {
    way.ways.forEach(([setting], index) => frames[index].push(settledPicture(node, way.command, setting, true,
      way.crop)));
  }
  const compared = stillApart(frames[0].map((frame) => frame.picture), frames[1].map((frame) => frame.picture));
  const drawn = frames.map((each) => [...new Set(each.map((frame) => frame.shader))].join("/"));
  expect(drawn[0] === way.ways[0][1] && drawn[1] === way.ways[1][1] && compared.apart > 0, `${scene}, ${way.claim}`,
    `drawn by ${drawn.join(" and ")}; of the ${(compared.still * 100).toFixed(1)}% of pixels holding still each way, `
      + `${compared.apart} differ, by ${compared.most} at most`);
}

/**
 * The middle of the frame, or the crop given, once a play-test command has set a way and the picture has settled, and
 * its shader; with the game paused, settled for a while in seconds.
 */
function settledPicture(node, command, setting, paused = false, crop = TEXELS_CROP) {
  must(node, paused ? `luminel:${command} ${setting}` : `luminel:${command} ${setting}; wait ${SETTLE}`);
  if (paused) {
    sleep(PAUSED_SETTLE_SECONDS);
  }
  const { file } = must(node, `screenshot 1280 hud=off crop=${crop}`);
  return { picture: readPicture(file), shader: must(node, "luminel:status").shader };
}

export const CHECKS = [
  { name: "overlap", needs: ["drawing", "own-shading"], run: checkOverlap,
    about: "overlapping lights share the headroom the surface has left rather than clip to white" },
  { name: "strength", needs: ["drawing", "own-shading"], moonWhole: true, run: checkStrength,
    about: "a lone light keeps its strength on a surface the night already lights, as on a dark room's floor" },
  { name: "surface", needs: ["drawing", "own-shading"], run: checkSurface,
    about: "light takes on a surface's own color: less on lime wool, little on black, all of it on the white pad" },
  { name: "alpha", needs: ["drawing", "own-shading"], run: checkAlpha,
    about: "a surface whose texture's alpha is 254, the mark of a particle lit already, is lit where no such particle "
      + "was drawn" },
  { name: "dim-wall", needs: ["drawing", "own-shading"], run: checkDimWall,
    about: "a plain gray wall in a dim room reads smooth under a light, free of the picture's rounding contours" },
  { name: "hatching", needs: ["drawing", "own-shading", "own-normals"], run: checkHatching,
    about: "a wall a strip lies on reads smooth, unhatched, with the depth as coarse as NVIDIA's 24 bits at 3840 by"
      + " 2054, as block faces take their axis for their normal" },
  { name: "turned-entity", needs: ["drawing", "own-shading", "own-normals"], moonWhole: true,
    run: checkTurnedEntity,
    about: "an entity's face turned 30 degrees keeps the normal rebuilt from the depth" },
  { name: "tilted-entity", needs: ["drawing", "own-shading", "own-normals"], run: checkTiltedEntity,
    about: "an entity's face turned 6 degrees, in the air, keeps the normal rebuilt from the depth under a strip lying"
      + " on it" },
  { name: "dark-wall", needs: ["drawing", "own-shading"], run: checkDarkWall,
    about: "a lamp in a dark room keeps its own color on a wall of another: blue on red wool" },
  { name: "game-fog", needs: ["drawing", "own-shading"], run: checkGameFog,
    about: "the game's own fog thins a pool with the surface under it: water, blindness, the render distance's edge" },
  { name: "glow-fog", needs: ["drawing", "after-lights", "own-shading"], run: checkGlowFog,
    about: "the game's own fog thins a mod's glow, drawn as quads after the lights, as it thins a pool" },
  { name: "texels", needs: ["drawing", "own-pass"], run: checkTexels,
    about: "a texel of the game light's grids read once for the blocks sharing it draws the frame as read once a"
      + " block, pixel by pixel, under the moon and in the dark, with and without a light standing in" },
  { name: "mask-programs", needs: ["drawing", "own-pass", "stand-ins"], run: checkMaskPrograms,
    about: "a frame without a masked light, drawn by the programs drawing masks, reads as drawn by the others, pixel by"
      + " pixel, under the moon and in the dark, with a light standing in too, and split by distance" },
  { name: "ownskip", needs: ["drawing", "own-pass", "stand-ins"], run: checkOwnSkip,
    about: "a light's own block skipping the lights standing in, and at half resolution left as shown where only they"
      + " reach it, draws the frame as shaded with them, pixel by pixel, with a light not standing in reaching the"
      + " block and without" },
  { name: "surfaces", needs: ["drawing", "own-pass", "stand-ins"], run: checkSurfaces,
    about: "a stand-in pixel's surface worked out once, where the frame's lights show on every surface alike, draws"
      + " the frame as worked out for each light, pixel by pixel, under the moon and in the dark, with a light"
      + " standing in held part-way through its fade and on a light's own block; and so near the camera in a frame"
      + " split by distance, whose far lights hang in other light, which a far light block's faces show apart" },
];
