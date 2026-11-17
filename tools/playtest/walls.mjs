// The checks of lights among walls: two lights in a closed room, a wall's shadow, lights on a wall or in a block, and
// light through stained glass, beside it and standing in behind it.
import { must, mustAll, send } from "../blockpilot.mjs";
import {
  addLight, buildRoom, CAMERA_HEIGHT, change, fillBlocks, layPad, LIGHT_HEIGHT, LIT, onPad, over, photograph, pos,
  read, readPoints, ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, STILL, SURFACE, tint, wallBlocks, WALL_EAST, WALL_HIGH,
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
];
