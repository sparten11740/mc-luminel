// The check of the render pass Fabric API hands other mods: the game's own is closed once Luminel has drawn.
import { must, send } from "../blockpilot.mjs";
import { addLight, layPad, LIGHT_HEIGHT, over, SETTLE } from "./pad.mjs";
import { expect } from "./run.mjs";

// The moments luminel:passes uses it at.
const MOMENTS = ["features", "before_terrain", "after_terrain", "end_main"];

/** Holds the pass to be open at every moment of the frames drawn after a step. */
function checkOpen(node, step, when) {
  const said = must(node, `${step}; wait ${SETTLE}; luminel:passes; wait ${SETTLE}; luminel:passes`);
  expect(MOMENTS.every((moment) => said[moment] === "open"), `${when} other mods are handed an open render pass`,
    MOMENTS.map((moment) => `${moment} ${said[moment] ?? "not told"}`).join(", "));
}

function checkPasses(node, start) {
  const original = must(node, "option improvedTransparency").value;
  const light = addLight("passes", over(layPad(node, start), LIGHT_HEIGHT), "red");
  try {
    checkOpen(node, `option improvedTransparency off; ${light}`, "with a light");
    checkOpen(node, "option improvedTransparency on", "with a light and improved transparency");
  } finally {
    send(node, `?option improvedTransparency ${original}; ?luminel:light clear`);
  }
}

export const CHECKS = [
  { name: "other-passes", needs: ["drawing", "own-pass", "open-pass"], run: checkPasses,
    about: "the render pass Fabric API hands other mods from 26.4 is open at each moment once a light is drawn" },
];
