// Spot lights reaching up to 96 blocks: kept behind walls wherever the camera is, as they turn, as their reach changes
// and as the blocks before them do, and leaving an ordinary lamp the room for its shadows.
import { must, mustAll, send } from "../blockpilot.mjs";
import { apart, see, shot, WINDOW } from "./haze-hall.mjs";
import { pos, sizeWindow } from "./pad.mjs";
import { expect } from "./run.mjs";

// How much brighter a place behind a wall may read than it does once all has settled, 0 to 255, and the least a lamp
// adds to a place it lights.
const NOISE = 2;
const LIT = 30;
// The middle of the picture, where each scene has the place it is about.
const MIDDLE = "pixels middle=0.48,0.48,0.52,0.52";
const SETTLED = "wait 40t";
// How long a change is watched, in ticks, and how many lamps are past the room there is.
const WATCHED = 12;
const TOO_MANY = 20;

const bright = (node) => must(node, `${SETTLED}; ${MIDDLE}`).middle.luma;

/** The middle of the picture a tick at a time from right after those steps. */
function watched(node, steps) {
  const reads = Array.from({ length: WATCHED }, () => `wait 1t; ${MIDDLE}`);
  return mustAll(node, `${steps}; ${reads.join("; ")}`).filter((step) => step.middle).map((step) => step.middle.luma);
}

const far = (at, aim, { cone = "12,28", reach = "far=96", count = 60, name = "far", more = "" } = {}) =>
  `luminel:light add ${name} ${pos(at)} color=ffffff aim=${aim} cone=${cone} ${reach} count=${count} ${more}`;

/** A lamp in a closed room 60 blocks off, aimed at the camera, changes nothing, from beside it nor from afar. */
function staysInItsRoom(node, { at, fill }) {
  const [a, b] = [[57, 0, -3], [63, 6, 3]];
  must(node, `${fill(a, b, "stone hollow")}; wait 20t; server tick freeze`);
  for (const [where, camera, look] of [["beside the camera", at(0, 2, 0), at(12, 0, 0)],
    ["round the room, 70 blocks off", at(0, 30, 0), at(60, 0, 0)]]) {
    must(node, `luminel:light clear; ${see(camera, look)}; ${SETTLED}`);
    const without = shot(node);
    must(node, `${far(at(60.5, 2.5, 0.5), "-1,0,0", { more: "haze=0.5" })}; ${SETTLED}`);
    const { most } = apart(without, shot(node));
    expect(most === 0, `a far lamp in a closed room lights nothing ${where}`, `${most} steps of 255 at most`);
  }
  must(node, `server tick unfreeze; ${fill(a, b, "air")}`);
}

/** A wall 60 blocks off, built in a lamp's cone and broken, is seen by its light; so is the lamp's successor. */
function seesBlocksChange(node, { at, fill }) {
  const [a, b] = [[60, 0, -12], [60, 16, 12]];
  must(node, `luminel:light clear; ${see(at(0, 4, 0), at(30, 0, 0))}`);
  const dark = bright(node);
  const lamp = far(at(75.5, 8.5, 0.5), "-1,-0.15,0");
  const adds = (step) => {
    must(node, step);
    return bright(node) - dark;
  };
  const [lit, walled, broken] = [lamp, fill(a, b, "stone"), fill(a, b, "air")].map(adds);
  const next = adds(`luminel:light remove far; ${lamp}`);
  expect(Math.min(lit, broken, next) >= LIT && walled <= NOISE, "a wall built 60 blocks off stops a far lamp until it"
    + " is broken, and a lamp put in its place shines too",
  `lit +${lit}, walled +${walled}, broken +${broken}, the next lamp +${next}`);
}

/** Says of the readings of a place behind a wall whether none is brighter than once settled, and what it reads open. */
function neverPastTheWall(node, what, { seen, settled, open }) {
  expect(open - settled >= LIT && Math.max(...seen) <= settled + NOISE, what,
    `settled ${settled}, without the wall ${open}, at most ${Math.max(...seen)} in ${seen.length} ticks`);
}

/** Turned toward a place behind a wall it did not light before, a lamp never lights it, not for a tick. */
function turnsWithoutAFlash(node, { at, fill }) {
  const [a, b] = [[-13, 0, -14], [-13, 10, 1]];
  must(node, `luminel:light clear; ${fill(a, b, "stone")}; ${see(at(-2.5, 8, 12.5), at(-19.5, 0, -3))}`);
  const turned = (way) => far(at(0.5, 14, 0.5), `${way},-1,0`, { cone: "24,42", more: "haze=0.6" });
  must(node, `${turned(0.7)}; ${SETTLED}`);
  const seen = watched(node, turned(-0.7));
  const settled = bright(node);
  must(node, fill(a, b, "air"));
  neverPastTheWall(node, "a far lamp turned toward a wall lights nothing behind it while its shadows are worked out",
    { seen, settled, open: bright(node) });
}

/** Given a far reach as it shines, and an ordinary one again, a lamp never lights a place behind a wall. */
function changesItsReach(node, { at, fill }) {
  const [a, b] = [[-8, 0, -10], [-8, 14, 10]];
  must(node, `luminel:light clear; ${fill(a, b, "stone")}; ${see(at(0, 8, 0), at(5, 0, 0))}`);
  const reaching = (reach) => far(at(-45.5, 6.5, 0.5), "1,-0.1,0", { reach, count: 200 });
  must(node, reaching("reach=32"));
  const settled = bright(node);
  const seen = ["far=96", "reach=32", "far=96"].flatMap((reach) => watched(node, reaching(reach)));
  must(node, fill(a, b, "air"));
  neverPastTheWall(node, "a lamp whose reach goes from 32 to 96 and back as it shines lights nothing behind a wall",
    { seen, settled, open: bright(node) });
}

/** With more far lamps than there is room for, an ordinary lamp keeps its shadows. */
function runsOutOfRoom(node, { at, fill }) {
  const [a, b] = [[-3, 0, -4], [-3, 5, 4]];
  const behind = see(at(-7, 9, 0), at(-5, 0, 0));
  const near = `luminel:light add near ${pos(at(2.5, 3.5, 0.5))} color=ff0000 reach=16 count=100`;
  must(node, `luminel:light clear; ${behind}`);
  const dark = bright(node);
  must(node, near);
  const open = bright(node);
  must(node, `luminel:light clear; ${fill(a, b, "stone")}`);
  for (let n = 0; n < TOO_MANY; n++) {
    must(node, far(at(-50 + 5 * n, 20.5, -50.5), `${(n % 5 - 2) * 0.2},-0.5,1`, { name: `far${n}`, count: 3 }));
  }
  must(node, near);
  const shaded = bright(node);
  must(node, "luminel:light remove near");
  const farOnly = bright(node);
  expect(open - dark >= LIT && Math.abs(shaded - farOnly) <= NOISE, "an ordinary lamp placed after more far lamps than"
    + " there is room for keeps its shadows",
  `it adds ${(open - dark).toFixed(1)}, behind a wall ${(shaded - farOnly).toFixed(1)}`);
  must(node, fill(a, b, "air"));
}

function checkFar(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const at = (east, up, south) => [x + east, y + up, z + south];
  const fill = (from, to, block) =>
    `server fill ${at(...from).join(" ")} ${at(...to).join(" ")} minecraft:${block}`;
  const { back } = sizeWindow(node, WINDOW);
  try {
    must(node, "cmd luminel debugline off; option renderDistance 12; server gamemode spectator @p; wait 60t");
    for (let west = -56; west < 84; west += 28) {
      must(node, fill([west, -1, -56], [west + 27, -1, 56], "smooth_stone"));
    }
    for (const check of [staysInItsRoom, seesBlocksChange, turnsWithoutAFlash, changesItsReach, runsOutOfRoom]) {
      check(node, { at, fill });
    }
  } finally {
    send(node, "?server tick unfreeze; ?luminel:light clear; ?camera reset; ?server gamemode creative @p; "
      + `?option reset; ?cmd luminel debugline on; ?${back}`);
  }
}

export const CHECKS = [
  { name: "far", needs: ["own-pass", "spot-lights", "shadows"], run: checkFar,
    about: "a spot light reaching 96 blocks stays behind walls 60 blocks off, as it turns, as its reach or the blocks"
      + " before it change, and leaves an ordinary lamp the room for its shadows" },
];
