// A spot light's beam in the air: still, without rings, nothing without haze, by its lamp as the view bobs, and given
// up where its shaders are refused.
import { copyFileSync } from "node:fs";
import { join } from "node:path";
import { must, send } from "../blockpilot.mjs";
import {
  apart, EVERY, frame, hazeHall, LAMP, NONE, PLAYERS, readHall, said, see, shot, SPACED, undone, WINDOW,
} from "./haze-hall.mjs";
import { withShader } from "./light-files.mjs";
import { layPad, pos, readPicture, sizeWindow } from "./pad.mjs";
import { detailStep, expect, loggedSince, logMark, RUN } from "./run.mjs";

const STRENGTH = 0.3;
const WAYS = [EVERY, PLAYERS];
// How long the target takes to go once unused.
const TARGET_GONE = "140t";
// The most a square of 8 by 8 pixels may lie off the beam without its pattern, in the mean, in steps.
const PATTERN = 8;
const MOST_MEAN_OFF = 0.2;
// The beam's pattern left out, its red written in steps of 255: their fraction in red, twice the whole ones in green.
const PLAIN = { pack: "luminel-haze-plain", file: "haze_composite.glsl",
  from: "return max(shown + luminelHazePattern(ivec2(at)) / 255.0, 0.0);",
  to: "return vec3(fract(shown.r * 255.0), 2.0 * floor(shown.r * 255.0) / 255.0, 0.0);" };
// The control of a bobbing view: every view ray taken from view space's origin, off which bobbing moves the eye.
const UNBOBBED = { pack: "luminel-haze-unbobbed", file: "haze.glsl",
  from: "    vec3 lamp = Lights[light * 4].xyz - eye;\n    vec4 facing",
  to: "    ray = normalize(eye + ray * far);\n    eye = vec3(0.0);\n    vec3 lamp = Lights[light * 4].xyz;\n"
    + "    vec4 facing" };
// A wall across the beam with a hole in it.
const HOLE = [[[-10, 1, -17], [-10, 18, 17], "stone"], [[-10, 10, 0], [-10, 11, 1], "air"]];
// Each pass's shader, broken so that it does not compile, and what the log says once of any.
const BROKEN = [["haze_depths.glsl", "vec2 luminelHazeDepths("], ["haze.glsl", "vec4 luminelHaze("],
  ["haze_composite.glsl", "vec3 luminelHazeWritten("]].map(([file, from]) => ({ pack: "luminel-haze-broken", file, from,
  to: `broken ${from}` }));
const REFUSED = "; what it draws is left out";
// A player strafes past a lamp three blocks off, a wall 19 further: the frames taken, and how far the beam's
// tip may stray against the lamp's block, in pixels of a frame 1080 high.
const BOB_FRAMES = 8;
const MOST_STRAY = 2.5;

/**
 * How far the red of the squares of 8 by 8 pixels a beam covers whole lies off the beam without its pattern, in the
 * mean, in steps: the most, and how many squares; by the picture without haze, with it, and as the plain pack writes
 * it, the blend it went through taken back out.
 */
function meansOff(without, patterned, plain) {
  let [most, squares, levels] = [0, 0, new Set()];
  without.forEach(({ bytes, channels, width, height }, part) => {
    for (let top = 0; top + PATTERN <= height; top += PATTERN) {
      for (let left = 0; left + PATTERN <= width; left += PATTERN) {
        let [off, covered] = [0, true];
        for (let pixel = 0; pixel < PATTERN * PATTERN; pixel++) {
          const at = ((top + (pixel >> 3)) * width + left + (pixel & 7)) * channels;
          const written = (channel) => {
            const under = bytes[at + channel] / 255;
            return (plain[part].bytes[at + channel] / 255 - under) / (1 - under) * 255;
          };
          const steps = Math.round(written(1) / 2) + written(0) / 255;
          covered &&= steps > 0.02;
          off += patterned[part].bytes[at] - (bytes[at] + steps * (1 - bytes[at] / 255));
          levels.add(patterned[part].bytes[at]);
        }
        if (covered) {
          squares++;
          most = Math.max(most, Math.abs(off) / (PATTERN * PATTERN));
        }
      }
    }
  });
  return { most, squares, levels: levels.size };
}

/** Two frames of a still beam are the same at each spacing, past a wall with a hole in it and round a pillar. */
function holdsStill(node, { fill, side }) {
  const scenes = { hole: HOLE, pillar: [[[-5, 1, 0], [-4, 18, 0], "stone"]] };
  for (const [name, build] of Object.entries(scenes)) {
    build.forEach((box) => must(node, fill(...box)));
    must(node, see(...side));
    for (const how of WAYS) {
      const again = apart(frame(node, how), shot(node));
      expect(again.most === 0, `${name}, ${how}: two still frames are the same`, said(again));
    }
    must(node, fill([-10, 1, -17], [-4, 18, 17], "air"));
  }
}

/** The pattern moves no square's mean, at each spacing. */
function patternKeepsMeans(node, { lamp, side }) {
  must(node, `${LAMP(lamp, STRENGTH)}; ${see(...side)}`);
  const without = frame(node, NONE);
  const patterned = WAYS.map((how) => frame(node, how));
  withShader(node, PLAIN, () => {
    WAYS.forEach((how, at) => {
      const off = meansOff(without, patterned[at], frame(node, how));
      expect(off.squares > 1000 && off.most <= MOST_MEAN_OFF, `${how}: every square of 8 x 8 reads as the`
        + " beam without its pattern", `${off.most.toFixed(3)} steps off at most, of ${off.squares} squares`);
    });
  });
}

/** A lamp shows the haze it is given itself, and no lamp a beam once the player turns them off, as mods are told. */
function shownAsAsked(node, lamp) {
  const own = must(node, `${LAMP(lamp)}; wait 5t; ${SPACED}`).beams;
  const on = must(node, "luminel:status").haze;
  const beams = must(node, "cmd luminel beams off; wait 5t; luminel:haze spaced").beams;
  const off = must(node, "luminel:status").haze;
  must(node, "cmd luminel beams on");
  expect(own === 1 && on === true, "a lamp given a haze shows its beam, and mods are told so", `${own} beams, ${on}`);
  expect(beams === 0 && off === false, "with beams turned off it shows none, and mods are told so",
    `${beams} beams, ${off}`);
}

/** Without haze nothing is drawn or kept, and the frame is the same. */
function nothingWithout(node, lamp) {
  const before = frame(node, NONE);
  frame(node, PLAYERS);
  const used = must(node, SPACED);
  expect(used.beams === 1 && used.target === "480x270", "one spot light draws one beam, every 4 pixels",
    `${used.beams} beams, target ${used.target}`);
  const after = apart(before, frame(node, NONE));
  expect(after.most === 0, "beams turned off again, the frame reads as before it", said(after));
  const idle = must(node, `cmd luminel beams on; ${LAMP(lamp, 0)}; wait ${TARGET_GONE}; ${SPACED}`);
  expect(idle.beams === 0 && idle.target === "none", "without haze none is drawn, and its target is freed",
    `${idle.beams} beams, target ${idle.target}`);
}

/**
 * How high the beam's tip lies over the middle of the lamp's blue block in a frame, in pixels: the middle of the red
 * just right of the block, weighed by how red it is; null where the frame does not show both.
 */
function tipOverBlock({ bytes, channels, width, height }) {
  const at = (x, y) => (y * width + x) * channels;
  const blue = (x, y) => bytes[at(x, y) + 2] > 30 && bytes[at(x, y) + 2] > 2 * bytes[at(x, y)];
  let [right, top, bottom] = [-1, height, -1];
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      if (blue(x, y)) {
        [right, top, bottom] = [Math.max(right, x), Math.min(top, y), Math.max(bottom, y)];
      }
    }
  }
  const middle = (top + bottom) / 2;
  let [sum, weight] = [0, 0];
  for (let y = Math.max(Math.round(middle - 120), 0); y < Math.min(middle + 120, height); y++) {
    for (let x = right + 10; x < Math.min(right + 60, width); x++) {
      sum += bytes[at(x, y)] * (middle - y);
      weight += bytes[at(x, y)];
    }
  }
  return right < 0 || right + 60 > width || weight === 0 ? null : sum / weight;
}

/** The view bobbing as a player strafes past a lamp by a block, the beam's tip stays there, but by the control. */
function bobsWithTheWorld(node, spot) {
  const [x, y, z] = spot(-4, 2, 0);
  const lamp = [x + 1.02, y + 0.5, z + 1];
  const walked = () => {
    const [px, py, pz] = spot(-7, 1, 4);
    const { rows } = must(node, `server tp @p ${px} ${py} ${pz} 180 0; wait 20t; key down d; wait 8t; `
      + `screenshot 1280 burst=${BOB_FRAMES} every=2t hud=off crop=${1 / 6},0,${5 / 6},1`);
    return rows.map(({ file }, step) => {
      if (RUN.shots) {
        copyFileSync(file, join(RUN.shots, `${node}-haze-bobbing-${step}.png`));
      }
      return tipOverBlock(readPicture(file));
    });
  };
  const stray = (tips) => Math.max(...tips) - Math.min(...tips);
  const tell = (tips) => tips.map((tip) => (tip === null ? "none" : tip.toFixed(1))).join(" ");
  must(node, `server setblock ${x} ${y} ${z} minecraft:blue_concrete; luminel:light clear; `
    + `luminel:light add lamp ${pos(lamp)} color=ff0000 reach=16 aim=1,0,0 cone=24,42 haze=0.5; `
    + `luminel:light add glow ${pos([x + 0.5, y + 0.5, z + 2.5])} color=0040ff reach=4; `
    + "luminel:haze whole; camera reset; wait 40t");
  const tips = walked();
  expect(!tips.includes(null) && stray(tips) <= MOST_STRAY, "walking past, the beam's tip stays at the lamp's block, in"
    + " pixels over its middle", tell(tips));
  withShader(node, UNBOBBED, () => {
    const off = walked();
    expect(!off.includes(null) && stray(off) > 2 * MOST_STRAY, "and strays by the control, its rays from view space's"
      + " origin", tell(off));
  });
  must(node, `server setblock ${x} ${y} ${z} minecraft:air; luminel:light clear`);
}

function checkHaze(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { lamp, spot, fill, side } = hall;
  const { back } = sizeWindow(node, WINDOW);
  try {
    must(node, `cmd luminel debugline off; ${hall.build}; ${detailStep("full")}`);
    readHall(node, hall);
    must(node, `${LAMP(lamp)}; ${see(...side)}`);
    holdsStill(node, hall);
    must(node, see(...side));
    shownAsAsked(node, lamp);
    nothingWithout(node, lamp);
    patternKeepsMeans(node, hall);
    bobsWithTheWorld(node, spot);
  } finally {
    send(node, `?release; ${undone(back, hall.clear)}`);
  }
}

/**
 * With each pass's shader broken by a pack in turn, the game goes on without beams, its lights as before, and says so
 * once; with the pack off again the beams come back.
 */
function checkRefused(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { lamp, side } = hall;
  const { back } = sizeWindow(node, WINDOW);
  try {
    must(node, `cmd luminel debugline off; ${hall.build}`);
    readHall(node, hall);
    must(node, `${LAMP(lamp)}; ${see(...side)}`);
    const [lit, without] = [frame(node, PLAYERS), frame(node, NONE)];
    expect(apart(without, lit).most > 20, "whole, the shaders draw the beam", said(apart(without, lit)));
    for (const broken of BROKEN) {
      const mark = logMark(node);
      withShader(node, broken, () => {
        const seen = apart(without, frame(node, PLAYERS));
        const { beams } = must(node, SPACED);
        const { haze } = must(node, "luminel:status");
        const lines = loggedSince(node, mark).filter((line) => line.includes(REFUSED))
          .map((line) => line.slice(line.lastIndexOf("luminel")));
        expect(seen.most === 0 && lines.length > 0 && new Set(lines).size === lines.length && beams === 0 && !haze,
          `${broken.file} broken: no beam, the lights as before, said once a program, and mods told`,
          `${said(seen)}; ${lines.length} lines in the log, ${beams} beams, ${haze}`);
      });
      const again = apart(lit, frame(node, PLAYERS));
      expect(again.most === 0, `${broken.file} whole again: the beam is back as it was`, said(again));
    }
  } finally {
    send(node, `?luminel:packs off ${BROKEN[0].pack}; ${undone(back, hall.clear)}`);
  }
}

export const CHECKS = [
  { name: "haze-refused", needs: ["own-pass", "spot-lights", "haze"], run: checkRefused,
    about: "with a beam's shaders broken by a pack the game goes on without beams, and they come back without it" },
  { name: "haze", needs: ["own-pass", "spot-lights", "shadows", "haze"], run: checkHaze,
    about: "a spot light's beam in the air: still, its pattern moving no mean,"
      + " by its lamp as the view bobs, and nothing drawn or kept without haze" },
];
