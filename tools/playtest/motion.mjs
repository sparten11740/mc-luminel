// How the light holds still as the camera moves: which pixels are kept slides over the scene with it, so an error that
// turns on where they fall crawls or flickers, which no still picture shows.
import { must, send } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import { CONTROLS, frameAt, withControl } from "./detail.mjs";
import { withStripRoom } from "./diagnostics.mjs";
import { withFoliage } from "./foliage.mjs";
import { pos, sizeWindow } from "./pad.mjs";
import { detailStep, expect, RUN, skip } from "./run.mjs";
import { withOwnBlocks } from "./shading.mjs";

// The game's view by default, in degrees from bottom to top.
const VIEW_DEGREES = 70;
// The camera's steps, each about a pixel at the point looked at: so much of one across and up, so the kept pixels fall
// everywhere on the scene.
const STEPS = 12;
const ACROSS = 1;
const UP = 0.4;
const CAMERA_SECONDS = 0.3;
// The change of a pixel's error from step to step that counts, and a tile's side, in pixels.
const JUMP = 4;
const TILE = 8;
// How much more of the frame may jump than in 1080p at every 2nd pixel: on an M1 Max plants read up to 1.11 times as
// much, and the few pixels at seams and a wall's foot, 0.002% and 0.008% there, up to 0.0025% of the frame more. At
// 1.21.1 the foot of a glowing wall reads 0.0113%, and 0.0175% at 1440p, 0.0034% more than 1.25 times as much, and runs
// differ by up to 0.0006%, so it alone may read more over.
const MOST_TIMES = 1.25;
const MOST_OVER = 0.00003;
const FOOT_OVER = 0.00005;
// The most the worst tile by a bright light at a glowing wall's foot may read at each detail in its window, in steps,
// whatever the others do, as a change that unsteadies all of them alike passes the above. An RTX 5090 laptop reads at
// most 3.0, 5.9 and 7.3 at 1.21.11, an M1 Max 3.3 and 6.4 at 1.21.1. The share that jumps differs by version too much
// to be held so. A pixel beside a light block is shaded whole; given the light of whatever kept pixels lie off the
// block instead, even one to one side, the tile reads 8.1, 16.3 and 21.6.
const FOOT_MOST = { half: 4, third: 7, quarter: 9 };
// The least share of the frame a step must change, or the camera did not move.
const LEAST_MOVED = 0.1;

const minus = (a, b) => a.map((v, axis) => v - b[axis]);
const length = (a) => Math.hypot(...a);
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];
const unit = (a) => a.map((v) => v / length(a));

/** The camera's place and the point it looks at, so many steps on, in a window of so many rows. */
export function stepped({ camera, look }, height, step) {
  const ahead = minus(look, camera);
  const right = unit(cross(ahead, [0, 1, 0]));
  const up = unit(cross(right, ahead));
  const pixel = 2 * Math.tan(VIEW_DEGREES * Math.PI / 360) * length(ahead) / height;
  const moved = right.map((v, axis) => (v * ACROSS + up[axis] * UP) * pixel * step);
  return [camera, look].map((place) => place.map((v, axis) => v + moved[axis]));
}

/** A frame's signed error against the frame shaded whole, part by part, a channel after another. */
export function errorOf(whole, frame) {
  return frame.map((part, index) => {
    const { bytes, channels, width, height } = part;
    const error = new Int16Array(width * height * 3);
    for (let at = 0, to = 0; at < bytes.length; at += channels) {
      for (let c = 0; c < 3; c++) {
        error[to++] = bytes[at + c] - whole[index].bytes[at + c];
      }
    }
    return { width, height, error };
  });
}

/**
 * How two frames' errors differ: the share of pixels by more than JUMP in a channel, and the most a tile's mean does,
 * in which an error that only moves on with its surface cancels out.
 */
export function changeOf(before, after) {
  let [jumped, pixels, left] = [0, 0, 0];
  let worst = { tile: 0, place: [0, 0] };
  before.forEach(({ width, height, error }, index) => {
    const next = after[index].error;
    const across = Math.floor(width / TILE);
    const sums = new Int32Array(across * Math.floor(height / TILE) * 3);
    pixels += width * height;
    for (let y = 0, at = 0; y < height; y++) {
      const row = Math.floor(y / TILE) * across;
      for (let x = 0; x < width; x++, at += 3) {
        const place = (row + Math.floor(x / TILE)) * 3;
        let most = 0;
        for (let c = 0; c < 3; c++) {
          const change = next[at + c] - error[at + c];
          most = Math.max(most, Math.abs(change));
          if (place + c < sums.length) {
            sums[place + c] += change;
          }
        }
        jumped += most > JUMP ? 1 : 0;
      }
    }
    sums.forEach((sum, at) => {
      const tile = Math.abs(sum) / (TILE * TILE);
      if (tile > worst.tile) {
        const place = Math.floor(at / 3);
        worst = { tile, place: [left + place % across * TILE, Math.floor(place / across) * TILE] };
      }
    });
    left += width;
  });
  return { jumped: jumped / pixels, ...worst };
}

/** The share of two frames' pixels that differ at all. */
function moved(first, second) {
  let [differ, pixels] = [0, 0];
  first.forEach((part, index) => {
    const other = second[index].bytes;
    for (let at = 0; at < part.bytes.length; at += part.channels) {
      pixels++;
      differ += [0, 1, 2].some((c) => part.bytes[at + c] !== other[at + c]) ? 1 : 0;
    }
  });
  return differ / pixels;
}

/**
 * Steps the camera across a paused scene and reads each detail's error against the frame shaded whole at each step: by
 * detail, the mean and most share of pixels whose error jumps from a step to the next, and the worst tile, the step
 * it comes with and its place; and the
 * least share of the whole frame's pixels a step changed, which shows the camera moved. `far` 0 leaves it still.
 */
export function readMotion(node, view, details, far = 1) {
  const { height } = must(node, "luminel:display");
  const read = Object.fromEntries(details.map((detail) => [detail, []]));
  let [before, wholeBefore, leastMoved] = [null, null, 1];
  for (let step = 0; step <= STEPS; step++) {
    const [camera, look] = stepped(view, height, step * far);
    must(node, `camera at ${pos(camera)} look ${pos(look)}`);
    sleep(CAMERA_SECONDS);
    const whole = frameAt(node, "full");
    const errors = Object.fromEntries(details.map((detail) => [detail, errorOf(whole, frameAt(node, detail))]));
    if (before) {
      leastMoved = Math.min(leastMoved, moved(wholeBefore, whole));
      details.forEach((detail) => read[detail].push(changeOf(before[detail], errors[detail])));
    }
    [before, wholeBefore] = [errors, whole];
  }
  const mean = (values) => values.reduce((sum, v) => sum + v, 0) / values.length;
  const summed = (changes) => {
    const at = changes.reduce((most, change, step) => (change.tile > changes[most].tile ? step : most), 0);
    return { jumped: mean(changes.map((change) => change.jumped)),
      worst: Math.max(...changes.map((change) => change.jumped)), tile: changes[at].tile, place: changes[at].place,
      step: at + 1 };
  };
  return { leastMoved, details: Object.fromEntries(details.map((detail) => [detail, summed(read[detail])])) };
}

// The windows read, in pixels, each at the detail automatic picks there: the first, drawn as every version before drew
// it, is what the others are held to; a screen too small for the last gives what it has.
const [YARDSTICK, ...HELD] = [[[1920, 1080], "half"], [[2560, 1440], "third"], [[3840, 2160], "quarter"]];

const share = (value) => `${(value * 100).toFixed(4)}%`;

/**
 * Reads a paused scene in motion at each window's own detail, and with the camera still, and holds them; then with the
 * shader broken as a control has it, if one is given that shows there. `limits`, by detail, are the most its worst tile
 * may read, whatever the others do, in a window of the size asked for: a lower one reads more. `over` is how much more
 * of the frame may jump past MOST_TIMES.
 */
function holdsInMotion(node, scene, view, { control, limits, over = MOST_OVER } = {}) {
  const at = ([size, detail]) => {
    const { display } = sizeWindow(node, size);
    const read = readMotion(node, view, [detail]);
    return { ...read.details[detail], detail, size: `${display.width} x ${display.height}`, moved: read.leastMoved,
      asSized: display.width === size[0] && display.height === size[1] };
  };
  const yard = at(YARDSTICK);
  const still = readMotion(node, view, [YARDSTICK[1]], 0).details[YARDSTICK[1]];
  const most = yard.jumped * MOST_TIMES + over;
  const seen = (read) => `${share(read.jumped)} at the detail ${read.detail} in ${read.size}, the worst tile by `
    + `${read.tile.toFixed(1)}`;
  expect(yard.moved >= LEAST_MOVED && still.worst === 0 && still.tile === 0,
    `${scene}: the paused camera moves the picture, and held still changes nothing`,
    `a step changes ${share(yard.moved)} of the frame at least, none ${share(still.worst)}`);
  const holdsAlone = (read) => {
    if (limits && !read.asSized) {
      skip("light-detail-motion wall's foot", `the limit at the detail ${read.detail} is for a larger window`,
        read.size);
    } else if (limits) {
      expect(read.tile <= limits[read.detail], `${scene}, at the detail ${read.detail}: from step to step no tile's`
        + ` error changes by more than ${limits[read.detail]} steps of 255`, seen(read));
    }
  };
  holdsAlone(yard);
  for (const window of HELD) {
    const read = at(window);
    holdsAlone(read);
    expect(read.jumped <= most, `${scene}: from step to step no more pixels' error jumps than in 1080p at every 2nd `
      + `pixel, by ${MOST_TIMES} times and ${share(over)} of the frame`, `${seen(read)}; ${seen(yard)}`);
  }
  if (control) {
    withControl(node, control, () => {
      const read = at(HELD.at(-1));
      expect(read.jumped > most, `the control, ${control.broken}, takes ${scene} past that in motion`, seen(read));
    });
  }
}

function checkMotion(node, start) {
  // Of the still pictures' controls the one that shows here: weighing the kept pixels alike moves few by over JUMP.
  const [anyPlane] = CONTROLS;
  const { display, back } = sizeWindow(node, HELD[0][0]);
  if (display.height < HELD[0][0][1]) {
    send(node, `?${back}`);
    skip("light-detail-motion", "the screen is too small for a window of 1440 rows", `${display.height} rows`);
    return;
  }
  const paused = (read) => {
    must(node, "luminel:pause on");
    try {
      read();
    } finally {
      send(node, "?luminel:pause off");
      sleep(1);
    }
  };
  try {
    // Forge on 1.20.1 draws Luminel's debug line with the debug screen closed too, and its times change.
    must(node, "cmd luminel debugline off");
    withFoliage(node, start, ({ camera, look, light }) => {
      must(node, `${light}; wait 60t`);
      paused(() => holdsInMotion(node, "a field of ferns and flowers", { camera, look }, { control: anyPlane }));
    });
    withStripRoom(node, start, ({ place, camera, look }) => {
      must(node, `luminel:shadows on; ${place("on")}; wait 65t`);
      paused(() => holdsInMotion(node, "a room of strips and its seams", { camera, look }));
    });
    withOwnBlocks(node, start, (view) => holdsInMotion(node, "a bright light at a far wall's foot", view,
      { limits: FOOT_MOST, over: FOOT_OVER }));
  } finally {
    send(node, `?luminel:pause off; ?cmd luminel debugline on; ?${back}; ?${detailStep(RUN.detail)}; ?camera reset`);
  }
}

export const CHECKS = [
  { name: "light-detail-motion", needs: ["drawing", "own-pass", "stand-ins", "shadows"], run: checkMotion,
    about: "as the camera moves a pixel at a time, the light holds as still at 1440p and 4K as at 1080p, though fewer"
      + " of the pixels are shaded, and by a glowing wall's foot within limits of its own" },
];
