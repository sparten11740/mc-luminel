// The foliage scene: a field of ferns and flowers before a hedge, lit by a grid of lights and seen low across it: small
// textured surfaces at every angle, where the light spread from the pixels a light detail keeps strays the most.
import { must, send } from "../blockpilot.mjs";
import { addLight, fillBlocks, layPad, onPad, over, PAD_HALF, pos, SETTLE } from "./pad.mjs";
import { detailStep, RUN } from "./run.mjs";

// The plants, a row of the field each, west to east and over again; none has a moving texture.
const PLANTS = ["fern", "poppy", "cornflower", "fern", "oxeye_daisy", "dandelion", "fern", "azure_bluet"];
const HEDGE = "oak_leaves[persistent=true]";
const HEDGE_HIGH = 3;
// The lights: so many each way, so far apart and high, in blocks, and their colors in turn.
const LIGHTS_ACROSS = 4;
const LIGHTS_APART = 4;
const LIGHTS_HIGH = 1.6;
const LIGHTS_REACH = 6;
const COLORS = ["ff5040", "40a0ff", "ffd060", "60ff80", "ffffff"];
export const FOLIAGE_LIGHTS = LIGHTS_ACROSS * LIGHTS_ACROSS;
// The camera over the field's south edge, looking at a point so far north of the middle, and their heights, in blocks.
const CAMERA_HIGH = 1.8;
const LOOK_NORTH = 2;
const LOOK_HIGH = 0.4;

/**
 * Grows the field north of the start, has `read` do its readings with where the camera is and looks and the step
 * lighting it, unlit so far, then clears it away.
 */
export function withFoliage(node, start, read) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const [west, north, east, south] = [x - PAD_HALF, z - PAD_HALF, x + PAD_HALF, z + PAD_HALF];
  const camera = over(onPad(center, 0, PAD_HALF), CAMERA_HIGH);
  const look = over(onPad(center, 0, -LOOK_NORTH), LOOK_HIGH);
  const first = -LIGHTS_APART * (LIGHTS_ACROSS - 1) / 2;
  const lights = Array.from({ length: FOLIAGE_LIGHTS }, (_, at) => {
    const [across, down] = [at % LIGHTS_ACROSS, Math.floor(at / LIGHTS_ACROSS)];
    return addLight(`leaf${at}`, over(onPad(center, first + LIGHTS_APART * across, first + LIGHTS_APART * down),
      LIGHTS_HIGH), COLORS[at % COLORS.length], LIGHTS_REACH);
  });
  try {
    fillBlocks(node, `${west} ${y - 1} ${north} ${east} ${y - 1} ${south}`, "grass_block");
    fillBlocks(node, `${west} ${y} ${north} ${east} ${y + HEDGE_HIGH - 1} ${north}`, HEDGE);
    for (let at = west; at <= east; at++) {
      fillBlocks(node, `${at} ${y} ${north + 1} ${at} ${y} ${south}`, PLANTS[(at - west) % PLANTS.length]);
    }
    must(node, `luminel:light clear; camera at ${pos(camera)} look ${pos(look)}; wait ${SETTLE}`);
    read({ camera, look, light: lights.join("; ") });
  } finally {
    send(node, `?luminel:light clear; ?${detailStep(RUN.detail)}; ?camera reset`);
    send(node, `?server fill ${west} ${y} ${north} ${east} ${y + HEDGE_HIGH - 1} ${south} minecraft:air`);
    send(node, `?server fill ${west} ${y - 1} ${north} ${east} ${y - 1} ${south} minecraft:white_concrete`);
  }
}
