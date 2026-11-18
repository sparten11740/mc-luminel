// The checks of lights among walls: two lights in a closed room, a wall's shadow, lights on a wall or in a block,
// light through stained glass, beside it and standing in behind it, and past slabs, stairs, doors and trapdoors.
import { must, mustAll, send } from "../blockpilot.mjs";
import {
  addLight, buildRoom, CAMERA_HEIGHT, change, faceTheWall, fillBlocks, layPad, LIGHT_HEIGHT, LIT, onPad, over,
  photograph, pos, read, readPoints, ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, SPOT, STILL, SURFACE, tint, wallBlocks,
  WALL_EAST, WALL_HALF, WALL_HIGH,
} from "./pad.mjs";
import { expect, RUN } from "./run.mjs";

// The room's red light west of its centre and blue east, beyond each other's reach, and its control spot south,
// past both reaches yet in the picture, in blocks.
const ROOM_LIGHT_OFF = 2.5;
const ROOM_CONTROL_OFF = 2;
// The light beside the wall, over the pad's centre half a block from its face: its reach, and how far west and east of
// it the spots either side of the wall lie, in blocks.
const WALL_REACH = 6;
const WALL_SPOT_OFF = 2.5;
// The least the spot east of the wall rises with nothing stopping the light: it reads dimmer than the western spot at
// the same distance (+34 against +75 on 1.21.11 NeoForge, with or without the grid), so it is held below LIT.
const EAST_LIT = 20;
// A strip on the wall's western face, facing out: its height over the pad, half length and reach, in blocks.
const STRIP_HEIGHT = 2;
const STRIP_HALF = 2;
const MOUNTED_REACH = 4;
// A lamp block of white concrete with a light inside: how far west of the centre it stands, and the spot beside it
// east of its centre, in blocks.
const LAMP_WEST = 3;
const LAMP_SPOT_EAST = 1;
// Glass: the wall's blocks, the white light hung where `walls` hangs its own; how much redder than the open pad the
// spot past red glass reads and the share of the open pad's rise in red it keeps; the share of every channel's rise
// clear glass keeps; the windows photographed and the camera east of the wall, its place from the pad's centre.
const RED_GLASS = "red_stained_glass";
const RED_PANE = "red_stained_glass_pane";
const GLASS_REDDER = 10;
const GLASS_KEEPS_RED = 0.7;
const CLEAR_KEEPS = 0.9;
const WINDOWS = ["red", "blue", "green"];
const WINDOW_CAMERA = [7, 4, -5];
// A white strip lying on the glass's western face, facing west, as on a window's room side: its height over the pad,
// half length and reach, and how far west of it the pad is read, in blocks; a pane's face lies so far into its block.
// Each red wall is held to the clear one of its shape, which tints nothing, and that must light the pad by LIT.
const ON_GLASS_HIGH = 1.5;
const ON_GLASS_HALF = 2;
const ON_GLASS_REACH = 12;
const ON_GLASS_SPOTS = [0.4, 2.5];
const PANE_FACE = 7 / 16;
const ON_GLASS_WALLS = [[RED_GLASS, "glass", 0], [RED_PANE, "glass_pane", PANE_FACE]];
// A white light standing in for a light block in its block, west of red panes: the block's level, and the most the
// pad may read warmer (green over blue) past the pane or before it than under the same light with no block, 0-255.
const STAND_IN_GLASS_LEVEL = 12;
const WARM_LEFT = 8;
// A cool white light, blue its brightest channel, standing in for such a block west of a wall of red glass, with a
// doorway through the wall, a block wide and as high, in line with it, and the spots read past it along its
// line, from its centre and how far round, in blocks: each must keep the hue it has through the same doorway in clear
// glass, its redness and blueness within STILL, and its blue raised over the block's light alone by DOORWAY_BLUER,
// 0-255, as the light turns that light to its hue; with the doorway shut the red glass reddens those from
// DOORWAY_PAST_WALL on by GLASS_REDDER, where the camera sees the pad past the wall's top and not the glass.
const DOORWAY_COLOUR = "e8f0ff";
const DOORWAY_BLUER = 20;
const DOORWAY_SPOTS = [1.75, 2, 2.25, 2.5, 2.75, 3, 3.25, 3.5, 3.75, 4, 4.25];
const DOORWAY_SPOT = 0.06;
const DOORWAY_PAST_WALL = 2.25;
// The glass placed and broken by the lit light, and how long each stands, in ticks; the strip standing in lies a
// sixteenth of a block off the wall's face, over light blocks of this level in its cells.
const BLINK_BLOCKS = [RED_GLASS, "air", RED_PANE, "air"];
const BLINK_TICKS = 10;
const BLINK_STRIP_OFF = 1 / 16;
const BLINK_STRIP_LEVEL = 12;
// Partial blocks: a closed room of white concrete on the pad under an open room, the ceiling between them of bottom
// slabs, stairs, full blocks, or slabs round a closed trapdoor: the rooms' inner half width, the ceiling's layer over
// the pad, the red light under it and its reach; the spot on the upper room's west wall, how high over the pad, and
// those on the lower room's, so far under the ceiling, read from cameras so far east of the pad's centre and so high;
// a block against the lower room's west wall under its spots, so high, which keeps the light's clear box off that
// wall, and one a block east of the wall and north of them, so high, whose shadow beside them marks their blocks as
// shadowed, so they read the light's volume; a light lying on a slab, on a closed trapdoor, and on a full block, and
// one a 32nd under the trapdoor; in blocks.
const PART_HALF = 2;
const PART_CEILING = 3;
const PART_LIGHT_HIGH = 2;
const PART_REACH = 8;
const PART_ABOVE = 3.7;
const PART_UNDER_CEILING = [0.1, 0.3, 0.6];
const PART_BELOW = PART_CEILING - PART_UNDER_CEILING[0];
const PART_CAMERA_EAST = 2;
const PART_CAMERAS = { above: 5.5, below: 1.3 };
const PART_POST_HIGH = 1;
const PART_BEAM_HIGH = 2;
const PART_ON_SLAB = 3.55;
const PART_ON_TRAPDOOR = PART_CEILING + 3 / 16 + 0.05;
// The radius the wall is read over under the trapdoors, in blocks: short of the ceiling, so no spot takes in the room
// over it seen through the trapdoors' holes.
const PART_UNDER_HOLES = 0.08;
const PART_ON_FULL = 4.05;
const PART_UNDER_HATCH = PART_CEILING - 1 / 32;
const CEILINGS = { slabs: "smooth_quartz_slab[type=bottom]", stairs: "smooth_quartz_stairs[facing=east,half=bottom]",
  full: "white_concrete" };
const HATCH = "oak_trapdoor[facing=north,half=bottom,open=false]";
// A door in the wall east of the pad's centre, its plate along the wall's west face, the light so far west of that face
// and so high, the spot so far east of the wall's other face, one on the pad within the door's block so far east of
// the west face, past the plate, and the camera so far east of the east face and so high, as the wall hides the pad by
// it from over the pad's centre; the light block a light standing in there stands in for, and the least it must redden
// what the game's light leaves past the closed door over that light alone, 0-255; in blocks.
const DOOR_LIGHT_WEST = 0.5;
const DOOR_LIGHT_HIGH = 1.8;
const DOOR_SPOT_EAST = 0.75;
const DOOR_SPOT_WITHIN = 0.3;
const DOOR_CAMERA = [4, 3];
const DOOR_LEVEL = 12;
const DOOR_REDDER = 10;
// A strip lying a 32nd over a row of rails, facing up and standing in, so far west of the pad's centre, its half length
// and reach, and the spots beside it, so far east of it; and leaves, which stop a player but not light, so far west of
// it, a light hung so high over the strip's middle, and the spot past the leaves, so far west, in blocks.
const RAILS_WEST = 4;
const RAILS_HALF = 2.5;
const RAILS_REACH = 8;
const RAILS_SPOTS = [0.9, 1.4];
const LEAVES = "oak_leaves[persistent=true]";
const LEAVES_WEST = 1;
const OVER_LEAVES = 1.5;
const PAST_LEAVES = 2.4;
// Tops beside a light: a row of bottom slabs east from the pad's centre, and stairs climbing east, each block a block
// higher; how many blocks, the light's place north of the row's middle, east of the pad's centre and over the pad,
// and the spot's radius on a stair's half-block tread, in blocks.
const TREAD_SLABS = 5;
const TREAD_SLAB_LIGHT = [2, 2, -1.5];
const TREAD_STAIRS = 3;
const TREAD_STAIR_LIGHT = [1, 3.5, -1.5];
const TREAD_SPOT = 0.12;
// Floors beside a wall: snow one, four and seven layers deep, bottom slabs, dirt paths and closed bottom trapdoors on
// the pad west of the `walls` wall, so far west of it, each with how high its top lies; the red light so far west of
// the wall's face and so high, and the face read so far over each floor's top, each spot so wide, in blocks.
const FLOORS = [["snow[layers=1]", 2 / 16], ["snow[layers=4]", 8 / 16], ["snow[layers=7]", 14 / 16],
  ["smooth_quartz_slab[type=bottom]", 8 / 16], ["dirt_path", 15 / 16],
  ["oak_trapdoor[facing=north,half=bottom,open=false]", 3 / 16]];
const FLOOR_WEST = 3;
const FLOOR_LIGHT = [2, 1.5];
const OVER_FLOOR = [0.1, 0.25, 0.4];
const FLOOR_SPOT = 0.05;
// What each part leaves cleared as it ends: the blocks so far round the pad's centre, from the pad up so high.
const PAD_CLEAR = 6;
const PAD_CLEAR_HIGH = 7;

function checkRoom(node, start) {
  const centre = buildRoom(node, start);
  const spots = { red: onPad(centre, -ROOM_LIGHT_OFF), blue: onPad(centre, ROOM_LIGHT_OFF),
    control: onPad(centre, 0, ROOM_CONTROL_OFF) };
  must(node, `camera at ${pos(over(centre, ROOM_CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`);
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("red", over(spots.red, LIGHT_HEIGHT), "red")}; `
    + addLight("blue", over(spots.blue, LIGHT_HEIGHT), "blue"), spots);
  const [red, blue] = [change(before, lit, "red", "r"), change(before, lit, "blue", "b")];
  const control = [change(before, lit, "control", "r"), change(before, lit, "control", "b")];
  if (RUN.shots) {
    const corner = onPad(centre, -ROOM_HALF + 0.5, -ROOM_HALF + 0.5);
    must(node, `camera at ${pos(over(corner, ROOM_CAMERA_HEIGHT))} look ${pos(onPad(centre, ROOM_HALF, ROOM_HALF))}; `
      + `wait ${SETTLE}`);
    photograph(node, "room");
  }
  expect(red >= LIT && blue >= LIT && control.every((moved) => Math.abs(moved) < STILL),
    "a red and a blue light side by side in a closed room each tint the floor under them in their own colour",
    `red +${red} under the red, blue +${blue} under the blue; between them past both reaches ${control.join(", ")}`);
}

function checkWalls(node, start) {
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -WALL_SPOT_OFF), east: onPad(centre, WALL_SPOT_OFF) };
  const light = addLight("lamp", over(centre, LIGHT_HEIGHT), "red", WALL_REACH);
  try {
    const open = [read(node, "", spots), read(node, light, spots)];
    must(node, "luminel:light remove lamp");
    fillBlocks(node, wallBlocks(centre), "gray_concrete");
    const walled = [read(node, "", spots), read(node, light, spots)];
    photograph(node, "walls");
    const passed = read(node, "luminel:shadows off", spots);
    photograph(node, "walls-shadows-off");
    const [west, east] = [change(...open, "west", "r"), change(...open, "east", "r")];
    const [shadowedWest, shadowedEast] = [change(...walled, "west", "r"), change(...walled, "east", "r")];
    const through = change(walled[0], passed, "east", "r");
    expect(west >= LIT && east >= EAST_LIT && shadowedWest >= LIT && Math.abs(shadowedEast) < STILL
      && through >= EAST_LIT,
    "a wall keeps a light off the pad behind it, and passes it with shadows off",
    `without the wall west +${west}, east +${east}; with it west +${shadowedWest}, east ${shadowedEast}; `
      + `shadows off, east +${through}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

function checkMounted(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const lamp = `${x - LAMP_WEST} ${y} ${z} ${x - LAMP_WEST} ${y} ${z}`;
  const spots = { strip: centre, lamp: onPad(centre, -LAMP_WEST + LAMP_SPOT_EAST) };
  const face = x + WALL_EAST;
  const strip = `luminel:light add strip ${pos([face, y + STRIP_HEIGHT, z + 0.5 - STRIP_HALF])} `
    + `${pos([face, y + STRIP_HEIGHT, z + 0.5 + STRIP_HALF])} colour=red reach=${MOUNTED_REACH} facing=-1,0,0`;
  const inLamp = addLight("lamp", [x - LAMP_WEST + 0.5, y + 0.5, z + 0.5], "red", MOUNTED_REACH);
  try {
    fillBlocks(node, wallBlocks(centre), "gray_concrete");
    fillBlocks(node, lamp, "white_concrete");
    const before = read(node, "", spots);
    const lit = read(node, `${strip}; ${inLamp}`, spots);
    photograph(node, "mounted");
    const [onWall, inside] = [change(before, lit, "strip", "r"), change(before, lit, "lamp", "r")];
    expect(onWall >= LIT && inside >= LIT,
      "a strip on a wall's face and a light inside a lamp block light round them, their own blocks hiding nothing",
      `pad under the strip +${onWall}, beside the lamp +${inside}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

/** How much a spot reads warmer, green over blue, than another reading, 0-255. */
function warmer(before, after, name) {
  return Math.round(after[name].g - after[name].b - (before[name].g - before[name].b));
}

function checkGlassTint(node, start) {
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -WALL_SPOT_OFF), east: onPad(centre, WALL_SPOT_OFF) };
  const wall = wallBlocks(centre);
  try {
    const dark = read(node, "", spots);
    const open = read(node, addLight("lamp", over(centre, LIGHT_HEIGHT), "white", WALL_REACH), spots);
    const through = {};
    for (const block of [RED_GLASS, RED_PANE, "glass", "tinted_glass"]) {
      fillBlocks(node, wall, block);
      through[block] = read(node, "", spots);
    }
    fillBlocks(node, wall, RED_GLASS);
    const unshadowed = read(node, "luminel:shadows off", spots);
    must(node, "luminel:shadows on");
    photographWindows(node, centre);
    const rise = (after, channel) => after.east[channel] - dark.east[channel];
    const red = (block) => [change(open, through[block], "east", "r"), rise(through[block], "r") / rise(open, "r")];
    const [[glassRedder, glassKept], [paneRedder, paneKept]] = [red(RED_GLASS), red(RED_PANE)];
    const clearKept = Math.min(...["r", "g", "b"].map((channel) => rise(through.glass, channel) / rise(open, channel)));
    const clearRedder = change(open, through.glass, "east", "r");
    const tinted = rise(through.tinted_glass, "r");
    const westMoved = change(open, through[RED_GLASS], "west", "r");
    const offMoved = change(open, unshadowed, "east", "r");
    expect(glassRedder >= GLASS_REDDER && glassKept >= GLASS_KEEPS_RED && paneRedder >= GLASS_REDDER
      && paneKept >= GLASS_KEEPS_RED && Math.abs(westMoved) < STILL,
    "a white light behind red stained glass, or red panes, lights the pad beyond it red and the pad before it white",
    `past the glass +${glassRedder} redder than the open pad, ${glassKept.toFixed(2)} of its red kept; past the panes`
      + ` +${paneRedder}, ${paneKept.toFixed(2)}; before the glass ${westMoved}`);
    expect(Math.abs(clearRedder) < STILL && clearKept >= CLEAR_KEEPS && Math.abs(tinted) < STILL
      && Math.abs(offMoved) < STILL,
    "clear glass passes the light as it is, tinted glass stops it, and with shadows off red glass tints nothing",
    `clear glass ${clearRedder} redder, ${clearKept.toFixed(2)} of each channel kept; past tinted glass ${tinted}; `
      + `shadows off ${offMoved}`);
  } finally {
    send(node, `?server fill ${wall} minecraft:air`);
    send(node, "luminel:shadows on; luminel:light remove lamp");
  }
}

/** Keeps screenshots of the light behind a window of each colour, from above and from beyond it, if the run does. */
function photographWindows(node, centre) {
  if (!RUN.shots) {
    return;
  }
  const [east, up, south] = WINDOW_CAMERA;
  const above = `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`;
  for (const colour of WINDOWS) {
    fillBlocks(node, wallBlocks(centre), `${colour}_stained_glass`);
    must(node, above);
    photograph(node, `glass-${colour}`);
    must(node, `camera at ${pos(onPad(over(centre, up), east, south))} look ${pos(onPad(centre, WALL_SPOT_OFF))}; `
      + `wait ${SETTLE}`);
    photograph(node, `glass-${colour}-beyond`);
  }
  must(node, above);
}

function checkGlassStrip(node, start) {
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const lit = {};
  const dark = {};
  try {
    for (const [red, clear, into] of ON_GLASS_WALLS) {
      const lies = face + into;
      const ends = [-ON_GLASS_HALF, ON_GLASS_HALF].map((off) => [lies, centre[1] + ON_GLASS_HIGH, centre[2] + off]);
      const spots = Object.fromEntries(ON_GLASS_SPOTS.map((off, at) => [`w${at}`, [lies - off, centre[1], centre[2]]]));
      const strip = `luminel:light add strip ${ends.map(pos).join(" ")} colour=white reach=${ON_GLASS_REACH} `
        + "facing=-1,0,0";
      fillBlocks(node, wallBlocks(centre), clear);
      send(node, "?luminel:light remove strip");
      dark[clear] = read(node, "", spots);
      for (const block of [clear, red]) {
        fillBlocks(node, wallBlocks(centre), block);
        lit[block] = read(node, strip, spots);
      }
      photograph(node, `glass-strip-${red}`);
    }
    const spotNames = ON_GLASS_SPOTS.map((off, at) => `w${at}`);
    const channels = (red, clear, spot) => ["r", "g", "b"].map((ch) => Math.abs(lit[red][spot][ch]
      - lit[clear][spot][ch]));
    const moved = ON_GLASS_WALLS.map(([red, clear]) => Math.round(Math.max(...spotNames
      .flatMap((spot) => channels(red, clear, spot)))));
    const lights = ON_GLASS_WALLS.map(([, clear]) => Math.round(Math.min(...spotNames
      .map((spot) => lit[clear][spot].r - dark[clear][spot].r))));
    expect(moved.every((most) => most < STILL) && lights.every((least) => least >= LIT),
      "a white strip lying on red glass or a red pane, facing away, lights the room before it as on clear glass",
      `the most a channel moves from clear glass: on the red glass ${moved[0]}, on the red pane ${moved[1]}; `
        + `on clear glass the strip raises red by at least ${lights[0]}, on clear panes ${lights[1]}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, "luminel:light remove strip");
  }
}

function checkGlassStandIn(node, start) {
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -WALL_SPOT_OFF), east: onPad(centre, WALL_SPOT_OFF) };
  const [x, y, z] = over(centre, LIGHT_HEIGHT).map(Math.floor);
  const cell = `${x} ${y} ${z} ${x} ${y} ${z}`;
  try {
    fillBlocks(node, wallBlocks(centre), RED_PANE);
    const light = addLight("lamp", over(centre, LIGHT_HEIGHT), "white", WALL_REACH);
    const dark = read(node, "", spots);
    const white = read(node, light, spots);
    must(node, "luminel:light remove lamp");
    fillBlocks(node, cell, `light[level=${STAND_IN_GLASS_LEVEL}]`);
    const game = read(node, "", spots);
    const stood = read(node, `${light} standin=on`, spots);
    photograph(node, "glass-stand-in");
    const gameWarm = warmer(dark, game, "east");
    const [eastWarm, westWarm] = [warmer(white, stood, "east"), warmer(white, stood, "west")];
    const [eastRed, westRed] = [change(dark, stood, "east", "r"), change(white, stood, "west", "r")];
    expect(gameWarm >= WARM_LEFT && eastRed >= GLASS_REDDER && eastWarm < WARM_LEFT && westWarm < WARM_LEFT
      && Math.abs(westRed) < WARM_LEFT,
    "a white light standing in behind a red pane takes its block's warm light out past the pane, leaving red",
    `the game's light alone ${gameWarm} warmer past the pane; standing in, past it ${eastRed} redder than dark and `
      + `${eastWarm} warmer than the light alone, before it ${westWarm} warmer and ${westRed} redder`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, `?server fill ${cell} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

/** The corners of a box round the pad's centre block, x y z x y z: so far either way, from one height to another. */
function aroundCentre(centre, half, low, high) {
  const [x, y, z] = centre.map(Math.floor);
  return `${x - half} ${y + low} ${z - half} ${x + half} ${y + high} ${z + half}`;
}

/** Builds the two rooms over the pad's centre, the ceiling between them of a block; the walls' spots and cameras. */
function buildPartRooms(node, centre) {
  const wall = PART_HALF + 1;
  send(node, `?server fill ${aroundCentre(centre, wall, -1, PART_CEILING)} minecraft:white_concrete hollow`);
  fillBlocks(node, aroundCentre(centre, wall, PART_CEILING + 1, PART_CEILING + 2), "white_concrete");
  fillBlocks(node, aroundCentre(centre, PART_HALF, PART_CEILING + 1, PART_CEILING + 2), "air");
  const [x, y, z] = centre.map(Math.floor);
  fillBlocks(node, `${x - PART_HALF} ${y + PART_POST_HIGH} ${z} ${x - PART_HALF} ${y + PART_POST_HIGH} ${z}`,
    "white_concrete");
  fillBlocks(node, `${x - PART_HALF + 1} ${y + PART_BEAM_HIGH} ${z - 1} ${x - PART_HALF + 1} ${y + PART_BEAM_HIGH} `
    + `${z - 1}`, "white_concrete");
  const face = Math.floor(centre[0]) - PART_HALF + SURFACE;
  const spot = (high) => [face, centre[1] + high, centre[2]];
  const camera = (high) => `camera at ${pos([centre[0] + PART_CAMERA_EAST, centre[1] + high, centre[2]])} `
    + `look ${pos(spot(high))}`;
  const lower = Object.fromEntries(PART_UNDER_CEILING.map((under, at) => [`u${at}`, spot(PART_CEILING - under)]));
  return { above: { at: spot(PART_ABOVE), camera: camera(PART_CAMERAS.above) },
    below: { at: spot(PART_BELOW), camera: camera(PART_CAMERAS.below) },
    lower: { spots: lower, camera: camera(PART_CAMERAS.below) } };
}

/**
 * Reads the lower room's west wall under its ceiling, after the steps given, over spots of that radius: its spots'
 * redness over another's.
 */
function readLower(node, rooms, steps, before, radius = SPOT) {
  const seen = readPoints(node, `${steps ? `${steps}; ` : ""}${rooms.lower.camera}`, rooms.lower.spots, radius);
  return before ? Object.keys(rooms.lower.spots).map((name) => change(before, seen, name, "r")) : seen;
}

/** Sets the ceiling's inner blocks to a block, and its centre to another if given. */
function setCeiling(node, centre, block, middle) {
  fillBlocks(node, aroundCentre(centre, PART_HALF, PART_CEILING, PART_CEILING), block);
  if (middle) {
    fillBlocks(node, aroundCentre(centre, 0, PART_CEILING, PART_CEILING), middle);
  }
}

/** Reads one room's west wall, after the steps given, from that room's camera. */
function readWall(node, room, steps = "") {
  return readPoints(node, `${steps ? `${steps}; ` : ""}${room.camera}`, { wall: room.at }, SPOT);
}

/** How much redder a wall reading is than another, 0-255. */
function redder(before, after) {
  return change(before, after, "wall", "r");
}

function checkPartialRooms(node, centre) {
  const rooms = buildPartRooms(node, centre);
  const under = addLight("lamp", over(centre, PART_LIGHT_HIGH), "red", PART_REACH);
  setCeiling(node, centre, CEILINGS.slabs);
  const unlit = { above: readWall(node, rooms.above), below: readWall(node, rooms.below),
    lower: readLower(node, rooms, "") };
  const slabs = readWall(node, rooms.above, under);
  photograph(node, "partial-slab-floor");
  const leaking = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  setCeiling(node, centre, CEILINGS.stairs);
  const stairs = readWall(node, rooms.above);
  const stairsLeaking = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  setCeiling(node, centre, CEILINGS.full);
  const underFull = readLower(node, rooms, `luminel:light move lamp ${pos(over(centre, PART_LIGHT_HIGH))}`,
    unlit.lower);
  const onFull = readLower(node, rooms, `luminel:light move lamp ${pos(over(centre, PART_ON_FULL))}`, unlit.lower);
  setCeiling(node, centre, CEILINGS.slabs);
  const underSlabs = readLower(node, rooms, `luminel:light move lamp ${pos(over(centre, PART_LIGHT_HIGH))}`,
    unlit.lower);
  const onSlab = { above: readWall(node, rooms.above, `luminel:light move lamp ${pos(over(centre, PART_ON_SLAB))}`),
    lower: readLower(node, rooms, "", unlit.lower) };
  setCeiling(node, centre, HATCH);
  const unlitTrapdoors = readLower(node, rooms, "luminel:light remove lamp", null, PART_UNDER_HOLES);
  const onTrapdoor = readLower(node, rooms, `${under}; luminel:light move lamp ${pos(over(centre, PART_ON_TRAPDOOR))}`,
    unlitTrapdoors, PART_UNDER_HOLES);
  photograph(node, "partial-trapdoor-ceiling");
  setCeiling(node, centre, CEILINGS.slabs, HATCH);
  must(node, `luminel:light move lamp ${pos(over(centre, PART_UNDER_HATCH))}`);
  const hatch = { above: readWall(node, rooms.above), below: readWall(node, rooms.below) };
  const hatchLeak = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  const [overSlabs, overStairs, open, stairsOpen] = [slabs, stairs, leaking, stairsLeaking]
    .map((seen) => redder(unlit.above, seen));
  expect(Math.abs(overSlabs) < STILL && Math.abs(overStairs) < STILL && open >= LIT && stairsOpen >= LIT,
    "a floor of bottom slabs or stairs keeps a light under it from the room over it, unless shadows are off",
    `the wall over the floor: slabs ${overSlabs}, stairs ${overStairs}; with shadows off +${open}, +${stairsOpen}`);
  const lying = redder(unlit.above, onSlab.above);
  const leaks = onSlab.lower.map((rise, at) => rise - onFull[at]);
  expect(lying >= LIT && leaks.every((leak) => Math.abs(leak) < STILL),
    "a light lying on a slab lights the room it lies in, and the room under it as little as on a full block",
    `the wall over the floor +${lying}; the wall under it ${PART_UNDER_CEILING.join(", ")} under the ceiling, `
      + `on the slab ${onSlab.lower.join(", ")}, on a full block ${onFull.join(", ")}`);
  const plates = onTrapdoor.map((rise, at) => rise - onFull[at]);
  expect(plates.every((leak) => Math.abs(leak) < STILL),
    "a light lying on a ceiling of closed trapdoors lights the room under it as little as on a full block",
    `the wall under it ${PART_UNDER_CEILING.join(", ")} under the ceiling, on the trapdoors ${onTrapdoor.join(", ")}, `
      + `on a full block ${onFull.join(", ")}`);
  const bands = underSlabs.map((rise, at) => rise - underFull[at]);
  expect(underFull.every((rise) => rise >= LIT) && bands.every((band) => Math.abs(band) < STILL),
    "the wall's top under a ceiling of slabs, lit from under it, reads as under a full one: no dark band",
    `${PART_UNDER_CEILING.join(", ")} under the ceiling, under slabs +${underSlabs.join(", +")}, under full blocks `
      + `+${underFull.join(", +")}`);
  const [hatchAbove, hatchBelow, hatchOpen] = [[unlit.above, hatch.above], [unlit.below, hatch.below],
    [unlit.above, hatchLeak]].map(([before, after]) => redder(before, after));
  expect(Math.abs(hatchAbove) < STILL && hatchBelow >= LIT && hatchOpen >= LIT,
    "a light a 32nd under a closed trapdoor lights the room under it and nothing over it, unless shadows are off",
    `over the floor ${hatchAbove}, under it +${hatchBelow}; over it with shadows off +${hatchOpen}`);
}

/**
 * Sets the door in the wall east of the pad's centre, open or closed: cleared first, as 1.21.1 places a half as its
 * other half has it.
 */
function setDoor(node, centre, open) {
  const [x, y, z] = centre.map(Math.floor);
  const door = (half) => `minecraft:oak_door[facing=east,hinge=left,open=${open},half=${half}]`;
  send(node, `?server fill ${x + WALL_EAST} ${y} ${z} ${x + WALL_EAST} ${y + 1} ${z} minecraft:air; `
    + `?server setblock ${x + WALL_EAST} ${y} ${z} ${door("lower")}; `
    + `?server setblock ${x + WALL_EAST} ${y + 1} ${z} ${door("upper")}`);
  const set = must(node, `block ${x + WALL_EAST},${y + 1},${z}`);
  if (set.id !== "oak_door" || set.props.open !== String(open)) {
    throw new Error(`the door is ${set.id} ${JSON.stringify(set.props)}, not ${open ? "open" : "closed"}`);
  }
}

function checkPartialDoor(node, centre) {
  const face = Math.floor(centre[0]) + WALL_EAST;
  const at = [face - DOOR_LIGHT_WEST, centre[1] + DOOR_LIGHT_HIGH, centre[2]];
  const cell = at.map(Math.floor).join(" ");
  const spots = { past: [face + 1 + DOOR_SPOT_EAST, centre[1], centre[2]],
    within: [face + DOOR_SPOT_WITHIN, centre[1], centre[2]] };
  const light = addLight("lamp", at, "red", PART_REACH);
  fillBlocks(node, wallBlocks(centre), "gray_concrete");
  setDoor(node, centre, false);
  must(node, `camera at ${pos([face + 1 + DOOR_CAMERA[0], centre[1] + DOOR_CAMERA[1], centre[2]])} `
    + `look ${pos(spots.past)}`);
  const dark = read(node, "", spots);
  const closed = read(node, light, spots);
  photograph(node, "partial-door");
  const leaking = read(node, "luminel:shadows off", spots);
  must(node, "luminel:shadows on");
  setDoor(node, centre, true);
  const open = read(node, "", spots);
  setDoor(node, centre, false);
  must(node, "luminel:light remove lamp");
  fillBlocks(node, `${cell} ${cell}`, `light[level=${DOOR_LEVEL}]`);
  const game = read(node, "", spots);
  const standing = read(node, `${light} standin=on`, spots);
  const [shut, through, passed] = [closed, leaking, open].map((seen) => change(dark, seen, "past", "r"));
  expect(Math.abs(shut) < STILL && through >= LIT && passed >= LIT,
    "a closed door keeps a light off the pad past it, an open one lets it by, as shadows off does the closed one",
    `past the closed door ${shut}, the open one +${passed}; closed with shadows off +${through}`);
  const [within, withinOpen] = [closed, leaking].map((seen) => change(dark, seen, "within", "r"));
  expect(Math.abs(within) < STILL && withinOpen >= LIT,
    "the pad within a closed door's block, past its plate, takes nothing of a light before the plate",
    `${DOOR_SPOT_WITHIN} past the wall's face ${within}; with shadows off +${withinOpen}`);
  const hue = change(game, standing, "past", "r");
  const [gameWarm, standingWarm] = [warmer(dark, game, "past"), warmer(dark, standing, "past")];
  expect(hue >= DOOR_REDDER && gameWarm >= WARM_LEFT && standingWarm < WARM_LEFT,
    "standing in, the game's light past a closed door takes the light's hue, none of it left warm",
    `the light block's light alone ${gameWarm} warmer than dark; standing in ${hue} redder than it, `
      + `${standingWarm} warmer than dark`);
}

function checkPartialRails(node, centre) {
  const [x, y, z] = centre.map(Math.floor);
  const [north, south] = [z - Math.floor(RAILS_HALF), z + Math.floor(RAILS_HALF)];
  const rails = `${x - RAILS_WEST} ${y} ${north} ${x - RAILS_WEST} ${y} ${south}`;
  const line = centre[0] - RAILS_WEST;
  const ends = [-RAILS_HALF, RAILS_HALF].map((off) => [line, centre[1] + 1 / 32, centre[2] + off]);
  const strip = `luminel:light add strip ${ends.map(pos).join(" ")} colour=red reach=${RAILS_REACH} facing=0,1,0 `
    + "standin=on";
  const spots = Object.fromEntries(RAILS_SPOTS.map((off, at) => [`s${at}`, onPad(centre, off - RAILS_WEST)]));
  const dark = read(node, "", { ...spots, past: onPad(centre, -RAILS_WEST - PAST_LEAVES) });
  const overAir = read(node, strip, spots);
  const leaves = `${x - RAILS_WEST - LEAVES_WEST} ${y} ${north} ${x - RAILS_WEST - LEAVES_WEST} ${y} ${south}`;
  const pastLeaves = { past: onPad(centre, -RAILS_WEST - PAST_LEAVES) };
  fillBlocks(node, rails, "rail");
  const overRails = read(node, "", spots);
  photograph(node, "partial-rails");
  const lamp = addLight("lamp", [line, centre[1] + OVER_LEAVES, centre[2]], "red", RAILS_REACH);
  const beforeLeaves = read(node, `luminel:light remove strip; ${lamp}`, pastLeaves);
  fillBlocks(node, leaves, LEAVES);
  const throughLeaves = read(node, "", pastLeaves);
  const names = Object.keys(spots);
  const lit = names.map((name) => change(dark, overAir, name, "r"));
  const moved = names.map((name) => change(overAir, overRails, name, "r"));
  const past = [change(dark, beforeLeaves, "past", "r"), change(beforeLeaves, throughLeaves, "past", "r")];
  expect(lit.every((rise) => rise >= LIT) && moved.every((most) => Math.abs(most) < STILL) && past[0] >= LIT
    && Math.abs(past[1]) < STILL,
  "a strip standing in a 32nd over rails lights the pad beside them as over air, and a light past leaves as past none",
  `over air +${lit.join(", +")}; over rails moved ${moved.join(", ")}; past where the leaves stand +${past[0]}, `
    + `with them moved ${past[1]}`);
}

/**
 * Reads tops lit by a light from the camera over the pad, with shadows on, photographed as the scene named, and off:
 * their rises and their gaps.
 */
function readTops(node, light, spots, scene) {
  const names = Object.keys(spots);
  const dark = readPoints(node, "", spots, TREAD_SPOT);
  const shadowed = readPoints(node, light, spots, TREAD_SPOT);
  photograph(node, scene);
  const unshadowed = readPoints(node, "luminel:shadows off", spots, TREAD_SPOT);
  must(node, "luminel:shadows on; luminel:light remove lamp");
  return { lit: names.map((name) => change(dark, unshadowed, name, "r")),
    gaps: names.map((name) => change(unshadowed, shadowed, name, "r")) };
}

function checkPartialTreads(node, centre) {
  const [x, y, z] = centre.map(Math.floor);
  fillBlocks(node, `${x} ${y} ${z} ${x + TREAD_SLABS - 1} ${y} ${z}`, CEILINGS.slabs);
  const slabSpots = Object.fromEntries([...Array(TREAD_SLABS).keys()].map((k) => [`slab${k}`,
    [centre[0] + k, centre[1] + 0.5 + SURFACE, centre[2]]]));
  const lamp = ([east, high, south]) => addLight("lamp", onPad(over(centre, high), east, south), "red", PART_REACH);
  const slabs = readTops(node, lamp(TREAD_SLAB_LIGHT), slabSpots, "partial-slab-tops");
  send(node, `?server fill ${x} ${y} ${z} ${x + TREAD_SLABS - 1} ${y} ${z} minecraft:air`);
  const stairSpots = {};
  for (let k = 0; k < TREAD_STAIRS; k++) {
    fillBlocks(node, `${x + k} ${y + k} ${z} ${x + k} ${y + k} ${z}`, CEILINGS.stairs);
    stairSpots[`low${k}`] = [x + k + 0.25, y + k + 0.5 + SURFACE, centre[2]];
    stairSpots[`high${k}`] = [x + k + 0.75, y + k + 1 + SURFACE, centre[2]];
  }
  const stairs = readTops(node, lamp(TREAD_STAIR_LIGHT), stairSpots, "partial-stair-treads");
  const lit = [...slabs.lit, ...stairs.lit];
  const gaps = [...slabs.gaps, ...stairs.gaps];
  expect(lit.every((rise) => rise >= LIT) && gaps.every((gap) => Math.abs(gap) < STILL),
    "the tops of slabs and the treads of stairs beside a light read as lit as with shadows off: no dark tread",
    `slabs lit +${slabs.lit.join(", +")}, with shadows ${slabs.gaps.join(", ")}; stair treads lit `
      + `+${stairs.lit.join(", +")}, with shadows ${stairs.gaps.join(", ")}`);
}

function checkPartialFloors(node, centre) {
  faceTheWall(node, centre, "white_concrete");
  const face = Math.floor(centre[0]) + WALL_EAST;
  const [x, y, z] = centre.map(Math.floor);
  const floor = `${x - FLOOR_WEST} ${y} ${z - WALL_HALF} ${x} ${y} ${z + WALL_HALF}`;
  const spotsOver = (top) => Object.fromEntries(OVER_FLOOR.map((over, at) => [`t${Math.round(top * 16)}o${at}`,
    [face - SURFACE, centre[1] + top + over, centre[2]]]));
  const everySpot = Object.assign({}, ...FLOORS.map(([, top]) => spotsOver(top)));
  const dark = readPoints(node, "", everySpot, FLOOR_SPOT);
  const [west, high] = FLOOR_LIGHT;
  const bare = readPoints(node, addLight("lamp", [face - west, centre[1] + high, centre[2]], "red", PART_REACH),
    everySpot, FLOOR_SPOT);
  const lit = Object.keys(everySpot).map((name) => change(dark, bare, name, "r"));
  const gaps = [];
  for (const [block, top] of FLOORS) {
    fillBlocks(node, floor, block);
    const seen = readPoints(node, "", spotsOver(top), FLOOR_SPOT);
    gaps.push(Object.keys(spotsOver(top)).map((name) => change(bare, seen, name, "r")));
    photograph(node, `partial-floor-${block.split("[")[0]}-${Math.round(top * 16)}`);
  }
  expect(lit.every((rise) => rise >= LIT) && gaps.flat().every((gap) => Math.abs(gap) < STILL),
    "a wall over snow, slabs, paths or closed trapdoors reads as over the bare pad, no dark band over the floor",
    `the wall ${OVER_FLOOR.join(", ")} over each floor's top, lit over the bare pad +${Math.min(...lit)} at least; `
      + FLOORS.map(([block], at) => `over ${block} ${gaps[at].join(", ")}`).join("; "));
}

function checkPartialBlocks(node, start) {
  const centre = layPad(node, start);
  const parts = [checkPartialRooms, checkPartialDoor, checkPartialRails, checkPartialTreads, checkPartialFloors];
  for (const part of parts) {
    try {
      part(node, centre);
    } finally {
      send(node, `?server fill ${aroundCentre(centre, PAD_CLEAR, 0, PAD_CLEAR_HIGH)} minecraft:air; `
        + "luminel:shadows on; ?luminel:light clear");
      must(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`);
    }
  }
}

/** The volumes worked out so far and those shown coloured, as the status reports them. */
function volumesOf(status) {
  const [, made, coloured] = /(\d+) made, \d+ held, (\d+) coloured/.exec(status.pass);
  return { made: Number(made), coloured: Number(coloured) };
}

/**
 * Places and breaks glass by a lit light, watched from its first end, `at`: every frame must show it whole, standing
 * in for its blocks if it `standsIn`, and each change must work its volume out again, coloured while glass stands.
 */
function blink(node, centre, at, what, standsIn = false) {
  const steps = BLINK_BLOCKS.map((block) => `server fill ${wallBlocks(centre)} minecraft:${block}; `
    + `wait ${BLINK_TICKS}t; luminel:status`);
  const replies = mustAll(node, `luminel:status; luminel:watch start ${pos(at)}; ${steps.join("; ")}`);
  const { rows } = must(node, "luminel:watch stop");
  const volumes = replies.filter((reply) => reply.pass !== undefined).map(volumesOf);
  const held = rows.filter((row) => !row.showed || row.fade < 1);
  const plain = standsIn ? rows.filter((row) => row.stands_in === 0).length : 0;
  const remade = volumes.slice(1).every((now, step) => now.made > volumes[step].made);
  const coloured = volumes.slice(1).map((now) => now.coloured);
  const glassAt = BLINK_BLOCKS.map((block) => block !== "air");
  expect(rows.length >= BLINK_TICKS && held.length === 0 && plain === 0 && remade
    && coloured.every((count, step) => (count > 0) === glassAt[step]),
  `glass placed and broken by ${what} leaves it shown throughout, its volume worked out again, coloured by glass`,
  `${rows.length} frames, ${held.length} held back or faded${standsIn ? `, ${plain} standing in for none` : ""}; `
    + `volumes made ${volumes.map((v) => v.made).join(", ")}, coloured after each change ${coloured.join(", ")}`);
}

function checkGlassDoorway(node, start) {
  const centre = layPad(node, start);
  const spots = Object.fromEntries(DOORWAY_SPOTS.map((off, at) => [`p${at}`, over(onPad(centre, off), SURFACE)]));
  const [x, y, z] = over(centre, LIGHT_HEIGHT).map(Math.floor);
  const cell = `${x} ${y} ${z} ${x} ${y} ${z}`;
  const floor = Math.floor(centre[1]);
  const doorway = `${x + WALL_EAST} ${floor} ${z} ${x + WALL_EAST} ${floor + WALL_HIGH - 1} ${z}`;
  try {
    fillBlocks(node, cell, `light[level=${STAND_IN_GLASS_LEVEL}]`);
    fillBlocks(node, wallBlocks(centre), "glass");
    fillBlocks(node, doorway, "air");
    const dark = readPoints(node, "", spots, DOORWAY_SPOT);
    must(node, `${addLight("lamp", over(centre, LIGHT_HEIGHT), DOORWAY_COLOUR, WALL_REACH)} standin=on; `
      + `wait ${SETTLE}`);
    const through = {};
    const walls = [["clear", "glass", true], ["red", RED_GLASS, true], ["shut", RED_GLASS, false]];
    for (const [name, block, door] of walls) {
      fillBlocks(node, wallBlocks(centre), block);
      if (door) {
        fillBlocks(node, doorway, "air");
      }
      through[name] = readPoints(node, "", spots, DOORWAY_SPOT);
      photograph(node, `glass-doorway-${name}`);
    }
    const names = Object.keys(spots);
    const apart = (name) => Math.max(...["r", "b"].map((ch) => Math.abs(tint(through.red[name], ch)
      - tint(through.clear[name], ch))));
    const moved = names.map((name) => Math.round(apart(name)));
    const bluer = names.map((name) => Math.round(through.clear[name].b - dark[name].b));
    const pastWall = names.filter((name, at) => DOORWAY_SPOTS[at] >= DOORWAY_PAST_WALL);
    const reddened = Math.round(Math.max(...pastWall.map((name) => tint(through.shut[name], "r")
      - tint(through.clear[name], "r"))));
    const lit = bluer.every((rise) => rise >= DOORWAY_BLUER);
    expect(moved.every((most) => most < STILL) && lit && reddened >= GLASS_REDDER,
      "a cool white light standing in lights the pad past a doorway in red glass in the hue it has past clear glass",
      `along the doorway's line, the most its redness or blueness moves from clear glass ${moved.join(", ")}; `
        + `past clear glass the light raises blue by ${bluer.join(", ")}; with the doorway shut, red glass reddens it `
        + `past the wall's top by ${reddened}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, `?server fill ${cell} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

function checkGlassBlink(node, start) {
  const centre = layPad(node, start);
  const at = over(centre, LIGHT_HEIGHT);
  try {
    must(node, `${addLight("lamp", at, "white", WALL_REACH)}; wait ${SETTLE}`);
    blink(node, centre, at, "a lit light");
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

function checkGlassBlinkStrip(node, start) {
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const lies = x + WALL_EAST - BLINK_STRIP_OFF;
  const ends = [-ON_GLASS_HALF, ON_GLASS_HALF].map((off) => [lies, centre[1] + ON_GLASS_HIGH, centre[2] + off]);
  const high = Math.floor(centre[1] + ON_GLASS_HIGH);
  const cells = `${x} ${high} ${z - ON_GLASS_HALF} ${x} ${high} ${z + ON_GLASS_HALF}`;
  try {
    fillBlocks(node, cells, `light[level=${BLINK_STRIP_LEVEL}]`);
    must(node, `luminel:light add strip ${ends.map(pos).join(" ")} colour=white reach=${ON_GLASS_REACH} `
      + `facing=-1,0,0 standin=on; wait ${SETTLE}`);
    blink(node, centre, ends[0], "a strip standing in on its face", true);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, "luminel:light remove strip");
  }
}

export const CHECKS = [
  { name: "room", needs: ["drawing"], run: checkRoom,
    about: "a red and a blue light in a closed room tint the floor, each its own" },
  { name: "walls", needs: ["drawing", "shadows"], run: checkWalls,
    about: "a wall keeps a light off the pad behind it, unless shadows are off" },
  { name: "mounted", needs: ["drawing", "shadows"], run: checkMounted,
    about: "a strip on a wall's face and a light inside a lamp block light round them" },
  { name: "glass-tint", needs: ["drawing", "glass-tint"], run: checkGlassTint,
    about: "a white light behind red glass or panes lights the pad beyond red; clear glass passes, tinted stops it" },
  { name: "glass-strip", needs: ["drawing", "glass-tint"], run: checkGlassStrip,
    about: "a white strip lying on red glass or a pane, facing away, lights the room before it white" },
  { name: "glass-stand-in", needs: ["drawing", "glass-tint", "stand-ins"], run: checkGlassStandIn,
    about: "a white light standing in behind a red pane leaves red past it, none of its block's warm light" },
  { name: "glass-doorway", needs: ["drawing", "glass-tint", "stand-ins"], run: checkGlassDoorway,
    about: "a cool white light standing in keeps its hue past a doorway in red glass, as past one in clear glass" },
  { name: "glass-blink", needs: ["drawing", "glass-tint"], run: checkGlassBlink,
    about: "glass placed and broken by a lit light leaves it shown every frame, its volume worked out again" },
  { name: "glass-blink-strip", needs: ["drawing", "glass-tint", "stand-ins"], run: checkGlassBlinkStrip,
    about: "glass placed and broken by a strip standing in on its face leaves it shown every frame, likewise" },
  { name: "partial-blocks", needs: ["drawing", "shadows", "stand-ins"], run: checkPartialBlocks,
    about: "slabs, stairs, closed doors and trapdoors keep a light from the room past them, the open side lit" },
];
