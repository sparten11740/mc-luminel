// The scene the checks of light read: a white concrete pad at midnight seen from straight above, the wall and closed
// room some checks build, and how they are read, photographed and lit.
import { copyFileSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { inflateSync } from "node:zlib";
import { must, mustAll, send } from "../blockpilot.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import { RUN } from "./run.mjs";

// The pad's center north of the player's start, past the cap check's grid, and its half width, in blocks.
const PAD_NORTH = 24;
export const PAD_HALF = 8;
// The camera's height over the pad's center, looking straight down, in blocks.
export const CAMERA_HEIGHT = 10;
// A test light's height over the pad and its reach, in blocks (at reach 3 the falloff of 19 November leaves the pad
// under it little more than the flicker).
export const LIGHT_HEIGHT = 1.5;
export const LIGHT_REACH = 6;
// How far south of a light's spot its control spot lies, past its reach where that meets the pad, in blocks: south, as
// the camera looking straight down sees only 7 blocks east and west of its center.
export const CONTROL_OFF = 7;
// A spot's radius, and how far over a surface it is named (Blockpilot takes whole coordinates for a block's center).
export const SPOT = 0.3;
export const SURFACE = 0.01;
// The least a light raises its color's tint at its spot (40 before the falloff of 19 November, times the 0.59 of its
// strength the light keeps there at reach 6 against 3), and the most a spot it should leave be may move, 0-255.
export const LIT = 23;
export const STILL = 5;
// The wait before reading: a light fades over three ticks and the uniforms go through a three-deep ring.
export const SETTLE = "20t";
// A removed light sampled a tick apart: how many samples, the sample by which it is gone, and the share of its tint a
// sample keeps to show it fading rather than popping.
export const FADE_SAMPLES = 8;
export const FADE_GONE_BY = 6;
export const FADE_BETWEEN = [0.15, 0.85];
// A light eased between two colors over a tick: the share of the way between them a part-way frame lies within, and
// how far it may stray from its partial tick.
export const PART_WAY = [0.05, 0.95];
export const EASED_WITHIN = 0.02;
// A steady reading (readPointsSteady): how many frames and how far apart, as the game's block light flickers by tick.
const STEADY_FRAMES = 16;
const STEADY_EVERY = "5t";
// The game's light a strip block gives off at full glow, given as light blocks in a strip's cells.
export const STRIP_BLOCK_LIGHT = 12;

// The wall: one block thick, this far east of the pad's center block, this high, reaching this far north and south.
export const WALL_EAST = 1;
export const WALL_HIGH = 3;
export const WALL_HALF = 3;
// The camera looking at the wall's western face: how far west of it and how high over the pad, in blocks.
const FACE_CAMERA_OFF = 4;
export const FACE_CAMERA_HIGH = 1.5;

// The closed room: its center south of the player's start, clear of the pad and the cap check's grid, the half width
// of its white floor, its height inside, and the camera's height over its floor, in blocks.
const ROOM_SOUTH = 24;
export const ROOM_HALF = 4;
export const ROOM_HEIGHT = 6;
export const ROOM_CAMERA_HEIGHT = 5.5;

// From 26.3 a block state in an entity's data names its block by id, before by Name.
const STATE_BY_ID = "26.3";
// How many times at most, half a second apart, the status is looked at until the game's light is read.
const GRID_LOOKS = 60;

/** A block state as a display entity's data names it on a node. */
export function displayState(node, block) {
  return `{${minecraftAtLeast(node, STATE_BY_ID) ? "id" : "Name"}:"minecraft:${block}"}`;
}

/** How many lights' volumes a status's pass says are at work. */
export const volumesAtWork = (pass) => Number(/(\d+) at work/.exec(pass)?.[1] ?? 0);

/** A position as Blockpilot takes it, x,y,z, to a thousandth of a block. */
export function pos([x, y, z]) {
  return [x, y, z].map((coordinate) => Number(coordinate.toFixed(3))).join(",");
}

/** A point of the pad's surface so far east and south of another, in blocks. */
export function onPad([x, y, z], east = 0, south = 0) {
  return [x + east, y, z + south];
}

/** A point so high over another, in blocks. */
export function over([x, y, z], height) {
  return [x, y + height, z];
}

/** Lays a square of a block in the ground round a point, so many blocks each way, unless an earlier check has. */
export function layPatch(node, at, half, block) {
  const [x, y, z] = at.map(Math.floor);
  send(node, `?server fill ${x - half} ${y - 1} ${z - half} ${x + half} ${y - 1} ${z + half} minecraft:${block}`);
  const laid = must(node, `block ${x},${y - 1},${z}`).id;
  if (laid !== block) {
    throw new Error(`the ground at ${x},${y - 1},${z} is ${laid}, not ${block}`);
  }
}

/**
 * Sizes the client's window to so many pixels, where luminel:window takes screen points, two pixels a point on a Retina
 * screen, one on most others. What luminel:display then says, as a small screen gives less, and the step setting the
 * window back.
 */
export function sizeWindow(node, [width, height]) {
  const [had] = mustAll(node, `luminel:window ${Math.floor(width / 2)} ${Math.floor(height / 2)}; wait 30t`);
  const points = Math.floor(width / 2) / must(node, "luminel:display").width;
  must(node, `luminel:window ${Math.round(width * points)} ${Math.round(height * points)}; wait 30t`);
  return { display: must(node, "luminel:display"), back: `luminel:window ${had.was_width} ${had.was_height}` };
}

/** Lays the pad north of the start, level with the player's feet, and hangs the camera over it; its center. */
export function layPad(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const center = [x + 0.5, y, z - PAD_NORTH + 0.5];
  layPatch(node, center, PAD_HALF, "white_concrete");
  must(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${SETTLE}`);
  return center;
}

/** Runs steps, if any, lets the picture settle and reads the named points of the pad's surface: their mean colors. */
export function read(node, steps, spots) {
  const lifted = Object.fromEntries(Object.entries(spots).map(([name, at]) => [name, over(at, SURFACE)]));
  return readPoints(node, steps, lifted, SPOT);
}

/** Runs steps, if any, lets the picture settle and reads the named points as given, so far round each, in blocks. */
export function readPoints(node, steps, points, radius) {
  const regions = Object.entries(points).map(([name, at]) => `${name}=@${pos(at)}`).join(" ");
  return must(node, `${steps ? `${steps}; ` : ""}wait ${SETTLE}; pixels ${regions} r=${radius}`);
}

/** The mean of several readings of a spot. */
export const meanOf = (reads) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
  reads.reduce((sum, read) => sum + read[channel], 0) / reads.length]));

/**
 * readPoints with each point the mean of STEADY_FRAMES frames STEADY_EVERY apart: for a surface the game's block light
 * lights, which flickers by a few of 255 from tick to tick.
 */
export function readPointsSteady(node, steps, points, radius) {
  const regions = Object.entries(points).map(([name, at]) => `${name}=@${pos(at)}`).join(" ");
  const { rows } = must(node, `${steps ? `${steps}; ` : ""}wait ${SETTLE}; sample pixels ${regions} r=${radius} `
    + `every ${STEADY_EVERY} x${STEADY_FRAMES}`);
  return Object.fromEntries(Object.keys(points).map((name) => [name, meanOf(rows.map((row) => row[name]))]));
}

/** read, steadied as readPointsSteady. */
export function readSteady(node, steps, spots) {
  const lifted = Object.fromEntries(Object.entries(spots).map(([name, at]) => [name, over(at, SURFACE)]));
  return readPointsSteady(node, steps, lifted, SPOT);
}

/**
 * How far apart two readings lie at most in a channel, 0-255: of one spot, or of the same spots, the most of any.
 */
export function apart(first, second) {
  if (typeof first.r === "number") {
    return Math.max(...["r", "g", "b"].map((channel) => Math.abs(first[channel] - second[channel])));
  }
  const spots = Object.keys(first).filter((name) => typeof first[name]?.r === "number");
  return Math.max(...spots.map((name) => apart(first[name], second[name])));
}

/** A reading's channels, rounded, as a message shows them. */
export const shownRgb = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");

/** A hex color's channels, 0-255. */
export function channels(hex) {
  const value = parseInt(hex, 16);
  return { r: value >> 16 & 0xFF, g: value >> 8 & 0xFF, b: value & 0xFF };
}

/** How much a spot shows a channel ("r" or "b") over the mean of the other two, 0-255. */
export function tint(region, channel) {
  const others = ["r", "g", "b"].filter((other) => other !== channel);
  return region[channel] - (region[others[0]] + region[others[1]]) / 2;
}

/** How much a spot's tint in a channel changed from one reading to another. */
export function change(before, after, name, channel) {
  return Math.round(tint(after[name], channel) - tint(before[name], channel));
}

/** The tints a sample's rows read of a spot, oldest first. */
export function sampledTints(reply, name, channel) {
  return reply.rows.map((row) => Math.round(tint(row[name], channel)));
}

/**
 * Lights a check's scene by the steps given and waits till the game's light is read all round the camera: the first
 * light starts it, a little a frame, and until then a surface shows a light in the picture's colors.
 */
export function readGameLight(node, lit) {
  must(node, `${lit}; wait 10t`);
  for (let looks = 0; looks < GRID_LOOKS; looks++) {
    const [, read, all] = /game light .*? (\d+) of (\d+) sections read/.exec(must(node, "luminel:status").pass) ?? [];
    if (read === all) {
      return;
    }
    must(node, "wait 10t");
  }
}

/**
 * Keeps a screenshot of what the camera sees, when the run keeps them, named for the node, setup and scene; with the
 * HUD if asked, as the game hides the player's hand with it.
 */
export function photograph(node, scene, hud = false) {
  if (!RUN.shots) {
    return;
  }
  const { file } = must(node, `screenshot 1280${hud ? "" : " hud=off"}`);
  const setup = [RUN.setup.replace(":", "-"), ...RUN.graphics].join("-");
  const kept = join(RUN.shots, `${node}-${setup}-${scene}.png`);
  copyFileSync(file, kept);
  console.log(`    screenshot: ${kept}`);
}

// The widest screenshot Blockpilot saves, in pixels: it scales a wider one down.
const WIDEST_SHOT = 1280;

// A PNG's bytes before its first chunk, and each chunk's length, type and checksum round its data.
const PNG_SIGNATURE = 8;
const PNG_CHUNK_HEAD = 8;
const PNG_CHUNK_TAIL = 4;
// Its header's width, height and color type, as byte offsets; the channels each color type Blockpilot writes holds.
const PNG_WIDTH = 16;
const PNG_HEIGHT = 20;
const PNG_COLOR_TYPE = 25;
const PNG_CHANNELS = { 2: 3, 6: 4 };

/**
 * A screenshot's pixels, as Blockpilot saves them (8 bits a channel, not interlaced): its width, height, channels and
 * bytes, row by row.
 */
export function readPicture(file) {
  const png = readFileSync(file);
  const channels = PNG_CHANNELS[png[PNG_COLOR_TYPE]];
  const [width, height] = [png.readUInt32BE(PNG_WIDTH), png.readUInt32BE(PNG_HEIGHT)];
  const data = [];
  for (let at = PNG_SIGNATURE; at < png.length;) {
    const length = png.readUInt32BE(at);
    if (png.toString("ascii", at + 4, at + PNG_CHUNK_HEAD) === "IDAT") {
      data.push(png.subarray(at + PNG_CHUNK_HEAD, at + PNG_CHUNK_HEAD + length));
    }
    at += PNG_CHUNK_HEAD + length + PNG_CHUNK_TAIL;
  }
  const filtered = inflateSync(Buffer.concat(data));
  const row = width * channels;
  const bytes = Buffer.alloc(row * height);
  for (let y = 0; y < height; y++) {
    unfilterRow(filtered, bytes, y, row, channels);
  }
  return { width, height, channels, bytes };
}

/**
 * The whole frame's screenshots, side by side from the left, each pixel as the frame holds it: as many parts, 2 or a
 * power of it, as keep each no wider than Blockpilot saves one unscaled.
 */
export function frameParts(node) {
  const { width } = must(node, "luminel:display");
  let parts = 2;
  while (width / parts > WIDEST_SHOT) {
    parts *= 2;
  }
  const edge = (at) => Math.floor(at * width / parts);
  return Array.from({ length: parts }, (_, at) => must(node, `screenshot ${edge(at + 1) - edge(at)} hud=off `
    + `crop=${edge(at) / width},0,${edge(at + 1) / width},1`).file);
}

/** Undoes a PNG row's filter, named by its first byte, into bytes, from the row above as undone already. */
function unfilterRow(filtered, bytes, y, row, channels) {
  const filter = filtered[y * (row + 1)];
  for (let x = 0; x < row; x++) {
    const left = x >= channels ? bytes[y * row + x - channels] : 0;
    const up = y > 0 ? bytes[(y - 1) * row + x] : 0;
    const upLeft = x >= channels && y > 0 ? bytes[(y - 1) * row + x - channels] : 0;
    bytes[y * row + x] = (filtered[y * (row + 1) + 1 + x] + predicted(filter, left, up, upLeft)) & 0xFF;
  }
}

/** What a PNG filter predicts a byte from: none, left, up, their mean, or Paeth's pick of the three. */
function predicted(filter, left, up, upLeft) {
  const paeth = left + up - upLeft;
  const nearest = [left, up, upLeft].map((value) => Math.abs(paeth - value));
  const pick = nearest[0] <= nearest[1] && nearest[0] <= nearest[2] ? left : nearest[1] <= nearest[2] ? up : upLeft;
  return [0, left, up, (left + up) >> 1, pick][filter];
}

/** Prints what luminel:status says of the drawing: backend, shader pack, drawing under it, the pass's cost. */
export function tellStatus(node) {
  const status = must(node, "luminel:status");
  console.log(`    status: backend ${status.backend}, drawing ${status.drawing}, iris ${status.iris}, `
    + `shader pack ${status.shader_pack}, under packs ${status.under_packs}, ${status.pass}`);
}

/** A step adding a point light by that name, of that color and reach. */
export function addLight(name, at, color, reach = LIGHT_REACH) {
  return `luminel:light add ${name} ${pos(at)} color=${color} reach=${reach}`;
}

/** Fills the blocks between two corners, x y z x y z, with a block, its state named or not, and checks it took. */
export function fillBlocks(node, corners, block) {
  send(node, `?server fill ${corners} minecraft:${block}`);
  const [x, y, z] = corners.split(" ");
  const laid = must(node, `block ${x},${y},${z}`);
  if (!holds(laid, block)) {
    throw new Error(`the block at ${x},${y},${z} is ${laid.id} ${JSON.stringify(laid.props ?? {})}, not ${block}`);
  }
}

/**
 * Whether a block as Blockpilot reads it is the one named, `id[key=value,...]`: its id and each property named. A fill
 * naming a property 1.21.1 works out from the block's neighbors, as a stair's shape, so fails its check there; none
 * does.
 */
export function holds(laid, block) {
  const [id, state = ""] = block.replace("]", "").split("[");
  const named = state.split(",").filter(Boolean).map((pair) => pair.split("="));
  return laid.id === id && named.every(([key, value]) => laid.props?.[key] === value);
}

/** The corners of the wall east of the pad's center, as a fill takes them: x y z x y z. */
export function wallBlocks(center) {
  const [x, y, z] = center.map(Math.floor);
  return `${x + WALL_EAST} ${y} ${z - WALL_HALF} ${x + WALL_EAST} ${y + WALL_HIGH - 1} ${z + WALL_HALF}`;
}

/** A point just off the wall's western face, so high over the pad, level with the pad's center north to south. */
export function onFace(center, high) {
  return [Math.floor(center[0]) + WALL_EAST - SURFACE, center[1] + high, center[2]];
}

/** Stands the wall, white unless named (white takes a light whole), and turns the camera to its western face. */
export function faceTheWall(node, center, block = "white_concrete") {
  fillBlocks(node, wallBlocks(center), block);
  const camera = [Math.floor(center[0]) + WALL_EAST - FACE_CAMERA_OFF, center[1] + FACE_CAMERA_HIGH, center[2]];
  must(node, `camera at ${pos(camera)} look ${pos(onFace(center, FACE_CAMERA_HIGH / 2))}; wait ${SETTLE}`);
}

/**
 * Builds the closed room south of the start, unless an earlier check has: gray concrete round a white floor level with
 * the ground, shut off from the sky. The center of its floor.
 */
export function buildRoom(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const [cx, cz] = [x, z + ROOM_SOUTH];
  const wall = ROOM_HALF + 1;
  send(node, `?server fill ${cx - wall} ${y - 1} ${cz - wall} ${cx + wall} ${y + ROOM_HEIGHT} ${cz + wall} `
    + "minecraft:gray_concrete hollow");
  send(node, `?server fill ${cx - ROOM_HALF} ${y - 1} ${cz - ROOM_HALF} ${cx + ROOM_HALF} ${y - 1} ${cz + ROOM_HALF} `
    + "minecraft:white_concrete");
  const laid = must(node, `block ${cx},${y + ROOM_HEIGHT},${cz}`).id;
  if (laid !== "gray_concrete") {
    throw new Error(`the room's ceiling is ${laid}, not gray concrete`);
  }
  return [cx + 0.5, y, cz + 0.5];
}

// The dark box: a camera so far east of the start, clear of every other scene, in the last block of its section (16
// blocks) each way, so the game light's window of 8 sections round it reaches 64 blocks before its section and 63
// past it (SectionWindow), in a box of white concrete one block outside that window and roofed just over it, shutting
// the sky out of the whole window; how long the camera's new place takes to load round the player taken there, before
// the box is built; and how long the roof's darkness may take to reach the grids, in seconds.
const GATE_AWAY = 400;
const SECTION = 16;
const GATE_WINDOW_BEFORE = 64;
const GATE_WINDOW_PAST = 63;
const GATE_LOAD = "100t";
const GATE_DARK_SECONDS = 90;

/**
 * The camera's place for the dark box, in the last block of its section each way, and the box round the game light's
 * window there: its least and most corner and its roof's height, in blocks.
 */
export function gateScene(start) {
  const last = (at) => Math.floor(at / SECTION) * SECTION + SECTION - 1;
  const [x, y, z] = [last(start[0] + GATE_AWAY), last(start[1]), last(start[2])];
  const box = (at) => [at - (SECTION - 1) - GATE_WINDOW_BEFORE - 1, at - (SECTION - 1) + GATE_WINDOW_PAST + 1];
  const [[west, east], [north, south]] = [box(x), box(z)];
  return { camera: [x + 0.5, y + 0.5, z + 0.5], floor: Math.floor(start[1]), west, east, north, south,
    roof: box(y)[1] };
}

/** The fills building the dark box of white concrete, or taking it away with air: four walls and a roof. */
function gateBox(scene, block) {
  const { floor, west, east, north, south, roof } = scene;
  const ground = floor - 1;
  return [`${west} ${ground} ${north} ${west} ${roof} ${south}`, `${east} ${ground} ${north} ${east} ${roof} ${south}`,
    `${west} ${ground} ${north} ${east} ${roof} ${north}`, `${west} ${ground} ${south} ${east} ${roof} ${south}`,
    `${west} ${roof} ${north} ${east} ${roof} ${south}`].map((corners) => `server fill ${corners} minecraft:${block}`)
    .join("; ");
}

/** Takes the player to the dark box's camera, lets its place load and builds the box round it. */
export function shutTheSky(node, scene) {
  const [x, , z] = scene.camera;
  must(node, `server tp @p ${x} ${scene.floor} ${z}; wait ${GATE_LOAD}; ${gateBox(scene, "white_concrete")}`);
}

/** Takes the dark box away. */
export function letTheSkyIn(node, scene) {
  send(node, gateBox(scene, "air").split("; ").map((fill) => `?${fill}`).join("; "));
}

/**
 * Waits, a second at a time and at most so long, until the status says no sky light is left in the game light's
 * window round the camera, as once the dark box's roof has reached the grids; what the status's sky's yield said last.
 */
export function untilDark(node) {
  let gate = must(node, "wait 20t; luminel:status").moon_yield;
  for (let second = 0; !gate.startsWith("no sky") && second < GATE_DARK_SECONDS; second++) {
    gate = must(node, "wait 20t; luminel:status").moon_yield;
  }
  return gate;
}

/**
 * Of pictures read by two shaders or settings in turn, the share of pixels holding still in every picture by each, how
 * many of those differ from one to the other, in some channel by more than {@code beyond}, and by how much at most in
 * a channel, and the pictures' size.
 */
export function stillApart(first, second, beyond = 0) {
  const { width, height, channels, bytes } = first[0];
  const same = (pictures, at) => pictures.every((picture) => [0, 1, 2].every((channel) =>
    picture.bytes[at + channel] === pictures[0].bytes[at + channel]));
  let [still, apart, most] = [0, 0, 0];
  for (let at = 0; at < bytes.length; at += channels) {
    if (same(first, at) && same(second, at)) {
      const step = Math.max(...[0, 1, 2].map((channel) =>
        Math.abs(first[0].bytes[at + channel] - second[0].bytes[at + channel])));
      still++;
      apart += step > beyond ? 1 : 0;
      most = Math.max(most, step);
    }
  }
  return { still: still / (width * height), apart, most, width, height };
}

/** The share of a picture's pixels the lights moved from the picture without them, in any channel. */
export function litShare(unlit, lit) {
  let moved = 0;
  for (let at = 0; at < lit.bytes.length; at += lit.channels) {
    moved += [0, 1, 2].some((channel) => lit.bytes[at + channel] !== unlit.bytes[at + channel]) ? 1 : 0;
  }
  return moved / (lit.width * lit.height);
}
