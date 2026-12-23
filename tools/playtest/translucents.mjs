// The checks of light on translucent geometry, which the game draws after the lights' first pass: stained glass and
// water, each lit by the second pass and left as it was with that pass held off; and of a mod's overlay quads, drawn
// once that geometry is.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { SPACINGS } from "../depth-suite.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import { must, mustAll, send } from "../blockpilot.mjs";
import { itemStack, loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import {
  addLight, apart, CAMERA_HEIGHT, change, faceTheWall, FACE_CAMERA_HIGH, fillBlocks, layPad, LIGHT_REACH, LIT, litShare,
  onFace, onPad, over, photograph, pos, read, readPicture, readPoints, readPointsSteady, SETTLE, shownRgb, SPOT, STILL,
  stillApart, SURFACE, tint, WALL_EAST, wallBlocks,
} from "./pad.mjs";
import { plainPng } from "./shading.mjs";
import { detailStep, expect, PLAIN, RUN } from "./run.mjs";

// A block of white stained glass a sticky piston pushes east, held as its push begins by freezing the game's ticks in
// the tick the piston is powered: the piston's place west of the pad's center, the light's height and how far south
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
// west of the pad's center it lies, and how high over the pad its surface is, in blocks.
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
// The boat afloat on the pool: its height over the pad, the light beside the pool, so far south of the boat and over
// the pad with a reach that ends short of the water, the camera's height over the pad, how far north of the boat's
// middle, past its side, the water is read, and how far round each spot, in blocks.
const BOAT_FLOATS = 0.8;
const BOAT_LIGHT = [5, 1];
const BOAT_LIGHT_REACH = 1;
const BOAT_CAMERA_HIGH = 5;
const BOAT_WATER_NORTH = 1.4;
const BOAT_SPOT = 0.15;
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
// copies, and how far from the pad's center the dim light that lights frames before hangs, in blocks.
const UNLIT_FOR = "140t";
const DIM_LIGHT_OFF = 6;
// How far the flush overlay check lifts its second square off the pad, in blocks, as a mod's halo stands off a face.
const FACE_LIFT = 0.002;
// The half-resolution check's scene round the pad's center, in blocks: a white wall so far north, so wide each way and
// so high, a window of white stained glass in it so wide each way and so high off the pad, and before it a column of
// glass and one of red panes so far north, east and west, as high as the window's top; a pool one deep south of the
// center, its water so wide each way, in a rim of white concrete.
const HALF_WALL_NORTH = 3;
const HALF_WALL_HALF = 4;
const HALF_WALL_HIGH = 4;
const HALF_WINDOW_HALF = 1;
const HALF_WINDOW_LOW = 1;
const HALF_COLUMN_NORTH = 1;
const HALF_COLUMN_OFF = 3;
const HALF_POOL_SOUTH = 2;
const HALF_POOL_HALF = 1;
// Its lights, each a place east, south and up from the center and a color, at the pad's reach.
const HALF_LIGHTS = [[[-0.5, -1.5, 2], "red"], [[2.5, -0.5, 1.5], "3050ff"], [[-2.5, 0, 2], "30ff60"],
  [[-0.5, 2, 2], "white"]];
// The camera: so far south of the center and so high, looking at a point so far north and so high.
const HALF_CAMERA = [0, 6, 3];
const HALF_LOOK = [0, -2, 0.5];
// The middle of the frame read, as Blockpilot's screenshot crops it, narrower than the 1280 pixels a shot keeps.
const HALF_CROP = "0.15,0.05,0.85,0.95";
// How many frames are read each way, the game held still by its ticks frozen.
const HALF_READS = 3;
// The first pass's bar at half the resolution, held over the pixels the second lights:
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

// The skip check's scene round the pad's center, in blocks east, south and up: its lights, two points and a strip
// lying on the pad, each a color at the pad's reach; the camera, looking at a point on the pad so far north; glass and
// a red pane within the lights' reach, a pool there (its half width inside its rim), a wall of glass so far north that
// its section lies beyond their reach too, so wide each way and so high, a sticky piston pushing glass east beside the
// red light, and a glass block dropped as an item.
const SKIP_POINTS = [[[-2.5, 1, 1.5], "ff3030"], [[2.5, -1, 1.5], "3050ff"]];
const SKIP_STRIP = [[-3, -4, 1 / 32], [3, -4, 1 / 32], "30ff60"];
const SKIP_CAMERA = [0, 8, 7];
const SKIP_LOOK = [0, -12, 0];
const SKIP_GLASS = [1, -1];
const SKIP_PANE = [-1, -2];
const SKIP_POOL = [-5, 4];
const SKIP_POOL_HALF = 1;
const SKIP_FAR_NORTH = 32;
const SKIP_FAR_HALF = 4;
const SKIP_FAR_HIGH = 3;
const SKIP_PISTON = [-7, 0];
const SKIP_ITEM = [-1, 3, 0.5];
// A beacon on its base of iron so far east and south of the pad's center, a red light so high over the pad and so far
// east of its beam, its reach meeting the beam and not the beacon's section, and the camera a block under the light,
// so far south of the beam, looking up at it against the sky, in blocks; and how long the beacon takes to show its
// beam.
const BEACON = [5, 5];
const BEACON_LIGHT_HIGH = 32;
const BEACON_LIGHT_EAST = 2;
const BEACON_CAMERA_SOUTH = 6;
const BEACON_SETTLE = "100t";
// The middle of the frame read, as Blockpilot's screenshot crops it; how many frames are read each way, the game's
// ticks frozen; the least share of it the lights move, and of it holding still both ways.
const SKIP_CROP = "0.1,0.1,0.9,0.9";
const SKIP_READS = 2;
const SKIP_LIT_SHARE = 0.05;
const SKIP_STILL = 0.9;
// The frame-by-frame scene, east of the pad's center: a wall of black concrete so far north, so wide each way and so
// high; the block glass is placed in (or pushed into, from the block west of it) just south of it, the red light so far
// south of the glass and so high over the pad, its reach, and the camera so far south of the glass at its height.
const FRAMES_EAST = 4;
const FRAMES_WALL_NORTH = 6;
const FRAMES_WALL_HALF = 1;
const FRAMES_WALL_HIGH = 3;
const FRAMES_LIGHT_SOUTH = 1.5;
const FRAMES_LIGHT_HIGH = 2;
const FRAMES_REACH = 12;
const FRAMES_CAMERA_SOUTH = 3.5;
// The frame cap the frames are read under, so every frame drawn is the last before at least one tick; how many ticks
// are read from the placing or the push on; and the radius of the spot read at the glass's face, in blocks.
const FRAMES_CAP = 10;
const FRAMES_TICKS = 40;
const FRAMES_SPOT = 0.1;
// How far from black to the unlit glass a spot's green must be to show the glass, and how far from the unlit glass's
// redness to the lit glass's it must be to show it lit.
const SHOWN_SHARE = 0.75;
const LIT_SHARE = 0.5;

function checkGlass(node, start) {
  const center = layPad(node, start);
  const face = onFace(center, FACE_CAMERA_HIGH);
  const lamp = [face[0] - GLASS_LIGHT_OFF, face[1], face[2]];
  const points = { glass: face, pad: [lamp[0], center[1] + SURFACE, lamp[2]] };
  try {
    faceTheWall(node, center, "white_stained_glass");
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
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

/**
 * Stained glass a piston pushes beside a light, no translucent terrain within its reach, reads alike with the second
 * pass left out of such a frame and drawn in it. On 1.21.1 what is drawn between the depth's copy and that pass is the
 * terrain's translucent layer alone, and a moving block, which Veil flushes after the pass and the game later still,
 * is not; from 1.21.11, which copies the depth at the first pass, the piston's block entity in reach keeps the pass.
 */
function checkPushedGlass(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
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
    must(node, `server setblock ${piston[0]} ${y} ${z - 1} minecraft:redstone_block; tick freeze`);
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
    send(node, "?tick unfreeze; ?luminel:translucentskip on; ?luminel:light remove pushed; "
      + `?server fill ${piston[0]} ${y} ${z - 1} ${glass[0] + 1} ${y} ${z} minecraft:air`);
  }
}

/** A point so far east, south and up of the pad's center, in blocks. */
const skipAt = (center, [east, south, up]) => over(onPad(center, east, south), up);

/** The skip check's blocks round the pad's center, as fills take them: corners and block, those within reach first. */
function skipBlocks(center) {
  const [x, y, z] = center.map(Math.floor);
  const [glass, pane, pool] = [SKIP_GLASS, SKIP_PANE, SKIP_POOL].map(([east, south]) => [x + east, z + south]);
  const rim = SKIP_POOL_HALF + 1;
  const far = z - SKIP_FAR_NORTH;
  return {
    near: [[`${glass[0]} ${y} ${glass[1]} ${glass[0]} ${y + 1} ${glass[1]}`, "white_stained_glass"],
      [`${pane[0]} ${y} ${pane[1]} ${pane[0]} ${y + 1} ${pane[1]}`, "red_stained_glass_pane"],
      [`${pool[0] - rim} ${y} ${pool[1] - rim} ${pool[0] + rim} ${y} ${pool[1] + rim}`, "white_concrete"],
      [`${pool[0] - SKIP_POOL_HALF} ${y} ${pool[1] - SKIP_POOL_HALF} ${pool[0] + SKIP_POOL_HALF} ${y} `
        + `${pool[1] + SKIP_POOL_HALF}`, "water"]],
    far: [`${x - SKIP_FAR_HALF} ${y} ${far} ${x + SKIP_FAR_HALF} ${y + SKIP_FAR_HIGH - 1} ${far}`,
      "white_stained_glass"],
  };
}

/** The middle of the frame once the second pass is left out so or not and the picture has settled, and its fate. */
function skipPicture(node, setting) {
  const { file } = must(node, `luminel:translucentskip ${setting}; wait ${SETTLE}; screenshot 1280 hud=off `
    + `crop=${SKIP_CROP}`);
  return { picture: readPicture(file), pass: must(node, "luminel:status").second_pass };
}

/**
 * Reads the frame with the second pass left out where nothing it lights lies within reach and drawn in every frame in
 * turn, and holds the two alike, pixel by pixel: the pass drawn without the skip, and as {@code expected} with it where
 * that is given; unlit, the frame without the lights.
 */
function skipJudged(node, scene, unlit, expected, leastLit = SKIP_LIT_SHARE) {
  const frames = { on: [], off: [] };
  for (let at = 0; at < SKIP_READS; at++) {
    frames.on.push(skipPicture(node, "on"));
    frames.off.push(skipPicture(node, "off"));
  }
  const pictures = (setting) => frames[setting].map((frame) => frame.picture);
  const compared = stillApart(pictures("on"), pictures("off"));
  const lit = litShare(unlit, pictures("off")[0]);
  const said = (setting) => [...new Set(frames[setting].map((frame) => frame.pass))].join("/");
  expect(compared.apart === 0 && compared.still >= SKIP_STILL && lit >= leastLit && said("off") === "drawn"
    && (expected === null || said("on") === expected),
    `${scene}: the second pass left out where nothing it lights lies within a light's reach draws the frame as the`
      + " pass drawn in every frame, pixel by pixel",
    `with the skip ${said("on")}, without ${said("off")}; of the ${(compared.still * 100).toFixed(1)}% of pixels `
      + `holding still each way ${compared.apart} differ, by ${compared.most} at most; the lights move `
      + `${(lit * 100).toFixed(lit < 0.01 ? 2 : 0)}% of ${compared.width} by ${compared.height}`);
}

/**
 * Whether the run leaves the second pass out of a frame at all: not where another mod draws the terrain, nor under
 * 26.3's improved transparency, whose passes draw rain, clouds and the world border with the translucents.
 */
function skipDecided(node) {
  return RUN.setup === PLAIN && !(minecraftAtLeast(node, "26.3") && must(node, "luminel:status").shader_transparency);
}

/** Pushes glass east by a sticky piston at a block, powered from the west, and holds the push as it begins. */
function pushGlass(node, [x, y, z]) {
  must(node, `tick unfreeze; server setblock ${x} ${y} ${z} minecraft:sticky_piston[facing=east]; `
    + `server setblock ${x + 1} ${y} ${z} minecraft:white_stained_glass; wait ${SETTLE}`);
  must(node, `server setblock ${x - 1} ${y} ${z} minecraft:redstone_block; tick freeze`);
  return must(node, `block ${x + 1},${y},${z}`).id;
}

/**
 * Lights over the pad read with the second pass left out where nothing it lights lies within reach and drawn in every
 * frame, the game held still, pixel by pixel: over the bare pad and with a wall of glass in view beyond their reach,
 * both left out; with glass, a red pane and a pool within it; with glass a piston pushes beside a light, held mid-push,
 * and with glass dropped as an item there. Then frame by frame, glass placed within a light's reach, and pushed into it
 * where moving blocks take the pass's light, shows lit in every frame that shows it at all.
 */
function checkTranslucentSkip(node, start) {
  const center = layPad(node, start);
  const blocks = skipBlocks(center);
  const [x, y, z] = center.map(Math.floor);
  const piston = [x + SKIP_PISTON[0], y, z + SKIP_PISTON[1]];
  const strip = `luminel:light add skipstrip ${pos(skipAt(center, SKIP_STRIP[0]))} `
    + `${pos(skipAt(center, SKIP_STRIP[1]))} color=${SKIP_STRIP[2]} reach=${LIGHT_REACH} facing=0,1,0`;
  const lights = [...SKIP_POINTS.map(([at, color], index) => addLight(`skip${index}`, skipAt(center, at), color)),
    strip].join("; ");
  try {
    must(node, `server tp @p ${start.join(" ")}; luminel:light clear; camera at ${pos(skipAt(center, SKIP_CAMERA))} `
      + `look ${pos(skipAt(center, SKIP_LOOK))}; tick freeze; wait ${SETTLE}`);
    const unlit = skipPicture(node, "off").picture;
    const leftOut = skipDecided(node) ? "left out" : "drawn";
    must(node, lights);
    skipJudged(node, "lights over the bare pad", unlit, leftOut);
    fillBlocks(node, ...blocks.far);
    skipJudged(node, "a wall of glass in view beyond the lights' reach", unlit, leftOut);
    blocks.near.forEach(([corners, block]) => fillBlocks(node, corners, block));
    skipJudged(node, "glass, a red pane and a pool within the lights' reach", unlit, "drawn");
    [...blocks.near].reverse().forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
    const moving = pushGlass(node, piston);
    expect(moving === "moving_piston", "the glass is held as the piston pushes it", `its place holds ${moving}`);
    skipJudged(node, "glass a piston pushes beside the red light, held mid-push", unlit, null);
    must(node, `tick unfreeze; server fill ${piston[0] - 1} ${y} ${z + SKIP_PISTON[1]} ${piston[0] + 2} ${y} `
      + `${z + SKIP_PISTON[1]} minecraft:air; wait ${SETTLE}; tick freeze`);
    must(node, `server summon minecraft:item ${skipAt(center, SKIP_ITEM).join(" ")} {Item:`
      + `${itemStack(node, "white_stained_glass")},NoGravity:1b,PickupDelay:32767,Tags:["luminel_skip"]}`);
    skipJudged(node, "glass dropped as an item beside the lights", unlit, null);
    must(node, "?server kill @e[type=minecraft:item,tag=luminel_skip]; luminel:light clear");
    beaconJudged(node, center);
  } finally {
    send(node, "?tick unfreeze; ?luminel:translucentskip on; ?luminel:light clear; "
      + "?server kill @e[type=minecraft:item,tag=luminel_skip]; ?camera reset");
    send(node, `?server fill ${piston[0] - 1} ${y} ${piston[2]} ${piston[0] + 2} ${y} ${piston[2]} minecraft:air; `
      + `?server fill ${blocks.far[0]} minecraft:air`);
    [...blocks.near].reverse().forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
  }
  checkSkipFrames(node, center);
}

/**
 * A beacon's beam passing within a red light's reach, the beacon and its base out of it, seen against the sky: from
 * 1.21.11 the beacon, which the game draws whatever section is in view, keeps the pass, and the frame reads alike.
 */
function beaconJudged(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const [bx, bz] = [x + BEACON[0], z + BEACON[1]];
  const beam = [bx + 0.5, y + BEACON_LIGHT_HIGH, bz + 0.5];
  try {
    fillBlocks(node, `${bx - 1} ${y} ${bz - 1} ${bx + 1} ${y} ${bz + 1}`, "iron_block");
    fillBlocks(node, `${bx} ${y + 1} ${bz} ${bx} ${y + 1} ${bz}`, "beacon");
    must(node, `tick unfreeze; camera at ${pos([beam[0], beam[1] - 1, beam[2] + BEACON_CAMERA_SOUTH])} `
      + `look ${pos(over(beam, 1))}; wait ${BEACON_SETTLE}; tick freeze; wait ${SETTLE}`);
    const unlit = skipPicture(node, "off").picture;
    must(node, addLight("beacon", [beam[0] + BEACON_LIGHT_EAST, beam[1], beam[2]], "ff3030"));
    must(node, `wait ${SETTLE}`);
    // The beam shows full bright, so the light moves it a level at most, on some runs none, and the pictures match
    // with nothing to tell apart: the status shows the light drawn, and from 1.21.11 the pass kept.
    const { drawn } = must(node, "luminel:status");
    expect(drawn === 1, "the light by the beacon's beam is drawn", `${drawn} drawn`);
    skipJudged(node, "a beacon's beam passing within a light's reach, the beacon beyond it, against the sky", unlit,
      minecraftAtLeast(node, "1.21.11") ? "drawn" : null, 0);
  } finally {
    send(node, `?luminel:light remove beacon; ?server fill ${bx - 1} ${y} ${bz - 1} ${bx + 1} ${y + 1} ${bz + 1} `
      + "minecraft:air");
  }
}

/** The spot's redness: its red over the mean of its green and blue. */
const redness = (spot) => tint(spot, "r");

/**
 * Samples the glass's face every tick under the frame cap with the second pass left out where nothing it lights lies
 * within reach, after the steps: the frames that show the glass (green past the share of the way from black to the
 * unlit glass) but unlit (redness short of the share of the way from the unlit glass's to the lit glass's).
 */
function unlitFrames(node, steps, spot, shades) {
  const { rows } = must(node, `option maxFps ${FRAMES_CAP}; luminel:translucentskip on; wait ${SETTLE}; ${steps}; `
    + `sample pixels face=@${pos(spot)} r=${FRAMES_SPOT} every 1t x${FRAMES_TICKS}`);
  const shown = (row) => row.face.g >= shades.none.g + SHOWN_SHARE * (shades.unlit.g - shades.none.g);
  const lit = (row) => redness(row.face) >= redness(shades.unlit)
    + LIT_SHARE * (redness(shades.lit) - redness(shades.unlit));
  const frames = rows.filter(shown);
  return { shown: frames.length, unlit: frames.filter((row) => !lit(row)).length, of: rows.length,
    last: rows.length > 0 && shown(rows.at(-1)) && lit(rows.at(-1)) };
}

/**
 * Glass placed in front of a black wall within a red light's reach, and where moving blocks take the second pass's
 * light (from 1.21.11; 1.21.1 draws them after it) pushed there by a piston, read frame by frame with the pass left out
 * where nothing it lights lies within reach: no frame shows the glass unlit, the frame its section first draws it in
 * among them.
 */
function checkSkipFrames(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const [gx, gy, gz] = [x + FRAMES_EAST, y + 1, z - FRAMES_WALL_NORTH + 1];
  const wall = `${gx - FRAMES_WALL_HALF - 2} ${y} ${gz - 1} ${gx + FRAMES_WALL_HALF} ${y + FRAMES_WALL_HIGH - 1} `
    + `${gz - 1}`;
  const spot = [gx + 0.5, gy + 0.5, gz + 1 + SURFACE];
  const glass = `${gx} ${gy} ${gz}`;
  const read = (steps) => readPoints(node, steps, { face: spot }, FRAMES_SPOT).face;
  const pushing = minecraftAtLeast(node, "1.21.11");
  try {
    fillBlocks(node, wall, "black_concrete");
    must(node, `${addLight("frames", [gx + 0.5, y + FRAMES_LIGHT_HIGH, gz + 1 + FRAMES_LIGHT_SOUTH], "ff3030",
      FRAMES_REACH)}; camera at ${pos([gx + 0.5, gy + 0.5, gz + 1 + FRAMES_CAMERA_SOUTH])} look ${pos(spot)}`);
    const none = read("luminel:translucentskip off");
    const lit = read(`server setblock ${glass} minecraft:white_stained_glass`);
    const unlitGlass = read("luminel:translucents off");
    must(node, `luminel:translucents on; server setblock ${glass} minecraft:air; wait ${SETTLE}`);
    const shades = { none, lit, unlit: unlitGlass };
    const placed = unlitFrames(node, `server setblock ${glass} minecraft:white_stained_glass`, spot, shades);
    must(node, `option reset; server setblock ${glass} minecraft:air; wait ${SETTLE}`);
    let pushed = null;
    if (pushing) {
      must(node, `server setblock ${gx - 2} ${gy} ${gz} minecraft:sticky_piston[facing=east]; `
        + `server setblock ${gx - 1} ${gy} ${gz} minecraft:white_stained_glass; wait ${SETTLE}`);
      pushed = unlitFrames(node, `server setblock ${gx - 3} ${gy} ${gz} minecraft:redstone_block`, spot, shades);
    }
    const held = (frames) => frames === null || frames.unlit === 0 && frames.shown > 0 && frames.last;
    const told = (frames) => frames === null ? "not played: 1.21.1 draws moving blocks after the pass"
      : `${frames.shown} of ${frames.of} frames show it, ${frames.unlit} unlit, the last lit ${frames.last}`;
    expect(held(placed) && held(pushed) && redness(lit) - redness(unlitGlass) >= LIT,
      "glass placed within a light's reach, and pushed there by a piston, shows lit in every frame that shows it,"
        + " with the second pass left out where nothing it lights lies within reach",
      `placed: ${told(placed)}; pushed: ${told(pushed)}; lit glass redness ${Math.round(redness(lit))}, unlit `
        + `${Math.round(redness(unlitGlass))}, black wall ${Math.round(redness(none))}`);
  } finally {
    send(node, `?option reset; ?luminel:translucents on; ?luminel:translucentskip on; ?luminel:light clear; `
      + `?server fill ${gx - 3} ${gy} ${gz} ${gx} ${gy} ${gz} minecraft:air; ?server fill ${wall} minecraft:air; `
      + "?camera reset");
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
    + `${pos(over(onPad(pool, SUNK_HALF), SUNK_OVER))} color=red reach=${SUNK_REACH} facing=0,1,0`;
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
  const center = layPad(node, start);
  const pool = onPad(center, -POOL_WEST);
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

/**
 * A boat afloat keeps the water out of its hull, and the water round it shows, with a light beside the pool as without:
 * from 26.4 the game draws the water by a mask of the boats' hulls, which it binds to its main pass once, and with a
 * light Luminel opens another in that pass's place. The light reaches neither spot, so both are to read alike.
 */
function checkBoat(node, start) {
  const pool = onPad(layPad(node, start), -POOL_WEST);
  const blocks = poolBlocks(pool);
  const points = { hull: over(pool, WATER_SURFACE), water: over(onPad(pool, 0, -BOAT_WATER_NORTH), WATER_SURFACE) };
  const [south, high] = BOAT_LIGHT;
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `server summon minecraft:${minecraftAtLeast(node, "1.21.2") ? "oak_boat" : "boat"} `
      + `${over(pool, BOAT_FLOATS).join(" ")} {Rotation:[90f,0f],Tags:["luminel_boat"]}; `
      + `camera at ${pos(over(pool, BOAT_CAMERA_HIGH))} look ${pos(pool)}; wait ${WATER_SETTLE}`);
    const unlit = readPointsSteady(node, "", points, BOAT_SPOT);
    photograph(node, "boat-unlit");
    const lit = readPointsSteady(node, addLight("boat", over(onPad(pool, 0, south), high), "red", BOAT_LIGHT_REACH),
      points, BOAT_SPOT);
    photograph(node, "boat");
    const drawn = must(node, "luminel:status").drawn;
    expect(drawn === 1 && apart(unlit, lit) <= STILL && apart(unlit.hull, unlit.water) > STILL,
      "a boat afloat keeps the water out of its hull and the water round it shows, with a light beside as without",
      `${drawn} drawn; hull ${shownRgb(unlit.hull)} without, ${shownRgb(lit.hull)} with; water `
        + `${shownRgb(unlit.water)} without, ${shownRgb(lit.water)} with`);
  } finally {
    send(node, `?luminel:light remove boat; ?server kill @e[tag=luminel_boat]; ?server fill ${blocks.rim} `
      + "minecraft:air; ?camera reset");
  }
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
function overlayAtGlass(node, center) {
  const face = onFace(center, FACE_CAMERA_HIGH);
  const behind = [Math.floor(center[0]) + WALL_EAST + 1 + OVERLAY_OFF, face[1], face[2]];
  const before = [Math.floor(center[0]) + WALL_EAST - OVERLAY_OFF, face[1], face[2]];
  const points = { glass: face };
  try {
    faceTheWall(node, center, "white_stained_glass");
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
    send(node, `?luminel:glow off; ?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

/** A flat square just over a pool's surface, seen from above: as overlay quads over the water, else under it. */
function overlayAtWater(node, center) {
  const pool = onPad(center, -POOL_WEST);
  const blocks = poolBlocks(pool);
  const at = over(pool, WATER_SURFACE + OVERLAY_OVER_WATER);
  const points = { water: over(at, SURFACE) };
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${WATER_SETTLE}`);
    const bare = readPoints(node, "luminel:glow off", points, SPOT);
    const reads = (steps) => change(bare, readPoints(node, steps, points, SPOT), "water", "r");
    const under = reads(square(at, "alpha", "up"));
    photographPool(node, pool, "quads-under-water");
    const overWater = reads(`camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; `
      + square(at, "overlay", "up"));
    photographPool(node, pool, "overlay-over-water");
    return { under, over: overWater };
  } finally {
    send(node, `?luminel:glow off; ?server fill ${blocks.rim} minecraft:air`);
  }
}

function checkOverlay(node, start) {
  const center = layPad(node, start);
  const glass = overlayAtGlass(node, center);
  const water = overlayAtWater(node, center);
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
 * window is resized, which makes the copy and the target's color again: each time the square shows as before, not
 * tested against the copy that held the glass, nor drawn into the color before the resize.
 */
function checkOverlayFlush(node, start) {
  const center = layPad(node, start);
  const pool = onPad(center, -POOL_WEST);
  const blocks = poolBlocks(pool);
  const face = onPad(center, POOL_WEST);
  const lifted = over(face, FACE_LIFT);
  const water = over(pool, WATER_SURFACE);
  const points = { pad: over(face, SURFACE), water: over(water, SURFACE) };
  const [x, y, z] = face.map(Math.floor);
  const shade = `${x - 1} ${y + 1} ${z - 1} ${x + 1} ${y + 1} ${z + 1}`;
  let window = null;
  try {
    fillBlocks(node, blocks.rim, "white_concrete");
    fillBlocks(node, blocks.water, "water");
    must(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${WATER_SETTLE}`);
    const bare = readPoints(node, "luminel:glow off", points, SPOT);
    const onFace = change(bare, readPoints(node, square(face, "overlay", "up"), points, SPOT), "pad", "r");
    const raised = change(bare, readPoints(node, square(lifted, "overlay", "up"), points, SPOT), "pad", "r");
    const onWater = change(bare, readPoints(node, square(water, "overlay", "up"), points, SPOT), "water", "r");
    fillBlocks(node, shade, "white_stained_glass");
    readPoints(node, `${addLight("dim", over(onPad(center, 0, DIM_LIGHT_OFF), 1), "white", 1)}; `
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

/** The half-resolution check's blocks round the pad's center, as fills take them: corners and block, in order. */
function halfBlocks(center) {
  const [x, y, z] = center.map(Math.floor);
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

/** Reads the middle of the frame once the steps have settled, and the status's word on the second pass's pixels. */
function halfPicture(node, steps) {
  const { file } = must(node, `${steps}; wait ${SETTLE}; screenshot 1280 hud=off crop=${HALF_CROP}`);
  const status = must(node, "luminel:status");
  return { picture: readPicture(file), half: status.translucents_half, firstPass: status.light_detail };
}

/**
 * Glass set in a wall, a column of glass and one of red panes before it and a pool of still water, lit, read with the
 * first pass shading every 2nd, 3rd and 4th pixel of every such row and the second every pixel and those alone in turn,
 * the game held still: the second keeps the picture as the first did at half, along glass's edges against the wall in
 * its plane and the world behind it too.
 */
function checkTranslucentHalf(node, start) {
  const center = layPad(node, start);
  const blocks = halfBlocks(center);
  const pack = testPackFolder(node, STILL_WATER_PACK, STILL_WATER_DESCRIPTION);
  writeStillWaterPack(pack);
  try {
    loadingResources(node, `luminel:packs on ${STILL_WATER_PACK}`);
    blocks.forEach(([corners, block]) => fillBlocks(node, corners, block));
    const lights = HALF_LIGHTS.map(([[east, south, up], color], at) =>
      addLight(`half${at}`, over(onPad(center, east, south), up), color));
    must(node, `${lights.join("; ")}; camera at ${pos(over(onPad(center, 0, HALF_CAMERA[1]), HALF_CAMERA[2]))} `
      + `look ${pos(over(onPad(center, 0, HALF_LOOK[1]), HALF_LOOK[2]))}; `
      + "luminel:translucenthalf off; tick freeze; wait 40t");
    ["half", "third", "quarter"].forEach((detail) => readTranslucentHalf(node, detail));
  } finally {
    send(node, "?tick unfreeze; ?luminel:translucenthalf on; ?luminel:translucents on; ?luminel:light clear; "
      + "?luminel:detail auto; ?camera reset");
    [...blocks].reverse().forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
    loadingResources(node, `luminel:packs off ${STILL_WATER_PACK}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

/** Reads that scene at a light detail with the second pass shading every pixel and only the first pass's in turn. */
function readTranslucentHalf(node, detail) {
  const unlit = halfPicture(node, `${detailStep(detail)}; luminel:translucents off`);
  const reads = (setting) => Array.from({ length: HALF_READS },
    () => halfPicture(node, `luminel:translucents on; luminel:translucenthalf ${setting}`));
  const [full, half] = [reads("off"), reads("on")];
  photograph(node, `translucents-${detail}`);
  const pictures = (frames) => frames.map((frame) => frame.picture);
  const compared = stillApart(pictures(full), pictures(half), HALF_APART_BY);
  const lit = litShare(unlit.picture, full[0].picture);
  const share = compared.apart / Math.max(1, lit * compared.width * compared.height);
  const said = (frames, key) => [...new Set(frames.map((frame) => frame[key]))].join("/");
  expect(said(full, "half") === "false" && said(half, "half") === "true"
    && said(half, "firstPass") === `${detail}, ${SPACINGS[detail]}`
    && lit >= HALF_LIT_SHARE && compared.still >= HALF_STILL && share <= HALF_APART_SHARE,
    `glass in a wall, glass and panes before it and a pool, their second pass at the light detail ${detail}, read as`
      + ` at full: at most ${HALF_APART_SHARE * 100}% of the pixels it lights apart by more than ${HALF_APART_BY}`,
    `second pass at some pixels ${said(full, "half")} then ${said(half, "half")}, the first `
      + `${said(half, "firstPass")}; it lights ${(lit * 100).toFixed(1)}% of ${compared.width} by ${compared.height}, `
      + `${(compared.still * 100).toFixed(1)}% holding still; ${compared.apart} apart by more than `
      + `${HALF_APART_BY}, ${(share * 100).toFixed(3)}% of those it lights, by ${compared.most} at most`);
}

export const CHECKS = [
  { name: "glass", needs: ["drawing", "own-shading", "translucents"], run: checkGlass,
    about: "a red light tints stained glass, unless the pass over translucents is held off, and the pad once" },
  { name: "pushed-glass", needs: ["drawing", "own-shading", "translucents"], run: checkPushedGlass,
    about: "glass a piston pushes beside a light reads alike with the second pass left out and drawn" },
  { name: "translucent-skip", needs: ["drawing", "own-shading", "translucents"], run: checkTranslucentSkip,
    about: "the second pass left out where nothing it lights lies within reach draws every frame as drawn in all,"
      + " pixel by pixel, and glass placed or pushed within reach shows lit from its first frame" },
  { name: "water", needs: ["drawing", "own-shading", "translucents"], run: checkWater,
    about: "a red light tints a pool's surface, over the floor it lights through the water" },
  { name: "boat", needs: ["drawing", "own-shading"], run: checkBoat,
    about: "a boat afloat keeps the water out of its hull with a light beside the pool as without" },
  { name: "translucent-half", needs: ["drawing", "own-shading", "translucents"], run: checkTranslucentHalf,
    about: "glass set in a wall, glass and panes before it and a pool read alike with the second pass shading"
      + " every pixel or only every 2nd, 3rd or 4th of every such row" },
  { name: "overlay", needs: ["drawing", "after-lights", "no-pack"], run: checkOverlay,
    about: "a mod's overlay quads are hidden behind stained glass and show over water, its other quads under it" },
  { name: "overlay-flush", needs: ["drawing", "after-lights", "no-pack"], run: checkOverlayFlush,
    about: "a mod's overlay square lying exactly on a block's face shows there, on the pad and on a pool's surface" },
];
