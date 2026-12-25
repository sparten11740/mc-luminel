// A spot light's beam in the air where a version can go wrong: how it reads the depth, blends, takes the masks, the
// shadows and the glass before it, and leaves the hand and a frame without haze alone. 1.21.11 plays the rest.
import { rmSync } from "node:fs";
import { must, send } from "../blockpilot.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import {
  apart, cone, frame, hazeHall, LAMP, NONE, PLAYERS, readHall, said, see, SPACED, undone, WINDOW,
} from "./haze-hall.mjs";
import { startsAtTheLens } from "./haze-lens.mjs";
import { heldToTruth, IMAGES } from "./haze-mask.mjs";
import { hallScenes, heldToEveryPixel } from "./haze-through.mjs";
import { loadingResources } from "./light-files.mjs";
import { PACK, writePack } from "./masks.mjs";
import { layPad, photograph, sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

// The wool in the player's hand and the air before it, as shares of the frame: x0,y0,x1,y1.
const READ = "wool=0.8,0.8,0.9,0.87 air=0.45,0.45,0.55,0.55";
// The least a beam across the view adds to the air's red, and the most to the hand's, in steps of 255.
const LEAST_IN_AIR = 20;
// More than between two readings without a beam, as the hand sways and its light flickers.
const MOST_ON_HAND = 1;
const RAISED = "30t";

const holds = (item) => `server item replace entity @p weapon.mainhand with minecraft:${item}`;

/** A beam across the player's view is drawn before the hand, which stays as it is. */
function leavesTheHand(node, { spot }) {
  const [x, y, z] = spot(0, 1, 8);
  must(node, `luminel:light clear; camera reset; server tp @p ${x} ${y} ${z} 180 0; ${holds("white_wool")}; `
    + `${cone("lamp", [x - 6, y + 1.6, z - 4], "1,0,0", { angles: "50,60" })}; wait ${RAISED}`);
  const lit = must(node, `cmd luminel beams on; wait 10t; pixels ${READ}`);
  photograph(node, "haze-hand", true);
  const without = must(node, `cmd luminel beams off; wait 10t; pixels ${READ}`);
  photograph(node, "haze-hand-without", true);
  const again = must(node, `wait 10t; pixels ${READ}`);
  must(node, `cmd luminel beams on; ${holds("air")}; luminel:light clear`);
  const more = (part) => lit[part].r - without[part].r;
  const alone = Math.abs(again.wool.r - without.wool.r);
  expect(more("air") >= LEAST_IN_AIR && Math.abs(more("wool")) <= alone + MOST_ON_HAND, "a beam across the view leaves"
    + " the hand before it alone", `the air's red +${more("air").toFixed(1)}, the hand's ${more("wool").toFixed(1)}, `
    + `and ${alone.toFixed(1)} from one reading without a beam to the next`);
}

/**
 * A wall hides the beam behind it, with the chunk borders shown too, before which the game empties its depth from
 * 1.21.11 on: round the player's chunk, wherever the camera is. Before, the wall hides them as well.
 */
function hiddenByAWall(node, { lamp, side, spot, fill }) {
  const wall = [[-17, 1, 8], [17, 18, 8]];
  must(node, `server tp @p ${spot(0, 1, 0).join(" ")}; ${LAMP(lamp)}; ${fill(...wall, "stone")}; `
    + `luminel:borders on; ${see(...side, "80t")}`);
  const [lit, without] = [frame(node, PLAYERS, "borders"), frame(node, NONE)];
  must(node, "luminel:borders off; wait 5t");
  const plain = apart(without, frame(node, NONE));
  must(node, fill(...wall, "air"));
  const seen = apart(without, lit);
  const shown = plain.most > LEAST_IN_AIR || !minecraftAtLeast(node, "1.21.11");
  expect(shown && seen.most === 0, "a wall hides the beam behind it with chunk borders shown too",
    `${said(seen)}; the borders alone: ${said(plain)}`);
}

function checkPort(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { back } = sizeWindow(node, WINDOW);
  const folder = writePack(node, IMAGES);
  const unhazed = `luminel:light clear; ${LAMP(hall.lamp, 0)}; ${see(...hall.side, "80t")}`;
  try {
    must(node, `cmd luminel debugline off; ${hall.build}; ${detailStep("full")}`);
    readHall(node, hall);
    must(node, unhazed);
    const before = frame(node, PLAYERS);
    expect(must(node, SPACED).beams === 0, "a lamp without haze has no beam", "");
    // Before any image is there: past glass a beam takes the shader that reads the masks too. Each loads the resources
    // twice, so the beams' shaders too.
    heldToTruth(node, hall, ["plain", "pane"]);
    loadingResources(node, `luminel:packs on ${PACK}`);
    heldToTruth(node, hall, ["emblem"]);
    heldToEveryPixel(node, hall, hallScenes(hall), "", ["edge", "bars", "searchlight"]);
    hiddenByAWall(node, hall);
    startsAtTheLens(node, hall);
    leavesTheHand(node, hall);
    must(node, unhazed);
    const after = apart(before, frame(node, PLAYERS));
    expect(after.most === 0, "a frame without haze is the same before and after the beams", said(after));
    const { most } = apart(frame(node, NONE), frame(node, PLAYERS));
    expect(most === 0, "and the same with beams turned off", `${most} steps at most`);
  } finally {
    send(node, `?luminel:borders off; ?${holds("air")}; ?luminel:packs off ${PACK}; ${undone(back, hall.clear)}`);
    rmSync(folder, { recursive: true, force: true });
  }
}

export const CHECKS = [
  { name: "haze-port", needs: ["own-pass", "spot-lights", "shadows"], run: checkPort,
    about: "a beam in the air reads as at every place, through a mask, glass, bars and water, stays behind a wall,"
      + " starts at its lamp's lens and leaves the hand and a frame without haze alone" },
];
