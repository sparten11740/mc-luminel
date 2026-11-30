// The checks of a light's life on the picture: moved, faded, crossed with a mod's glow, eased between ticks, a segment
// set the other way round, and the shapes of segment and spot lights.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, change, EASED_WITHIN, FADE_BETWEEN, FADE_GONE_BY, FADE_SAMPLES, layPad, LIGHT_HEIGHT, LIT, onPad, over,
  PART_WAY, photograph, pos, read, sampledTints, SETTLE, SPOT, STILL, SURFACE, tint,
} from "./pad.mjs";
import { expect, INSIDE_PACK, packBlooms } from "./run.mjs";

// How far each side of the pad's centre the moved light hangs first and then, beyond each other's reach, in blocks.
const MOVE_OFF = 3;
// A mod's glow: its height over the pad, how red it must show alone, and how far over the redder of the glow alone and
// the light alone a sample may read as the two cross.
const GLOW_HEIGHT = 0.02;
const GLOW_SEEN = 20;
const GLOW_OVER = 6;
// How much bluer (its blue less its red) the pad must read under a blue glow above a red than under a red above a blue,
// each added nearest first: drawn back to front, the alpha squared of the 510 between them (+62), and as much redder
// drawn in the order added.
const GLOW_NEARER_ON_TOP = 40;
// How long frames are watched once a light is recoloured: the keyframe, the tick eased over and a frame after it.
const WATCH = "5t";
// The most rounds from red to blue and back until a part-way frame is seen, over how many ticks their changes spread:
// below 20 frames a second ticks run in a batch before each frame, and only a batch's last tick shows part-way.
const SMOOTH_ROUNDS = 6;
const SMOOTH_SPREAD = 3;
// Its light's two colours, pure red and pure blue, so that a frame's blue share is how far it was eased.
const SMOOTH_RED = "ff0000";
const SMOOTH_BLUE = "0000ff";
// The segment set the other way round: its half length along x, height over the pad and reach, the rounds, how long
// each set is watched, and the fewest frames a round must record.
const TURNED_HALF = 2;
const TURNED_HEIGHT = 0.5;
const TURNED_REACH = 3;
const TURNED_ROUNDS = 4;
const TURNED_WATCH = "10t";
const TURNED_LEAST_FRAMES = 10;
// A segment light's half length, height over the pad and reach, too short for a point at its middle to reach the pad
// under its ends; and how far past its end and beside its middle its control spots lie, in blocks.
const SEGMENT_HALF = 3;
const SEGMENT_HEIGHT = 0.5;
const SEGMENT_REACH = 2.5;
const SEGMENT_BEYOND = 3;
const SEGMENT_BESIDE = 4;
// The spot light's height and reach, in blocks, and its cones in degrees, a disc about two blocks across; the spot
// beside, within its reach some 40 degrees off its aim, and the least a light without a cone must tint it there: 20
// before the falloff of 19 November times the share of its strength a point keeps there (0.76 at reach 12 of reach 6).
const SPOT_HEIGHT = 3;
const SPOT_REACH = 12;
const SPOT_CONE = [10, 20];
const SPOT_BESIDE = 2.5;
const BESIDE_LIT = 15;
// Under a pack whose bloom carries a pool past its edge, the most of the point light's tint beside that the spot light
// may leave there: its pool's bloom.
const SPOT_BLOOM_SHARE = 0.25;

function checkMoves(node, start) {
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -MOVE_OFF), east: onPad(centre, MOVE_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight("mover", over(spots.west, LIGHT_HEIGHT), "red"), spots);
  const moved = read(node, `luminel:light move mover ${pos(over(spots.east, LIGHT_HEIGHT))}`, spots);
  const [westLit, eastLit, eastMoved, westMoved] = [change(before, lit, "west", "r"),
    change(before, lit, "east", "r"), change(before, moved, "east", "r"), change(before, moved, "west", "r")];
  expect(westLit >= LIT && Math.abs(eastLit) < STILL && eastMoved >= LIT && Math.abs(westMoved) < STILL,
    "a light moved lights the pad where it is now and no longer where it was",
    `west +${westLit}, east ${eastLit}; moved east: east +${eastMoved}, west ${westMoved}`);
}

function checkFades(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const lit = read(node, addLight("fading", over(centre, LIGHT_HEIGHT), "red"), spots);
  const reply = must(node, `luminel:light remove fading; sample pixels lit=@${pos(over(centre, SURFACE))} r=${SPOT} `
    + `every 1t x${FADE_SAMPLES}`);
  const base = tint(before.lit, "r");
  const full = tint(lit.lit, "r") - base;
  const left = sampledTints(reply, "lit", "r").map((value) => value - base);
  const between = left.some((tinted) => tinted > FADE_BETWEEN[0] * full && tinted < FADE_BETWEEN[1] * full);
  const gone = left.slice(FADE_GONE_BY - 1).every((tinted) => Math.abs(tinted) < STILL);
  expect(full >= LIT && between && gone, "a removed light fades out over a few ticks, no pop",
    `lit +${Math.round(full)}, then a tick apart ${left.map(Math.round).join(" ")}`);
}

/**
 * A mod's glow, drawn over Luminel's light as the frame's quads and giving way to it, crossed with a red light fading
 * in: the redness sampled a tick apart and of the light alone, over the bare pad's; the light is taken away again.
 */
function glowCrossing(node, centre, base) {
  const glow = `luminel:glow over ${pos(over(centre, GLOW_HEIGHT))} light=crossing`;
  const spot = `lit=@${pos(over(centre, SURFACE))} r=${SPOT}`;
  must(node, `${glow}; wait ${SETTLE}`);
  const reply = must(node, `${addLight("crossing", over(centre, LIGHT_HEIGHT), "red")}; sample pixels ${spot} `
    + `every 1t x${FADE_SAMPLES}`);
  const light = tint(read(node, "", { lit: centre }).lit, "r") - base;
  must(node, `luminel:light remove crossing; wait ${SETTLE}`);
  return { samples: sampledTints(reply, "lit", "r").map((value) => value - base), light };
}

function checkGlow(node, start) {
  const centre = layPad(node, start);
  const base = tint(read(node, "", { lit: centre }).lit, "r");
  const over = glowCrossing(node, centre, base);
  const glow = tint(read(node, "", { lit: centre }).lit, "r") - base;
  const { quads } = must(node, "luminel:status");
  photograph(node, "glow");
  const most = Math.max(glow, over.light) + GLOW_OVER;
  expect(glow >= GLOW_SEEN && quads === 1 && over.light >= LIT && over.samples.every((seen) => seen <= most),
    "a glow drawn as quads from the announced moment crosses with its light without a flash",
    `glow +${Math.round(glow)} (${quads} quad), light +${Math.round(over.light)}, crossing `
    + `${over.samples.map(Math.round).join(" ")}`);
  glowAdded(node, centre);
  glowsOverlapping(node, centre);
}

/** A colour read, as its red, green and blue rounded. */
function rgb(seen) {
  return ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(",");
}

/** The glow blended over the pad dims its blue; added to it, it dims no channel. */
function glowAdded(node, centre) {
  const glow = `luminel:glow over ${pos(over(centre, GLOW_HEIGHT))}`;
  const bare = read(node, "luminel:glow off", { lit: centre }).lit;
  const blended = read(node, glow, { lit: centre }).lit;
  const added = read(node, `${glow} blend=add`, { lit: centre }).lit;
  must(node, "luminel:glow off");
  expect(blended.b <= bare.b - STILL && ["r", "g", "b"].every((channel) => added[channel] >= bare[channel] - 1)
    && added.r >= bare.r + GLOW_SEEN,
    "a glow added to the picture reddens the pad and dims none of its channels, where blended over it dims its blue",
    `pad ${rgb(bare)}, blended ${rgb(blended)}, added ${rgb(added)}`);
}

/** Two blended glows overlapping, the nearer added first as a mod adds them: the nearer covers the farther. */
function glowsOverlapping(node, centre) {
  const glow = `luminel:glow over ${pos(over(centre, GLOW_HEIGHT))}`;
  const blueAbove = read(node, `${glow} colour=ff0000 above=0000ff`, { lit: centre }).lit;
  photograph(node, "glows-overlapping");
  const redAbove = read(node, `${glow} colour=0000ff above=ff0000`, { lit: centre }).lit;
  must(node, "luminel:glow off");
  const bluer = (blueAbove.b - blueAbove.r) - (redAbove.b - redAbove.r);
  expect(bluer >= GLOW_NEARER_ON_TOP, "of two glows overlapping, the nearer covers the farther, though added first",
    `blue above red ${rgb(blueAbove)}, red above blue ${rgb(redAbove)}: bluer by ${Math.round(bluer)}`);
}

/** How far a colour, rrggbb, lies from red to blue: its blue over its red and blue together, 0 red to 1 blue. */
function blueShare(colour) {
  const [red, blue] = [parseInt(colour.slice(0, 2), 16), parseInt(colour.slice(4, 6), 16)];
  return red + blue === 0 ? 0 : blue / (red + blue);
}

// Blockpilot's pixels read only the last frame before a tick, so frames are read as handed (luminel:watch).
function checkSmooth(node, start) {
  const centre = layPad(node, start);
  const at = over(centre, LIGHT_HEIGHT);
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const red = read(node, addLight("smoother", at, SMOOTH_RED), spots);
  const changes = [];
  for (let round = 0; round < SMOOTH_ROUNDS && !changes.some((watched) => watched.partWay.length > 0); round++) {
    const delay = round % SMOOTH_SPREAD;
    changes.push(watchChange(node, at, SMOOTH_BLUE, delay), watchChange(node, at, SMOOTH_RED, delay));
  }
  const blue = read(node, `luminel:light move smoother ${pos(at)} colour=${SMOOTH_BLUE}`, spots);
  const hard = must(node, `luminel:smooth off; luminel:watch start ${pos(at)}; `
    + `luminel:light move smoother ${pos(at)} colour=${SMOOTH_RED}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const redAgain = read(node, "", spots);
  const partWay = changes.reduce((count, watched) => count + watched.partWay.length, 0);
  const frames = changes.reduce((count, watched) => count + watched.frames.length, 0);
  const shown = changes.find((watched) => watched.partWay.length > 0 || !watched.held) ?? changes[changes.length - 1];
  expect(partWay > 0 && changes.every((watched) => watched.held),
    "a light set from red to blue and back is eased between them over the tick, each frame by its partial tick",
    `${changes.length} changes, ${frames} frames, ${partWay} part-way; to ${shown.to}: `
      + shown.frames.map((frame) => `${frame.colour}@${Number(frame.partial).toFixed(2)}`).join(" "));
  const allRed = hard.length > 0 && hard.every((frame) => frame.colour === SMOOTH_RED);
  expect(allRed, "with smoothing off, every frame from the change on is handed the light as set",
    `${hard.length} frames: ${[...new Set(hard.map((frame) => frame.colour))].join(" ")}`);
  const [redTint, blueTint, redAgainTint] = [change(before, red, "lit", "r"), change(before, blue, "lit", "b"),
    change(before, redAgain, "lit", "r")];
  expect(redTint >= LIT && blueTint >= LIT && redAgainTint >= LIT, "the pad under it turns red, blue and red again",
    `red +${redTint}, blue +${blueTint}, red again +${redAgainTint}`);
}

/**
 * A segment whose colour runs from red to blue, set again the other way round in its smooth group, its colours with
 * its ends, as two owners giving a strip from different corners do, four times: every frame luminel:watch records from
 * each set hands the backend red at the strip's west end. Eased from the colour of the end each had been, the colours
 * swap along it at once and ease back over the next tick, the west end handed blue first. Read by what is handed, as
 * the pad by its red and its blue end reads nearly alike in luma, and a sample a tick comes late in the easing tick.
 */
function checkSegmentTurned(node, start) {
  const centre = layPad(node, start);
  const west = over(onPad(centre, -TURNED_HALF, 0), TURNED_HEIGHT);
  const east = over(onPad(centre, TURNED_HALF, 0), TURNED_HEIGHT);
  const strip = (from, to, colour, end) => `luminel:light add turned ${pos(from)} ${pos(to)} colour=${colour} `
    + `endcolour=${end} reach=${TURNED_REACH}`;
  try {
    must(node, `luminel:smooth on; ${strip(west, east, SMOOTH_RED, SMOOTH_BLUE)}; wait ${SETTLE}`);
    const rounds = [];
    for (let round = 0; round < TURNED_ROUNDS; round++) {
      const turn = round % 2 === 0 ? strip(east, west, SMOOTH_BLUE, SMOOTH_RED)
        : strip(west, east, SMOOTH_RED, SMOOTH_BLUE);
      const rows = must(node, `luminel:watch start ${pos(west)}; wait ${round + 1}t; ${turn}; wait ${TURNED_WATCH}; `
        + "luminel:watch stop").rows ?? [];
      rounds.push({ frames: rows.length, wrong: rows.filter((row) => row.at_colour !== SMOOTH_RED)
        .map((row) => `${row.at_colour}@${Number(row.partial).toFixed(2)}`) });
    }
    expect(rounds.every((round) => round.frames >= TURNED_LEAST_FRAMES && round.wrong.length === 0), "a segment"
      + " whose colour runs, set again the other way round in a smooth group, keeps each end's colour, frame by frame",
    rounds.map((round) => `${round.wrong.length} of ${round.frames} frames handed the west end another colour than`
      + ` ${SMOOTH_RED}${round.wrong.length ? `: ${round.wrong.slice(0, 8).join(" ")}` : ""}`).join("; "));
  } finally {
    send(node, "?luminel:light remove turned");
  }
}

/**
 * Sets the smooth check's light to a colour so many ticks after watching starts and watches the frames handed to the
 * backend: those part-way, and whether it held as easing has it (each part-way frame as far on as its partial tick,
 * none further back than the one before, the last at the colour set).
 */
function watchChange(node, at, to, delay) {
  const rows = must(node, `luminel:watch start ${pos(at)}; ${delay > 0 ? `wait ${delay}t; ` : ""}`
    + `luminel:light move smoother ${pos(at)} colour=${to}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const frames = rows.map((frame) => ({ ...frame,
    share: to === SMOOTH_BLUE ? blueShare(frame.colour) : 1 - blueShare(frame.colour) }));
  const partWay = frames.filter((frame) => frame.share > PART_WAY[0] && frame.share < PART_WAY[1]);
  const byPartialTick = partWay.every((frame) => Math.abs(frame.share - frame.partial) <= EASED_WITHIN);
  const inOrder = frames.every((frame, index) => index === 0 || frame.share >= frames[index - 1].share);
  const endsSet = frames.length > 0 && frames[frames.length - 1].share === 1;
  return { to, frames, partWay, held: byPartialTick && inOrder && endsSet };
}

function checkSegment(node, start) {
  const centre = layPad(node, start);
  const [west, east] = [onPad(centre, -SEGMENT_HALF), onPad(centre, SEGMENT_HALF)];
  const spots = { west, middle: centre, east, beyond: onPad(east, SEGMENT_BEYOND), beside: onPad(centre, 0,
    SEGMENT_BESIDE) };
  const before = read(node, "", spots);
  const lit = read(node, `luminel:light add band ${pos(over(west, SEGMENT_HEIGHT))} ${pos(over(east, SEGMENT_HEIGHT))} `
    + `colour=red reach=${SEGMENT_REACH}`, spots);
  const rises = Object.fromEntries(Object.keys(spots).map((name) => [name, change(before, lit, name, "r")]));
  const band = ["west", "middle", "east"].every((name) => rises[name] >= LIT);
  const outside = ["beyond", "beside"].every((name) => Math.abs(rises[name]) < STILL);
  expect(band && outside, "a segment light lights the pad along its whole length and not past it or beside it",
    Object.entries(rises).map(([name, rise]) => `${name} ${rise}`).join(", "));
}

function checkSpot(node, start, status) {
  const centre = layPad(node, start);
  const spots = { under: centre, beside: onPad(centre, SPOT_BESIDE) };
  const lamp = `luminel:light add lamp ${pos(over(centre, SPOT_HEIGHT))} colour=red reach=${SPOT_REACH}`;
  const before = read(node, "", spots);
  const point = read(node, lamp, spots);
  const down = read(node, `${lamp} aim=0,-1,0 cone=${SPOT_CONE.join(",")}`, spots);
  photograph(node, "spot");
  const sideways = read(node, `luminel:light move lamp ${pos(over(centre, SPOT_HEIGHT))} aim=1,0,0`, spots);
  send(node, "?luminel:light remove lamp");
  const [pointBeside, under, beside, turned] = [change(before, point, "beside", "r"),
    change(before, down, "under", "r"), change(before, down, "beside", "r"), change(before, sideways, "under", "r")];
  const blooms = status.backend === INSIDE_PACK && packBlooms(node);
  const besideBelow = blooms ? pointBeside * SPOT_BLOOM_SHARE : STILL;
  expect(pointBeside >= BESIDE_LIT && under >= LIT && Math.abs(beside) < besideBelow && Math.abs(turned) < STILL,
    "a spot light aimed down tints the pad under it and not beside it, where a point light tints both, and aimed "
      + "sideways leaves the pad under it as it was",
    `a point beside +${pointBeside}; the spot under +${under}, beside ${beside}`
      + `${blooms ? ` (its pool's bloom, below ${Math.round(besideBelow)})` : ""}; aimed sideways, under ${turned}`);
}

export const CHECKS = [
  { name: "moves", needs: ["drawing"], run: checkMoves,
    about: "a light moved lights where it is now and no longer where it was" },
  { name: "fades", needs: ["drawing"], run: checkFades, about: "a removed light fades out over a few ticks, no pop" },
  { name: "glow", needs: ["drawing", "after-lights"], run: checkGlow,
    about: "a mod's glow drawn as quads from the announced moment crosses with its light without a flash, and the "
      + "nearer of two covers the farther" },
  { name: "smooth", needs: ["drawing"], run: checkSmooth,
    about: "a light recoloured is eased over the tick, frame by frame, unless its group is not smooth" },
  { name: "segment-turned", needs: ["drawing"], run: checkSegmentTurned,
    about: "a segment whose colour runs, set again the other way round in a smooth group, keeps each end's colour,"
      + " frame by frame, with no sweep along it" },
  { name: "segment", needs: ["drawing", "own-shading"], run: checkSegment,
    about: "a segment light lights a band along its whole length" },
  { name: "spot", needs: ["drawing", "spot-lights"], run: checkSpot,
    about: "a spot light lights the pad within its cone and nowhere else" },
];
