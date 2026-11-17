// The check of light on the game's particles: white dust and campfire smoke take a red light from either side, smoke
// under a strong one stays no brighter than full daylight makes it, and particles glowing by their own light keep it.
// Each kind is burst from the server at its own spot over the pad and seen from the west, against a black wall too
// far east for the lights to reach.
import { must, send } from "../blockpilot.mjs";
import {
  fillBlocks, layPad, LIGHT_REACH, LIT, onPad, over, photograph, pos, SETTLE, SPOT, STILL, tint,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// The spots the kinds are burst at: how far east of the pad's centre and how high over the pad, in blocks, and how far
// apart north to south, past a light's reach from its neighbours' lights.
const SPOTS_EAST = -2;
const SPOTS_HIGH = 2;
const SPOTS_APART = 3.5;
// The camera, this far west of a spot at its height, looking at it; a light, this far from a spot, between them or
// beyond it.
const CAMERA_OFF = 4;
const LIGHT_OFF = 1;
// The black wall behind the spots: how far east of them, how high and how far north and south of their middle.
const WALL_EAST = 14;
const WALL_HIGH = 8;
const WALL_HALF = 14;
// A burst: how far its particles spread each way, and how many bursts' readings a spot's colour is the mean of.
const SPREAD = 0.12;
const BURSTS = 6;
// Each kind as the particle command names it, with how many particles a burst holds and how many ticks after it the
// spot is read, within the particles' lives: the white dust is opaque, the campfire's smoke translucent, the smoke a
// grey that rises fast; the last three glow by their own light, an electric spark for two or three ticks.
const DUST = { name: "dust", particle: "minecraft:dust{color:[1.0,1.0,1.0],scale:4.0}", count: 6, read: 4 };
const CAMPFIRE = { name: "campfire", particle: "minecraft:campfire_cosy_smoke", count: 2, read: 4 };
const SMOKE = { name: "smoke", particle: "minecraft:smoke", count: 40, read: 2 };
const GLOWING = [
  { name: "flame", particle: "minecraft:flame", count: 100, read: 2 },
  { name: "end-rod", particle: "minecraft:end_rod", count: 100, read: 2 },
  { name: "electric-spark", particle: "minecraft:electric_spark", count: 200, read: 1 },
];
// The least a glowing kind brightens its spot by its own light at midnight, so it is seen to be there, and the least
// the campfire's grey smoke, which lets the wall show through, reddens by the red light, 0-255. Held off, the
// campfire's smoke still reddens on 26.3 with improved transparency, where the second pass lights it as it does rain.
const GLOW_SEEN = 5;
// How many rounds of lit and held off readings a glowing kind's brightness by a light is the mean of, and the most
// any channel of that mean may move from held off: a round alone scatters by 8, an end rod's mean of six still by up
// to 7 as its own animation moves it, so 8 lets that through and catches a glowing kind dimmed by 16, 0-255.
const GLOW_ROUNDS = 6;
const GLOW_MOVES = 8;
const CAMPFIRE_LIT = 10;
// The strong light at the smoke: its reach and intensity.
const STRONG_REACH = 8;
const STRONG = 3;
// The strip standing in for the game's light of its light blocks: their level, the strip's colour and reach, how many
// blocks it runs through north to south, how far west of the smoke it lies, in blocks, and the wait for it to take its
// blocks over.
const STRIP_LEVEL = 12;
const STRIP_COLOUR = "ff2020";
const STRIP_REACH = 8;
const STRIP_BLOCKS = 3;
const STRIP_WEST = 1.5;
const STAND_IN_SETTLE = "80t";
// How much less of its light the smoke beside it may show in red, standing in, than beside the same strip lit plainly
// with no light blocks, as a share of its three channels, and how much smoke a burst there holds, to cover the spot.
const STAND_IN_RED_SHARE_LESS = 0.05;
const STRIP_SMOKE = { ...SMOKE, count: 120 };
// The time of day at which the game's light is full daylight.
const NOON = 6000;
const MIDNIGHT = 18000;
const DAYLIGHT_SETTLE = "40t";

/** The spot a kind is burst at, by its place in the row. */
function spotOf(centre, index) {
  return over(onPad(centre, SPOTS_EAST, (index - 2.5) * SPOTS_APART), SPOTS_HIGH);
}

/** A light by the check's name at a place, of a colour, reach and intensity. */
function light(at, colour, reach = LIGHT_REACH, intensity = 1) {
  return `luminel:light add particles ${pos(at)} colour=${colour} reach=${reach} intensity=${intensity}`;
}

/** The steps bursting a kind at a spot and waiting until it is read. */
function burst(spot, kind) {
  const spread = `${SPREAD} ${SPREAD} ${SPREAD}`;
  return `server particle ${kind.particle} ${spot.join(" ")} ${spread} 0 ${kind.count} force; wait ${kind.read}t`;
}

/** Runs steps, if any, then reads a spot's mean colour over bursts of a kind, each read soon after it is burst. */
function readKind(node, steps, spot, kind) {
  if (steps) {
    must(node, `${steps}; wait ${SETTLE}`);
  }
  const reads = Array.from({ length: BURSTS },
    () => must(node, `${burst(spot, kind)}; pixels spot=@${pos(spot)} r=${SPOT}`).spot);
  const mean = (channel) => reads.reduce((sum, read) => sum + read[channel], 0) / reads.length;
  return { r: mean("r"), g: mean("g"), b: mean("b") };
}

/** Keeps a screenshot of a kind just burst at its spot. */
function photographKind(node, spot, kind, scene) {
  must(node, burst(spot, kind));
  photograph(node, scene);
}

/** Turns the camera to a spot from the west, level with it. */
function face(node, spot) {
  must(node, `camera at ${pos([spot[0] - CAMERA_OFF, spot[1], spot[2]])} look ${pos(spot)}; wait ${SETTLE}`);
}

const west = (spot) => [spot[0] - LIGHT_OFF, spot[1], spot[2]];
const east = (spot) => [spot[0] + LIGHT_OFF, spot[1], spot[2]];
const reddens = (from, to) => Math.round(tint(to, "r") - tint(from, "r"));
const brightest = (colour) => Math.round(Math.max(colour.r, colour.g, colour.b));

/** How many batches of particles Luminel's particle shader drew last frame, as the status says. */
function batchesSwapped(node) {
  const particles = String(must(node, "luminel:status").particles);
  return particles.startsWith("lit ") ? Number(particles.slice("lit ".length)) : 0;
}

/** White dust under a red light before it and behind it, and held off; the batches swapped while it is lit. */
function dustUnderRed(node, spot) {
  face(node, spot);
  const dark = readKind(node, "", spot, DUST);
  const lit = readKind(node, light(west(spot), "red"), spot, DUST);
  const swapped = batchesSwapped(node);
  photographKind(node, spot, DUST, "particles-dust-red");
  const heldOff = readKind(node, "luminel:particles off", spot, DUST);
  photographKind(node, spot, DUST, "particles-dust-off");
  const behind = readKind(node, `luminel:particles on; ${light(east(spot), "red")}`, spot, DUST);
  send(node, "?luminel:light remove particles");
  return { lit: reddens(dark, lit), heldOff: reddens(dark, heldOff), behind: reddens(dark, behind), swapped };
}

/** The campfire's smoke under a red light, and held off. */
function campfireUnderRed(node, spot) {
  face(node, spot);
  const dark = readKind(node, "", spot, CAMPFIRE);
  const lit = readKind(node, light(west(spot), "red"), spot, CAMPFIRE);
  photographKind(node, spot, CAMPFIRE, "particles-campfire-red");
  const heldOff = readKind(node, "luminel:particles off", spot, CAMPFIRE);
  photographKind(node, spot, CAMPFIRE, "particles-campfire-off");
  send(node, "?luminel:particles on; ?luminel:light remove particles");
  return { lit: reddens(dark, lit), heldOff: reddens(dark, heldOff) };
}

/** Grey smoke at noon, then at midnight without a light and beside a strong red one. */
function smokeUnderStrongRed(node, spot) {
  face(node, spot);
  const noon = readKind(node, `server time set ${NOON}; wait ${DAYLIGHT_SETTLE}`, spot, SMOKE);
  const dark = readKind(node, `server time set ${MIDNIGHT}; wait ${DAYLIGHT_SETTLE}`, spot, SMOKE);
  const strong = readKind(node, light(west(spot), "red", STRONG_REACH, STRONG), spot, SMOKE);
  photographKind(node, spot, SMOKE, "particles-smoke-red");
  send(node, "?luminel:light remove particles");
  return { noon: brightest(noon), strong: brightest(strong), reddens: reddens(dark, strong) };
}

/** A colour's red as a share of its three channels. */
const redShare = (colour) => colour.r / Math.max(colour.r + colour.g + colour.b, 1);
const told = (colour) => [colour.r, colour.g, colour.b].map(Math.round).join(",");

/**
 * Grey smoke beside a red strip: lit plainly, then lying in light blocks by their game light alone and with the strip
 * standing in for it.
 */
function smokeBesideStandIn(node, spot) {
  const [, y, z] = spot.map(Math.floor);
  const half = Math.floor(STRIP_BLOCKS / 2);
  const stripX = spot[0] - STRIP_WEST;
  const cells = `${Math.floor(stripX)} ${y} ${z - half} ${Math.floor(stripX)} ${y} ${z + half}`;
  const strip = `luminel:light add particles ${pos([stripX, spot[1], z - half])} `
    + `${pos([stripX, spot[1], z + half + 1])} colour=${STRIP_COLOUR} reach=${STRIP_REACH}`;
  face(node, spot);
  try {
    const plain = readKind(node, strip, spot, STRIP_SMOKE);
    send(node, "?luminel:light remove particles");
    fillBlocks(node, cells, `light[level=${STRIP_LEVEL}]`);
    const warm = readKind(node, `wait ${STAND_IN_SETTLE}`, spot, STRIP_SMOKE);
    const standing = readKind(node, `${strip} standin=on; wait ${STAND_IN_SETTLE}`, spot, STRIP_SMOKE);
    photographKind(node, spot, STRIP_SMOKE, "particles-smoke-stand-in");
    return { plain, warm, standing };
  } finally {
    send(node, `?luminel:light remove particles; ?server fill ${cells} minecraft:air`);
  }
}

/** The most any channel moved from one reading to another. */
const mostMoved = (from, to) => Math.round(Math.max(...["r", "g", "b"].map((channel) => Math.abs(to[channel]
  - from[channel]))));

/** The mean of several readings. */
const meanOf = (reads) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
  reads.reduce((sum, read) => sum + read[channel], 0) / reads.length]));

/**
 * A kind beside a light, by Luminel's particle shader and held off in turn for a few rounds, so their bursts scatter
 * alike: the readings' means, lit and held off.
 */
function litAndHeldOff(node, spot, kind, lit) {
  must(node, `${lit}; wait ${SETTLE}`);
  const on = [];
  const off = [];
  for (let round = 0; round < GLOW_ROUNDS; round++) {
    on.push(readKind(node, "luminel:particles on", spot, kind));
    off.push(readKind(node, "luminel:particles off", spot, kind));
  }
  send(node, "?luminel:particles on; ?luminel:light remove particles");
  return { on: meanOf(on), off: meanOf(off) };
}

/**
 * How much each glowing kind brightens its spot, how much its blueness moves under a blue light, and the most any
 * channel moves from held off under a blue and a red light, by its name.
 */
function glowingUnderLights(node, centre) {
  return GLOWING.map((kind, index) => {
    const spot = spotOf(centre, 3 + index);
    face(node, spot);
    const empty = must(node, `pixels spot=@${pos(spot)} r=${SPOT}`).spot;
    const dark = readKind(node, "", spot, kind);
    const blue = litAndHeldOff(node, spot, kind, light(west(spot), "blue"));
    const red = litAndHeldOff(node, spot, kind, light(east(spot), "red"));
    must(node, light(west(spot), "blue"));
    photographKind(node, spot, kind, `particles-${kind.name}-blue`);
    send(node, "?luminel:light remove particles");
    return { name: kind.name, seen: brightest(dark) - brightest(empty),
      moved: Math.round(tint(blue.on, "b") - tint(blue.off, "b")), blue: mostMoved(blue.off, blue.on),
      red: mostMoved(red.off, red.on) };
  });
}

function checkParticles(node, start) {
  const centre = layPad(node, start);
  const [x, y] = spotOf(centre, 0).map(Math.floor);
  const z = Math.floor(centre[2]);
  const wall = `${x + WALL_EAST} ${y - SPOTS_HIGH} ${z - WALL_HALF} ${x + WALL_EAST} ${y + WALL_HIGH} ${z + WALL_HALF}`;
  try {
    fillBlocks(node, wall, "black_concrete");
    const dust = dustUnderRed(node, spotOf(centre, 0));
    const campfire = campfireUnderRed(node, spotOf(centre, 1));
    const smoke = smokeUnderStrongRed(node, spotOf(centre, 2));
    const glowing = glowingUnderLights(node, centre);
    const standIn = smokeBesideStandIn(node, spotOf(centre, 6));
    expect(dust.swapped > 0 && dust.lit >= LIT && dust.behind >= LIT && campfire.lit >= CAMPFIRE_LIT,
      "Luminel's particle shader draws the dust, and a red light reddens it from before it and from behind it, and"
        + " the campfire's smoke",
      `batches swapped ${dust.swapped}; dust +${dust.lit}, from behind +${dust.behind}, held off +${dust.heldOff};`
        + ` campfire smoke +${campfire.lit}, held off +${campfire.heldOff}`);
    expect(smoke.reddens >= STILL && smoke.strong <= smoke.noon + STILL,
      `beside a red light of intensity ${STRONG} smoke reddens, no brighter than full daylight makes it`,
      `redness +${smoke.reddens}; brightest channel ${smoke.strong}, at noon ${smoke.noon}`);
    const [plainShare, standingShare] = [redShare(standIn.plain), redShare(standIn.standing)];
    expect(standingShare >= plainShare - STAND_IN_RED_SHARE_LESS && brightest(standIn.standing) <= smoke.noon + STILL,
      `beside a red strip standing in for light blocks of level ${STRIP_LEVEL}, smoke is nearly as red as beside it`
        + " lit plainly, no brighter than full daylight makes it",
      `red share ${standingShare.toFixed(3)} (${told(standIn.standing)}), lit plainly ${plainShare.toFixed(3)} `
        + `(${told(standIn.plain)}), by the light blocks alone ${redShare(standIn.warm).toFixed(3)} `
        + `(${told(standIn.warm)}); at noon brightest ${smoke.noon}`);
    expect(glowing.every((kind) => kind.seen >= GLOW_SEEN && Math.abs(kind.moved) <= STILL && kind.blue <= GLOW_MOVES
      && kind.red <= GLOW_MOVES), "particles glowing by their own light keep it beside a blue and a red light",
    glowing.map((kind) => `${kind.name} brightens its spot ${kind.seen}, blueness ${kind.moved}, most moved `
      + `blue ${kind.blue}, red ${kind.red}`).join("; "));
  } finally {
    send(node, `?luminel:particles on; ?luminel:light remove particles; ?server time set ${MIDNIGHT}; `
      + `?server fill ${wall} minecraft:air`);
  }
}

export const CHECKS = [
  { name: "particles", needs: ["drawing", "particles"], run: checkParticles,
    about: "white dust and campfire smoke redden by a red light, smoke no brighter than daylight, glowing ones keep"
      + " their own light" },
];
