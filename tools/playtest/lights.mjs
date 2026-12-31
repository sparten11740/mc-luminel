// The checks of a light's life on the picture: moved, faded, crossed with a mod's glow, a mod's textured glow over it,
// eased between ticks, a segment set the other way round, the shapes of segment and spot lights, and a light's falloff.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, apart, CAMERA_HEIGHT, change, CONTROL_OFF, EASED_WITHIN, FADE_BETWEEN, FADE_GONE_BY, FADE_SAMPLES, layPad,
  LIGHT_HEIGHT, LIT, onPad, over, PART_WAY, photograph, pos, read, sampledTints, SETTLE, shownRgb, SPOT, STILL, SURFACE,
  tint,
} from "./pad.mjs";
import { expect, INSIDE_PACK, loggedSince, logMark, packBlooms } from "./run.mjs";

// How far each side of the pad's center the moved light hangs first and then, beyond each other's reach, in blocks.
const MOVE_OFF = 3;
// A mod's glow: its height over the pad, how red it must show alone, and how far over the redder of the glow alone and
// the light alone a sample may read as the two cross.
const GLOW_HEIGHT = 0.02;
const GLOW_SEEN = 20;
const GLOW_OVER = 6;
// How far east and west of the pad's middle a glow lies and the spot read beside it with the HUD on, in blocks.
const HUD_GLOW_OFF = 2;
// How much bluer (its blue less its red) the pad must read under a blue glow above a red than under a red above a blue,
// each added nearest first: drawn back to front, the alpha squared of the 510 between them (+62), and as much redder
// drawn in the order added.
const GLOW_NEARER_ON_TOP = 40;
// A textured glow, the play tests' green and blue texels on a square two blocks wide: how far west and east of its
// middle each texel is read, in blocks; the least a texel's channel must show over the other two; the most any channel
// of the blue texel tinted yellow may read; and the least the texel added to the pad must raise its channel.
const TEXEL_OFF = 0.6;
const TEXEL_SEEN = 120;
const TINTED_DARK = 20;
const TEXEL_ADDED = 60;
// Pairs of textured and plain squares that fill the frame's quad budget. Shift the even grid half a square each
// way so the two samples lie inside the nearest square, away from its edges.
const GLOW_PAIRS = 4096;
const HALF_SQUARE = 1;
// The slab of stone over it, its height over the pad and half width, in blocks; the camera's height through
// blindness's fog, near enough to see the glow, and the least green it must show from there; an id nothing holds.
const SLAB_HEIGHT = 2;
const SLAB_HALF = 1;
const BLIND_NEAR = 2;
const BLIND_SEEN = 40;
const MISSING_TEXTURE = "luminel:playtest/missing";
// A texture of the game's own resource pack, shown tinted green.
const PACK_TEXTURE = "minecraft:textures/block/white_concrete.png";
// The play tests' white texel beside a clear black one, tinted grey as bright as the pad: where their border is read,
// in blocks east of the square's middle, from the white texel's middle at -0.5 to the clear one's at 0.5; and how far
// under the darker of the pad and the texel a channel may read there, where filtering straight alpha would darken the
// pad's brightest channel by up to a quarter.
const BORDER_AT = [-0.4, -0.2, 0, 0.2, 0.4];
const BORDER_SLACK = 8;
// How long frames are watched once a light is recolored: the keyframe, the tick eased over and a frame after it.
const WATCH = "5t";
// The most rounds from red to blue and back until a part-way frame is seen, over how many ticks their changes spread:
// below 20 frames a second ticks run in a batch before each frame, and only a batch's last tick shows part-way.
const SMOOTH_ROUNDS = 6;
const SMOOTH_SPREAD = 3;
// Its light's two colors, pure red and pure blue, so that a frame's blue share is how far it was eased.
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
// The light dimming less on its way: its reach and its height over the pad, half of it, so that its control spot lies
// past its reach, in blocks; and how many usual lights the gentlest is to read as there, held to them rather than to a
// share of one's tint, as a pack's curve takes much of the light back.
const GENTLE_REACH = 8;
const GENTLE_HEIGHT = 4;
const GENTLE_COUNT = 5;

function checkMoves(node, start) {
  const center = layPad(node, start);
  const spots = { west: onPad(center, -MOVE_OFF), east: onPad(center, MOVE_OFF) };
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
  const center = layPad(node, start);
  const spots = { lit: center };
  const before = read(node, "", spots);
  const lit = read(node, addLight("fading", over(center, LIGHT_HEIGHT), "red"), spots);
  const reply = must(node, `luminel:light remove fading; sample pixels lit=@${pos(over(center, SURFACE))} r=${SPOT} `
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
function glowCrossing(node, center, base) {
  const glow = `luminel:glow over ${pos(over(center, GLOW_HEIGHT))} light=crossing`;
  const spot = `lit=@${pos(over(center, SURFACE))} r=${SPOT}`;
  must(node, `${glow}; wait ${SETTLE}`);
  const reply = must(node, `${addLight("crossing", over(center, LIGHT_HEIGHT), "red")}; sample pixels ${spot} `
    + `every 1t x${FADE_SAMPLES}`);
  const light = tint(read(node, "", { lit: center }).lit, "r") - base;
  must(node, `luminel:light remove crossing; wait ${SETTLE}`);
  return { samples: sampledTints(reply, "lit", "r").map((value) => value - base), light };
}

function checkGlow(node, start) {
  const center = layPad(node, start);
  const base = tint(read(node, "", { lit: center }).lit, "r");
  const over = glowCrossing(node, center, base);
  const glow = tint(read(node, "", { lit: center }).lit, "r") - base;
  const { quads } = must(node, "luminel:status");
  photograph(node, "glow");
  const most = Math.max(glow, over.light) + GLOW_OVER;
  expect(glow >= GLOW_SEEN && quads === 1 && over.light >= LIT && over.samples.every((seen) => seen <= most),
    "a glow drawn as quads from the announced moment crosses with its light without a flash",
    `glow +${Math.round(glow)} (${quads} quad), light +${Math.round(over.light)}, crossing `
    + `${over.samples.map(Math.round).join(" ")}`);
  glowAdded(node, center);
  glowsOverlapping(node, center);
}

/** A color read, as its red, green and blue rounded. */
function rgb(seen) {
  return ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(",");
}

/** The glow blended over the pad dims its blue; added to it, it dims no channel. */
function glowAdded(node, center) {
  const glow = `luminel:glow over ${pos(over(center, GLOW_HEIGHT))}`;
  const bare = read(node, "luminel:glow off", { lit: center }).lit;
  const blended = read(node, glow, { lit: center }).lit;
  const added = read(node, `${glow} blend=add`, { lit: center }).lit;
  must(node, "luminel:glow off");
  expect(blended.b <= bare.b - STILL && ["r", "g", "b"].every((channel) => added[channel] >= bare[channel] - 1)
    && added.r >= bare.r + GLOW_SEEN,
    "a glow added to the picture reddens the pad and dims none of its channels, where blended over it dims its blue",
    `pad ${rgb(bare)}, blended ${rgb(blended)}, added ${rgb(added)}`);
}

/** Two blended glows overlapping, the nearer added first as a mod adds them: the nearer covers the farther. */
function glowsOverlapping(node, center) {
  const glow = `luminel:glow over ${pos(over(center, GLOW_HEIGHT))}`;
  const blueAbove = read(node, `${glow} color=ff0000 above=0000ff`, { lit: center }).lit;
  photograph(node, "glows-overlapping");
  const redAbove = read(node, `${glow} color=0000ff above=ff0000`, { lit: center }).lit;
  must(node, "luminel:glow off");
  const bluer = (blueAbove.b - blueAbove.r) - (redAbove.b - redAbove.r);
  expect(bluer >= GLOW_NEARER_ON_TOP, "of two glows overlapping, the nearer covers the farther, though added first",
    `blue above red ${rgb(blueAbove)}, red above blue ${rgb(redAbove)}: bluer by ${Math.round(bluer)}`);
}

/**
 * A mod's textured glow over a red light, at full strength, the play tests' two texels across it: each shows its own
 * color and none of the red, tinted by its corners' color, as overlay quads and added too; a texture of the game's
 * resource pack shows too; an untextured square nearer the camera covers it, a slab of stone nearer still hides it,
 * blindness's fog fades it as for its untextured quads where the game's fog applies; a clear texel darkens nothing
 * beside an opaque one; and a texture nothing holds draws nothing, said once in the log. Under a shader pack, only
 * that each kind shows (texturedGlowUnderPack).
 */
function checkTexturedGlow(node, start, status) {
  const center = layPad(node, start);
  const spots = { west: onPad(center, -TEXEL_OFF), east: onPad(center, TEXEL_OFF) };
  const glow = (options, at = center) => `luminel:glow over ${pos(over(at, GLOW_HEIGHT))} strength=1 ${options}`;
  const shownGlow = glow("texture=pair color=ffffff");
  try {
    const bare = read(node, addLight("under", over(center, LIGHT_HEIGHT), "red"), spots);
    if (status.shader_pack) {
      texturedGlowUnderPack(node, spots, glow);
      return;
    }
    // Grow the shared index buffer before checking the small runs that follow.
    const grid = onPad(center, HALF_SQUARE, HALF_SQUARE);
    const full = read(node, glow(`texture=pair color=ffffff above=00ff00 quads=${GLOW_PAIRS}`, grid), spots);
    const { quads } = must(node, "luminel:status");
    expect(quads === GLOW_PAIRS * 2 && tint(full.west, "g") >= TEXEL_SEEN && tint(full.east, "g") >= TEXEL_SEEN,
      "the nearest plain square covers both texels in a full batch of mixed quads",
      `${quads} quads, west ${rgb(full.west)}, east ${rgb(full.east)}`);
    const shown = read(node, shownGlow, spots);
    photograph(node, "textured-glow");
    const tinted = read(node, glow("texture=pair color=ffff00"), spots);
    const overlay = read(node, glow("texture=pair color=ffffff blend=overlay"), spots);
    const added = read(node, glow("texture=pair color=ffffff blend=add"), spots);
    const covered = read(node, glow("texture=pair color=ffffff above=ff0000"), spots);
    const packed = read(node, glow(`texture=${PACK_TEXTURE} color=00ff00`), spots);
    const seen = (read) => `${rgb(read.west)} | ${rgb(read.east)}`;
    expect(tint(bare.west, "r") >= LIT && tint(shown.west, "g") >= TEXEL_SEEN && tint(shown.east, "b") >= TEXEL_SEEN,
      "a textured glow over a red light shows its texture's green texel west and its blue one east, none of the red",
      `pad ${seen(bare)}, glow ${seen(shown)}`);
    expect(tint(tinted.west, "g") >= TEXEL_SEEN && Math.max(tinted.east.r, tinted.east.g, tinted.east.b) <= TINTED_DARK,
      "tinted yellow, its green texel stays green and its blue one turns black, the texture times its color",
      `tinted ${seen(tinted)}`);
    expect(tint(overlay.west, "g") >= TEXEL_SEEN && tint(overlay.east, "b") >= TEXEL_SEEN
      && added.west.g >= bare.west.g + TEXEL_ADDED && added.east.b >= bare.east.b + TEXEL_ADDED
      && ["r", "g", "b"].every((channel) => added.west[channel] >= bare.west[channel] - 1),
      "drawn after translucents it shows the same, and added it adds each texel's color, dimming none of the pad's",
      `overlay ${seen(overlay)}, added ${seen(added)}`);
    expect(tint(covered.west, "r") >= TEXEL_SEEN && tint(covered.east, "r") >= TEXEL_SEEN,
      "an untextured square a block nearer the camera, added first, covers it: drawn back to front across textures",
      `covered ${seen(covered)}`);
    expect(tint(packed.west, "g") >= TEXEL_SEEN && tint(packed.east, "g") >= TEXEL_SEEN,
      "a texture of the game's own resource pack shows, tinted green", `${PACK_TEXTURE} ${seen(packed)}`);
    texturedGlowBorder(node, center, glow);
    texturedGlowHidden(node, center, spots, shownGlow);
    texturedGlowFogged(node, center, spots, shownGlow);
    texturedGlowMissing(node, spots, glow, bare);
  } finally {
    send(node, "?luminel:glow off; ?luminel:light remove under");
  }
}

/**
 * Under a shader pack, which grades colors its own way and under which mods' quads are drawn unfogged: an untextured
 * glow and the play tests' two texels, each blended and added, and a resource pack's texture each move both spots from
 * a read without them taken just before, by more than the pad drifts between such reads; the two texels move their
 * spots apart; blended, a texel dims a channel of the pad, and added, none. No color is judged.
 */
function texturedGlowUnderPack(node, spots, glow) {
  const looks = {
    untextured: "color=ffffff", "untextured added": "color=ffffff blend=add",
    "pack texture": `texture=${PACK_TEXTURE} color=00ff00`, "textured added": "texture=pair color=ffffff blend=add",
    textured: "texture=pair color=ffffff",
  };
  const offs = [];
  const seen = {};
  for (const [name, options] of Object.entries(looks)) {
    offs.push(read(node, "luminel:glow off", spots));
    seen[name] = { off: offs.at(-1), on: read(node, glow(options), spots) };
  }
  photograph(node, "textured-glow-pack");
  offs.push(read(node, "luminel:glow off", spots));
  const names = Object.keys(spots);
  const channels = ["r", "g", "b"];
  const drift = Math.max(...offs.slice(1).flatMap((off, at) => names.map((spot) => apart(off[spot], offs[at][spot]))));
  const shows = drift + GLOW_SEEN;
  const unseen = Object.keys(looks).filter((name) => names.some((spot) =>
    apart(seen[name].on[spot], seen[name].off[spot]) < shows));
  const change = ({ off, on }, spot) => Object.fromEntries(channels.map((channel) => [channel,
    on[spot][channel] - off[spot][channel]]));
  const texels = apart(change(seen.textured, "west"), change(seen.textured, "east"));
  const dims = ({ off, on }) => Math.max(...names.flatMap((spot) => channels.map((channel) =>
    off[spot][channel] - on[spot][channel])));
  expect(unseen.length === 0 && texels >= shows && dims(seen.textured) >= shows
    && dims(seen["textured added"]) <= drift + STILL,
    "under a shader pack every kind of quad shows, untextured and textured, its two texels apart, blended covering the"
      + " pad and added dimming none of it",
    `drift ${Math.round(drift)}; ${Object.entries(seen).map(([name, { off, on }]) => `${name} `
      + names.map((spot) => `${rgb(off[spot])} to ${rgb(on[spot])}`).join(" | ")).join("; ")}`
      + `${unseen.length ? `; unseen: ${unseen.join(", ")}` : ""}`);
}

/**
 * A white texel beside a clear black one, magnified across the square, tinted as bright as the pad: filtered
 * premultiplied, their border reads, in every channel, at least as bright as the darker of the pad and the texel, the
 * clear one adding no black.
 */
function texturedGlowBorder(node, center, glow) {
  const spots = Object.fromEntries(BORDER_AT.map((east, at) => [`border${at}`, onPad(center, east)]));
  const pad = read(node, "luminel:glow off", spots);
  const middle = pad[`border${BORDER_AT.indexOf(0)}`];
  const grey = Math.round(Math.max(middle.r, middle.g, middle.b)).toString(16).padStart(2, "0").repeat(3);
  const shown = read(node, glow(`texture=clear color=${grey}`), { ...spots, texel: onPad(center, -TEXEL_OFF) });
  const dark = Object.keys(spots).flatMap((name) => ["r", "g", "b"]
    .filter((channel) => shown[name][channel] < Math.min(pad[name][channel], shown.texel[channel]) - BORDER_SLACK)
    .map((channel) => `${name}.${channel}`));
  expect(dark.length === 0, "a clear texel stored black darkens nothing beside an opaque one, filtered premultiplied",
    `texel ${rgb(shown.texel)}; pad ${Object.keys(spots).map((name) => rgb(pad[name])).join(" | ")}; border `
      + `${Object.keys(spots).map((name) => rgb(shown[name])).join(" | ")}${dark.length ? `; darker ${dark}` : ""}`);
}

/** The textured glow under a slab of stone over the pad: the pad's spots read as the slab does without it. */
function texturedGlowHidden(node, center, spots, shownGlow) {
  const [x, y, z] = center.map(Math.floor);
  const slab = `${x - SLAB_HALF} ${y + SLAB_HEIGHT} ${z - SLAB_HALF} ${x + SLAB_HALF} ${y + SLAB_HEIGHT} `
    + `${z + SLAB_HALF}`;
  try {
    const without = read(node, `luminel:glow off; server fill ${slab} minecraft:stone`, spots);
    const behind = read(node, shownGlow, spots);
    expect(apart(behind, without) < STILL, "a textured glow behind a nearer block is hidden by it",
      `slab ${rgb(without.west)} | ${rgb(without.east)}, with the glow behind it ${rgb(behind.west)} | `
        + `${rgb(behind.east)}`);
  } finally {
    send(node, `?server fill ${slab} minecraft:air`);
  }
}

/** The textured glow through blindness's fog: its green texel shows from near, and nothing of it from ten blocks. */
function texturedGlowFogged(node, center, spots, shownGlow) {
  must(node, "server effect give @p minecraft:blindness infinite 0 true; wait 40t");
  try {
    const [near, far] = [BLIND_NEAR, CAMERA_HEIGHT].map((height) => {
      const before = read(node, `luminel:glow off; camera at ${pos(over(center, height))} look ${pos(center)}`, spots);
      return change(before, read(node, shownGlow, spots), "west", "g");
    });
    expect(near >= BLIND_SEEN && Math.abs(far) < STILL, "a textured glow fades in blindness's fog as the game's does",
      `its green from ${BLIND_NEAR} blocks +${near}, from ${CAMERA_HEIGHT} ${far}`);
  } finally {
    send(node, `?server effect clear @p; ?camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}`);
  }
}

/**
 * A glow naming a texture nothing holds: the pad reads as without it, and the log says so once for its id, new each run
 * as a client logs an id once. A square sorted after the missing one still draws at its own offset.
 */
function texturedGlowMissing(node, spots, glow, bare) {
  const id = `${MISSING_TEXTURE}_${Date.now().toString(36)}`;
  const mark = logMark(node);
  const missing = read(node, glow(`texture=${id} color=ffffff`), spots);
  for (const blend of ["", " blend=overlay"]) {
    const above = read(node, glow(`texture=${id} color=ffffff above=0000ff${blend}`), spots);
    expect(tint(above.west, "b") >= TEXEL_SEEN && tint(above.east, "b") >= TEXEL_SEEN,
      "a missing texture leaves the blue square above it at its sorted offset",
      `west ${rgb(above.west)}, east ${rgb(above.east)}${blend}`);
  }
  const told = loggedSince(node, mark).filter((line) => line.includes(id));
  expect(apart(missing.west, bare.west) < STILL && told.length === 1,
    "a glow naming a texture nothing holds draws nothing, said once in the log",
    `pad ${rgb(bare.west)}, with the glow ${rgb(missing.west)}; ${told.length} lines name it`);
}

/** How far a color, rrggbb, lies from red to blue: its blue over its red and blue together, 0 red to 1 blue. */
function blueShare(color) {
  const [red, blue] = [parseInt(color.slice(0, 2), 16), parseInt(color.slice(4, 6), 16)];
  return red + blue === 0 ? 0 : blue / (red + blue);
}

// Blockpilot's pixels read only the last frame before a tick, so frames are read as handed (luminel:watch).
function checkSmooth(node, start) {
  const center = layPad(node, start);
  const at = over(center, LIGHT_HEIGHT);
  const spots = { lit: center };
  const before = read(node, "", spots);
  const red = read(node, addLight("smoother", at, SMOOTH_RED), spots);
  const changes = [];
  for (let round = 0; round < SMOOTH_ROUNDS && !changes.some((watched) => watched.partWay.length > 0); round++) {
    const delay = round % SMOOTH_SPREAD;
    changes.push(watchChange(node, at, SMOOTH_BLUE, delay), watchChange(node, at, SMOOTH_RED, delay));
  }
  const blue = read(node, `luminel:light move smoother ${pos(at)} color=${SMOOTH_BLUE}`, spots);
  const hard = must(node, `luminel:smooth off; luminel:watch start ${pos(at)}; `
    + `luminel:light move smoother ${pos(at)} color=${SMOOTH_RED}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const redAgain = read(node, "", spots);
  const partWay = changes.reduce((count, watched) => count + watched.partWay.length, 0);
  const frames = changes.reduce((count, watched) => count + watched.frames.length, 0);
  const shown = changes.find((watched) => watched.partWay.length > 0 || !watched.held) ?? changes[changes.length - 1];
  expect(partWay > 0 && changes.every((watched) => watched.held),
    "a light set from red to blue and back is eased between them over the tick, each frame by its partial tick",
    `${changes.length} changes, ${frames} frames, ${partWay} part-way; to ${shown.to}: `
      + shown.frames.map((frame) => `${frame.color}@${Number(frame.partial).toFixed(2)}`).join(" "));
  const allRed = hard.length > 0 && hard.every((frame) => frame.color === SMOOTH_RED);
  expect(allRed, "with smoothing off, every frame from the change on is handed the light as set",
    `${hard.length} frames: ${[...new Set(hard.map((frame) => frame.color))].join(" ")}`);
  const [redTint, blueTint, redAgainTint] = [change(before, red, "lit", "r"), change(before, blue, "lit", "b"),
    change(before, redAgain, "lit", "r")];
  expect(redTint >= LIT && blueTint >= LIT && redAgainTint >= LIT, "the pad under it turns red, blue and red again",
    `red +${redTint}, blue +${blueTint}, red again +${redAgainTint}`);
}

/**
 * A segment whose color runs from red to blue, set again the other way round in its smooth group, its colors with
 * its ends, as two owners giving a strip from different corners do, four times: every frame luminel:watch records from
 * each set hands the backend red at the strip's west end. Eased from the color of the end each had been, the colors
 * swap along it at once and ease back over the next tick, the west end handed blue first. Read by what is handed, as
 * the pad by its red and its blue end reads nearly alike in luma, and a sample a tick comes late in the easing tick.
 */
function checkSegmentTurned(node, start) {
  const center = layPad(node, start);
  const west = over(onPad(center, -TURNED_HALF, 0), TURNED_HEIGHT);
  const east = over(onPad(center, TURNED_HALF, 0), TURNED_HEIGHT);
  const strip = (from, to, color, end) => `luminel:light add turned ${pos(from)} ${pos(to)} color=${color} `
    + `endcolor=${end} reach=${TURNED_REACH}`;
  try {
    must(node, `luminel:smooth on; ${strip(west, east, SMOOTH_RED, SMOOTH_BLUE)}; wait ${SETTLE}`);
    const rounds = [];
    for (let round = 0; round < TURNED_ROUNDS; round++) {
      const turn = round % 2 === 0 ? strip(east, west, SMOOTH_BLUE, SMOOTH_RED)
        : strip(west, east, SMOOTH_RED, SMOOTH_BLUE);
      const rows = must(node, `luminel:watch start ${pos(west)}; wait ${round + 1}t; ${turn}; wait ${TURNED_WATCH}; `
        + "luminel:watch stop").rows ?? [];
      rounds.push({ frames: rows.length, wrong: rows.filter((row) => row.at_color !== SMOOTH_RED)
        .map((row) => `${row.at_color}@${Number(row.partial).toFixed(2)}`) });
    }
    expect(rounds.every((round) => round.frames >= TURNED_LEAST_FRAMES && round.wrong.length === 0), "a segment"
      + " whose color runs, set again the other way round in a smooth group, keeps each end's color, frame by frame",
    rounds.map((round) => `${round.wrong.length} of ${round.frames} frames handed the west end another color than`
      + ` ${SMOOTH_RED}${round.wrong.length ? `: ${round.wrong.slice(0, 8).join(" ")}` : ""}`).join("; "));
  } finally {
    send(node, "?luminel:light remove turned");
  }
}

/**
 * Sets the smooth check's light to a color so many ticks after watching starts and watches the frames handed to the
 * backend: those part-way, and whether it held as easing has it (each part-way frame as far on as its partial tick,
 * none further back than the one before, the last at the color set).
 */
function watchChange(node, at, to, delay) {
  const rows = must(node, `luminel:watch start ${pos(at)}; ${delay > 0 ? `wait ${delay}t; ` : ""}`
    + `luminel:light move smoother ${pos(at)} color=${to}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const frames = rows.map((frame) => ({ ...frame,
    share: to === SMOOTH_BLUE ? blueShare(frame.color) : 1 - blueShare(frame.color) }));
  const partWay = frames.filter((frame) => frame.share > PART_WAY[0] && frame.share < PART_WAY[1]);
  const byPartialTick = partWay.every((frame) => Math.abs(frame.share - frame.partial) <= EASED_WITHIN);
  const inOrder = frames.every((frame, index) => index === 0 || frame.share >= frames[index - 1].share);
  const endsSet = frames.length > 0 && frames[frames.length - 1].share === 1;
  return { to, frames, partWay, held: byPartialTick && inOrder && endsSet };
}

function checkSegment(node, start) {
  const center = layPad(node, start);
  const [west, east] = [onPad(center, -SEGMENT_HALF), onPad(center, SEGMENT_HALF)];
  const spots = { west, middle: center, east, beyond: onPad(east, SEGMENT_BEYOND), beside: onPad(center, 0,
    SEGMENT_BESIDE) };
  const before = read(node, "", spots);
  const lit = read(node, `luminel:light add band ${pos(over(west, SEGMENT_HEIGHT))} ${pos(over(east, SEGMENT_HEIGHT))} `
    + `color=red reach=${SEGMENT_REACH}`, spots);
  const rises = Object.fromEntries(Object.keys(spots).map((name) => [name, change(before, lit, name, "r")]));
  const band = ["west", "middle", "east"].every((name) => rises[name] >= LIT);
  const outside = ["beyond", "beside"].every((name) => Math.abs(rises[name]) < STILL);
  expect(band && outside, "a segment light lights the pad along its whole length and not past it or beside it",
    Object.entries(rises).map(([name, rise]) => `${name} ${rise}`).join(", "));
}

function checkSpot(node, start, status) {
  const center = layPad(node, start);
  const spots = { under: center, beside: onPad(center, SPOT_BESIDE) };
  const lamp = `luminel:light add lamp ${pos(over(center, SPOT_HEIGHT))} color=red reach=${SPOT_REACH}`;
  const before = read(node, "", spots);
  const point = read(node, lamp, spots);
  const down = read(node, `${lamp} aim=0,-1,0 cone=${SPOT_CONE.join(",")}`, spots);
  photograph(node, "spot");
  const sideways = read(node, `luminel:light move lamp ${pos(over(center, SPOT_HEIGHT))} aim=1,0,0`, spots);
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

function checkFalloff(node, start) {
  const center = layPad(node, start);
  const spots = { under: center, past: onPad(center, 0, CONTROL_OFF) };
  const lamp = addLight("gentle", over(center, GENTLE_HEIGHT), "red", GENTLE_REACH);
  const before = read(node, "", spots);
  const usual = read(node, lamp, spots);
  const many = read(node, `${lamp} count=${GENTLE_COUNT}`, spots);
  const gentle = read(node, `${lamp} count=1 falloff=0`, spots);
  photograph(node, "falloff");
  send(node, "?luminel:light remove gentle");
  const [first, then] = [change(before, usual, "under", "r"), change(before, gentle, "under", "r")];
  const [under, past] = [apart(gentle.under, many.under), apart(gentle.past, many.past)];
  expect(then - first >= LIT && under < STILL && past < STILL,
    `a light of the gentlest falloff lights the pad halfway to its reach as ${GENTLE_COUNT} usual ones, and no farther`,
    `under it +${first}, of the gentlest falloff +${then}; off ${GENTLE_COUNT} lights by ${under.toFixed(1)}, past its `
      + `reach by ${past.toFixed(1)}`);
}

/**
 * With the HUD on, as players play, the game's vignette blends over the frame its own way after a light and a mod's
 * glow are drawn: its quads drawn before translucents, and as overlay quads at the level's end under Fabulous.
 */
function checkGlowHud(node, start) {
  const center = layPad(node, start);
  const spots = { beside: onPad(center, HUD_GLOW_OFF), under: onPad(center, -HUD_GLOW_OFF) };
  const glowAt = pos(over(onPad(center, -HUD_GLOW_OFF), GLOW_HEIGHT));
  // From 1.21.11 the game names its graphics otherwise; there the overlay quads play at the run's graphics.
  const graphics = must(node, "option").rows.find(({ key }) => key === "graphicsMode")?.value;
  const setGraphics = (mode) => (graphics ? `option graphicsMode ${mode}; ` : "");
  try {
    // Overlay quads as a spectator, whose hand the game leaves undrawn between the level's end and the HUD.
    const seen = [["", "fancy", "creative"], [" blend=overlay", "fabulous", "spectator"]].map(([blend, mode, as]) => {
      send(node, `?server gamemode ${as} @a`);
      const bare = read(node, `${setGraphics(mode)}${addLight("hud", over(center, LIGHT_HEIGHT), "red")}; `
        + "option hud on", spots);
      const glowed = read(node, `luminel:glow over ${glowAt}${blend}`, spots);
      send(node, "?luminel:glow off; ?luminel:light remove hud");
      return { kept: apart(bare.beside, glowed.beside) <= STILL,
        shown: tint(glowed.under, "r") - tint(bare.under, "r") >= GLOW_SEEN,
        says: `${blend ? "overlay" : "quads"}: beside ${shownRgb(bare.beside)}, with the glow `
          + `${shownRgb(glowed.beside)}; under it ${shownRgb(bare.under)}, with it ${shownRgb(glowed.under)}` };
    });
    expect(seen.every(({ kept, shown }) => kept && shown),
      "with the HUD on, a mod's glow shows and leaves the pad beside it as it was, overlay quads under Fabulous too",
      seen.map(({ says }) => says).join("; "));
  } finally {
    const graphicsBack = graphics ? `?${setGraphics(graphics)}` : "";
    send(node, `?luminel:glow off; ?luminel:light remove hud; ?option hud off; ${graphicsBack}`
      + "?server gamemode creative @a");
  }
}

export const CHECKS = [
  { name: "moves", needs: ["drawing"], run: checkMoves,
    about: "a light moved lights where it is now and no longer where it was" },
  { name: "fades", needs: ["drawing"], run: checkFades, about: "a removed light fades out over a few ticks, no pop" },
  { name: "glow", needs: ["drawing", "after-lights"], run: checkGlow,
    about: "a mod's glow drawn as quads from the announced moment crosses with its light without a flash, and the "
      + "nearer of two covers the farther" },
  { name: "glow-hud", needs: ["drawing", "after-lights"], run: checkGlowHud,
    about: "with the HUD on, a mod's glow shows and leaves the pad beside it as it was, overlay quads under Fabulous "
      + "too, the game's vignette drawn its own way" },
  { name: "textured-glow", needs: ["drawing", "after-lights"], run: checkTexturedGlow,
    about: "a mod's textured glow over a red light shows its texels tinted by its color, as every kind of quad, a"
      + " resource pack's texture too, covered by a nearer square, hidden by a nearer block, faded by fog, a clear"
      + " texel darkening nothing, and nothing for a texture nothing holds" },
  { name: "smooth", needs: ["drawing"], run: checkSmooth,
    about: "a light recolored is eased over the tick, frame by frame, unless its group is not smooth" },
  { name: "segment-turned", needs: ["drawing"], run: checkSegmentTurned,
    about: "a segment whose color runs, set again the other way round in a smooth group, keeps each end's color,"
      + " frame by frame, with no sweep along it" },
  { name: "segment", needs: ["drawing", "own-shading"], run: checkSegment,
    about: "a segment light lights a band along its whole length" },
  { name: "spot", needs: ["drawing", "spot-lights"], run: checkSpot,
    about: "a spot light lights the pad within its cone and nowhere else" },
  { name: "falloff", needs: ["drawing"], run: checkFalloff,
    about: "a light of a gentler falloff lights the pad more halfway to its reach and no farther" },
];
