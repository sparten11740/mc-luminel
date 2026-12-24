// The check of a light a player bears, moved each frame by a pose, as a mod's headlamp or held light is: its shadows go
// along with it, however few the frames, rather than stand still until its bearer does.
import { must, mustAll, send } from "../blockpilot.mjs";
import { fillBlocks, photograph, pos, readPicture, SETTLE, sizeWindow } from "./pad.mjs";
import { expect } from "./run.mjs";

// The way: east past a row of pillars and a white wall north of it, whose start lies so far west and north of the
// player's; how long and high the wall is, and how far the pillars stand apart, in blocks.
const WAY_WEST = 12;
const WAY_NORTH = 48;
const PILLARS_NORTH = 3;
const WALL_NORTH = 6;
const LONG = 24;
const HIGH = 6;
const APART = 3;
// The camera: so far along the way, where the bearer is as the picture is taken, south of it and up, clear of their
// head; and the band of the picture read, where the wall is in sight over it.
const CAMERA = [9, 3.5, 9];
const WINDOW = [1920, 1080];
const BAND = "0,0.4,1,0.5";
// The light over the bearer's feet: as many as light the wall, or a spot, which turns so many degrees a second.
const LAMP = "luminel:light add lamp 0,2.5,0 color=ffffff";
const WALL_LIGHT = `${LAMP} reach=8 count=60`;
const SPOT_LIGHT = `${LAMP} reach=16 aim=0,0,1 cone=20,30`;
const TURNING = 2400;
// The frames a second, the ticks walked before the picture, and those the volumes are counted over, with the least
// made in them, half the frames.
const FRAMES = 30;
const WALKED = 40;
const COUNTED = 60;
const LEAST_VOLUMES = 45;
// The most the wall may differ between the way and a second after, as a share of the light on it.
const MOST_APART = 0.1;

/** The volumes made in the ticks counted, those steps having set the bearer going, and the frames drawn. */
function countVolumes(node, going) {
  const { rows } = mustAll(node, `${going}; luminel:work start; wait ${COUNTED}t; luminel:work stop; release`).at(-2);
  return { made: rows.at(-1).made - rows[0].made, frames: rows.length };
}

/** How far two pictures lie apart, all channels' steps added up. */
function stepsApart(first, second) {
  return first.bytes.reduce((sum, value, at) => sum + Math.abs(value - second.bytes[at]), 0);
}

function checkBorne(node, start) {
  const [x, y, z] = [start[0] - WAY_WEST, start[1], start[2] - WAY_NORTH].map(Math.floor);
  const row = (north, from, to) => `${x + from} ${y} ${z - north} ${x + to} ${y + HIGH - 1} ${z - north}`;
  const atStart = `server tp @p ${x} ${y} ${z} -90 0; wait ${SETTLE}`;
  const had = ["maxFps", "bobView"].map((name) => [name, must(node, `option ${name}`).value]);
  const { back } = sizeWindow(node, WINDOW);
  try {
    must(node, `option maxFps ${FRAMES}; option bobView off; luminel:pose bearer; ${atStart}; wait ${SETTLE}`);
    fillBlocks(node, row(WALL_NORTH, -LONG, LONG), "white_concrete");
    for (let at = 0; at <= LONG; at += APART) {
      fillBlocks(node, row(PILLARS_NORTH, at, at), "black_concrete");
    }
    must(node, `${WALL_LIGHT}; wait ${SETTLE}`);
    const walk = countVolumes(node, "key down key.forward");
    const camera = [x + CAMERA[0], y + CAMERA[1], z + CAMERA[2]];
    const shot = `screenshot 1280 hud=clean crop=${BAND}`;
    must(node, `camera at ${pos(camera)} look ${pos([camera[0], camera[1], z - WALL_NORTH])}; ${atStart}`);
    const seen = mustAll(node, `key down key.forward; wait ${WALKED}t; ${shot}; luminel:pose held; release; `
      + `wait ${SETTLE}; ${shot}`);
    photograph(node, "borne-light");
    const dark = must(node, `luminel:light clear; wait ${SETTLE}; ${shot}`);
    const [onWay, settled, unlit] = [...seen, dark].filter((step) => step.file).map((step) => readPicture(step.file));
    const apart = stepsApart(onWay, settled) / stepsApart(settled, unlit);
    expect(walk.made >= LEAST_VOLUMES && apart <= MOST_APART, `a light borne walking at ${FRAMES} frames a second has`
      + " its volumes made on the way, its shadows there as a second after it is left there",
    `${walk.made} volumes in ${walk.frames} frames, ${apart.toFixed(3)} of the light apart`);
    must(node, `luminel:pose bearer; ${SPOT_LIGHT}; wait ${SETTLE}`);
    const rest = countVolumes(node, atStart);
    const turning = countVolumes(node, `luminel:pose bearer turning=${TURNING}`);
    expect(rest.made === 0 && turning.made >= LEAST_VOLUMES, `a spot light turning ${TURNING} degrees a second has its`
      + " volumes made as it turns, and none at rest",
    `${turning.made} volumes in ${turning.frames} frames, at rest ${rest.made} in ${rest.frames}`);
  } finally {
    send(node, `?release; ?luminel:light clear; ?luminel:pose none; ?${back}; ?camera reset; `
      + `${had.map(([name, value]) => `?option ${name} ${value}`).join("; ")}; `
      + [WALL_NORTH, PILLARS_NORTH].map((north) => `?server fill ${row(north, -LONG, LONG)} minecraft:air`).join("; "));
  }
}

export const CHECKS = [
  { name: "borne-light", needs: ["drawing", "own-pass", "volumes"], run: checkBorne,
    about: "a light a player bears past pillars, or turning, has its volumes made as it goes" },
];
