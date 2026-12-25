// A beam in the air seen through stained glass and water: before them whole, behind them dimmed and not cut off, the
// same with Fancy and Fabulous graphics; held at a pane's edge and past bars to every pixel's.
import { must, send } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import {
  apart, cone, EVERY, frame, hazeHall, NONE, PLAYERS, readHall, said, see, shot, undone, WINDOW,
} from "./haze-hall.mjs";
import { withShader } from "./light-files.mjs";
import { layPad, pos, sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

const BLUE = "3060ff";
// The most of the frame that may lie past 8 steps off every pixel's at every 4th, at a pane's edge and with bars both
// before and behind the pane.
const MOST_AT_EDGE = 0.001;
const MOST_PAST_BARS = 0.002;
// The most steps of 255 two frames may lie apart at a pixel that is not counted, and the least a beam behind a pane
// adds 6 blocks off its lamp.
const STEPS_OFF = 8;
const LEAST_BEHIND = 10;
// How far apart, in steps of 255, what the haze adds on a pane may lie with Fancy and Fabulous graphics, and the share
// of the pane that may lie further: its own frame lines and edges.
const MOST_APART = 8;
const MOST_SHARE_APART = 0.001;
// A window at whose height beams are worked out at every 3rd pixel, and how long the water takes to stand still.
const ODD_WINDOW = [1440, 810];
const FROZEN_SECONDS = 1;
// The depths read one by one, as where the driver has no GL_ARB_texture_gather.
const UNGATHERED = { pack: "luminel-haze-ungathered", file: "haze_depths.glsl", from: "#ifdef LUMINEL_GATHERS",
  to: "#ifdef LUMINEL_TEST_NEVER" };

/** What the haze adds to a frame's pixels, a channel after another, part by part. */
function added(node, name) {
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

/** The red the haze adds so many blocks to the right of and above the middle of a view from 16 blocks off. */
function redAt(added, [right, up]) {
  const [width, height] = [WINDOW[0] / added.length, WINDOW[1]];
  const block = height / 2 / (16 * Math.tan(35 * Math.PI / 180));
  const [x, y] = [Math.round(WINDOW[0] / 2 + right * block), Math.round(height / 2 - up * block)];
  return added[Math.floor(x / width)][(y * width + x % width) * 3];
}

/** The scenes in the hall, each what it builds and takes away, its lights and its camera. */
export function hallScenes({ spot, fill, side }) {
  const glow = `luminel:light add glow ${pos(spot(0, 16, 12))} color=ffffff reach=18 intensity=0.5`;
  const beam = cone("lamp", spot(-14, 11, 0.5), "1,0,0");
  const pane = fill([-10, 4, 6], [2, 17, 6], "blue_stained_glass");
  const bars = (south) => fill([-8, 4, south], [6, 17, south], "iron_bars");
  const pool = fill([-17, 1, -17], [17, 7, 17], "water");
  const above = [spot(0, 14, 14), spot(-2, 7, 0.5)];
  return {
    edge: { build: [pane], lights: [beam, glow], view: side },
    bars: { build: [pane, bars(8), bars(4)], lights: [beam, glow], view: side },
    colors: { build: [pane], view: side, lights: [cone("lamp", spot(-14, 11, 0.5), "1,0,0", { color: BLUE }),
      cone("near", spot(6, 11, 9.5), "-1,0,0"), glow] },
    searchlight: { build: [pool], lights: [cone("lamp", spot(-12, 15, 0.5), "0.75,-0.65,0"), glow], view: above },
  };
}

function atScene(node, hall, { build, lights, view }, read) {
  build.forEach((step) => must(node, step));
  must(node, `luminel:light clear; ${lights.join("; ")}; ${see(...view, "100t")}`);
  try {
    read();
  } finally {
    send(node, `?${hall.fill([-17, 1, -17], [17, 18, 17], "air")}; ?luminel:light clear; wait 20t`);
  }
}

/** Holds the pane's edge and the bars to every pixel's, and keeps what the haze adds there and to two beams' colors. */
export function heldToEveryPixel(node, hall, scenes, mode, names = ["edge", "bars", "colors"]) {
  const read = {};
  for (const [name, most] of [["edge", MOST_AT_EDGE], ["bars", MOST_PAST_BARS], ["colors", null],
    ["searchlight", MOST_PAST_BARS]].filter(([scene]) => names.includes(scene))) {
    atScene(node, hall, scenes[name], () => {
      const beams = apart(frame(node, NONE), frame(node, PLAYERS));
      expect(beams.most >= LEAST_BEHIND, `${name}${mode}: there is a beam`, said(beams));
      if (most !== null) {
        const seen = apart(frame(node, EVERY), frame(node, PLAYERS), STEPS_OFF);
        expect(seen.past <= most, `${name}${mode}: a beam through a pane reads as at every pixel`, said(seen));
      }
      read[name] = added(node, `${name}${mode}`);
      if (name === "edge") {
        const behind = redAt(read.edge, [-8, 0]);
        expect(behind >= LEAST_BEHIND, `the beam shows through the pane before it${mode}`, `${behind} steps of red`);
      }
    });
  }
  return read;
}

/** How far what the haze adds lies apart between two readings: the most, and the share past MOST_APART. */
function between(first, second) {
  let [most, past, pixels] = [0, 0, 0];
  first.forEach((more, part) => {
    for (let at = 0; at < more.length; at += 3) {
      const by = Math.max(...[0, 1, 2].map((c) => Math.abs(more[at + c] - second[part][at + c])));
      most = Math.max(most, by);
      past += by > MOST_APART ? 1 : 0;
      pixels++;
    }
  });
  return { most, past: past / pixels };
}

/** Two frames of a beam over still water are the same. */
function holdsStill(node, hall, scenes, mode) {
  atScene(node, hall, scenes.searchlight, () => {
    // Pausing the game leaves water flowing; freezing its ticks does not.
    must(node, "server tick freeze");
    sleep(FROZEN_SECONDS);
    const seen = apart(shot(node), shot(node));
    send(node, "?server tick unfreeze");
    expect(seen.most === 0, `two frames of a beam over still water are the same${mode}`, said(seen));
  });
}

/** The bars before and behind the pane read the same with their depths gathered four at a time and read one by one. */
function sameUngathered(node, hall, scenes) {
  atScene(node, hall, scenes.bars, () => {
    for (const window of [WINDOW, ODD_WINDOW]) {
      sizeWindow(node, window);
      const gathered = frame(node, PLAYERS);
      withShader(node, UNGATHERED, () => {
        const seen = apart(gathered, frame(node, PLAYERS));
        expect(seen.most === 0, `${window[1]} pixels high: the depths read one by one give the same picture`,
          said(seen));
      });
    }
    sizeWindow(node, WINDOW);
  });
}

function checkThrough(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { back } = sizeWindow(node, WINDOW);
  const scenes = hallScenes(hall);
  try {
    must(node, `cmd luminel debugline off; ${detailStep("full")}; ${hall.build}`);
    readHall(node, hall);
    const fancy = heldToEveryPixel(node, hall, scenes, "");
    sameUngathered(node, hall, scenes);
    holdsStill(node, hall, scenes, "");
    send(node, "?option graphicsMode 2; ?option improvedTransparency true; wait 100t");
    expect(must(node, "luminel:status").shader_transparency === true, "Fabulous graphics are on", "");
    const fabulous = heldToEveryPixel(node, hall, scenes, "-fabulous");
    holdsStill(node, hall, scenes, "-fabulous");
    for (const name of Object.keys(fancy)) {
      const { most, past } = between(fancy[name], fabulous[name]);
      expect(past <= MOST_SHARE_APART, `${name}: the haze adds as much with Fancy graphics as with Fabulous`,
        `${(past * 100).toFixed(4)}% of the frame past ${MOST_APART} steps apart, ${most} at most`);
    }
  } finally {
    send(node, `?option reset; ?server tick unfreeze; ${undone(back, hall.clear)}`);
  }
}

export const CHECKS = [
  { name: "haze-through", needs: ["own-pass", "spot-lights", "shadows", "haze"], run: checkThrough,
    about: "a beam behind stained glass or water shows dimmed, alike with Fancy and Fabulous graphics, and at a pane's"
      + " edge and past bars as at every pixel" },
];
