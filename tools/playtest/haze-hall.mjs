// What the checks of beams in the air share: the hall they are seen in, a frame with a beam and how far two lie apart.
import { copyFileSync } from "node:fs";
import { join } from "node:path";
import { must } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import { frameParts, pos, readGameLight, readPicture } from "./pad.mjs";
import { detailStep, RUN } from "./run.mjs";

export const WINDOW = [1920, 1080];
// How beams are worked out: at every pixel, to hold the other to, or as far apart as players have it, every 4th here.
export const EVERY = "every pixel";
export const PLAYERS = "as players have it";
/** The step having beams worked out as players have them, which answers what the last frame drew. */
export const SPACED = "luminel:haze spaced";
// No beam at all, by the player's setting; a lamp whose shadows were worked out before keeps them as fine.
export const NONE = "without beams";
const HAZE = 0.6;
// How long a picture takes to settle, in seconds.
const PICTURE_SECONDS = 0.3;
// The hall's half width and its height, in blocks.
const HALF = 18;
const HIGH = 19;

/** A step adding a spot light by that name, its beam showing in the air. */
export const cone = (name, at, aim, { color = "ffd8a0", angles = "24,42", reach = 32, haze = HAZE } = {}) =>
  `luminel:light add ${name} ${pos(at)} color=${color} reach=${reach} aim=${aim} cone=${angles} haze=${haze}`;
/** The step adding the lamp most checks look at, or moving it. */
export const LAMP = (at, haze = HAZE) => `${cone("lamp", at, "1,0,0", { haze })} count=5`;
export const see = (camera, look, wait = "60t") => `camera at ${pos(camera)} look ${pos(look)}; wait ${wait}`;

/**
 * The hall the beams are seen in, dark and closed: the steps building it and clearing it away, its lamp's place, the
 * view from beside the lamp's beam, a place in it so far east, up and south, and the step filling between two of them.
 */
export function hazeHall(center) {
  const [x, y, z] = center.map(Math.floor);
  const spot = (east, up, south) => [x + east, y + up, z + south];
  const fill = (from, to, block) =>
    `server fill ${spot(...from).join(" ")} ${spot(...to).join(" ")} minecraft:${block}`;
  const whole = [[-HALF, 0, -HALF], [HALF, HIGH, HALF]];
  return { build: fill(...whole, "gray_concrete hollow"), clear: fill(...whole, "air"), spot, fill,
    lamp: spot(-14, 11, 0.5), side: [spot(0, 11, 16.5), spot(0, 11, 0.5)] };
}

/** Has the game's light read round the hall, by its lamp without haze, which is gone after. */
export function readHall(node, { lamp, side }) {
  readGameLight(node, `${LAMP(lamp, 0)}; ${see(...side, "1t")}`);
  must(node, "luminel:light clear");
}

/** The frame as it is, its parts from the left, kept by a name if given. */
export function shot(node, name) {
  const files = frameParts(node);
  if (name && RUN.shots) {
    files.forEach((file, part) => copyFileSync(file, join(RUN.shots, `${node}-haze-${name}-${part}.png`)));
  }
  return files.map(readPicture);
}

/** The frame with beams worked out so (EVERY, PLAYERS or NONE), kept by a name if given. */
export function frame(node, how, name) {
  must(node, `cmd luminel beams ${how === NONE ? "off" : "on"}; luminel:haze ${how === EVERY ? "whole" : "spaced"}; `
    + "wait 5t");
  sleep(PICTURE_SECONDS);
  return shot(node, name);
}

/** What the haze adds to a frame's pixels, a channel after another, part by part. */
export function added(node, name) {
  const [lit, without] = [frame(node, PLAYERS, name), frame(node, NONE, `${name}-without`)];
  return lit.map(({ bytes, channels, width, height }, part) => {
    const more = new Int16Array(width * height * 3);
    for (let at = 0, to = 0; at < bytes.length; at += channels) {
      for (let c = 0; c < 3; c++) {
        more[to++] = bytes[at + c] - without[part].bytes[at + c];
      }
    }
    return more;
  });
}

/**
 * The steps a check ends with, whatever it left: beams as players have them, no light, the hall gone and what it
 * dropped, seeds or a door, which would spin through later checks' pictures.
 */
export const undone = (back, clear) => `?cmd luminel beams on; ?${SPACED}; ?luminel:light clear; `
  + `?${detailStep(RUN.detail)}; ?camera reset; ?cmd luminel debugline on; ?${back}; ?${clear}; `
  + "?wait 5t; ?server kill @e[type=item]";

/** How far two frames lie apart, in the channel furthest: the most, and the share of them past so many steps of 255. */
export function apart(whole, parts, steps = 1) {
  let [past, pixels, most] = [0, 0, 0];
  whole.forEach(({ bytes, channels }, part) => {
    for (let at = 0; at < bytes.length; at += channels) {
      const by = Math.max(...[0, 1, 2].map((c) => Math.abs(bytes[at + c] - parts[part].bytes[at + c])));
      past += by > steps ? 1 : 0;
      most = Math.max(most, by);
      pixels++;
    }
  });
  return { past: past / pixels, most, steps };
}

export const said = ({ past, most, steps }) =>
  `${(past * 100).toFixed(4)}% of the frame past ${steps} steps of 255, ${most} at most`;
