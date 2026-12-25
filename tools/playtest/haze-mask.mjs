// A masked spot light's beam in the air, its image's streaks seen from beside it, and one through a stained window,
// held to beams worked out at many more places.
import { rmSync } from "node:fs";
import { must, send } from "../blockpilot.mjs";
import { cone, EVERY, frame, hazeHall, NONE, readHall, see, undone, WINDOW } from "./haze-hall.mjs";
import { loadingResources, withShader } from "./light-files.mjs";
import { BAT, ID, outlined, PACK, shaded, writePack } from "./masks.mjs";
import { layPad, sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

const STRENGTH = 0.3;
// The beam worked out at so many places a ray instead of 8, which reads as every place would.
const TRUTH = { pack: "luminel-haze-truth", file: "haze.glsl", from: "LUMINEL_HAZE_PLACES = 8;",
  to: "LUMINEL_HAZE_PLACES = 64;" };
// How far 95% of what shows a masked beam may lie from that, in steps of 255, and how much further off a pixel may lie
// than its neighbor: 6 where a streak is thinnest, and a step of rounding for each of the two; and the latter, a ring,
// through a pane.
const MOST_OFF = 1.5;
const MOST_JUMP = 8;
const MOST_RING = 2;
const HALF_VIEW = Math.tan(35 * Math.PI / 180);

export const IMAGES = {
  emblem: shaded((x, y) => outlined(BAT, x, y)),
  stencil: shaded((x, y) => !outlined(BAT, x, y)),
};

/** What each scene's lamp shines through and past, what is built, and its camera, beside the lamp 14 blocks off. */
function scenes({ spot, fill }) {
  const at = spot(-14, 11, 0.5);
  const beside = [spot(-5, 11, 14.5), spot(-5, 11, 0.5)];
  const lamp = (mask) => `${cone("lamp", at, "1,0,0", { haze: STRENGTH })} count=5 ${mask}`;
  const emblem = lamp(`mask=${ID}emblem.png maskangle=20`);
  const pane = fill([-8, 5, -6], [-8, 17, 7], "blue_stained_glass");
  return {
    plain: { lights: [lamp("mask=none")], view: beside, most: MOST_RING },
    emblem: { lights: [emblem], view: beside, most: MOST_JUMP },
    stencil: { lights: [lamp(`mask=${ID}stencil.png maskangle=20 maskoutside=1`)], view: beside, most: MOST_JUMP },
    pane: { lights: [lamp("mask=none")], build: pane, view: beside, most: MOST_RING },
  };
}

function setUp(node, { lights, build = "wait 1t", view }) {
  must(node, `luminel:light clear; ${build}; ${lights.join("; ")}; ${see(...view, "80t")}`);
}

function cleared(node, { build }) {
  if (build) {
    must(node, build.replace("blue_stained_glass", "air"));
  }
}

/** Each scene's frame at every pixel, with its beam and without, by name; the first kept by it with `mode`. */
function frames(node, hall, held, mode) {
  return Object.fromEntries(Object.entries(held).map(([name, scene]) => {
    setUp(node, scene);
    const read = { lit: frame(node, EVERY, `mask-${name}${mode}`), without: frame(node, NONE) };
    cleared(node, scene);
    return [name, read];
  }));
}

/**
 * How far a beam lies off the truth, past the first block round its lens: at 95% of the pixels the truth shows it at,
 * at most, and the most a pixel's error jumps from its neighbor's, with where.
 */
function errors({ lit }, { lit: truth, without }) {
  const height = truth[0].height;
  const width = truth.reduce((sum, part) => sum + part.width, 0);
  const block = height / 2 / HALF_VIEW / 14;
  const lens = [width / 2 - 9 * block, height / 2];
  const seen = [];
  let jump = { by: 0 };
  let left = 0;
  truth.forEach(({ bytes, channels, width: wide }, part) => {
    const off = (x, y, c) => lit[part].bytes[(y * wide + x) * channels + c] - bytes[(y * wide + x) * channels + c];
    for (let y = 1; y < height; y++) {
      for (let x = 1; x < wide; x++) {
        const at = (y * wide + x) * channels;
        if (Math.hypot(left + x - lens[0], y - lens[1]) < block) {
          continue;
        }
        const own = [0, 1, 2].map((c) => off(x, y, c));
        if ([0, 1, 2].some((c) => bytes[at + c] - without[part].bytes[at + c] > 1)) {
          seen.push(Math.max(...own.map(Math.abs)));
        }
        const by = Math.max(...own.map((value, c) => Math.max(Math.abs(value - off(x - 1, y, c)),
          Math.abs(value - off(x, y - 1, c)))));
        if (by > jump.by) {
          jump = { by, at: [left + x, y] };
        }
      }
    }
    left += wide;
  });
  seen.sort((a, b) => a - b);
  return { most95: seen[Math.floor(seen.length * 0.95)], most: seen.at(-1), jump, pixels: seen.length };
}

const toldOff = ({ most95, most, jump, pixels }) => `95% within ${most95} steps, ${most} at most, a jump of ${jump.by} `
  + `between neighbors at ${jump.at}, over ${pixels} pixels`;

/** Holds the scenes named to their truth, all unless given. */
export function heldToTruth(node, hall, names) {
  const held = Object.fromEntries(Object.entries(scenes(hall)).filter(([name]) => !names || names.includes(name)));
  const ours = frames(node, hall, held, "");
  let truth;
  withShader(node, TRUTH, () => {
    truth = frames(node, hall, held, "-truth");
  });
  for (const [name, { most }] of Object.entries(held)) {
    const off = errors(ours[name], truth[name]);
    expect(off.jump.by <= most && off.most95 <= MOST_OFF, `${name}, from beside: the beam reads as at every place`,
      toldOff(off));
  }
}

function checkMask(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { back } = sizeWindow(node, WINDOW);
  const folder = writePack(node, IMAGES);
  try {
    must(node, `cmd luminel debugline off; ${hall.build}; ${detailStep("full")}`);
    loadingResources(node, `luminel:packs on ${PACK}`);
    readHall(node, hall);
    heldToTruth(node, hall);
  } finally {
    send(node, `?luminel:packs off ${PACK}; ${undone(back, hall.clear)}`);
    rmSync(folder, { recursive: true, force: true });
  }
}

export const CHECKS = [
  { name: "haze-mask", needs: ["own-pass", "spot-lights", "shadows", "haze"], run: checkMask,
    about: "a masked beam in the air shows its image, and one through a stained window no rings" },
];
