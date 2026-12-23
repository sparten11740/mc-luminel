// The checks of the light detail (luminel:detail): shaded at every 2nd, 3rd or 4th pixel of every such row, the frame
// reads as shaded at every pixel, at edges and round thin shapes above all.
import { mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, send } from "../blockpilot.mjs";
import { SPACINGS } from "../depth-suite.mjs";
import { sleep, TREE } from "../nodes.mjs";
import { withStripRoom } from "./diagnostics.mjs";
import { testPackFolder, writePackMeta } from "./light-files.mjs";
import {
  addLight, fillBlocks, frameParts, layPad, onPad, over, PAD_HALF, pos, readPicture, sizeWindow,
} from "./pad.mjs";
import { detailStep, expect, RUN, skip } from "./run.mjs";
import { withOwnBlocks } from "./shading.mjs";

// The thin shapes round the pad's center, each a block and its corners: east, up and south from it, in blocks.
const SHAPES = [["white_concrete", [-6, 0, -6], [6, 3, -6]], ["oak_fence", [-5, 0, -3], [-1, 0, -3]],
  ["iron_bars", [1, 0, -3], [5, 1, -3]], ["red_carpet", [-5, 0, 0], [-4, 0, 1]],
  ["white_carpet", [-3, 0, 0], [-3, 0, 1]], ["grass_block", [-1, -1, -1], [1, -1, 1]],
  ["fern", [-1, 0, -1], [-1, 0, 1]], ["poppy", [0, 0, -1], [0, 0, 1]],
  ["cornflower", [1, 0, -1], [1, 0, 1]], ["smooth_quartz_stairs[facing=north]", [3, 0, 0], [5, 0, 0]],
  ["snow[layers=2]", [3, 0, 2], [5, 0, 3]], ["glowstone", [-3, 0, 4], [-3, 0, 4]],
  ["white_stained_glass", [1, 0, 4], [1, 1, 4]]];
// Its lights: a name, a place east and south of the center, a height and a color.
const SHAPE_LIGHTS = [["fence", [-3, -4.5], 1.2, "ff4030"], ["bars", [3, -4], 1.5, "3060ff"],
  ["plants", [0.5, 2.2], 1, "ffc060"], ["steps", [4, 2.5], 1.5, "40ff70"]];
// The camera and what it looks at, as places east, south and up from the center.
const SHAPE_CAMERA = [[0, PAD_HALF], 3.5];
const SHAPE_LOOK = [[0, -1], 0.5];
const PAUSED_SECONDS = 1;
// The window the frames are read in, in pixels, and the fewest rows a client that cannot size its own may have: the
// lower the window, the fewer pixels a thin shape spans and the more of them lie apart.
const WINDOW = [1920, 1080];
const LEAST_ROWS = 900;
// The most of the frame's pixels a detail may leave apart from every pixel shaded, by more than so many steps of 255 in
// a channel: past 4, about 1.4 times what the thin shapes read on an M1 Max at 1.21.11 (0.07%, 0.11% and 0.16%), well
// under what the controls give; past 1, a quarter over the most any version read at every 2nd and 3rd (0.39%, 0.56%),
// and at every 4th the maintainer's choice, where the strip room read 0.74% to 1.12%.
const APART = { half: { 1: 0.005, 4: 0.001 }, third: { 1: 0.007, 4: 0.0016 }, quarter: { 1: 0.015, 4: 0.0022 } };
// A window no spacing divides, so the last column and row lie past the last pixels kept; a Retina screen makes it
// 1922 x 1082, which every 2nd alone does. How many columns and rows from there are read apart, and the most of their
// pixels that may lie apart by more than four steps: ten times what they read, where one left dark is a tenth or more.
const UNEVEN = [1921, 1081];
const LAST_LINES = 3;
const LAST_APART = 0.002;
// The controls, resource packs breaking the shader as each names, and the details each must take past those limits: the
// kept pixels taken off a pixel's own plane too, as its rebuilt normal has it and, apart, where all lie on one face
// (sharedFace), and weighed alike however far off, which shows most at every 4th.
const SHADER = "depth_lights.glsl";
export const CONTROLS = [
  { pack: "luminel-any-plane", broken: "light taken from off a pixel's plane", details: ["half", "third", "quarter"],
    from: "const float LUMINEL_HALF_PLANE_LEAST = 0.01;", to: "const float LUMINEL_HALF_PLANE_LEAST = 100.0;" },
  { pack: "luminel-any-shared-face", broken: "a face's light taken from off its plane",
    details: ["half", "third", "quarter"], from: "const float LUMINEL_SHARED_FACE_LEAST = 0.004;",
    to: "const float LUMINEL_SHARED_FACE_LEAST = 100.0;" },
  { pack: "luminel-equal-weights", broken: "the kept pixels weighed alike", details: ["quarter"],
    from: "ivec2 near = abs(spacing * (1 - offset) - past);", to: "ivec2 near = ivec2(1);" },
];
const CONTROL_DESCRIPTION = "Luminel's play tests: the light detail's shader, broken";
const RELOAD_SECONDS = 60;
// How long the pipelines may take to load past the packs' light files, in seconds.
const PIPELINES_SECONDS = 4;

/** The scene of thin shapes, paused for read, all taken away after. */
export function withThinShapes(node, start, read) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const corners = ([east, up, south]) => `${x + east} ${y + up} ${z + south}`;
  try {
    SHAPES.forEach(([block, from, to]) => fillBlocks(node, `${corners(from)} ${corners(to)}`, block));
    const at = ([[east, south], high]) => pos(over(onPad(center, east, south), high));
    must(node, [...SHAPE_LIGHTS.map(([name, place, high, color]) => addLight(name, over(onPad(center, ...place), high),
      color)), `luminel:light add strip ${at([[-5, -5.4], 2.5])} ${at([[5, -5.4], 2.5])} color=ffffff reach=5 `
      + "facing=0,0,1",
    `luminel:light add lamp ${at([[-3, 4], 0.5])} color=60c8ff reach=12 standin=on`,
    `camera at ${at(SHAPE_CAMERA)} look ${at(SHAPE_LOOK)}`, "wait 60t", "luminel:pause on"].join("; "));
    read();
  } finally {
    send(node, "?luminel:pause off");
    sleep(PAUSED_SECONDS);
    send(node, `?luminel:light clear; ?${detailStep(RUN.detail)}; ?camera reset`);
    [...SHAPES].reverse().forEach(([block, from, to]) => send(node, `?server fill ${corners(from)} ${corners(to)} `
      + `minecraft:${block === "grass_block" ? "white_concrete" : "air"}`));
  }
}

/** The whole frame shaded at a detail, the game paused, in parts side by side. */
export function frameAt(node, detail) {
  must(node, detailStep(detail));
  sleep(PAUSED_SECONDS);
  must(node, "luminel:steady");
  const drawn = must(node, "luminel:status").light_detail;
  if (detail in SPACINGS && drawn !== `${detail}, ${SPACINGS[detail]}`) {
    throw new Error(`asked for the light detail ${detail}, the last frame was drawn ${drawn}`);
  }
  return frameParts(node).map(readPicture);
}

/** The share of two frames' pixels apart by more than one step and by more than four, in the channel furthest. */
function sharesApart(first, second) {
  const counts = new Array(256).fill(0);
  first.forEach((part, index) => {
    const other = second[index];
    for (let at = 0; at < part.bytes.length; at += part.channels) {
      counts[Math.max(...[0, 1, 2].map((c) => Math.abs(part.bytes[at + c] - other.bytes[at + c])))]++;
    }
  });
  const pixels = counts.reduce((sum, count) => sum + count, 0);
  const past = (steps) => counts.slice(steps + 1).reduce((sum, count) => sum + count, 0) / pixels;
  return { 1: past(1), 4: past(4), most: counts.findLastIndex((count) => count > 0) };
}

/** Whether a frame at a detail lies within its limits of the frame shaded whole. */
const within = (detail, apart) => [1, 4].every((steps) => apart[steps] <= APART[detail][steps]);

const said = (apart) => `${(apart[1] * 100).toFixed(3)}% past 1 step, ${(apart[4] * 100).toFixed(3)}% past 4, `
  + `${apart.most} at most`;

/** Holds a paused scene at each detail to the frame shaded whole; that frame. */
function holdsAtEach(node, scene) {
  const whole = frameAt(node, "full");
  for (const detail of Object.keys(APART)) {
    const apart = sharesApart(whole, frameAt(node, detail));
    const [most1, most4] = [1, 4].map((steps) => (APART[detail][steps] * 100).toFixed(2));
    expect(within(detail, apart), `${scene}, shaded at the detail ${detail}, read as shaded at every pixel: at most `
      + `${most1}% of the frame apart by more than a step and ${most4}% by more than four`, said(apart));
  }
  return whole;
}

/** Holds a paused scene, in a window no spacing divides, to the frame shaded whole in its last columns and rows. */
function holdsAtLastLines(node, scene) {
  const { display } = sizeWindow(node, UNEVEN);
  const whole = lastLines(frameAt(node, "full"));
  for (const detail of Object.keys(APART)) {
    const apart = sharesApart(whole, lastLines(frameAt(node, detail)));
    expect(apart[4] <= LAST_APART, `${scene}, in a window of ${display.width} x ${display.height} shaded at the detail `
      + `${detail}, reads in its last ${LAST_LINES} columns and rows as shaded at every pixel: at most `
      + `${LAST_APART * 100}% of them apart by more than four steps`, said(apart));
  }
}

/** A frame's last columns, to the right, and rows, which the kept pixels count from the bottom, so to the top. */
function lastLines(parts) {
  const { bytes, channels, width, height } = parts.at(-1);
  const columns = Buffer.concat(Array.from({ length: height }, (_, y) =>
    bytes.subarray((y * width + width - LAST_LINES) * channels, (y + 1) * width * channels)));
  return [{ channels, bytes: columns },
    ...parts.map((part) => ({ channels, bytes: part.bytes.subarray(0, LAST_LINES * part.width * channels) }))];
}

/** Turns a control's pack on or off and waits for its shaders, the game paused, whose ticks stand still. */
function reloadPaused(node, step) {
  const before = must(node, "luminel:status").block_lights_read;
  must(node, step);
  for (let waited = 0; waited < RELOAD_SECONDS; waited++) {
    sleep(1);
    if (must(node, "luminel:status").block_lights_read > before) {
      sleep(PIPELINES_SECONDS);
      return;
    }
  }
  throw new Error(`the game did not load its resources again after ${step}`);
}

/** Writes a control's pack: the light shader with its one line broken. */
function writeControl(node, { pack, from, to }) {
  const folder = testPackFolder(node, pack, CONTROL_DESCRIPTION);
  const include = join("assets", "luminel", "shaders", "include");
  const shader = readFileSync(join(TREE, "src", "main", "resources", include, SHADER), "utf8");
  if (!shader.includes(from)) {
    throw new Error(`${SHADER} no longer holds ${from}, which the control ${pack} breaks`);
  }
  mkdirSync(join(folder, include), { recursive: true });
  writePackMeta(folder, CONTROL_DESCRIPTION);
  writeFileSync(join(folder, include, SHADER), shader.replace(from, to));
  return folder;
}

/** Reads the scene with the shader broken as a control has it, which must take each of its details past the limits. */
function breaksWith(node, control, whole) {
  withControl(node, control, () => {
    const read = control.details.map((detail) => [detail, sharesApart(whole, frameAt(node, detail))]);
    expect(read.every(([detail, apart]) => !within(detail, apart)),
      `the control, ${control.broken}, takes the thin shapes past those limits`,
      read.map(([detail, apart]) => `${detail} ${said(apart)}`).join("; "));
  });
}

/** Has `read` do its readings with the shader broken as a control has it, the game paused, and mends it after. */
export function withControl(node, control, read) {
  const folder = writeControl(node, control);
  try {
    reloadPaused(node, `luminel:packs on ${control.pack}`);
    read();
  } finally {
    reloadPaused(node, `luminel:packs off ${control.pack}`);
    rmSync(folder, { recursive: true, force: true });
  }
}

/**
 * Thin shapes, light blocks' own faces and a room of strips, each paused and shaded at every pixel, then at each light
 * detail, in a window of one size; the thin shapes by the broken shaders too, and the room in a window no spacing
 * divides.
 */
function checkLightDetail(node, start) {
  const { display, back } = sizeWindow(node, WINDOW);
  if (display.height < LEAST_ROWS) {
    send(node, `?${back}`);
    skip("light-detail", `thin shapes need a window of ${LEAST_ROWS} rows of pixels or more`,
      `${display.width} x ${display.height}`);
    return;
  }
  try {
    // Forge on 1.20.1 draws Luminel's debug line with the debug screen closed too, and its times change.
    must(node, "cmd luminel debugline off");
    withThinShapes(node, start, () => {
      const whole = holdsAtEach(node, "fences, bars, carpets, plants, steps, glass and a strip on a wall");
      CONTROLS.forEach((control) => breaksWith(node, control, whole));
    });
    withOwnBlocks(node, start, () => holdsAtEach(node, "light blocks' own faces, near and far"));
    withStripRoom(node, start, ({ place }) => {
      must(node, `luminel:shadows on; ${place("on")}; wait 65t; luminel:pause on`);
      try {
        holdsAtEach(node, "a room of strips standing in");
        holdsAtLastLines(node, "a room of strips standing in");
      } finally {
        send(node, "?luminel:pause off");
      }
    });
  } finally {
    send(node, `?luminel:pause off; ?cmd luminel debugline on; ?${back}; ?${detailStep(RUN.detail)}; ?camera reset`);
  }
}

export const CHECKS = [
  { name: "light-detail", needs: ["drawing", "own-pass", "stand-ins", "shadows"], run: checkLightDetail,
    about: "shaded at every 2nd, 3rd or 4th pixel of every such row, thin shapes, light blocks and strips read as"
      + " shaded at every pixel, and no longer with the shader broken" },
];
