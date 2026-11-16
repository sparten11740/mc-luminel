// The checks of lights among walls: two lights in a closed room, a wall's shadow, and lights on a wall or in a block.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, buildRoom, change, fillBlocks, layPad, LIGHT_HEIGHT, LIT, onPad, over, photograph, pos, read,
  ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, STILL, wallBlocks, WALL_EAST,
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

export const CHECKS = [
  { name: "room", needs: ["drawing"], run: checkRoom,
    about: "a red and a blue light in a closed room tint the floor, each its own" },
  { name: "walls", needs: ["drawing", "shadows"], run: checkWalls,
    about: "a wall keeps a light off the pad behind it, unless shadows are off" },
  { name: "mounted", needs: ["drawing", "shadows"], run: checkMounted,
    about: "a strip on a wall's face and a light inside a lamp block light round them" },
];
