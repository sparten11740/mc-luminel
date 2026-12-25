// Thin things before a spot light's beam in the air: worked out at fewer pixels, the beam reads as at every one past
// fences, iron bars, grass and chains, near and far, still and as the camera moves slowly sideways.
import { must, send } from "../blockpilot.mjs";
import { apart, cone, EVERY, frame, NONE, PLAYERS, said, see, undone, WINDOW } from "./haze-hall.mjs";
import { changeOf, errorOf, stepped } from "./motion.mjs";
import { layPad, pos, readGameLight, sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

// How far off the things are seen, in blocks: the lamp behind them stays short of 40, where beams start to fade.
const DISTANCES = [8, 24, 34];
// The most of the frame that may lie off by more than so many steps of 255.
const STEPS_OFF = 8;
// The least a beam adds somewhere, in those steps, for there to be one at all.
const LEAST_BEAM = 10;
const MOST_OFF = 0.001;
// The camera's steps sideways, about a pixel each, and the most of the frame whose error may jump by more than the
// motion check's four steps from one to the next.
const MOVES = 8;
const MOST_JUMPING = 0.001;

/** The corridor, dark and closed: its steps, its things in a row before the beams, and its cameras. */
function corridor(center) {
  const [x, y, z] = center.map(Math.floor);
  const at = (east, up, south) => [x + east, y + up, z + south];
  const fill = (from, to, block) => `server fill ${at(...from).join(" ")} ${at(...to).join(" ")} minecraft:${block}`;
  const shelves = [3, 6, 9].flatMap((up) => [fill([1, up, 0], [4, up, 0], "grass_block"),
    fill([1, up + 1, 0], [4, up + 1, 0], "short_grass")]);
  const whole = [[-13, 0, -10], [13, 13, 51]];
  return { at,
    build: [fill(...whole, "gray_concrete hollow"), fill([-10, 2, 0], [-6, 11, 0], "oak_fence"),
      fill([-4, 2, 0], [-1, 11, 0], "iron_bars"), ...shelves,
      ...[6, 8, 10].map((east) => fill([east, 2, 0], [east, 12, 0], "iron_chain"))],
    undo: [fill([-13, 0, -10], [13, 13, 20], "air"), fill([-13, 0, 21], [13, 13, 51], "air")] };
}

/** The things seen from so far off, their beam read against one at every pixel. */
function still(node, view, what) {
  must(node, see(view.camera, view.look));
  const beam = frame(node, PLAYERS);
  const read = apart(frame(node, EVERY), beam, STEPS_OFF);
  expect(apart(frame(node, NONE), beam).most >= LEAST_BEAM && read.past <= MOST_OFF, `${what}: read as at every pixel`,
    said(read));
}

/** The things as the camera moves sideways a pixel at a time: how much of the error jumps from step to step. */
function moving(node, view, what) {
  const jumped = [];
  let before;
  for (let step = 0; step <= MOVES; step++) {
    const [camera, look] = stepped(view, WINDOW[1], step);
    must(node, `camera at ${pos(camera)} look ${pos(look)}`);
    const error = errorOf(frame(node, EVERY), frame(node, PLAYERS));
    if (step > 0) {
      jumped.push(changeOf(before, error));
    }
    before = error;
  }
  const most = Math.max(...jumped.map((change) => change.jumped));
  const tile = Math.max(...jumped.map((change) => change.tile));
  expect(most <= MOST_JUMPING, `${what}, the camera moving sideways: nothing crawls`,
    `${(most * 100).toFixed(4)}% of the frame jumps at most, the worst tile by ${tile.toFixed(2)}`);
}

function checkThin(node, start) {
  const { at, build, undo } = corridor(layPad(node, start));
  const { back } = sizeWindow(node, WINDOW);
  const view = (far) => ({ camera: at(0.5, 6.5, far + 0.5), look: at(0.5, 6.5, 0.5) });
  const warm = cone("lamp", at(-11, 6.5, -4), "1,0,0");
  try {
    must(node, `cmd luminel debugline off; ${detailStep("full")}`);
    build.forEach((step) => must(node, step));
    readGameLight(node, `${warm}; wait 60t`);
    for (const far of DISTANCES) {
      still(node, view(far), `thin things ${far} blocks off`);
      moving(node, view(far), `thin things ${far} blocks off`);
    }
  } finally {
    send(node, undone(back, undo.join("; ?")));
  }
}

export const CHECKS = [
  { name: "haze-thin", needs: ["own-pass", "spot-lights", "shadows", "haze"], run: checkThin,
    about: "a beam worked out at every 4th pixel reads as at every one past fences, bars, grass and chains, near"
      + " and far, still and as the camera moves" },
];
