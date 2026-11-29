// The checks of how Luminel's renderer shades strips: the wall a strip ends at, a cove, a strip's housing, corners,
// the seam across a room from a strip, a strip on a grey wall, and a strip whose colour runs from one end to the
// other.
import { must, send } from "../blockpilot.mjs";
import {
  change, faceTheWall, fillBlocks, layPad, LIT, onFace, onPad, over, photograph, pos, readPoints, SETTLE, SPOT, STILL,
  STRIP_BLOCK_LIGHT, SURFACE, wallBlocks, WALL_EAST, WALL_HALF, WALL_HIGH,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// How far over the pad a strip lying on it lies: half a pixel, as an LED strip's light does.
const STRIP_OFF_PAD = 1 / 32;
// The radius of a spot read on the wall's face, small enough that a spot by its foot takes nothing of the pad.
const FACE_SPOT = 0.1;
// A strip run west to end at the wall's face: its length and reach, and the height of the spot over its end, in blocks.
const END_LENGTH = 4;
const END_REACH = 4;
const END_SPOT_HIGH = 1.1;
// A cove strip along the wall's foot: half length, distance from the face, reach and intensity (the wall short of
// 255: 0.4 before 19 November, its colour drawn at 0.6 since); the heights of the spots on the wall over it, in blocks,
// and how much more the lower must redden.
const COVE_HALF = 2;
const COVE_OFF = 0.5;
const COVE_REACH = 4;
const COVE_INTENSITY = 0.67;
const COVE_LOW = 0.15;
const COVE_HIGH = 0.6;
const COVE_BRIGHTER = 5;
// The housing check's strip under a carpet's top: its height over the pad, half length and reach, and a carpet's
// height, in blocks.
const HOUSING_OFF_PAD = 1 / 128;
const HOUSING_HALF = 2;
const HOUSING_REACH = 6;
const CARPET_HIGH = 1 / 16;
// A corner strip, facing out of the corner: its offset from each surface, half length, reach and intensity (no surface
// at 255); the three spots' distances from the edge and radius, in blocks; the least redness step from spot to spot.
const CORNER_OFF = 1 / 32;
const CORNER_HALF = 2;
const CORNER_REACH = 4;
const CORNER_INTENSITY = 0.4;
const CORNER_SPOTS = [0.1, 0.3, 0.9];
const CORNER_SPOT = 0.05;
const CORNER_BRIGHTER = 5;
// How far the ceiling and end wall reach west of the wall's face, and the camera's distance from the edge, in blocks.
const CORNER_WIDE = 3;
const CORNER_CAMERA_OFF = 2.5;
// The seam across a closed room from a strip, so dark that its light is most of what the seam shows: the room's width,
// half length and height inside; the strip's reach, standing in along the edge of the ceiling over the far wall,
// facing down out of that corner; the camera's distance from that wall and its height; the spots on the seam, along
// it from the middle, and either side of it on the floor and the wall, with their radius, in blocks.
const SEAM_ROOM_WIDE = 3;
const SEAM_ROOM_HALF = 3;
const SEAM_ROOM_HIGH = 3;
const SEAM_REACH = 24;
const SEAM_CAMERA_OFF = 0.5;
const SEAM_CAMERA_HIGH = 1.62;
const SEAM_ALONG = [-1, 0, 1];
const SEAM_ON_FLOOR = 0.3;
const SEAM_ON_WALL = 0.15;
const SEAM_SPOT = 0.03;
// A strip on the wall's face, its cells giving off a strip block's light: height, half length, reach and the spot
// over it, in blocks, and the least it must redden a grey wall: 90 before 19 November, when multiplied by the wall's
// colour alone it gave +43, both times the 0.59 of its strength a light keeps there since.
const GREY_STRIP_HIGH = 1.5;
const GREY_STRIP_HALF = 2;
const GREY_STRIP_REACH = 12;
const GREY_SPOT_OVER = 0.35;
const GREY_LIT = 53;
// A strip hung before the wall's face, its colour running from red at its north end to blue at its south end: how far
// before the face and how high over the pad, its half length and reach, and how far apart the spots read along the
// face at its height lie, from end to end (each a hundredth on, as Blockpilot takes a whole coordinate for a block's
// centre), in blocks.
const GRADIENT_START = "ff0000";
const GRADIENT_END = "0000ff";
const GRADIENT_OFF = 0.5;
const GRADIENT_HIGH = 1.5;
const GRADIENT_HALF = 2.5;
const GRADIENT_REACH = 4;
const GRADIENT_STEP = 0.5;
// The least the wall at each end leads by that end's colour (red less blue, or blue less red), and the least the
// middle rises in each, 0-255; how far the middle's lead may lie from none, as a share of the lesser end's; and how
// many times an even share of the change from end to end, past a flicker, one step along may take.
const GRADIENT_LEADS = LIT;
const GRADIENT_MIDDLE = 0.25;
const GRADIENT_STEPPED = 2;

/** A step adding a red strip between two points, facing up, of that reach. */
function addStrip(name, from, to, reach, more = "") {
  return `luminel:light add ${name} ${pos(from)} ${pos(to)} colour=red reach=${reach} facing=0,1,0${more}`;
}

function checkEnd(node, start) {
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const spots = { end: onFace(centre, END_SPOT_HIGH) };
  const [y, z] = [centre[1] + STRIP_OFF_PAD, centre[2]];
  try {
    faceTheWall(node, centre);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, addStrip("end", [face, y, z], [face - END_LENGTH, y, z], END_REACH), spots,
      FACE_SPOT);
    photograph(node, "end");
    const rise = change(before, lit, "end", "r");
    expect(rise >= LIT, "a strip lying on the pad lights the wall it ends at",
      `the wall ${END_SPOT_HIGH} blocks over its end +${rise}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

function checkCove(node, start) {
  const centre = layPad(node, start);
  const spots = { low: onFace(centre, COVE_LOW), high: onFace(centre, COVE_HIGH) };
  const [x, y] = [Math.floor(centre[0]) + WALL_EAST - COVE_OFF, centre[1] + STRIP_OFF_PAD];
  const strip = addStrip("cove", [x, y, centre[2] - COVE_HALF], [x, y, centre[2] + COVE_HALF], COVE_REACH,
    ` intensity=${COVE_INTENSITY}`);
  try {
    faceTheWall(node, centre);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, strip, spots, FACE_SPOT);
    photograph(node, "cove");
    const [low, high] = [change(before, lit, "low", "r"), change(before, lit, "high", "r")];
    expect(high >= LIT && low >= high + COVE_BRIGHTER,
      "a strip lying along a wall's foot lights the wall brightest by the strip",
      `the wall ${COVE_LOW} blocks over the pad +${low}, ${COVE_HIGH} blocks over it +${high}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

function checkHousing(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const cells = `${x - HOUSING_HALF} ${y} ${z} ${x + HOUSING_HALF} ${y} ${z}`;
  const spots = { top: over(centre, CARPET_HIGH + SURFACE), beside: over(onPad(centre, 0, 1), SURFACE) };
  const strip = addStrip("housing", [x - HOUSING_HALF, y + HOUSING_OFF_PAD, centre[2]],
    [x + HOUSING_HALF + 1, y + HOUSING_OFF_PAD, centre[2]], HOUSING_REACH);
  try {
    fillBlocks(node, cells, "white_carpet");
    const before = readPoints(node, "", spots, SPOT);
    const lit = readPoints(node, strip, spots, SPOT);
    photograph(node, "housing");
    const [top, beside] = [change(before, lit, "top", "r"), change(before, lit, "beside", "r")];
    expect(Math.abs(top) < STILL && beside >= LIT, "a strip under a carpet lights the pad beside it, not the carpet",
      `the carpet's top over it +${top}, the pad beside it +${beside}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/** The three spots on a surface beside a corner strip: from edge along the surface, lifted off it along out. */
function cornerSpots(edge, along, out) {
  return CORNER_SPOTS.map((off) => edge.map((at, axis) => at + along[axis] * off + out[axis] * SURFACE));
}

/**
 * Lights a corner with a red strip along its edge (run) and checks both surfaces (first and second, the unit ways from
 * the edge over each) are brightest at the edge and fall off spot by spot.
 */
function lightCorner(node, scene, edge, run, first, second) {
  const facing = first.map((at, axis) => (at + second[axis]) * Math.SQRT1_2);
  const middle = edge.map((at, axis) => at + (first[axis] + second[axis]) * CORNER_OFF);
  const ends = [-CORNER_HALF, CORNER_HALF].map((off) => pos(middle.map((at, axis) => at + run[axis] * off)));
  const points = Object.fromEntries([[first, second], [second, first]].flatMap(([along, out], surface) =>
    cornerSpots(edge, along, out).map((at, spot) => [`s${surface}${spot}`, at])));
  const eye = edge.map((at, axis) => at + (first[axis] + second[axis]) * CORNER_CAMERA_OFF);
  must(node, `camera at ${pos(eye)} look ${pos(edge)}; wait ${SETTLE}`);
  const before = readPoints(node, "", points, CORNER_SPOT);
  const lit = readPoints(node, `luminel:light add corner ${ends.join(" ")} colour=red reach=${CORNER_REACH} `
    + `intensity=${CORNER_INTENSITY} facing=${pos(facing)}`, points, CORNER_SPOT);
  photograph(node, scene);
  must(node, "luminel:light remove corner");
  const rises = [0, 1].map((surface) => CORNER_SPOTS.map((off, spot) => change(before, lit, `s${surface}${spot}`,
    "r")));
  const falls = (rise) => rise[0] >= LIT && rise.every((at, spot) => spot === 0 || rise[spot - 1] >= at
    + CORNER_BRIGHTER);
  expect(rises.every(falls), `a strip in a ${scene.replace("corner-", "")} corner lights both surfaces beside it `
    + "brightest at the strip", rises.map((rise) => rise.map((at, spot) => `${CORNER_SPOTS[spot]}: +${at}`)
    .join(", ")).join("; "));
}

// Three corners: a wall's foot, the edge under a ceiling over the wall, and a second wall met at its northern end.
function checkCorner(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const face = x + WALL_EAST;
  const ceiling = `${face - CORNER_WIDE} ${y + WALL_HIGH} ${z - WALL_HALF} ${face} ${y + WALL_HIGH} ${z + WALL_HALF}`;
  const north = `${face - CORNER_WIDE} ${y} ${z - WALL_HALF} ${face - 1} ${y + WALL_HIGH - 1} ${z - WALL_HALF}`;
  try {
    fillBlocks(node, wallBlocks(centre), "white_concrete");
    lightCorner(node, "corner-floor", [face, y, centre[2]], [0, 0, 1], [0, 1, 0], [-1, 0, 0]);
    fillBlocks(node, ceiling, "white_concrete");
    lightCorner(node, "corner-ceiling", [face, y + WALL_HIGH, centre[2]], [0, 0, 1], [0, -1, 0], [-1, 0, 0]);
    send(node, `?server fill ${ceiling} minecraft:air`);
    fillBlocks(node, north, "white_concrete");
    lightCorner(node, "corner-walls", [face, y + WALL_HIGH / 2, z - WALL_HALF + 1], [0, 1, 0], [0, 0, 1],
      [-1, 0, 0]);
  } finally {
    send(node, `?server fill ${ceiling} minecraft:air`);
    send(node, `?server fill ${north} minecraft:air`);
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

/**
 * The seam where a closed room's floor meets a wall, lit by a strip across the room about along the seam's bisector:
 * no pixel on it reads brighter than the floor's and the wall's beside it, as each lies on one or the other.
 */
function checkSeam(node, start) {
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const [x, y, z] = [face - SEAM_ROOM_WIDE, centre[1], Math.floor(centre[2])];
  const [north, south, top] = [z - SEAM_ROOM_HALF, z + SEAM_ROOM_HALF, y + SEAM_ROOM_HIGH];
  const inside = `${x} ${y} ${north} ${face - 1} ${top - 1} ${south - 1}`;
  const points = Object.fromEntries(SEAM_ALONG.flatMap((along, at) => [
    [`seam${at}`, [face - SURFACE, y + SURFACE, z + along]],
    [`floor${at}`, [face - SEAM_ON_FLOOR, y + SURFACE, z + along]],
    [`wall${at}`, [face - SURFACE, y + SEAM_ON_WALL, z + along]]]));
  const [edge, high] = [x + CORNER_OFF, top - CORNER_OFF];
  const strip = `luminel:light add seam ${pos([edge, high, north])} ${pos([edge, high, south])} colour=white `
    + `reach=${SEAM_REACH} facing=${pos([Math.SQRT1_2, -Math.SQRT1_2, 0])} standin=on`;
  try {
    fillBlocks(node, `${x - 1} ${y} ${north - 1} ${face} ${top} ${south}`, "white_concrete");
    send(node, `?server fill ${inside} minecraft:air`);
    must(node, `camera at ${pos([x + SEAM_CAMERA_OFF, y + SEAM_CAMERA_HIGH, z])} look ${pos([face, y, z])}; `
      + `wait ${SETTLE}`);
    const lit = readPoints(node, strip, points, SEAM_SPOT);
    photograph(node, "seam");
    const brighter = SEAM_ALONG.map((along, at) => Math.round(lit[`seam${at}`].max
      - Math.max(lit[`floor${at}`].max, lit[`wall${at}`].max)));
    expect(brighter.every((by) => by <= STILL),
      "the seam where a floor meets a wall across a room from a strip reads no brighter than either beside it",
      SEAM_ALONG.map((along, at) => `seam ${Math.round(lit[`seam${at}`].max)} against the floor's `
        + `${Math.round(lit[`floor${at}`].max)} and the wall's ${Math.round(lit[`wall${at}`].max)}`).join("; "));
  } finally {
    send(node, "?luminel:light remove seam");
    send(node, `?server fill ${x - 1} ${y} ${north - 1} ${face} ${top} ${south} minecraft:air`);
  }
}

function checkGreyWall(node, start) {
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const [y, z] = [centre[1] + GREY_STRIP_HIGH, centre[2]];
  const cells = `${face - 1} ${Math.floor(y)} ${Math.floor(z) - GREY_STRIP_HALF} ${face - 1} ${Math.floor(y)} `
    + `${Math.floor(z) + GREY_STRIP_HALF - 1}`;
  const spots = { over: onFace(centre, GREY_STRIP_HIGH + GREY_SPOT_OVER) };
  const strip = `luminel:light add grey ${pos([face - STRIP_OFF_PAD, y, z - GREY_STRIP_HALF])} `
    + `${pos([face - STRIP_OFF_PAD, y, z + GREY_STRIP_HALF])} colour=red reach=${GREY_STRIP_REACH} facing=-1,0,0`;
  try {
    faceTheWall(node, centre, "gray_concrete");
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, strip, spots, FACE_SPOT);
    photograph(node, "grey-wall");
    const rise = change(before, lit, "over", "r");
    expect(rise >= GREY_LIT, "a strip on a grey concrete wall lights the wall by it in its colour",
      `the wall ${GREY_SPOT_OVER} blocks over the strip ${Math.round(before.over.r)} +${rise}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

function checkGradient(node, start) {
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const [x, y, z] = [face - GRADIENT_OFF, centre[1] + GRADIENT_HIGH, centre[2]];
  const steps = Math.round(2 * GRADIENT_HALF / GRADIENT_STEP);
  const spots = Object.fromEntries(Array.from({ length: steps + 1 },
    (unused, at) => [`s${at}`, [face - SURFACE, y, z - GRADIENT_HALF + at * GRADIENT_STEP + SURFACE]]));
  const strip = `luminel:light add gradient ${pos([x, y, z - GRADIENT_HALF])} ${pos([x, y, z + GRADIENT_HALF])} `
    + `colour=${GRADIENT_START} endcolour=${GRADIENT_END} reach=${GRADIENT_REACH}`;
  try {
    faceTheWall(node, centre);
    const dark = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, strip, spots, FACE_SPOT);
    photograph(node, "gradient");
    const rise = (name, channel) => lit[name][channel] - dark[name][channel];
    const leads = Object.keys(spots).map((name) => Math.round(rise(name, "r") - rise(name, "b")));
    const middle = `s${steps / 2}`;
    const [first, last, between] = [leads[0], leads.at(-1), leads[steps / 2]];
    const along = leads.slice(1).map((lead, at) => leads[at] - lead);
    const even = (first - last) / steps;
    const told = `red less blue along the wall from the red end, a step of ${GRADIENT_STEP}: ${leads.join(" ")}`;
    expect(first >= GRADIENT_LEADS && -last >= GRADIENT_LEADS,
      "a strip whose colour runs from red to blue lights the wall red by its red end and blue by its blue end", told);
    expect(Math.abs(between) <= GRADIENT_MIDDLE * Math.min(first, -last) && rise(middle, "r") >= GRADIENT_LEADS
      && rise(middle, "b") >= GRADIENT_LEADS, "and the wall by its middle in both, mixed",
      `the middle +${Math.round(rise(middle, "r"))} red, +${Math.round(rise(middle, "b"))} blue; ${told}`);
    expect(along.every((step) => step >= -STILL && step <= GRADIENT_STEPPED * even + STILL),
      "its colour changes along the wall without a step", `steps ${along.join(" ")}, an even one ${even.toFixed(1)}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

export const CHECKS = [
  { name: "end", needs: ["drawing", "own-shading"], run: checkEnd,
    about: "a strip lying on the pad lights the wall it ends at" },
  { name: "cove", needs: ["drawing", "own-shading"], run: checkCove,
    about: "a strip along a wall's foot lights the wall brightest by the strip" },
  { name: "housing", needs: ["drawing", "own-shading"], run: checkHousing,
    about: "a strip under a carpet lights the pad beside it, not the carpet's top" },
  { name: "corner", needs: ["drawing", "own-shading"], run: checkCorner,
    about: "a strip flush in a corner lights both surfaces beside it brightest at the strip" },
  { name: "seam", needs: ["drawing", "own-normals", "stand-ins"], run: checkSeam,
    about: "the seam where a floor meets a wall, across a room from a strip, reads no brighter than either beside it" },
  { name: "grey-wall", needs: ["drawing", "own-shading"], run: checkGreyWall,
    about: "a strip on a grey wall, its blocks giving off the game's light, lights the wall by it in its colour" },
  { name: "gradient", needs: ["drawing"], moonWhole: true, run: checkGradient,
    about: "a strip whose colour runs from red to blue lights a wall red, mixed and blue along it, without a step" },
];
