// The checks under a shader pack: no light drawn by default, and a pack declaring Luminel's contract
// (docs/shader-packs.md) drawing the lights itself, through its own fog and bloom.
import { must } from "../blockpilot.mjs";
import {
  addLight, change, CONTROL_OFF, layPad, LIGHT_HEIGHT, LIT, onPad, over, photograph, pos, read, SETTLE, STILL,
  tellStatus,
} from "./pad.mjs";
import { expect, INSIDE_PACK } from "./run.mjs";

// The blocks a chunk spans, by which the game's render distance counts.
const CHUNK = 16;
// The fog check's far look at a red pool, as a share of the render distance, where every pack's distance fog has
// closed in; and the most of its near tint the pool may keep there (drawn over the pack's picture it keeps it whole).
const FOG_SHARE = 0.99;
const FOGGED_KEEPS = 0.5;
// The bloom check's red strip, lying on the pad along x, so that its bright line blooms past its reach where the bright
// middle of a light falling off as fast as since 19 November is too small to: its height over the pad, half length
// and reach; how far south of its middle the check reads, past that reach; and the least the pack's bloom must raise
// that spot's redness. In blocks.
const BLOOM_HEIGHT = 1 / 32;
const BLOOM_HALF = 3;
const BLOOM_REACH = 2;
const BLOOM_OFF = 2.5;
const SPILLED = 8;

/** Under a pack declaring the contract the pack draws the lights itself, by default and asked to draw over packs. */
function packDrawsItself(node, centre, before) {
  const spots = { lit: centre };
  const lit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const byDefault = must(node, "luminel:status");
  const asked = must(node, `luminel:shaderpacks draw; wait ${SETTLE}; luminel:status`);
  const rise = change(before, lit, "lit", "r");
  expect(byDefault.backend === INSIDE_PACK && byDefault.drawing && asked.backend === INSIDE_PACK && rise >= LIT,
    "under a shader pack declaring Luminel's contract the pack draws the lights itself, by default and asked to draw"
      + " over packs",
    `by default ${byDefault.backend}, drawing ${byDefault.drawing}, a red light +${rise}; asked to draw over packs `
      + `${asked.backend}`);
}

function checkPacks(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const before = read(node, "luminel:shaderpacks skip", spots);
  if (must(node, "luminel:status").available === INSIDE_PACK) {
    packDrawsItself(node, centre, before);
    return;
  }
  const hidden = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const standing = must(node, "luminel:status");
  const drawn = read(node, "luminel:shaderpacks draw", spots);
  const [unseen, seen] = [change(before, hidden, "lit", "r"), change(before, drawn, "lit", "r")];
  expect(!standing.drawing && standing.available === "none" && Math.abs(unseen) < STILL && seen >= LIT,
    "under a shader pack no light is drawn by default, and asked for, it is drawn over the pack's picture",
    `by default drawing ${standing.drawing}, available ${standing.available}, a red light moved its spot ${unseen}; `
      + `asked for, +${seen}`);
}

function checkContract(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre, control: onPad(centre, 0, CONTROL_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const status = must(node, "luminel:status");
  tellStatus(node);
  photograph(node, "contract-pad-red");
  const [rise, control] = [change(before, lit, "lit", "r"), change(before, lit, "control", "r")];
  expect(status.backend === INSIDE_PACK && status.drawing && rise >= LIT && Math.abs(control) < STILL,
    "a pack declaring Luminel's contract draws the lights itself: a red light tints the pad under it, not past its"
      + " reach",
    `backend ${status.backend}, drawing ${status.drawing}; tint under it +${rise}, past its reach ${control}`);
}

/** How far the game draws, in blocks: its render distance in chunks, as Blockpilot reads the option. */
export function renderDistance(node) {
  return Number(must(node, "option renderDistance").value) * CHUNK;
}

function checkFog(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const height = Math.round(FOG_SHARE * renderDistance(node));
  const nearBefore = read(node, "", spots);
  const nearLit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const farLit = read(node, `camera at ${pos(over(centre, height))} look ${pos(centre)}`, spots);
  photograph(node, "contract-pad-red-far");
  const farBefore = read(node, "luminel:light remove red", spots);
  const [near, far] = [change(nearBefore, nearLit, "lit", "r"), change(farBefore, farLit, "lit", "r")];
  expect(near >= LIT && far <= FOGGED_KEEPS * near,
    `a red pool seen through the pack's fog from ${height} blocks keeps at most half the tint it shows near`,
    `near +${near}, from ${height} blocks +${far}`);
}

function checkBloom(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre, beside: onPad(centre, 0, BLOOM_OFF) };
  const ends = [-BLOOM_HALF, BLOOM_HALF].map((east) => pos(over(onPad(centre, east), BLOOM_HEIGHT)));
  const before = read(node, "", spots);
  const lit = read(node, `luminel:light add red ${ends.join(" ")} colour=red reach=${BLOOM_REACH} facing=0,1,0`,
    spots);
  const [strip, spill] = [change(before, lit, "lit", "r"), change(before, lit, "beside", "r")];
  expect(strip >= LIT && spill >= SPILLED,
    "a red strip blooms through the pack: the pad beside it, past the light's reach, turns red",
    `under the strip +${strip}, ${BLOOM_OFF} blocks off +${spill}`);
}

export const CHECKS = [
  { name: "packs", smoke: true, needs: ["shader-pack"], run: checkPacks,
    about: "under a shader pack no light is drawn by default, and asked for, it is drawn over the pack's picture" },
  { name: "contract", smoke: true, needs: ["contract"], run: checkContract,
    about: "a shader pack declaring Luminel's contract draws the lights itself, tinting the pad under each" },
  { name: "fog", needs: ["contract"], run: checkFog,
    about: "inside a pack, a far red pool is thinned by the pack's fog" },
  { name: "bloom", needs: ["contract", "pack-bloom"], run: checkBloom,
    about: "inside a pack, a red strip's light blooms onto the pad beside it" },
];
