// The checks of a light counting as more lights (Light.countsAs): as bright as that many copies of it in its place, on
// a wall it is within a block of and the ground under it, under the moon and in the dark, standing in at a share of its
// blocks' light or not; whole at the most it counts as; and kept off the pad behind a wall as one light is.
import { must, send } from "../blockpilot.mjs";
import {
  apart, CAMERA_HEIGHT, faceTheWall, fillBlocks, gateScene, layPad, layPatch, letTheSkyIn, LIGHT_HEIGHT, onFace, onPad,
  over, PAD_HALF, photograph, pos, read, readPicture, readPoints, SETTLE, shownRgb, shutTheSky, SPOT, STILL, SURFACE,
  untilDark, wallBlocks, WALL_EAST, WALL_HIGH,
} from "./pad.mjs";
import { expect, OWN_RENDERER } from "./run.mjs";

// The copies: their color, their reach, also the level of the light block they stand in for, and how far west of the
// wall's face they hang, in blocks; each share with the counts read at it, and the intensities. A share is read only
// standing in, as it parts nothing for a light that is not.
const COPY_COLOR = "ff9040";
const COPY_REACH = 15;
const COPY_OFF_WALL = 0.5;
const COPY_SHARES = [[1, [2, 4, 6]], [0.5, [2, 4, 6, 8]], [0.25, [2, 4, 6]]];
const COPY_INTENSITIES = [1, 0.5];
// The copies and the light counting as them hang mirrored about the camera's line along a long white wall, read in one
// frame, so the game's light flickers alike on both, and again swapped: how far out each hangs, the wall's and the
// white ground's half length, and how far west of the wall and how high the camera stands, in blocks.
const SIDE_APART = 9;
const SIDE_HALF = 14;
const SIDE_CAMERA_OFF = 12;
const SIDE_CAMERA_HIGH = 3;
// The spots on the wall's face, each so high over the ground and so far out from the light, away from the camera's
// line, and on the ground, each so far west of the face and out from the light, in blocks: none whole, as Blockpilot
// takes a whole coordinate for a block's center.
const WALL_SPOTS = [[0.5, 0], [1.5, 0], [1.5, 2], [0.75, -3]];
const PAD_SPOTS = [[1.2, 0], [2.5, 1], [1.5, -2]];
// The most the copies' spots and those of the light counting as them may lie apart in a channel, 0-255.
const COUNT_WITHIN = 1;
// The wait for a light standing in, whose take-over of its blocks' light fades in over 80 ticks.
const STAND_IN_SETTLE = "80t";

// The most a light counts as (Light.MAX_COUNT), white at the most reach, and the light block it stands in for.
const MOST_COUNT = 256;
const MOST_REACH = 32;
const MOST_LEVEL = 15;
// The part of the frame the wall and the pad before it fill, clear of the sky, whose clouds and stars move, and the
// least share of it the light must brighten.
const MOST_CROP = "0.2,0.1,0.8,1";
const MOST_LIT = 0.5;

// The wall a light hangs half a block west of, over the pad's center: the counts read and their reach; the spots east
// of the wall seen from over the pad, each so far east and south of the light; the white patch far east of the pad,
// its half width, and its spots, past where one light's own light grows too faint to have its shadow read, in blocks.
const WALL_COUNTS = [16, 64, 256];
const WALL_REACH = 32;
const NEAR_SPOTS = [[2.5, 0], [4, 0], [5.5, 0], [4, -2], [4, 2]];
const FAR_EAST = 22;
const FAR_HALF = 7;
const FAR_SPOTS = [[17, 0], [20, 0], [23, 0], [26, 0], [20, -3], [20, 3]];

/** The steps adding lights by those names at a place with those options, each counting as so many. */
function adding(names, at, options, count = 1) {
  return names.map((name) => `luminel:light add ${name} ${pos(at)} ${options} count=${count}`).join("; ");
}

/**
 * The two sides' scene round a center: the long white wall faced from the camera's line over white ground; for each
 * side, west then east, where its lights hang, its light block's corners and its spots, mirrored about that line.
 */
function sidesScene(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const wall = `${face} ${y} ${z - SIDE_HALF} ${face} ${y + WALL_HIGH - 1} ${z + SIDE_HALF}`;
  layPatch(node, center, SIDE_HALF, "white_concrete");
  fillBlocks(node, wall, "white_concrete");
  must(node, `camera at ${pos([face - SIDE_CAMERA_OFF, center[1] + SIDE_CAMERA_HIGH, center[2]])} `
    + `look ${pos([face, center[1] + LIGHT_HEIGHT / 2, center[2]])}; wait ${SETTLE}`);
  const side = (way) => {
    const along = center[2] + way * SIDE_APART;
    const block = [face - 1, Math.floor(center[1] + LIGHT_HEIGHT), Math.floor(along)].join(" ");
    return { at: [face - COPY_OFF_WALL, center[1] + LIGHT_HEIGHT, along], block: `${block} ${block}`,
      spots: [...WALL_SPOTS.map(([high, out]) => [face - SURFACE, center[1] + high, along + way * out]),
        ...PAD_SPOTS.map(([west, out]) => [face - west, center[1] + SURFACE, along + way * out])] };
  };
  const sides = [side(-1), side(1)];
  const points = Object.fromEntries(sides.flatMap(({ spots }, at) => spots.map((spot, which) =>
    [`side${at}spot${which}`, spot])));
  return { wall, sides, points };
}

/**
 * How far apart the first side's mirrored spots read from the second's at most in a channel, 0-255; given a second
 * reading with the lights swapped between the sides, half the difference of the two, which takes out any difference
 * of the sides themselves.
 */
function sidesApart(read, swapped) {
  const spots = Object.keys(read).filter((name) => name.startsWith("side0"));
  return Math.max(...spots.flatMap((name) => ["r", "g", "b"].map((channel) => {
    const other = name.replace("side0", "side1");
    const between = read[name][channel] - read[other][channel];
    return Math.abs(swapped ? (between + swapped[other][channel] - swapped[name][channel]) / 2 : between);
  })));
}

/**
 * Places the steps' lights, lets them settle, standing in or not, reads every spot in one frame, with the shader that
 * drew it, photographs it if a shot is named, and clears them.
 */
function readSides(node, steps, points, standing, shot) {
  const read = readPoints(node, `${steps}${standing ? `; wait ${STAND_IN_SETTLE}` : ""}`, points, SPOT);
  read.drawn = shaderDrawn(node);
  if (shot) {
    photograph(node, shot);
  }
  must(node, "luminel:light clear");
  return read;
}

/** The shader that drew the frame last lit (luminel:status), without what follows its name. */
function shaderDrawn(node) {
  return must(node, "luminel:status").shader.split(" ")[0];
}

/** Gives a white square round a center back to grass, as the world was. */
function grassed(node, center, half) {
  const [x, y, z] = center.map(Math.floor);
  send(node, `?server fill ${x - half} ${y - 1} ${z - half} ${x + half} ${y - 1} ${z + half} minecraft:grass_block`);
}

function checkCounts(node, start, status) {
  const own = status.backend === OWN_RENDERER;
  const pad = layPad(node, start);
  try {
    readCopies(node, pad, status.stand_ins ? [false, true] : [false], "under the moon", own);
  } finally {
    grassed(node, pad, SIDE_HALF);
    layPatch(node, pad, PAD_HALF, "white_concrete");
  }
  if (!own) {
    return;
  }
  const scene = gateScene(start);
  const [x, , z] = scene.camera.map(Math.floor);
  const dark = [x + SIDE_CAMERA_OFF - WALL_EAST + 0.5, scene.floor, z + 0.5];
  try {
    shutTheSky(node, scene);
    readCopies(node, dark, [false], "in the dark", own, () => {
      // The status tells the sky of the frame last lit, so a light burns while the roof's darkness spreads.
      must(node, `luminel:light add dark ${pos(over(dark, LIGHT_HEIGHT))} color=ffffff reach=${COPY_REACH}`);
      const sky = untilDark(node);
      must(node, "luminel:light clear");
      expect(sky.startsWith("no sky"), "the dark box shuts the sky out of the game light's window", sky);
    });
  } finally {
    letTheSkyIn(node, scene);
    grassed(node, dark, SIDE_HALF);
    send(node, `?server tp @p ${start.join(" ")}`);
  }
}

/**
 * Reads the copies against the light counting as them in the two sides' scene round a center, standing in or not as
 * asked, where as said; where Luminel's own renderer draws (own), each read drawn by the shader the place has: under
 * the moon, the sky path or the stand-in shader, in the dark the plain one. Ready, if given, runs once the scene is
 * built.
 */
function readCopies(node, center, standings, where, own, ready) {
  const { wall, sides: [west, east], points } = sidesScene(node, center);
  const blocks = `?server fill ${west.block} minecraft:air; ?server fill ${east.block} minecraft:air`;
  try {
    ready?.();
    for (const standing of standings) {
      const shader = standing ? "stand-in" : where === "in the dark" ? "plain" : "sky";
      if (standing) {
        fillBlocks(node, west.block, `light[level=${COPY_REACH}]`);
        fillBlocks(node, east.block, `light[level=${COPY_REACH}]`);
      }
      const unlit = readSides(node, "luminel:light clear", points, standing);
      const options = (share, intensity) => `color=${COPY_COLOR} reach=${COPY_REACH} intensity=${intensity} `
        + `share=${share} standin=${standing ? "on" : "off"}`;
      const alike = readSides(node, `${adding(["west"], west.at, options(1, 1), 2)}; `
        + adding(["east"], east.at, options(1, 1), 2), points, standing);
      const unlike = readSides(node, `${adding(["west"], west.at, options(1, 1))}; `
        + adding(["east"], east.at, options(1, 1), 2), points, standing,
      `counts-${where.replaceAll(" ", "-")}${standing ? "-standing" : ""}`);
      expect(sidesApart(alike) <= STILL && sidesApart(unlike) > STILL, `the controls ${where}${standing
        ? ", standing in" : ""}: the sides read alike under the same light, and a light counting as two reads brighter`
        + " than one", `${sidesApart(alike).toFixed(2)} apart alike, ${sidesApart(unlike).toFixed(1)} apart unlike`);
      for (const [share, counts] of standing ? COPY_SHARES : [[1, [2, 4, 6, 8]]]) {
        for (const intensity of COPY_INTENSITIES) {
          const read = counts.map((count) => {
            const copies = Array.from({ length: count }, (_, copy) => `copy${copy}`);
            const [seen, swapped] = [[west, east], [east, west]].map(([first, second]) => readSides(node,
              `${adding(copies, first.at, options(share, intensity))}; `
                + adding(["counted"], second.at, options(share, intensity), count), points, standing));
            return { count, apart: sidesApart(seen, swapped), lit: apart(unlit, seen), drawn: seen.drawn };
          });
          expect(read.every((each) => each.apart <= COUNT_WITHIN && each.lit >= STILL
            && (!own || each.drawn === shader)),
            `copies ${where}, ${standing ? "standing in at a share of " + share : "not standing in"}, intensity `
              + `${intensity}, read${own ? ` by the ${shader} shader` : ""} as one light counting as them, on a wall`
              + " within a block and the ground",
            read.map((each) => `${each.count}: apart ${each.apart.toFixed(2)}, lit ${each.lit.toFixed(0)}, `
              + `drawn by ${each.drawn}`).join("; "));
        }
      }
      send(node, blocks);
    }
  } finally {
    send(node, `?luminel:light clear; ${blocks}; ?server fill ${wall} minecraft:air`);
  }
}

/**
 * Of a picture lit and the same unlit, the pixels black lit but not unlit, those darker lit than unlit by more than
 * STILL in their brightest channel, and the share of them brighter so.
 */
function darkened(unlit, lit) {
  let [black, darker, brighter] = [0, 0, 0];
  for (let at = 0; at < lit.bytes.length; at += lit.channels) {
    const [was, is] = [unlit, lit].map((picture) => [0, 1, 2].map((channel) => picture.bytes[at + channel]));
    black += is.every((value) => value === 0) && was.some((value) => value > 0) ? 1 : 0;
    darker += Math.max(...is) < Math.max(...was) - STILL ? 1 : 0;
    brighter += Math.max(...is) > Math.max(...was) + STILL ? 1 : 0;
  }
  return { black, darker, brighter: brighter / (lit.width * lit.height) };
}

/**
 * The most's scene: the white wall faced and the pad, the place its light hangs, its light block's corners and the
 * wall's.
 */
function faceScene(node, start) {
  const center = layPad(node, start);
  faceTheWall(node, center);
  const face = Math.floor(center[0]) + WALL_EAST;
  const at = [face - COPY_OFF_WALL, center[1] + LIGHT_HEIGHT, center[2]];
  const block = [face - 1, Math.floor(center[1] + LIGHT_HEIGHT), Math.floor(center[2])].join(" ");
  const points = Object.fromEntries([
    ...WALL_SPOTS.map(([high, out], which) => [`wall${which}`, onPad(onFace(center, high), 0, out)]),
    ...PAD_SPOTS.map(([west, out], which) => [`pad${which}`, [face - west, center[1] + SURFACE, center[2] + out]]),
  ]);
  return { at, blockCorners: `${block} ${block}`, points, wall: wallBlocks(center) };
}

function checkCountsMost(node, start, status) {
  const { at, blockCorners, points, wall } = faceScene(node, start);
  try {
    fillBlocks(node, blockCorners, `light[level=${MOST_LEVEL}]`);
    for (const standing of status.stand_ins ? [true, false] : [false]) {
      const shot = `wait ${STAND_IN_SETTLE}; screenshot 1280 hud=off crop=${MOST_CROP}`;
      const unlit = readPicture(must(node, `luminel:light clear; ${shot}`).file);
      const lit = readPicture(must(node, `${adding(["most"], at, `color=ffffff reach=${MOST_REACH} `
        + `standin=${standing ? "on" : "off"}`, MOST_COUNT)}; ${shot}`).file);
      const seen = readPoints(node, "", points, SPOT);
      photograph(node, `counts-most${standing ? "-standing" : ""}`);
      const { black, darker, brighter } = darkened(unlit, lit);
      const finite = Object.keys(points).every((name) => ["r", "g", "b"].every((channel) =>
        Number.isFinite(seen[name][channel])));
      expect(black === 0 && darker === 0 && brighter >= MOST_LIT && finite, `a white light counting as ${MOST_COUNT} at`
        + ` reach ${MOST_REACH}${standing ? " standing in" : ""}, within a block of a wall, lights the view and leaves`
        + " no pixel black or darker than unlit", `${black} black, ${darker} darker, ${(brighter * 100).toFixed(0)}%`
        + ` brighter of ${lit.width} by ${lit.height}; spots `
        + Object.keys(points).map((name) => `${name} ${shownRgb(seen[name])}`).join(", "));
    }
  } finally {
    send(node, `?luminel:light clear; ?server fill ${blockCorners} minecraft:air; ?server fill ${wall} minecraft:air`);
  }
}

function checkCountsWall(node, start, status) {
  const center = layPad(node, start);
  const far = onPad(center, FAR_EAST);
  layPatch(node, far, FAR_HALF, "white_concrete");
  const spots = (from) => Object.fromEntries(from.map(([east, south], at) => [`spot${at}`,
    onPad(center, east, south)]));
  const views = [
    { name: "near", camera: center, spots: spots(NEAR_SPOTS), standing: false },
    { name: "far", camera: far, spots: spots(FAR_SPOTS), standing: true },
  ];
  const at = over(center, LIGHT_HEIGHT);
  const block = at.map(Math.floor).join(" ");
  const options = (standing) => `color=ffffff reach=${WALL_REACH} standin=${standing ? "on" : "off"}`;
  try {
    fillBlocks(node, wallBlocks(center), "gray_concrete");
    for (const view of views) {
      must(node, `camera at ${pos(over(view.camera, CAMERA_HEIGHT))} look ${pos(view.camera)}; wait ${SETTLE}`);
      for (const standing of view.standing && status.stand_ins ? [false, true] : [false]) {
        if (standing) {
          fillBlocks(node, `${block} ${block}`, `light[level=${MOST_LEVEL}]`);
        }
        const unlit = read(node, `luminel:light clear${standing ? `; wait ${STAND_IN_SETTLE}` : ""}`, view.spots);
        const leaks = WALL_COUNTS.map((count) => {
          const lit = read(node, `${adding(["lamp"], at, options(standing), count)}`
            + `${standing ? `; wait ${STAND_IN_SETTLE}` : ""}`, view.spots);
          must(node, "luminel:light clear");
          return { count, leak: apart(unlit, lit) };
        });
        expect(leaks.every(({ leak }) => leak <= COUNT_WITHIN), `a light counting as more${standing ? " standing in"
          : ""}, half a block west of a wall, leaves the pad behind it ${view.name} unlit, as one light is`,
        leaks.map(({ count, leak }) => `${count}: ${leak.toFixed(2)}`).join("; "));
        if (standing) {
          send(node, `?server fill ${block} ${block} minecraft:air`);
        }
      }
    }
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    for (const standing of status.stand_ins ? [false, true] : [false]) {
      if (standing) {
        fillBlocks(node, `${block} ${block}`, `light[level=${MOST_LEVEL}]`);
      }
      const settle = standing ? `; wait ${STAND_IN_SETTLE}` : "";
      const open = read(node, `luminel:light clear; wait ${SETTLE}${settle}`, views[1].spots);
      const lit = read(node, `${adding(["lamp"], at, options(standing), WALL_COUNTS[0])}${settle}`, views[1].spots);
      expect(apart(open, lit) > STILL, `the control: without the wall the light${standing ? " standing in" : ""}`
        + " lights the far pad", `apart by ${apart(open, lit).toFixed(1)}`);
      if (standing) {
        send(node, `?luminel:light clear; ?server fill ${block} ${block} minecraft:air`);
      }
    }
  } finally {
    send(node, `?luminel:light clear; ?server fill ${wallBlocks(center)} minecraft:air; `
      + `?server fill ${block} ${block} minecraft:air`);
    grassed(node, far, FAR_HALF);
  }
}

export const CHECKS = [
  { name: "counts", needs: ["drawing"], run: checkCounts,
    about: "a light counting as more reads as that many copies of it in its place, standing in at a share of its"
      + " blocks' light or not, on a wall within a block and the ground, under the moon and, drawn by Luminel's own"
      + " renderer, in the dark" },
  { name: "counts-most", needs: ["drawing"], run: checkCountsMost,
    about: "a white light counting as the most at the most reach, standing in or not, leaves no pixel black or darker"
      + " than unlit" },
  { name: "counts-wall", needs: ["drawing", "shadows"], run: checkCountsWall,
    about: "a light counting as more leaves the pad behind a wall unlit, as one light does, though each of its copies"
      + " alone would be too faint to have its shadow read" },
];
