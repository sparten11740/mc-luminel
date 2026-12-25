// The check of an image's edge from afar: a bat over bars, read at half detail against the same frame shaded whole, as
// the camera steps by parts of a pixel: how much of its contrast is left and how far each edge wanders. It holds how
// sharp the shader reads the images (LUMINEL_MASK_SHARPER): sharper wanders more, softer closes the gaps.
import { must, send } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import { frameAt } from "./detail.mjs";
import { ANGLE, BAT, LAMP_OFF, lamp, onSurface, outlined, shaded, SIDE, withScene } from "./masks.mjs";
import { stepped } from "./motion.mjs";
import { photograph, pos, sizeWindow } from "./pad.mjs";
import { expect } from "./run.mjs";

const BAR = 8;
const BARS = [200, 244];
const AWAY = 30;
const STEPS = 6;
const WINDOW = [1920, 1080];
// An edge is a place brightness changes by at least so much within its span, 0-255, and moves by at most so many
// pixels; the span's half width and how far apart the rows read lie, in pixels.
const LEAST_SPAN = 40;
const REACH = 3;
const SPAN = 5;
const EVERY = 5;
// What half detail must leave: of the contrast, in the middle edge and all but 5%, the edges lost, and the wander, in
// pixels, all but 5% stay within.
const LEAST = { edges: 1000, contrast: 0.9, contrast5: 0.5 };
const MOST = { lost: 0.1, wander95: 1 };

/** The bat over the bars, dark on white. */
const batPng = () => shaded((x, y) => {
  const bar = y >= BARS[0] && y < BARS[1] && x >= BAR && x < SIDE - BAR && Math.floor(x / BAR) % 2 === 0;
  return !bar && !outlined(BAT, x, y, -0.1);
});

const luma = (bytes, at) => 0.2126 * bytes[at] + 0.7152 * bytes[at + 1] + 0.0722 * bytes[at + 2];
const quantile = (values, share) => values.slice().sort((a, b) => a - b)[Math.floor(values.length * share)] ?? NaN;

/** Where a row crosses a level nearest a pixel, rising or falling, to a part of a pixel; null for nowhere near. */
function crossing(row, level, near, up) {
  let best = null;
  for (let x = near - REACH - 1; x <= near + REACH; x++) {
    if (up ? row[x] <= level && row[x + 1] > level : row[x] >= level && row[x + 1] < level) {
      const at = x + (level - row[x]) / (row[x + 1] - row[x]);
      best = best === null || Math.abs(at - near) < Math.abs(best - near) ? at : best;
    }
  }
  return best;
}

/** The edges along a row of the frame shaded whole, against the same row of another: how far off and what contrast. */
function edgesOf(whole, other, found) {
  for (let x = SPAN + 1; x < whole.length - SPAN - 2; x++) {
    const rise = (at) => whole[at + 1] - whole[at - 1];
    const steepest = Math.abs(rise(x)) > Math.abs(rise(x - 1)) && Math.abs(rise(x)) >= Math.abs(rise(x + 1));
    const [span, there] = [whole, other].map((row) => row.subarray(x - SPAN, x + SPAN + 1))
      .map((cut) => [Math.min(...cut), Math.max(...cut)]);
    if (!steepest || span[1] - span[0] < LEAST_SPAN || Math.abs(rise(x)) < LEAST_SPAN / 4) {
      continue;
    }
    const level = (span[0] + span[1]) / 2;
    const [mine, its] = [whole, other].map((row) => crossing(row, level, x, rise(x) > 0));
    if (mine === null || its === null || Math.abs(its - mine) > REACH) {
      found.lost++;
    } else {
      found.edges.push({ off: its - mine, up: rise(x) > 0, contrast: (there[1] - there[0]) / (span[1] - span[0]) });
    }
  }
}

/** Reads the edges of the image, so many pixels wide round the frame's middle, along rows and columns. */
function readEdges(whole, other, wide, found) {
  const total = whole.reduce((sum, part) => sum + part.width, 0);
  const row = (parts, y) => Float32Array.from(parts.flatMap(({ bytes, width, channels }) =>
    Array.from({ length: width }, (_, x) => luma(bytes, (y * width + x) * channels))));
  const [left, top] = [total, whole[0].height].map((size) => Math.floor((size - wide) / 2));
  const [mine, its] = [whole, other].map((parts) => Array.from({ length: wide }, (_, y) =>
    row(parts, top + y).subarray(left, left + wide)));
  for (let at = 0; at < wide; at += EVERY) {
    edgesOf(mine[at], its[at], found);
    edgesOf(...[mine, its].map((rows) => Float32Array.from(rows, (one) => one[at])), found);
  }
}

function checkEdge(node, start) {
  withScene(node, start, ({ wall }) => {
    const { display, back } = sizeWindow(node, WINDOW);
    try {
      const middle = onSurface(wall, [0.5, 0.5]);
      const view = { camera: [middle[0] + 0.4, middle[1] - 0.3, middle[2] + AWAY], look: middle };
      must(node, `${lamp(wall, "luminel_test:textures/mask/bat.png")}; camera at ${pos(view.camera)} look `
        + `${pos(view.look)}; wait 60t; luminel:pause on`);
      const aBlock = display.height / (2 * Math.tan(35 * Math.PI / 180) * AWAY);
      const wide = Math.ceil(2 * LAMP_OFF * Math.tan(ANGLE * Math.PI / 180) * aBlock) + 4 * SPAN;
      const found = { edges: [], lost: 0 };
      for (let step = 0; step < STEPS; step++) {
        const [camera, look] = stepped(view, display.height, step);
        must(node, `camera at ${pos(camera)} look ${pos(look)}`);
        sleep(0.3);
        const whole = frameAt(node, "full");
        if (step === 0) {
          photograph(node, "mask-edge-full");
        }
        readEdges(whole, frameAt(node, "half"), wide, found);
        if (step === 0) {
          photograph(node, "mask-edge-half");
        }
      }
      const { edges } = found;
      const middles = [true, false].map((up) => quantile(edges.filter((edge) => edge.up === up).map(({ off }) => off),
        0.5));
      const wander = quantile(edges.map(({ off, up }) => Math.abs(off - middles[up ? 0 : 1])), 0.95);
      const contrast = [0.5, 0.05].map((share) => quantile(edges.map((edge) => edge.contrast), share));
      const lost = found.lost / (edges.length + found.lost);
      expect(edges.length >= LEAST.edges && contrast[0] >= LEAST.contrast && contrast[1] >= LEAST.contrast5
        && lost <= MOST.lost && wander <= MOST.wander95,
        `from ${AWAY} blocks an image at half detail keeps its edges and its gaps`,
        `${edges.length} edges, ${(lost * 100).toFixed(1)}% lost; contrast left ${contrast[0].toFixed(2)}, 5% `
          + `${contrast[1].toFixed(2)}; 95% wander within ${wander.toFixed(2)} px`);
    } finally {
      send(node, `?luminel:pause off; ?${back}`);
    }
  }, { bat: batPng() });
}

export const CHECKS = [
  { name: "mask-edge", needs: ["drawing", "own-shading", "spot-lights"], run: checkEdge,
    about: "an image's edges at half detail from 30 blocks: contrast left and how far they wander" },
];
