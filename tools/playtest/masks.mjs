// The check of spot lights shining through an image: an F on a wall and the floor, upright and unmirrored,
// colors, a wide image with light past its edge, one made at run time and one no pack holds; and of two
// such lamps as a mod hangs them.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, mustHear, send } from "../blockpilot.mjs";
import { sleep } from "../nodes.mjs";
import { loadingResources, testPackFolder, withShader, writePackMeta } from "./light-files.mjs";
import {
  FADE_BETWEEN, FADE_SAMPLES, fillBlocks, frameParts, layPad, photograph, pos, readGameLight, readPicture,
  readPoints, readPointsSteady, shownRgb, SURFACE,
} from "./pad.mjs";
import { detailStep, expect, loggedSince, logLines, logMark, RUN } from "./run.mjs";
import { awaitMaskPrograms, paintedPng } from "./shading.mjs";

export const PACK = "luminel-test-masks";
const ABOUT = "Luminel's play tests: images for spot lights to shine through";
export const ID = "luminel_test:textures/mask/";
const WHITE = [255, 255, 255, 255];
const BLACK = [0, 0, 0, 255];
const CLEAR = [255, 255, 255, 0];
// The F on a grid of 16, as boxes from a cell to another, and places in it: lit where only an upright, unmirrored F is
// lit, and dark where one mirrored or on its head would be lit.
const F_CELLS = 16;
const F = [[4, 2, 6, 14], [6, 2, 12, 4], [6, 7, 10, 9]];
const F_LIT = { stem: [5, 13], bar: [11, 3], middle: [9, 8] };
const F_DARK = { foot: [11, 13], gap: [11, 8], left: [2, 8] };
// Half a bat's outline, from the middle of its head down to its tail, in shares of the image's half width.
const HALF_BAT = [[0, 0.30], [0.06, 0.42], [0.12, 0.28], [0.20, 0.24], [0.34, 0.50], [0.98, 0.42], [0.80, 0.10],
  [0.72, -0.18], [0.56, -0.02], [0.42, -0.26], [0.28, -0.10], [0.10, -0.46], [0, -0.36]];
export const BAT = [...HALF_BAT, ...HALF_BAT.slice(1, -1).reverse().map(([x, y]) => [-x, y])];
/** Whether a place lies in an outline. */
function inside(outline, x, y) {
  return outline.reduce((within, [x1, y1], at) => {
    const [x2, y2] = outline[(at + 1) % outline.length];
    return y1 > y !== y2 > y && x < x1 + (y - y1) * (x2 - x1) / (y2 - y1) ? !within : within;
  }, false);
}

const STAR = Array.from({ length: 10 }, (_, at) => {
  const [far, turned] = [at % 2 ? 0.4 : 0.95, at * Math.PI / 5];
  return [far * Math.sin(turned), far * Math.cos(turned)];
});
export const SIDE = 256;

/** An image of 256 pixels a side, white where `lit` says of a place, in pixels from the top left, its edges smooth. */
export const shaded = (lit) => paintedPng(SIDE, SIDE, (x, y) => {
  const parts = Array.from({ length: 16 }, (_, part) =>
    [x + (part % 4 + 0.5) / 4, y + (Math.floor(part / 4) + 0.5) / 4]);
  const light = Math.round(parts.filter(([across, down]) => lit(across, down)).length * 255 / 16);
  return [light, light, light, 255];
});

/** Whether a place of such an image lies in an outline, given in shares of the half width from the middle. */
export const outlined = (outline, across, down, raised = 0) =>
  inside(outline, across / SIDE * 2 - 1, 1 + raised - down / SIDE * 2);

const IMAGES = {
  star: shaded((x, y) => outlined(STAR, x, y)),
  letter: paintedPng(F_CELLS * 8, F_CELLS * 8, (x, y) => F.some(([left, top, right, bottom]) =>
    x >= left * 8 && x < right * 8 && y >= top * 8 && y < bottom * 8) ? WHITE : BLACK),
  colors: paintedPng(64, 64, (x, y) => y < 32 ? x < 32 ? [255, 0, 0, 255] : [0, 255, 0, 255]
    : x < 32 ? [0, 0, 255, 255] : CLEAR),
  // Eight white bars upright, a cell wide.
  bars: paintedPng(F_CELLS * 8, F_CELLS * 8, (x) => (x % 16 < 8 ? WHITE : BLACK)),
  // Arrowheads to the right, white on black.
  banner: paintedPng(240, 60, (x, y) => (x + Math.abs(y - 30)) % 60 < 25 ? WHITE : BLACK),
};

const WALL_NORTH = 20;
const HALF = 14;
const MIDDLE_HIGH = 9;
export const LAMP_OFF = 12;
export const ANGLE = 20;
const RADIUS = 0.1;
// The least a lit place outshines a dark one, 0-255.
const LEAST = 40;
// The camera's vertical field of view, in degrees (70, the game's default).
const VIEW_HALF = 35;

const tan = (degrees) => Math.tan(degrees * Math.PI / 180);
const brightness = ({ r, g, b }) => (r + g + b) / 3;

/** Writes the images' pack, with more of a check's own by name: its folder. */
export function writePack(node, more) {
  const folder = testPackFolder(node, PACK, ABOUT);
  const images = join(folder, "assets", "luminel_test", "textures", "mask");
  mkdirSync(images, { recursive: true });
  writePackMeta(folder, ABOUT);
  for (const [name, png] of Object.entries({ ...IMAGES, ...more })) {
    writeFileSync(join(images, `${name}.png`), png);
  }
  return folder;
}

/** The surfaces shone on: where each lamp hangs and aims, the camera, and where a place of the image, 0 to 1, falls. */
function surfaces([x, y, z]) {
  const [cx, cy, cz, face] = [x + 0.5, y + MIDDLE_HIGH, z + 0.5, z - WALL_NORTH + 1];
  const floor = y + 1;
  return {
    wall: { lamp: [cx, cy, face + LAMP_OFF], aim: "0,0,-1", camera: [cx, cy, face + 9], look: [cx, cy, face],
      at: (right, up) => [cx + right, cy + up, face + SURFACE] },
    floor: { lamp: [cx, floor + LAMP_OFF, cz], aim: "0,-1,0", camera: [cx, floor + 9, cz + 0.3], look: [cx, floor, cz],
      at: (right, up) => [cx + right, floor + SURFACE, cz - up] },
    // The floor again, the image's top to the east in place of the north.
    eastward: { lamp: [cx, floor + LAMP_OFF, cz], aim: "0,-1,0", up: "maskup=1,0,0", camera: [cx, floor + 9, cz + 0.3],
      look: [cx, floor, cz], at: (right, up) => [cx + up, floor + SURFACE, cz + right] },
  };
}

/** Where a place of an image so wide against its height falls, from its top left, 0 to 1 each. */
export const onSurface = ({ at }, [across, down], shape = 1) => {
  const half = LAMP_OFF * tan(ANGLE);
  return at((across - 0.5) * 2 * half, (0.5 - down) * 2 * half / shape);
};

export const lamp = ({ lamp: at, aim, up = "" }, mask, rest = "") => "luminel:light clear; "
  + `luminel:light add lamp ${pos(at)} reach=32 aim=${aim} cone=24,42 count=5 mask=${mask} maskangle=${ANGLE} ${up} `
  + rest;

const look = ({ camera, look: at }) => `camera at ${pos(camera)} look ${pos(at)}`;

const places = (surface, cells) => Object.fromEntries(Object.entries(cells).map(([name, [x, y]]) =>
  [name, onSurface(surface, [x / F_CELLS, y / F_CELLS])]));

function checkLetter(node, name, surface, image = "letter") {
  const seen = readPoints(node, `${lamp(surface, `${ID}${image}.png`)}; ${look(surface)}`,
    places(surface, { ...F_LIT, ...F_DARK }), RADIUS);
  photograph(node, `mask-letter-${name.replace(/\W+/g, "-")}`);
  const least = Math.min(...Object.keys(F_LIT).map((at) => brightness(seen[at])));
  const most = Math.max(...Object.keys(F_DARK).map((at) => brightness(seen[at])));
  expect(least >= most + LEAST, `the F on the ${name} is upright and unmirrored`,
    `lit ${Math.round(least)} and up, dark ${Math.round(most)} at most`);
}

function checkColors(node, surface) {
  const seen = readPoints(node, `${lamp(surface, `${ID}colors.png`)}; ${look(surface)}`, {
    red: onSurface(surface, [0.25, 0.25]), green: onSurface(surface, [0.75, 0.25]),
    blue: onSurface(surface, [0.25, 0.75]), clear: onSurface(surface, [0.75, 0.75]) }, RADIUS);
  photograph(node, "mask-colors");
  const { red, green, blue, clear } = seen;
  expect(red.r > red.b + LEAST && green.g > green.r + LEAST && blue.b > blue.r + LEAST
    && brightness(clear) + LEAST < green.g, "a colored image tints the light, and a transparent part stops it",
    [red, green, blue, clear].map(shownRgb).join(", "));
}

function checkBanner(node, surface) {
  const at = (across, down) => onSurface(surface, [across, down], 4);
  const seen = readPoints(node, `${lamp(surface, `${ID}banner.png`, "maskoutside=0.4")}; ${look(surface)}`, {
    tip: at(75 / 240, 0.49), notch: at(100 / 240, 0.49), above: at(0.5, -0.6), below: at(0.5, 1.6),
  }, RADIUS);
  photograph(node, "mask-banner");
  const [tip, notch, above, below] = Object.values(seen).filter(({ r }) => r !== undefined).map(brightness);
  expect(tip > above + LEAST / 2 && above > notch + LEAST / 2 && Math.abs(above - below) < LEAST / 2,
    "a wide image keeps its shape and points right, and the share past its edge shines beside it",
    `arrow ${Math.round(tip)}, between ${Math.round(notch)}, above ${Math.round(above)}, below ${Math.round(below)}`);
}

/** Two lamps of two colors throwing their images over each other on the wall, as the guide shows them. */
function photographTwo(node, { look: [x, y, z] }) {
  const lamps = [["star", "ff9030", -3], ["bars", "3080ff", 3]].map(([name, color, aside]) => {
    const at = [x + aside, y + 5, z + 8];
    return `luminel:light add ${name} ${pos(at)} aim=${pos([-aside, -5, -8])} cone=30,45 reach=32 count=5 `
      + `color=${color} mask=${ID}${name}.png maskangle=${ANGLE}`;
  });
  must(node, `luminel:light clear; ${lamps.join("; ")}; camera at ${pos([x, y - 0.5, z + 7.6])} look `
    + `${pos([x, y - 0.5, z])}; wait 60t`);
  photograph(node, "mask-two");
}

function checkMadeAndMissing(node, surface) {
  const spots = { middle: onSurface(surface, [0.49, 0.49]), ring: onSurface(surface, [0.5, 0.125]),
    corner: onSurface(surface, [0.05, 0.05]) };
  const made = readPoints(node, `${lamp(surface, "ring")}; ${look(surface)}`, spots, RADIUS);
  photograph(node, "mask-made");
  expect(brightness(made.ring) > brightness(made.middle) + LEAST
    && brightness(made.ring) > brightness(made.corner) + LEAST, "an image made at run time shines",
    `ring ${shownRgb(made.ring)}, middle ${shownRgb(made.middle)}`);
  const missing = readPoints(node, lamp(surface, `${ID}missing.png`), spots, RADIUS);
  const listed = mustHear(node, "cmd luminel lights; wait 10t").filter((line) => line.includes(", mask "));
  const plain = readPoints(node, lamp(surface, "none"), spots, RADIUS);
  photograph(node, "mask-missing");
  const apart = Math.max(...Object.keys(spots).map((name) => Math.abs(brightness(missing[name])
    - brightness(plain[name]))));
  expect(must(node, "luminel:status").spot_masks === true, "the API says masks are drawn");
  expect(listed.length === 1 && listed[0].endsWith(", mask missing"), "/luminel lights says its image is missing",
    listed.join(" | "));
  expect(apart < 3, "a light whose image no pack holds shines as the plain beam", `${apart.toFixed(1)} apart`);
}

/**
 * Runs a reading in the scene of the checks, the surfaces built and the images' pack in use, with more of a check's
 * own by name, and takes both away.
 */
export function withScene(node, start, read, more = {}) {
  const center = layPad(node, start).map(Math.floor);
  const [x, y, z] = center;
  const box = (y1, z1, y2, z2) => `${x - HALF} ${y1} ${z1} ${x + HALF} ${y2} ${z2}`;
  const built = [box(y, z - WALL_NORTH, y + 2 * MIDDLE_HIGH, z - WALL_NORTH), box(y, z - HALF, y, z + HALF)];
  const folder = writePack(node, more);
  try {
    must(node, "cmd luminel debugline off");
    built.forEach((corners) => fillBlocks(node, corners, "white_concrete"));
    loadingResources(node, `luminel:packs on ${PACK}`);
    must(node, "wait 40t");
    const { wall } = surfaces(center);
    readGameLight(node, `${lamp(wall, "none")}; ${look(wall)}`);
    // Until then a lamp shows its plain beam.
    awaitMaskPrograms(node, "the masks' wall");
    must(node, "luminel:masks asked");
    read(surfaces(center), center);
  } finally {
    send(node, `?luminel:light clear; ?luminel:packs off ${PACK}; ?${detailStep(RUN.detail)}; `
      + `?camera reset; ${built.map((corners) => `?server fill ${corners} minecraft:air`).join("; ")}`);
    rmSync(folder, { recursive: true, force: true });
  }
}

function checkLetters(node, start) {
  withScene(node, start, ({ wall, floor, eastward }) => {
    checkLetter(node, "wall", wall);
    checkLetter(node, "floor", floor);
    checkLetter(node, "floor, its top to the east", eastward);
  });
}

/** Puts the F in the pack in another image's place, already shone through, and has the game load its resources. */
function checkReplaced(node, surface) {
  writePack(node, { colors: IMAGES.letter });
  loadingResources(node, "luminel:packs reload");
  checkLetter(node, "wall, put in another image's place in the pack", surface, "colors");
}

function checkMasks(node, start) {
  withScene(node, start, ({ wall }) => {
    checkColors(node, wall);
    checkBanner(node, wall);
    photographTwo(node, wall);
    checkMadeAndMissing(node, wall);
    checkReplaced(node, wall);
  });
}

// The masks' shader broken, so that no program drawing them compiles, and what the log says once of each.
const BROKEN = { pack: "luminel-test-masks-broken", file: "spot_mask.glsl", from: "vec3 luminelMaskColor(",
  to: "broken luminelMaskColor(" };
const REFUSED = "; what it draws is left out";

/**
 * With the masks' shader broken by a pack the game goes on, a masked light shines as the plain beam, the log says so
 * once a program and mods are told; without the pack the image is back.
 */
function checkRefused(node, start) {
  withScene(node, start, ({ wall }) => {
    const spots = { ring: onSurface(wall, [0.5, 0.125]), middle: onSurface(wall, [0.49, 0.49]) };
    const seen = (mask) => readPoints(node, `${lamp(wall, mask)}; ${look(wall)}`, spots, RADIUS);
    const said = () => mustHear(node, "cmd luminel lights; wait 10t").find((line) => line.includes(", mask ")) ?? "";
    const shows = (read) => Math.round(brightness(read.ring) - brightness(read.middle));
    const plain = seen("none");
    expect(shows(seen("ring")) > LEAST, "whole, the shaders draw the image");
    const mark = logMark(node);
    withShader(node, BROKEN, () => {
      const broken = seen("ring");
      const apart = Math.max(...Object.keys(spots).map((at) => Math.abs(brightness(broken[at])
        - brightness(plain[at]))));
      const lines = loggedSince(node, mark).filter((line) => line.includes(REFUSED))
        .map((line) => line.slice(line.lastIndexOf("luminel:")));
      const { spot_masks: masks } = must(node, "luminel:status");
      const word = said();
      expect(apart < 3 && lines.length > 0 && new Set(lines).size === lines.length && masks === false
        && word.endsWith(", mask broken, see the log"),
        "broken: the plain beam, said once a program, mods told and /luminel lights saying so",
        `${apart.toFixed(1)} apart; ${lines.length} lines in the log; masks drawn ${masks}; ${word.slice(-40)}`);
    });
    const again = shows(seen("ring"));
    expect(again > LEAST && must(node, "luminel:status").spot_masks === true, "whole again: the image is back",
      `the ring ${again} over the middle`);
  });
}

// The scene of two lamps as a mod hangs them, in blocks from the middle of the wall's foot: how far off the wall they
// hang (past where their light blocks' own light reaches, but near it for the look close by), how high, how far to
// each side, the two pools before the wall and the pillar.
const LAMPS_OFF = 18;
const LAMPS_HIGH = 10;
const LAMPS_ASIDE = 3;
const AIMED_HIGH = 3;
const POOL = { from: 1, to: 6 };
const PILLAR_OFF = 9;
const PILLAR_HIGH = 9;
const LAMP_COLORS = { a: "ff9030", b: "3080ff" };
// How far a place must lie from an edge of the image, in its cells of 16, and of the pillar's soft shadow, in blocks,
// to be judged in or out of it.
const CELL_EDGE = 0.2;
const SHADOW_EDGE = 0.7;
// Of what the unmasked lamp adds at a place: the least the image's bright parts keep, and the most its dark parts do,
// or so many steps, 0-255: the pool's floor, lit by the next bar, shows a little through the water.
const BRIGHT_KEEPS = 0.8;
const DARK_KEEPS = 0.1;
const SHOWS_THROUGH = 1;
// How long a paused client takes to draw a frame by other settings, in seconds.
const PAUSED_SECONDS = 0.8;

/** The unit vector between two places. */
function toward(from, to) {
  const way = to.map((at, axis) => at - from[axis]);
  const length = Math.hypot(...way);
  return way.map((part) => part / length);
}

const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];

/** Where a place falls in the image of a lamp aimed level or down, in cells of 16 from its top left. */
function cellOf({ at, aim }, place) {
  const flat = Math.hypot(aim[0], aim[2]);
  const up = [-aim[0] * aim[1] / flat, flat, -aim[2] * aim[1] / flat];
  const right = [aim[1] * up[2] - aim[2] * up[1], aim[2] * up[0] - aim[0] * up[2], aim[0] * up[1] - aim[1] * up[0]];
  const away = place.map((part, axis) => part - at[axis]);
  const cells = (way) => dot(away, way) / dot(away, aim) / tan(ANGLE) * F_CELLS / 2;
  return [F_CELLS / 2 + cells(right), F_CELLS / 2 - cells(up)];
}

/** Whether a place in the F's cells lies in it, grown by so many cells, or shrunk by them where below 0. */
const inLetter = ([x, y], grown) => F.some(([left, top, right, bottom]) =>
  x > left - grown && x < right + grown && y > top - grown && y < bottom + grown);

/** Whether a place in the bars' cells lies in one of them, grown by so many cells. */
const inBars = ([x, y], grown) => x > -grown && x < F_CELLS + grown && y > -grown && y < F_CELLS + grown
  && (((x + grown) % 2) + 2) % 2 < 1 + 2 * grown;

/** Whether a place on the wall lies in a lamp's shadow of the pillar, grown by so many blocks, or shrunk. */
function inShadow({ at }, { pillar, foot }, [x, y], grown) {
  const spread = (at[2] - foot[2]) / (at[2] - pillar.z);
  const [left, right, top] = [pillar.left, pillar.right, pillar.top].map((edge, i) =>
    at[i === 2 ? 1 : 0] + (edge - at[i === 2 ? 1 : 0]) * spread);
  return x > left - grown && x < right + grown && y < top + grown;
}

/** Builds the scene before the checks' wall; its places, the fills building it and those taking it away. */
function lampScene([x, y, z], off) {
  const wall = z - WALL_NORTH;
  const foot = [x + 0.5, y + 1, wall + 1];
  const lampAt = (side) => [x + side * LAMPS_ASIDE, y + 1 + LAMPS_HIGH, wall + off];
  const lamps = Object.fromEntries(Object.entries({ a: -1, b: 1 }).map(([name, side]) => {
    const at = lampAt(side).map((block) => block + 0.5);
    return [name, { at, block: lampAt(side).join(" "), aim: toward(at, [foot[0], foot[1] + AIMED_HIGH, foot[2]]) }];
  }));
  const pool = (left, right, high) => `${x + left} ${high} ${wall + POOL.from} ${x + right} ${high} ${wall + POOL.to}`;
  const column = `${x} ${y + 1} ${wall + PILLAR_OFF} ${x + 1} ${y + PILLAR_HIGH} ${wall + PILLAR_OFF}`;
  return { foot, wall, lamps, pillar: { left: x, right: x + 2, top: y + 1 + PILLAR_HIGH, z: wall + PILLAR_OFF + 0.5 },
    water: [x - 7, x - 1], glass: [x + 2, x + 8],
    fills: [[`${x - HALF} ${y} ${wall + 1} ${x + HALF} ${y} ${wall + 6}`, "white_concrete"],
      [pool(-7, -2, y - 1), "white_concrete"], [pool(-7, -2, y), "water"], [pool(2, 7, y - 1), "white_concrete"],
      [pool(2, 7, y), "light_blue_stained_glass"], [column, "stone_bricks"]],
    clears: [`${x - HALF} ${y} ${wall + 1} ${x + HALF} ${y} ${wall + 6}`, column] };
}

/**
 * Hangs those of the two lamps, each standing in for the light block it hangs in, through their images or as plain
 * beams, and takes the other's away.
 */
function hang(node, { lamps }, names, masked = true) {
  // Not each block set changes, which the server calls a failure.
  send(node, Object.entries(lamps).map(([name, { block }]) =>
    `?server setblock ${block} minecraft:${names.includes(name) ? "light[level=15]" : "air"}`).join("; "));
  must(node, ["luminel:light clear", ...names.map((name) => lampStep(lamps, name, masked))].join("; "));
}

/** The step placing one of the two lamps, through its image or as a plain beam. */
function lampStep(lamps, name, masked) {
  return `luminel:light add ${name} ${pos(lamps[name].at)} reach=32 cone=24,42 count=5 standin=on `
    + `color=${LAMP_COLORS[name]} aim=${lamps[name].aim.map((part) => part.toFixed(6))} maskangle=${ANGLE} `
    + `mask=${masked ? `${ID}${name === "a" ? "letter" : "bars"}.png` : "none"}`;
}

/** A frame as one picture: how wide and high it is, and its color at a pixel. */
function wholeFrame(node) {
  const parts = frameParts(node).map(readPicture);
  const [width, height] = [parts.reduce((sum, part) => sum + part.width, 0), parts[0].height];
  const at = (x, y) => {
    const part = parts.length === 1 || x < parts[0].width ? parts[0] : parts[Math.floor(x / parts[0].width)];
    const byte = (y * part.width + x % parts[0].width) * part.channels;
    return [part.bytes[byte], part.bytes[byte + 1], part.bytes[byte + 2]];
  };
  return { width, height, at };
}

const difference = (one, other) => Math.max(...one.map((channel, at) => Math.abs(channel - other[at])));

/** Each pixel of the wall as seen straight on from so far off its foot, so high: hands on its place and its pixel. */
function eachOnWall({ foot }, { width, height }, off, high, take) {
  const aBlock = height / (2 * tan(VIEW_HALF) * off);
  for (let y = 0; y < height; y += 2) {
    const up = foot[1] + high - (y + 0.5 - height / 2) / aBlock;
    for (let x = 0; x < width && up > foot[1] + 0.2; x += 2) {
      take([foot[0] + (x + 0.5 - width / 2) / aBlock, up, foot[2]], x, y);
    }
  }
}

/** The two lamps' scene from in front, the frames read from between the pillar and the wall. */
function readLamps(node, scene, detail) {
  const { foot } = scene;
  const [off, high] = [7.5, 5];
  const front = `camera at ${pos([foot[0], foot[1] + high, foot[2] + off])} look ${pos([foot[0], foot[1] + high,
    foot[2]])}`;
  const frames = Object.fromEntries(Object.entries({ none: [], plain: ["a"], a: ["a"], b: ["b"], both: ["a", "b"] })
    .map(([name, lit]) => {
      hang(node, scene, lit, name !== "plain");
      must(node, `${detailStep(detail)}; ${front}; wait 70t`);
      photograph(node, `mask-lamps-${detail}-${name}`);
      const frame = wholeFrame(node);
      return [name, frame];
    }));
  return { frames, off, high };
}

/** Beside lamp A's image and in its black parts the wall is as under lamp B alone; how many pixels are not. */
function darkAsAlone(scene, { frames, off, high }) {
  const found = { judged: 0, apart: 0, most: 0 };
  eachOnWall(scene, frames.both, off, high, (place, x, y) => {
    if (!inLetter(cellOf(scene.lamps.a, place), CELL_EDGE)) {
      const by = difference(frames.both.at(x, y), frames.b.at(x, y));
      found.judged++;
      found.apart += by > 0 ? 1 : 0;
      found.most = Math.max(found.most, by);
    }
  });
  return found;
}

/** How much lamp A brightens its F on the wall, in the pillar's shadow and out of it, and unmasked there; means. */
function shadowed(scene, { frames, off, high }) {
  const sums = { in: [0, 0], out: [0, 0], plain: [0, 0] };
  eachOnWall(scene, frames.a, off, high, (place, x, y) => {
    if (!inLetter(cellOf(scene.lamps.a, place), -CELL_EDGE)) {
      return;
    }
    const where = inShadow(scene.lamps.a, scene, place, -SHADOW_EDGE) ? sums.in
      : inShadow(scene.lamps.a, scene, place, SHADOW_EDGE) ? null : sums.out;
    if (where) {
      where[0] += difference(frames.a.at(x, y), frames.none.at(x, y));
      where[1]++;
    }
    if (where === sums.out) {
      sums.plain[0] += difference(frames.plain.at(x, y), frames.none.at(x, y));
      sums.plain[1]++;
    }
  });
  const mean = ([sum, count]) => sum / count;
  return { in: mean(sums.in), out: mean(sums.out), plain: mean(sums.plain), judged: sums.in[1] };
}

/** Places on a pool in a white bar of lamp B's image and in a black one, a dozen each, out of the pillar's shadow. */
function poolPlaces(scene, [left, right]) {
  const places = { lit: [], dark: [] };
  for (let x = left + 0.4; x < right - 0.3; x += 0.25) {
    for (let z = scene.wall + POOL.from + 0.4; z < scene.wall + POOL.to + 0.7; z += 0.25) {
      const place = [x, scene.foot[1] - 0.05, z];
      const [across, down] = cellOf(scene.lamps.b, place);
      const bar = (across / 2) % 1;
      if (across > 0.5 && across < F_CELLS - 0.5 && down > 0.5 && down < F_CELLS - 0.5
        && !inShadow(scene.lamps.b, { ...scene, foot: [0, 0, z] }, place, SHADOW_EDGE)) {
        if (bar > 0.15 && bar < 0.35) {
          places.lit.push(place);
        } else if (bar > 0.65 && bar < 0.85) {
          places.dark.push(place);
        }
      }
    }
  }
  return Object.fromEntries(Object.entries(places).map(([name, all]) =>
    [name, all.filter((_, at) => at % Math.ceil(all.length / 12) === 0)]));
}

/** The mean brightness of a pool's places, those in a bar and those between two. */
function readPool(node, places) {
  return Object.fromEntries(Object.entries(places).map(([name, picked]) => {
    const seen = readPointsSteady(node, "", Object.fromEntries(picked.map((place, at) => [`p${at}`, place])), 0.05);
    return [name, Object.values(seen).reduce((sum, one) => sum + brightness(one), 0) / picked.length];
  }));
}

/** Lamp B's bars on the water and the stained glass, by what the plain beam adds at the same places. */
function checkPools(node, scene) {
  const [x, y, z] = scene.foot;
  const pools = { water: poolPlaces(scene, scene.water), glass: poolPlaces(scene, scene.glass) };
  const read = () => Object.fromEntries(Object.entries(pools).map(([name, places]) => [name, readPool(node, places)]));
  hang(node, scene, ["b"]);
  must(node, `${detailStep("full")}; camera at ${pos([x, y + 5, z + 7.5])} look ${pos([x, y, z + 3])}; wait 40t`);
  photograph(node, "mask-lamps-pools");
  const masked = read();
  hang(node, scene, ["b"], false);
  must(node, "wait 40t");
  const plain = read();
  hang(node, scene, []);
  must(node, "wait 40t");
  const unlit = read();
  for (const name of Object.keys(pools)) {
    const [bars, gaps] = ["lit", "dark"].map((where) =>
      [masked, plain].map((seen) => seen[name][where] - unlit[name][where]));
    expect(bars[0] >= bars[1] * BRIGHT_KEEPS && gaps[0] <= Math.max(gaps[1] * DARK_KEEPS, SHOWS_THROUGH),
      `the image lies on the ${name}`, `its bars add ${bars[0].toFixed(1)} of the plain beam's ${bars[1].toFixed(1)}, `
        + `between them ${gaps[0].toFixed(1)} of ${gaps[1].toFixed(1)}`);
  }
}

/**
 * The lamps hung so near that their light blocks light the wall: beside the images that light stays as it is, with no
 * rim of a cone in it, and lamp A switched on fades in as a plain beam does.
 */
function checkNear(node, scene) {
  const { foot, lamps } = scene;
  const [off, high] = [7.5, 5];
  hang(node, scene, ["a", "b"]);
  must(node, `${detailStep("full")}; camera at ${pos([foot[0], foot[1] + high, foot[2] + off])} look `
    + `${pos([foot[0], foot[1] + high, foot[2]])}; wait 70t`);
  photograph(node, "mask-lamps-near");
  // Paused, so the block light's flicker holds still while the lights are taken away.
  must(node, "luminel:pause on");
  sleep(PAUSED_SECONDS);
  const lit = wholeFrame(node);
  must(node, "luminel:backend none");
  sleep(PAUSED_SECONDS);
  const unlit = wholeFrame(node);
  must(node, "luminel:backend auto; luminel:pause off");
  const found = { judged: 0, most: 0 };
  eachOnWall(scene, lit, off, high, (place, x, y) => {
    if (!inLetter(cellOf(lamps.a, place), CELL_EDGE) && !inBars(cellOf(lamps.b, place), CELL_EDGE)) {
      found.judged++;
      found.most = Math.max(found.most, difference(lit.at(x, y), unlit.at(x, y)));
    }
  });
  expect(found.judged > 1000 && found.most <= 1, "beside two near lamps' images their blocks' own light stays as it is",
    `${found.most} apart at most over ${found.judged} pixels`);
  const [x, y] = [lamps.a.at[0] + 0.6, foot[1] + 4];
  for (const detail of ["full", "half"]) {
    const [masked, plain] = [true, false].map((shone) => {
      must(node, `${detailStep(detail)}; luminel:light clear; wait 20t`);
      const { rows } = must(node, `${lampStep(lamps, "a", shone)}; sample pixels f=@${pos(litPlace(scene, x, y))} `
        + `r=0.05 every 1t x${FADE_SAMPLES}`);
      const seen = rows.map((row) => brightness(row.f));
      return seen.map((one) => (one - seen[0]) / (seen.at(-1) - seen[0]));
    });
    const said = [masked, plain].map((seen) => seen.map((part) => part.toFixed(2)).join(" ")).join("; plain ");
    expect(masked.some((part) => part > FADE_BETWEEN[0] && part < FADE_BETWEEN[1])
      && masked.findIndex((part) => part > 0.95) <= plain.findIndex((part) => part > 0.95) + 1,
      `a near lamp's image fades in as a plain beam at ${detail} detail`, said);
  }
}

/** A place in lamp A's F on the wall, nearest that one. */
function litPlace({ foot, lamps }, x, y) {
  let best = null;
  for (let across = -6; across <= 6; across += 0.1) {
    for (let up = 1; up <= 8; up += 0.1) {
      const place = [foot[0] + across, foot[1] + up, foot[2] + SURFACE];
      const away = Math.hypot(place[0] - x, place[1] - y);
      if (inLetter(cellOf(lamps.a, place), -CELL_EDGE * 2) && (best === null || away < best.away)) {
        best = { place, away };
      }
    }
  }
  return best.place;
}

/**
 * Two lamps as a mod hangs them: of two colors, each standing in for its light block, their images overlapping on a
 * wall behind a pillar, water and stained glass before it.
 */
function checkLamps(node, start) {
  withScene(node, start, (all, center) => {
    const scene = lampScene(center, LAMPS_OFF);
    const near = lampScene(center, PILLAR_OFF - 1);
    try {
      scene.fills.forEach(([corners, block]) => fillBlocks(node, corners, block));
      const full = readLamps(node, scene, "full");
      for (const [detail, read] of [["full", full], ["half", readLamps(node, scene, "half")]]) {
        const alone = darkAsAlone(scene, read);
        expect(alone.judged > 1000 && alone.apart === 0,
          `where lamp A's image is black the wall is as under lamp B alone, at ${detail} detail`,
          `${alone.apart} of ${alone.judged} pixels apart, by up to ${alone.most}`);
      }
      const shade = shadowed(scene, full);
      expect(shade.judged > 100 && shade.out >= shade.plain * BRIGHT_KEEPS && shade.in <= shade.plain * DARK_KEEPS,
        "the F is as bright as the plain beam, and the pillar's shadow cuts it",
        `the F adds ${shade.out.toFixed(1)}, the plain beam ${shade.plain.toFixed(1)} there, the F in the shadow `
          + `${shade.in.toFixed(1)}, over ${shade.judged} pixels`);
      checkPools(node, scene);
      checkNear(node, near);
    } finally {
      [scene, near].forEach((hung) => hang(node, hung, []));
      send(node, scene.clears.map((corners) => `?server fill ${corners} minecraft:air`).join("; "));
    }
  });
}

// What the log says of the masks' programs: built as the game loads its shaders, or compiled for a light in play.
const BUILT = /Luminel built (\d+) shaders a mod's lights need/;
const IN_PLAY = "which a light needs only now";
const JOINED = "joined the game";

/**
 * How the masks' programs meet the game's start, by the log of a client just started: none is built where no mod has
 * made a mask, and all before the first world where one made its first in its client setup, as the run asks for by
 * LUMINEL_SETUP_MASK (event or queued). Then the first masked lamp shows its image with none compiled in play, the game
 * having loaded its resources again for the scene's pack.
 */
function checkSetup(node, start) {
  const asked = process.env.LUMINEL_SETUP_MASK;
  const log = logLines(node);
  const joined = log.findIndex((line) => line.includes(JOINED));
  if (joined < 0) {
    throw new Error(`the log does not say when the first world was joined ("${JOINED}")`);
  }
  const built = log.slice(0, joined).filter((line) => BUILT.test(line));
  expect(built.length === (asked ? 1 : 0), asked ? `a mask made in the client setup (${asked}) has its programs built`
    + " before the first world" : "without a mask at the start no program for one is built", built.join(" | "));
  if (!asked) {
    return;
  }
  const mark = logMark(node);
  withScene(node, start, ({ wall }) => checkLetter(node, "wall, as the first masked lamp", wall));
  const late = loggedSince(node, mark).filter((line) => line.includes(IN_PLAY));
  expect(late.length === 0, "no program for it is compiled in play", late.join(" | "));
}

export const CHECKS = [
  { name: "mask-setup", needs: ["drawing", "own-shading", "spot-lights"], run: checkSetup,
    about: "without a mask no program for one is built at the start, and one made in a mod's client setup, as"
      + " LUMINEL_SETUP_MASK asks for, has them all before the first world" },
  { name: "mask-letter", needs: ["drawing", "own-shading", "spot-lights"], run: checkLetters,
    about: "a spot light shines an F through its image, upright and unmirrored, onto a wall and the floor, there with"
      + " its top to the east too" },
  { name: "mask", needs: ["drawing", "own-shading", "spot-lights"], run: checkMasks,
    about: "spot lights shine through images: colors, a wide one, one made at run time and one changed in its pack" },
  { name: "mask-refused", needs: ["drawing", "own-pass", "spot-lights"], run: checkRefused,
    about: "with the masks' shader broken by a pack a masked light shines plain and mods are told, and its image comes "
      + "back without it" },
  { name: "mask-lamps", needs: ["drawing", "own-shading", "spot-lights", "stand-ins"], run: checkLamps,
    about: "two masked lamps of two colors standing in for their blocks, a pillar's shadow, water and glass" },
];
