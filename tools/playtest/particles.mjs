// The check of light on the game's particles: white dust and campfire smoke take a red light from either side, smoke
// under a strong one stays no brighter than full daylight makes it, and particles glowing by their own light keep it.
// Each kind is burst from the server at its own spot over the pad and seen from the west, against a black wall too
// far east for the lights to reach.
import { minecraftAtLeast } from "../nodes.mjs";
import { must, mustAll, send } from "../blockpilot.mjs";
import {
  channels, fillBlocks, layPad, LIGHT_REACH, meanOf, onPad, over, photograph, pos, readPicture, SETTLE, SPOT, STILL,
  tint,
} from "./pad.mjs";
import { expect, skip } from "./run.mjs";

// The spots the kinds are burst at: how far east of the pad's center and how high over the pad, in blocks, and how far
// apart north to south, where a light gives its neighbors' spots under a tenth of what it gives its own.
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
// A burst: how far its particles spread each way, and how many bursts' readings a spot's color is the mean of.
const SPREAD = 0.12;
const BURSTS = 6;
// Each kind as the particle command names it, with how many particles a burst holds, how many ticks after it the
// spot is read, within the particles' lives, and how many pairs of readings by a light and without it (below) it is
// read in: the white dust is opaque, the campfire's smoke translucent, the smoke a gray that rises fast; the last three
// glow by their own light. Smoke, which rises out of the spot, and electric sparks, which live three or four ticks, are
// burst afresh so many times a tick apart for each reading, so that a reading of sparks holds two ages.
const DUST = { name: "dust", particle: "minecraft:dust{color:[1.0,1.0,1.0],scale:4.0}", count: 6, read: 4, pairs: 8 };
const CAMPFIRE = { name: "campfire", particle: "minecraft:campfire_cosy_smoke", count: 10, read: 4, pairs: 8 };
const SMOKE = { name: "smoke", particle: "minecraft:smoke", count: 120, read: 2, pairs: 8, bursts: 1 };
const GLOWING = [
  { name: "flame", particle: "minecraft:flame", count: 100, read: 2, pairs: 16 },
  { name: "end-rod", particle: "minecraft:end_rod", count: 100, read: 2, pairs: 16 },
  { name: "electric-spark", particle: "minecraft:electric_spark", count: 200, read: 1, pairs: 48, bursts: 2 },
];
// The least a glowing kind brightens its spot by its own light at midnight, so it is seen to be there, 0-255.
const GLOW_SEEN = 5;
// A kind is read in pairs, beside a light and with it taken away, each pair's second reading this many ticks after
// the change, which shows by then, and so many pairs to a script. The most a glowing kind's mean change of any channel
// may move, 0-255: a pair scatters by 3 to 5 (flames, end rods) to 10 (sparks), and a dimming by 16 is caught.
const LIGHT_SHOWN = 8;
const PAIRS_A_SCRIPT = 8;
const GLOW_MOVES = 8;
// The least a red light reddens white dust from before it or behind it, the campfire's gray smoke, which lets the wall
// show through, and gray smoke by the strong light, against no light, by Luminel's particle shader and by it against
// held off, 0-255: about half the least each read, where none would read 0.
const DUST_LIT = 20;
const CAMPFIRE_LIT = 12;
const SMOKE_REDDENS = 6;
// The strong light at the smoke: its reach (16, keeping 0.59 of the strength 8 gave the smoke before the falloff of
// 19 November) and intensity.
const STRONG_REACH = 16;
const STRONG = 3;
// The strip standing in for the game's light of its light blocks: their level, the strip's color and reach, how many
// blocks it runs through north to south, how far west of the smoke it lies, in blocks, and the wait for it to take its
// blocks over.
const STRIP_LEVEL = 12;
const STRIP_COLOR = "ff2020";
const STRIP_REACH = 8;
const STRIP_BLOCKS = 3;
const STRIP_WEST = 1.5;
const STAND_IN_SETTLE = "80t";
// How much less of its light the smoke beside it may show in red, standing in, than beside the same strip lit plainly
// with no light blocks, as a share of its three channels, and how much more at least lit plainly than unlit; the least
// the light blocks alone raise the smoke's red, 0-255, more than its blue, so that their warm light is seen to be
// there, and how many readings of bursts the smoke without them and by them alone is the mean of.
const STAND_IN_RED_SHARE_LESS = 0.05;
const PLAIN_RED_SHARE_MORE = 0.1;
const WARM_RED = 5;
const WARM_ROUNDS = 3;
// The times of day of full daylight and of night, and how many rounds smoke is read at each in turn, by the same
// burst at the same spot, to be held to noon's brightness.
const NOON = 6000;
const MIDNIGHT = 18000;
const DAY_ROUNDS = 4;
// Pieces of a white block on a black platform, before a black wall: the platform's half width, how far north the wall
// stands and how high, and the camera from the block's foot, looking north.
const PLATFORM_HALF = 3;
const PIECES_WALL_NORTH = 3;
const PIECES_WALL_HIGH = 3;
const PIECES_CAMERA = [0, 0.5, 3];
// The player from the block's foot, facing it, their eye over their feet, and how far down they look, in degrees.
const MINER_WEST = 2.5;
const MINER_EYE = 1.62;
const MINER_PITCH = 29;
// How the pieces are made, and the part of the frame they are read in once held still, x0,y0,x1,y1, clear of the player
// and of the block dug: digging drops one a tick by the face, breaking bursts 64, those that live longest lying on the
// platform by the last, their lower corners in it.
const PIECES = [
  { name: "mined", mode: "survival", make: () => "mouse down left; wait 30t", crop: "0.35,0.1,0.415,0.55" },
  { name: "broken", mode: "creative", make: (block) => `mine ${block}; wait 5t`, crop: "0.33,0.1,0.7,0.55" },
  { name: "landed", mode: "creative", make: (block) => `mine ${block}; wait 14t`, crop: "0.3,0.1,0.75,0.6",
    scattered: true },
];
// Blue lights, as torchlight leaves blue the most room: a point near the block and a spot at the player's eyes.
const POINT_AT = [-1.2, 1.2, 0.5];
const LAMP_REACH = 16;
const LAMP_CONE = "14,40";
// The light block beside the pieces, as a torch. A pixel is a piece's where a light turns it so much bluer in the dark,
// 0-255, and loses that light where less of it than PIECE_KEEPS is left beside the light block; how many a scene must
// hold, and the most of them that may lose it, as a share.
const TORCH_LEVEL = 9;
const PIECE_BLUED = 20;
const PIECE_KEEPS = 0.8;
const PIECE_PIXELS = 200;
const PIECES_LOSE = 0.01;
// The first version whose client holds its particles still as ticks freeze. Before it each reading is of a fresh break,
// so a pixel is held to the middle one in the dark, not to itself: how much of that a piece's must keep, less than
// PIECE_KEEPS, as pieces lie nearer to the light or farther off, the point light reaching as far as the spot for it.
// Those scattered over the ground lie past the spot's cone too, so they are not read there.
const HOLDS_PIECES = "1.20.3";
const FRESH_KEEPS = 0.25;
// A strong warm light, as a headlamp's, between a broken block and a whole one of its kind beside it, both seen from
// the south under a roof, as in a cave: where the whole one and the light stand from the broken one's foot, how high
// the roof lies and how far it reaches, and the part of the frame the whole one's face fills.
const WHOLE_EAST = 2;
const STRONG_AT = [1, 0.9, 3];
const STRONG_WARM = "ffe0b0";
const STRONG_WARM_REACH = 32;
const STRONG_COUNT = 5;
// The wait for a block's pieces to be gone, the longest lived 40 ticks.
const PIECES_GONE = "60t";
const ROOF_HIGH = 4;
const ROOF_HALF = 7;
const WHOLE_CROP = "0.78,0.28,0.89,0.47";
const STRONG_BLOCKS = ["stone", "dirt"];
// How bright the pieces may be against the whole block, which the game's tint leaves at 60% by daylight. In the dark a
// wall shows a light's color, the paler the brighter, so theirs lies between the whole block's and the light's: how
// much less and more saturated it may be, 0 to 1.
const PIECE_BRIGHT = [0.5, 1.1];
const PIECE_PALER = 0.03;
const PIECE_RICHER = 0.12;

/** The spot a kind is burst at, by its place in the row. */
function spotOf(center, index) {
  return over(onPad(center, SPOTS_EAST, (index - 2.5) * SPOTS_APART), SPOTS_HIGH);
}

/** A light by the check's name at a place, of a color, reach and intensity. */
function light(at, color, reach = LIGHT_REACH, intensity = 1) {
  return `luminel:light add particles ${pos(at)} color=${color} reach=${reach} intensity=${intensity}`;
}

/** The steps bursting a kind at a spot and waiting until it is read. */
function burst(spot, kind) {
  const spread = `${SPREAD} ${SPREAD} ${SPREAD}`;
  return `server particle ${kind.particle} ${spot.join(" ")} ${spread} 0 ${kind.count} force; wait ${kind.read}t`;
}

/** The pixels step reading a spot. */
const readSpot = (spot) => `pixels spot=@${pos(spot)} r=${SPOT}`;

/** Runs steps, if any, then reads a spot's mean color over bursts of a kind, each read soon after it is burst. */
function readKind(node, steps, spot, kind) {
  if (steps) {
    must(node, `${steps}; wait ${SETTLE}`);
  }
  return meanOf(Array.from({ length: BURSTS }, () => must(node, `${burst(spot, kind)}; ${readSpot(spot)}`).spot));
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
const redness = (change) => Math.round(tint(change, "r"));
const brightest = (color) => Math.round(Math.max(color.r, color.g, color.b));

/** How many batches of particles Luminel's particle shader drew last frame, as the status says. */
function batchesSwapped(node) {
  const particles = String(must(node, "luminel:status").particles);
  return particles.startsWith("lit ") ? Number(particles.slice("lit ".length)) : 0;
}

/**
 * How much a red light before a kind reddens it against none, by Luminel's particle shader and held off, keeping a
 * screenshot of each; the batches swapped while it is lit.
 */
function reddenedAndHeldOff(node, spot, kind) {
  face(node, spot);
  const lamp = light(west(spot), "red");
  const lit = redness(litAgainstUnlit(node, spot, kind, lamp));
  must(node, `${lamp}; wait ${SETTLE}`);
  const swapped = batchesSwapped(node);
  photographKind(node, spot, kind, `particles-${kind.name}-red`);
  must(node, `luminel:particles off; wait ${SETTLE}`);
  photographKind(node, spot, kind, `particles-${kind.name}-off`);
  const heldOff = redness(litAgainstUnlit(node, spot, kind, lamp));
  must(node, "luminel:particles on");
  return { lit, heldOff, swapped };
}

/** White dust by a red light before it, held off and behind it. */
function dustUnderRed(node, spot) {
  const dust = minecraftAtLeast(node, "1.20.5") ? DUST : { ...DUST, particle: "minecraft:dust 1 1 1 4" };
  const before = reddenedAndHeldOff(node, spot, dust);
  return { ...before, behind: redness(litAgainstUnlit(node, spot, dust, light(east(spot), "red"))) };
}

/**
 * A kind read at noon and at midnight in turn, steps run before each, so the game's own scatter over the rounds falls
 * on both alike: the mean color at each.
 */
function noonAndMidnight(node, spot, kind, beforeNoon, beforeMidnight) {
  const noon = [];
  const midnight = [];
  for (let round = 0; round < DAY_ROUNDS; round++) {
    noon.push(readKind(node, `${beforeNoon}server time set ${NOON}`, spot, kind));
    midnight.push(readKind(node, `${beforeMidnight}server time set ${MIDNIGHT}`, spot, kind));
  }
  return { noon: meanOf(noon), midnight: meanOf(midnight) };
}

/** Gray smoke beside a strong red light against none, then by it at midnight and, without it, at noon in turn. */
function smokeUnderStrongRed(node, spot) {
  face(node, spot);
  const strong = light(west(spot), "red", STRONG_REACH, STRONG);
  const reddens = redness(litAgainstUnlit(node, spot, SMOKE, strong));
  must(node, strong);
  const day = noonAndMidnight(node, spot, SMOKE, "luminel:light remove particles; ", `${strong}; `);
  photographKind(node, spot, SMOKE, "particles-smoke-red");
  send(node, "?luminel:light remove particles");
  return { noon: brightest(day.noon), strong: brightest(day.midnight), reddens };
}

/** A color's red as a share of its three channels. */
const redShare = (color) => color.r / Math.max(color.r + color.g + color.b, 1);
const told = (color) => [color.r, color.g, color.b].map(Math.round).join(",");

/**
 * Gray smoke beside a red strip: unlit, lit plainly, then lying in light blocks by their game light alone and with the
 * strip standing in for it, in turn with noon, whose full light the strip does not add to.
 */
function smokeBesideStandIn(node, spot) {
  const [, y, z] = spot.map(Math.floor);
  const half = Math.floor(STRIP_BLOCKS / 2);
  const stripX = spot[0] - STRIP_WEST;
  const cells = `${Math.floor(stripX)} ${y} ${z - half} ${Math.floor(stripX)} ${y} ${z + half}`;
  const strip = `luminel:light add particles ${pos([stripX, spot[1], z - half])} `
    + `${pos([stripX, spot[1], z + half + 1])} color=${STRIP_COLOR} reach=${STRIP_REACH}`;
  face(node, spot);
  try {
    const dark = meanOf(Array.from({ length: WARM_ROUNDS }, () => readKind(node, "", spot, SMOKE)));
    const plain = readKind(node, strip, spot, SMOKE);
    send(node, "?luminel:light remove particles");
    fillBlocks(node, cells, `light[level=${STRIP_LEVEL}]`);
    must(node, `wait ${STAND_IN_SETTLE}`);
    const warm = meanOf(Array.from({ length: WARM_ROUNDS }, () => readKind(node, "", spot, SMOKE)));
    must(node, `${strip} standin=on; wait ${STAND_IN_SETTLE}`);
    const day = noonAndMidnight(node, spot, SMOKE, "", "");
    photographKind(node, spot, SMOKE, "particles-smoke-stand-in");
    return { dark, plain, warm, standing: day.midnight, noon: brightest(day.noon) };
  } finally {
    send(node, `?luminel:light remove particles; ?server fill ${cells} minecraft:air`);
  }
}

/** How far the channel of a change that moved most moved, signed. */
function mostMoved(change) {
  const most = ["r", "g", "b"].reduce((kept, channel) => (Math.abs(change[channel]) > Math.abs(kept) ? change[channel]
    : kept), 0);
  return Math.round(most);
}

/** The steps of a pair: a kind burst and read, then the light changed by a step and the kind read again. */
function pairSteps(spot, kind, change) {
  const bursts = Array(kind.bursts ?? 1).fill(burst(spot, kind)).join("; ");
  const again = kind.bursts ? `wait ${LIGHT_SHOWN - kind.bursts * kind.read}t; ${bursts}` : `wait ${LIGHT_SHOWN}t`;
  return `${bursts}; ${readSpot(spot)}; ${change}; ${again}; ${readSpot(spot)}`;
}

/** A pair's readings as the change the light makes, by whether it read lit first. */
const pairChange = (litFirst, [before, after]) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
  litFirst ? before[channel] - after[channel] : after[channel] - before[channel]]));

/**
 * How a kind changes beside a light, against it taken away: each channel's mean change over pairs of readings, each
 * pair starting as the last ended, so the order alternates and what aging between a pair's readings moves cancels.
 */
function litAgainstUnlit(node, spot, kind, addLight) {
  must(node, `${addLight}; wait ${SETTLE}`);
  const changes = [];
  let lit = true;
  while (changes.length < kind.pairs) {
    const litFirsts = [];
    const steps = [];
    for (let pair = 0; pair < PAIRS_A_SCRIPT; pair++) {
      litFirsts.push(lit);
      steps.push(pairSteps(spot, kind, lit ? "luminel:light remove particles" : addLight));
      lit = !lit;
    }
    const reads = mustAll(node, steps.join("; ")).filter((reply) => reply.spot).map((reply) => reply.spot);
    changes.push(...litFirsts.map((litFirst, pair) => pairChange(litFirst, reads.slice(2 * pair, 2 * pair + 2))));
  }
  send(node, "?luminel:light remove particles");
  return meanOf(changes);
}

/**
 * How much each glowing kind brightens its spot, how much its blueness moves under a blue light, and the most any
 * channel moves by a blue and a red light against none, by its name.
 */
function glowingUnderLights(node, center) {
  return GLOWING.map((kind, index) => {
    const spot = spotOf(center, 3 + index);
    face(node, spot);
    const empty = must(node, readSpot(spot)).spot;
    const dark = readKind(node, "", spot, kind);
    const blue = litAgainstUnlit(node, spot, kind, light(west(spot), "blue"));
    const red = litAgainstUnlit(node, spot, kind, light(east(spot), "red"));
    must(node, light(west(spot), "blue"));
    photographKind(node, spot, kind, `particles-${kind.name}-blue`);
    send(node, "?luminel:light remove particles");
    return { name: kind.name, seen: brightest(dark) - brightest(empty), moved: Math.round(tint(blue, "b")),
      blue: mostMoved(blue), red: mostMoved(red) };
  });
}

/** Whether Luminel's first pass lights opaque particles held off, drawn before it on 26.x and under Iris on 1.21.11. */
const firstPassLightsOpaque = (node, status) => minecraftAtLeast(node, "26.1")
  || (status.iris && node.startsWith("1.21.11"));

/** Whether Luminel's second pass lights translucent particles held off, as with 26.x's improved transparency. */
const secondPassLightsTranslucent = (node, status) => minecraftAtLeast(node, "26.1") && status.shader_transparency;

function checkParticles(node, start, status) {
  const center = layPad(node, start);
  const [x, y] = spotOf(center, 0).map(Math.floor);
  const z = Math.floor(center[2]);
  const wall = `${x + WALL_EAST} ${y - SPOTS_HIGH} ${z - WALL_HALF} ${x + WALL_EAST} ${y + WALL_HIGH} ${z + WALL_HALF}`;
  try {
    fillBlocks(node, wall, "black_concrete");
    const dust = dustUnderRed(node, spotOf(center, 0));
    const campfire = reddenedAndHeldOff(node, spotOf(center, 1), CAMPFIRE);
    const smoke = smokeUnderStrongRed(node, spotOf(center, 2));
    const glowing = glowingUnderLights(node, center);
    const standIn = smokeBesideStandIn(node, spotOf(center, 6));
    const dustPassLit = firstPassLightsOpaque(node, status);
    const campfirePassLit = secondPassLightsTranslucent(node, status);
    const passLit = (lit) => (lit ? ", lit by a pass of Luminel's here" : "");
    expect(dust.swapped > 0 && dust.lit >= DUST_LIT && dust.behind >= DUST_LIT && campfire.lit >= CAMPFIRE_LIT
      && (dustPassLit || dust.lit - dust.heldOff >= DUST_LIT)
      && (campfirePassLit || campfire.lit - campfire.heldOff >= CAMPFIRE_LIT),
    "Luminel's particle shader draws the dust, and a red light reddens it from before it and from behind it, and"
      + " the campfire's smoke, by that shader against held off",
    `batches swapped ${dust.swapped}; dust +${dust.lit}, from behind +${dust.behind}, held off +${dust.heldOff}`
      + `${passLit(dustPassLit)}; campfire smoke +${campfire.lit}, held off +${campfire.heldOff}`
      + passLit(campfirePassLit));
    expect(smoke.reddens >= SMOKE_REDDENS && smoke.strong <= smoke.noon + STILL,
      `beside a red light of intensity ${STRONG} smoke reddens, no brighter than full daylight makes it`,
      `redness +${smoke.reddens}; brightest channel ${smoke.strong}, at noon ${smoke.noon}`);
    const warmth = { r: standIn.warm.r - standIn.dark.r, b: standIn.warm.b - standIn.dark.b };
    expect(warmth.r >= WARM_RED && warmth.r > warmth.b,
      `light blocks of level ${STRIP_LEVEL} alone light the smoke beside the strip warm`,
      `red +${Math.round(warmth.r)}, blue +${Math.round(warmth.b)} (${told(standIn.dark)} to ${told(standIn.warm)})`);
    const [plainShare, standingShare] = [redShare(standIn.plain), redShare(standIn.standing)];
    expect(plainShare >= redShare(standIn.dark) + PLAIN_RED_SHARE_MORE
      && standingShare >= plainShare - STAND_IN_RED_SHARE_LESS && brightest(standIn.standing) <= standIn.noon + STILL,
    `beside a red strip standing in for light blocks of level ${STRIP_LEVEL}, smoke is nearly as red as beside it lit`
      + " plainly, no brighter than full daylight makes it",
    `red share ${standingShare.toFixed(3)} (${told(standIn.standing)}), lit plainly ${plainShare.toFixed(3)} `
      + `(${told(standIn.plain)}), unlit ${redShare(standIn.dark).toFixed(3)}, by the light blocks alone `
      + `${redShare(standIn.warm).toFixed(3)} (${told(standIn.warm)}); at noon brightest ${standIn.noon}`);
    expect(glowing.every((kind) => kind.seen >= GLOW_SEEN && Math.abs(kind.moved) <= STILL
      && Math.abs(kind.blue) <= GLOW_MOVES && Math.abs(kind.red) <= GLOW_MOVES),
    "particles glowing by their own light keep it beside a blue and a red light",
    glowing.map((kind) => `${kind.name} brightens its spot ${kind.seen}, blueness ${kind.moved}, most moved `
      + `blue ${kind.blue}, red ${kind.red}`).join("; "));
  } finally {
    send(node, `?luminel:particles on; ?luminel:light remove particles; ?server time set ${MIDNIGHT}; `
      + `?server fill ${wall} minecraft:air`);
  }
}

/** The steps adding the point light beside the pieces, reaching so far, and the spot at the player's eyes. */
function pieceLights(foot, reach = LIGHT_REACH) {
  const from = ([x, y, z]) => [foot[0] + x, foot[1] + y, foot[2] + z];
  const eyes = light(from([-MINER_WEST, MINER_EYE, 0]), "blue", LAMP_REACH);
  return { point: light(from(POINT_AT), "blue", reach),
    spot: `${eyes} aim=${MINER_WEST},${0.5 - MINER_EYE},0 cone=${LAMP_CONE}` };
}

/** How much bluer each light turns each pixel of pieces held still. */
function piecesBlued(node, foot, crop) {
  const blueness = (step) => {
    must(node, `${step}; wait ${SETTLE}`);
    return pixelsOf(node, crop).map((color) => tint(color, "b"));
  };
  const unlit = blueness("luminel:light clear");
  const rise = (step) => blueness(step).map((blue, at) => blue - unlit[at]);
  const { point, spot } = pieceLights(foot);
  return { point: rise(point), spot: rise(spot) };
}

/** Of the pixels a light turns blue in the dark, how many, and the share that loses it beside the light block. */
function piecesLosing(dark, torchlit) {
  const pieces = dark.map((rise, at) => [rise, torchlit[at]]).filter(([rise]) => rise >= PIECE_BLUED);
  const losing = pieces.filter(([rise, left]) => left < rise * PIECE_KEEPS);
  return { pixels: pieces.length, lose: losing.length / Math.max(pieces.length, 1) };
}

/** Pieces held still by frozen ticks, so that every reading is of the same ones: how they lose each light. */
function piecesHeld(node, foot, kind, torch) {
  const [x, y, z] = foot.map(Math.floor);
  must(node, `${kind.make(`${x},${y},${z}`)}; tick freeze; ?release; wait ${SETTLE}`);
  const dark = piecesBlued(node, foot, kind.crop);
  photograph(node, `block-particles-${kind.name}-dark`);
  must(node, `${torch}; wait ${SETTLE}`);
  const torchlit = piecesBlued(node, foot, kind.crop);
  photograph(node, `block-particles-${kind.name}-torch`);
  return { point: piecesLosing(dark.point, torchlit.point), spot: piecesLosing(dark.spot, torchlit.spot) };
}

/** The pixels of pieces just made by a light added before, told from the scene by its picture once they are gone. */
function freshPieces(node, foot, kind, lit) {
  const [x, y, z] = foot.map(Math.floor);
  send(node, `?server setblock ${x} ${y} ${z} minecraft:white_concrete`);
  must(node, `${lit}; wait ${SETTLE}`);
  const made = pixelsOf(node, kind.crop, `${kind.make(`${x},${y},${z}`)}; `);
  const gone = pixelsOf(node, kind.crop, `?release; wait ${PIECES_GONE}; `);
  return made.filter((color, at) => lumaOf(color) - lumaOf(gone[at]) >= PIECE_BLUED).map((color) => tint(color, "b"));
}

/** Where ticks hold no pieces still (HOLDS_PIECES): how fresh ones lose each light, a break a reading. */
function piecesFresh(node, foot, kind, torch) {
  const lights = pieceLights(foot, LAMP_REACH);
  const read = () => Object.entries(lights).map(([by, lit]) => [by, freshPieces(node, foot, kind, lit)]);
  const dark = Object.fromEntries(read());
  must(node, `${torch}; wait ${SETTLE}`);
  return Object.fromEntries(read().map(([by, torchlit]) => {
    const middle = dark[by].sort((one, other) => one - other)[Math.floor(dark[by].length / 2)];
    const losing = torchlit.filter((blue) => blue < middle * FRESH_KEEPS);
    return [by, { pixels: Math.min(dark[by].length, torchlit.length),
      lose: losing.length / Math.max(torchlit.length, 1) }];
  }));
}

/** Pieces of a block, made by the player: by each light, how they lose it beside a light block against in the dark. */
function piecesInDarkAndTorchlight(node, foot, kind) {
  const [x, y, z] = foot.map(Math.floor);
  const torch = `${x} ${y} ${z - 1}`;
  const losing = minecraftAtLeast(node, HOLDS_PIECES) ? piecesHeld : piecesFresh;
  try {
    must(node, `server setblock ${x} ${y} ${z} minecraft:white_concrete; server gamemode ${kind.mode} @p; `
      + `server tp @p ${foot[0] - MINER_WEST} ${foot[1]} ${foot[2]} -90 ${MINER_PITCH}; wait ${SETTLE}`);
    return { name: kind.name, ...losing(node, foot, kind,
      `server setblock ${torch} minecraft:light[level=${TORCH_LEVEL}]`) };
  } finally {
    send(node, `?release; ?tick unfreeze; ?luminel:light remove particles; ?server setblock ${torch} minecraft:air; `
      + `?server setblock ${x} ${y} ${z} minecraft:air`);
  }
}

/** Runs a check over a black platform before a black wall, handed the middle of its top, seen from the south. */
function onBlackPlatform(node, start, check) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const foot = over(center, 1);
  const platform = `${x - PLATFORM_HALF} ${y} ${z - PLATFORM_HALF} ${x + PLATFORM_HALF} ${y} ${z + PLATFORM_HALF}`;
  const wall = `${x - PLATFORM_HALF} ${y + 1} ${z - PIECES_WALL_NORTH} ${x + PLATFORM_HALF} ${y + PIECES_WALL_HIGH} `
    + `${z - PIECES_WALL_NORTH}`;
  try {
    [platform, wall].forEach((corners) => fillBlocks(node, corners, "black_concrete"));
    const camera = foot.map((coordinate, axis) => coordinate + PIECES_CAMERA[axis]);
    must(node, `camera at ${pos(camera)} look ${pos(foot)}; wait ${SETTLE}`);
    check(foot);
  } finally {
    send(node, `?camera reset; ?server gamemode creative @p; ?server tp @p ${start.join(" ")}; `
      + `?server fill ${wall} minecraft:air; ?server fill ${platform} minecraft:air`);
  }
}

function checkBlockParticles(node, start) {
  const read = PIECES.filter((kind) => !kind.scattered || minecraftAtLeast(node, HOLDS_PIECES));
  PIECES.filter((kind) => !read.includes(kind)).forEach(({ name }) => skip(`${name} pieces of a block by a light`,
    `before ${HOLDS_PIECES} frozen ticks hold no particles still, and those of each new break land elsewhere`));
  onBlackPlatform(node, start, (foot) => {
    for (const { name, ...lit } of read.map((kind) => piecesInDarkAndTorchlight(node, foot, kind))) {
      expect(Object.values(lit).every(({ pixels, lose }) => pixels >= PIECE_PIXELS && lose <= PIECES_LOSE),
        `${name} pieces of a block turn blue by a point light and by a spot at the eyes, and as much beside a light `
          + `block of level ${TORCH_LEVEL}`,
        Object.entries(lit).map(([by, { pixels, lose }]) => `${by}: ${pixels} pixels, ${(lose * 100).toFixed(1)}% `
          + "lose it").join("; "));
    }
  });
}

/** Runs steps, if any, and takes a picture right after them: its pixels as colors. */
function pixelsOf(node, crop, steps = "") {
  const { channels: each, bytes } = readPicture(must(node, `${steps}screenshot 1280 hud=off crop=${crop}`).file);
  return Array.from({ length: bytes.length / each }, (_, at) => ({ r: bytes[at * each], g: bytes[at * each + 1],
    b: bytes[at * each + 2] }));
}

const lumaOf = ({ r, g, b }) => 0.2126 * r + 0.7152 * g + 0.0722 * b;
/** How far a color is from gray, 0 to 1. */
const saturation = ({ r, g, b }) => (Math.max(r, g, b) - Math.min(r, g, b)) / Math.max(r, g, b, 1);

/** The mean color of a broken block's pieces and of a whole one beside them, by a strong warm light. */
function piecesBesideWhole(node, foot, block) {
  const [x, y, z] = foot.map(Math.floor);
  const [, broken] = PIECES;
  const strong = `${light(foot.map((at, axis) => at + STRONG_AT[axis]), STRONG_WARM, STRONG_WARM_REACH)} `
    + `count=${STRONG_COUNT}`;
  try {
    must(node, `server setblock ${x} ${y} ${z} minecraft:${block}; server setblock ${x + WHOLE_EAST} ${y} ${z} `
      + `minecraft:${block}; server gamemode ${broken.mode} @p; server tp @p ${foot[0] - MINER_WEST} ${foot[1]} `
      + `${foot[2]} -90 ${MINER_PITCH}; ${strong}; wait ${SETTLE}`);
    // Read at once, as the pieces live on where frozen ticks do not hold them (HOLDS_PIECES).
    const held = pixelsOf(node, broken.crop, `${broken.make(`${x},${y},${z}`)}; tick freeze; `);
    const whole = pixelsOf(node, WHOLE_CROP);
    photograph(node, `piece-colors-${block}`);
    must(node, `tick unfreeze; wait ${PIECES_GONE}`);
    const gone = pixelsOf(node, broken.crop);
    const pieces = held.filter((lit, at) => lumaOf(lit) - lumaOf(gone[at]) >= PIECE_BLUED);
    return { block, pixels: pieces.length, piece: meanOf(pieces), whole: meanOf(whole) };
  } finally {
    send(node, `?tick unfreeze; ?luminel:light remove particles; ?server setblock ${x} ${y} ${z} minecraft:air; `
      + `?server setblock ${x + WHOLE_EAST} ${y} ${z} minecraft:air`);
  }
}

function checkPieceColors(node, start) {
  onBlackPlatform(node, start, (foot) => {
    const [x, y, z] = foot.map(Math.floor);
    const roof = `${x - ROOF_HALF} ${y + ROOF_HIGH} ${z - ROOF_HALF} `
      + `${x + ROOF_HALF} ${y + ROOF_HIGH} ${z + ROOF_HALF}`;
    fillBlocks(node, roof, "black_concrete");
    for (const { block, pixels, piece, whole } of STRONG_BLOCKS.map((kind) => piecesBesideWhole(node, foot, kind))) {
      const bright = lumaOf(piece) / lumaOf(whole);
      const [colorful, least, most] = [saturation(piece), saturation(whole) - PIECE_PALER,
        saturation(channels(STRONG_WARM)) + PIECE_RICHER];
      expect(pixels >= PIECE_PIXELS && bright >= PIECE_BRIGHT[0] && bright <= PIECE_BRIGHT[1]
        && colorful >= least && colorful <= most,
      `by a warm light counting as ${STRONG_COUNT}, pieces of ${block} look like the whole block beside them, `
        + "nearly as bright and colored by the light as it is",
      `pieces ${told(piece)}, the block ${told(whole)}: ${(bright * 100).toFixed(0)}% as bright, saturation `
        + `${colorful.toFixed(2)} for ${least.toFixed(2)} to ${most.toFixed(2)}, ${pixels} pixels`);
    }
    send(node, `?server fill ${roof} minecraft:air`);
  });
}

export const CHECKS = [
  { name: "particles", needs: ["drawing", "particles"], run: checkParticles,
    about: "white dust and campfire smoke redden by a red light, smoke no brighter than daylight, glowing ones keep"
      + " their own light" },
  { name: "block-particles", needs: ["drawing", "particles", "spot-lights"], run: checkBlockParticles,
    about: "pieces of a mined and of a broken block take a point light and a spot at the eyes, beside a light block as"
      + " in the dark" },
  { name: "piece-colors", needs: ["drawing", "particles"], run: checkPieceColors,
    about: "by a strong warm light, pieces of stone and dirt look like the whole block beside them, in brightness and"
      + " color" },
];
