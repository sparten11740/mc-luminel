// A beam in the air behind what is clear with improved transparency, from 26.3 on: rain leaves no dark streaks in it,
// before a wall as over a lake, itself clear, and a player and water let no more of it through than they are clear.
import { must, send } from "../blockpilot.mjs";
import { added, cone, see, undone, WINDOW } from "./haze-hall.mjs";
import { sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

// How far the camera stands before the beam and how far things do, in blocks, and how high all of them are.
const CAMERA_OFF = 15;
const THINGS_OFF = 6;
const HIGH = 5;
// How many pixels each way a reading takes round its place.
const HALF_READ = 6;
// The least the bare beam adds where rain is looked for, in steps of 255; the share of it a streak is to leave, and the
// share of the beam where streaks may leave less, their drops one over another.
const IN_BEAM = 24;
const LEAST_THROUGH_RAIN = 1 / 4;
const MOST_HOLES = 0.05;
// The most a beam adds to a player before it, in steps of 255, and the most of it that shows through water; and the
// least the bare beam adds where they stand.
const MOST_ON_PLAYER = 2;
const MOST_THROUGH = 1 / 4;
const LEAST_BARE = 8;

/** What the haze adds in the mean of the channels round a place so far east and up, THINGS_OFF before the beam. */
function addedAt(more, [east, up]) {
  const block = WINDOW[1] / 2 / ((CAMERA_OFF - THINGS_OFF) * Math.tan(35 * Math.PI / 180));
  const [x, y] = [Math.round(WINDOW[0] / 2 + east * block), Math.round(WINDOW[1] / 2 - (up - HIGH) * block)];
  const width = WINDOW[0] / more.length;
  let [sum, count] = [0, 0];
  for (let row = y - HALF_READ; row <= y + HALF_READ; row++) {
    for (let column = x - HALF_READ; column <= x + HALF_READ; column++) {
      const at = (row * width + column % width) * 3;
      sum += [0, 1, 2].reduce((total, c) => total + more[Math.floor(column / width)][at + c], 0);
      count += 3;
    }
  }
  return sum / count;
}

/** The share of the bare beam's pixels where it adds less than LEAST_THROUGH_RAIN of that. */
function holes(bare, more) {
  let [dark, pixels] = [0, 0];
  bare.forEach((part, index) => {
    for (let at = 0; at < part.length; at += 3) {
      if (part[at] >= IN_BEAM) {
        pixels++;
        dark += more[index][at] < part[at] * LEAST_THROUGH_RAIN ? 1 : 0;
      }
    }
  });
  return dark / pixels;
}

/** A player and water before the beam let no more of it through than they are clear. */
function hidesAsOpaque(bare, things, how) {
  for (const [name, place, most] of [["a player", [-5.5, HIGH + 0.2], () => MOST_ON_PLAYER],
    ["water", [1.5, HIGH + 0.4], (whole) => whole * MOST_THROUGH]]) {
    const [seen, whole] = [addedAt(things, place), addedAt(bare, place)];
    expect(whole >= LEAST_BARE && seen <= most(whole), `${name} hides the beam behind as it is opaque${how}`,
      `${seen.toFixed(1)} steps of 255, the bare beam ${whole.toFixed(1)}`);
  }
}

function checkClear(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const at = (east, up, south) => [x + east, y + up, z + south];
  const fill = (from, to, name) => `server fill ${at(...from).join(" ")} ${at(...to).join(" ")} minecraft:${name}`;
  const floor = [[-20, -1, -20], [20, -1, 12]];
  const wall = [[-20, 0, -14], [20, 14, -14]];
  const { back } = sizeWindow(node, WINDOW);
  const shown = (name) => {
    must(node, "server tick freeze; wait 10t");
    const more = added(node, name);
    must(node, "server tick unfreeze");
    return more;
  };
  const bareIn = (name, view) => {
    must(node, `server weather clear; luminel:light clear; ${see(...view)}; `
      + `${cone("lamp", at(-12, HIGH, 0.5), "1,0,0", { angles: "16,20" })}; wait 160t`);
    return shown(`clear-${name.replace(" ", "-")}`);
  };
  const rainIn = (name, bare) => {
    must(node, "server weather rain 100000; wait 160t");
    const dark = holes(bare, shown(`clear-${name.replace(" ", "-")}-rain`));
    expect(dark <= MOST_HOLES, `rain leaves no dark streaks in a beam before ${name}`,
      `${(dark * 100).toFixed(2)}% of the beam under a quarter of it`);
  };
  try {
    must(node, `cmd luminel debugline off; ${detailStep("full")}; option improvedTransparency true; `
      + `${fill(...floor, "water")}; server gamemode creative @p; server tp @p ${at(0, 0, 30).join(" ")}`);
    rainIn("a lake", bareIn("a lake", [at(0, 13, 9), at(0, HIGH, 0.5)]));
    must(node, `${fill(...floor, "gray_concrete")}; ${fill(...wall, "gray_concrete")}`);
    const bare = bareIn("a wall", [at(0, HIGH, CAMERA_OFF + 0.5), at(0, HIGH, 0.5)]);
    rainIn("a wall", bare);
    must(node, `server weather clear; ${fill([-6, HIGH - 2, THINGS_OFF], [-6, HIGH - 2, THINGS_OFF], "barrier")}; `
      + `${fill([0, HIGH - 2, THINGS_OFF - 1], [2, HIGH + 1, THINGS_OFF + 1], "barrier")}; `
      + `${fill([1, HIGH - 1, THINGS_OFF], [1, HIGH + 1, THINGS_OFF], "water")}; `
      + `server tp @p ${at(-5.5, HIGH - 1, THINGS_OFF + 0.5).join(" ")} 0 0; wait 160t`);
    hidesAsOpaque(bare, shown("clear-things"), "");
    must(node, "luminel:translucents off; wait 10t");
    hidesAsOpaque(bare, shown("clear-things-unlit"), ", without the second pass too");
  } finally {
    send(node, "?luminel:translucents on; ?option reset; ?server tick unfreeze; ?server weather clear; "
      + undone(back, `${fill([-20, 0, -14], [20, 14, 10], "air")}; ?${fill(...floor, "stone")}`));
  }
}

export const CHECKS = [
  { name: "haze-clear", needs: ["own-pass", "spot-lights", "clear-told"], run: checkClear,
    about: "with improved transparency rain, a player and water hide as much of a beam behind them as they are opaque,"
      + " whatever lies behind it" },
];
