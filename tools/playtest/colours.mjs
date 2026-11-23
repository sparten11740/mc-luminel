// The check of how lights of many colours mix: a closed hall with a strip of its own colour on every surface, the
// line where two of them balance, and the owner's room, whose walls each take their nearest run's colour.
import { must, send } from "../blockpilot.mjs";
import {
  buildRoom, channels, fillBlocks, layPad, LIT, over, photograph, pos, read, ROOM_CAMERA_HEIGHT, SETTLE, SPOT, STILL,
  STRIP_BLOCK_LIGHT, SURFACE,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// The hall: how far east and south of the player's start its centre lies, clear of the closed room, how far its floor
// stretches from its centre east and south, and how high it is inside, in blocks; white concrete all round.
const HALL_AWAY = [24, 24];
const HALL_HALF = [5, 4];
const HALL_HEIGHT = 4;
// Its six strips, each lying on a surface of its own and facing out of it: their colours, reach and distance off the
// surface; how far short of the corners the walls' strips end and how high they run; and half the length of the
// floor's and the ceiling's, along the middle. In blocks.
const HALL_COLOURS = { north: "ff00ff", south: "00ffff", east: "2040ff", west: "30ff30", floor: "ff8000",
  ceiling: "8000ff" };
const HALL_REACH = 8;
const HALL_OFF = 1 / 16;
const HALL_SHORT = 1;
const HALL_STRIP_HIGH = 3.5;
const HALL_MIDDLE_HALF = 2.5;
// How far from its strip each surface is read, in blocks, from a camera this high over the floor's middle, given this
// long to turn (several frames even at few a second).
const HALL_SPOT_OFF = 1;
const HALL_EYE = 2;
const TURN = "10t";
// The least of its own strip's saturation the six surfaces must keep on average with all six lit, and each of them
// (0.47 and the west wall 0.10; screened into one another, dimmer, 0.45 and 0.18), each lit alone no paler than PALE,
// and the least a channel must stay below 255.
const COLOUR_KEPT = 0.44;
const COLOUR_KEPT_EACH = 0.07;
const HEADROOM = 5;
// The balance line: how far each way from the wall's middle it is read, how far apart and how far round each sample,
// in blocks, and the two strips' reach there, at which the falloff of 19 November turns the green's share along the
// line about as fast as the hall's reach did before (1.13 times, where 8 turns it 2.9 times as fast); the saturation
// under which a sample is pale, the least width of the pale band in blocks, short of the whole line (added, the two
// lights leave 2.5; the strongest setting the colour left 1.25), and the most the saturation may change over a block
// (0.26 added, 0.44 then).
const BALANCE_HALF = 4.5;
const BALANCE_REACH = 16;
const BALANCE_STEP = 0.25;
const BALANCE_SPOT = 0.1;
const PALE = 0.3;
const PALE_BAND = 2;
const STEEPEST = 0.33;
// The steady check: a magenta light and a cyan so far either side of the closed room's floor's centre, this high over
// it and of this reach, in blocks, so the two share the floor's blue between them near its knee (reach 16 keeps 0.86
// of the strength reach 4 gave before the falloff of 19 November); the intensities the cyan is brought up through;
// and the most a channel may fall, 0-255 (its red fell 42 while one factor scaled every channel).
const STEADY_OFF = 0.75;
const STEADY_HEIGHT = 1.5;
const STEADY_REACH = 16;
const STEADY_PHASES = [0.25, 0.5, 0.75, 1];
const STEADY_FALL = 2;
// The game light level of the block the floor's strip stands in for so that the stand-in shader draws the hall, and
// how long that light may take to be worked out.
const STAND_IN_LEVEL = 1;
const STAND_IN_SETTLE = "80t";

// The owner's room, as in the stills he chose the look from: three runs on the hall's floor running north to south, a
// 32nd over it, facing up and standing in for light blocks of STRIP_BLOCK_LIGHT in their cells, as far reaching: red
// so far west of the hall's middle, 1.5 blocks from the west wall, cyan along the middle and orange as far east, each
// so long either side of the middle; the wall nearest each read so high over the floor from a camera at eye height by
// the south wall; the least each wall's colour, less its grey, leans toward its own run's over either other's, as a
// cosine; and none may read paler than PALE, as a wall of one cream colour did. In blocks.
const OWNER_RUNS = { west: ["ff3030", -4], north: ["30ffff", 0], east: ["ff8000", 4] };
const OWNER_RUN_HALF = 3.5;
const OWNER_WALL_HIGH = 1;
const OWNER_EYE = [1.6, 4];
const OWNER_LEADS = 0.05;

/** Builds the hall, unless an earlier check has; the centre of its floor. */
function buildHall(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const [cx, cz] = [x + HALL_AWAY[0], z + HALL_AWAY[1]];
  const [east, south] = HALL_HALF.map((half) => half + 1);
  send(node, `?server fill ${cx - east} ${y - 1} ${cz - south} ${cx + east} ${y + HALL_HEIGHT} ${cz + south} `
    + "minecraft:white_concrete hollow");
  const laid = must(node, `block ${cx},${y + HALL_HEIGHT},${cz}`).id;
  if (laid !== "white_concrete") {
    throw new Error(`the hall's ceiling is ${laid}, not white concrete`);
  }
  return [cx + 0.5, y, cz + 0.5];
}

/** A strip along the wall so far east (or south) of the hall's centre: its ends, its facing and where it is read. */
function wallStrip([x, y, z], out, eastern) {
  const run = (eastern ? HALL_HALF[1] : HALL_HALF[0]) + 0.5 - HALL_SHORT;
  const inward = -Math.sign(out);
  const at = (along, height, from) => (eastern ? [x + from, y + height, z + along] : [x + along, y + height, z + from]);
  const off = out + inward * HALL_OFF;
  return { from: at(-run, HALL_STRIP_HIGH, off), to: at(run, HALL_STRIP_HIGH, off),
    facing: eastern ? [inward, 0, 0] : [0, 0, inward],
    spot: at(0, HALL_STRIP_HIGH - HALL_SPOT_OFF, out + inward * SURFACE) };
}

/** A strip along the middle of the hall's floor (up 1) or ceiling (up -1): its ends, facing and where it is read. */
function middleStrip([x, y, z], up) {
  const height = up > 0 ? y : y + HALL_HEIGHT;
  const end = (east) => [x + east, height + up * HALL_OFF, z];
  return { from: end(-HALL_MIDDLE_HALF), to: end(HALL_MIDDLE_HALF), facing: [0, up, 0],
    spot: [x, height + up * SURFACE, z + HALL_SPOT_OFF] };
}

/** The hall's six strips by the surface each lies on, with the step that places each as luminel:light takes it. */
function hallStrips(centre) {
  const [east, south] = HALL_HALF.map((half) => half + 0.5);
  const strips = { north: wallStrip(centre, -south, false), south: wallStrip(centre, south, false),
    east: wallStrip(centre, east, true), west: wallStrip(centre, -east, true), floor: middleStrip(centre, 1),
    ceiling: middleStrip(centre, -1) };
  for (const [name, strip] of Object.entries(strips)) {
    strip.add = `luminel:light add ${name} ${pos(strip.from)} ${pos(strip.to)} colour=${HALL_COLOURS[name]} `
      + `reach=${HALL_REACH} facing=${strip.facing.join(",")}`;
  }
  return strips;
}

/** A colour's saturation, from 0 for a grey to 1 for a pure colour. */
function saturation({ r, g, b }) {
  const most = Math.max(r, g, b);
  return most > 0 ? (most - Math.min(r, g, b)) / most : 0;
}

/** Runs the steps and reads each strip's own surface from the hall's middle, by the strip's name. */
function readHall(node, steps, centre, strips) {
  const eye = pos(over(centre, HALL_EYE));
  must(node, `${steps}; wait ${SETTLE}`);
  return Object.fromEntries(Object.entries(strips).map(([name, { spot }]) =>
    [name, must(node, `camera at ${eye} look ${pos(spot)}; wait ${TURN}; pixels spot=@${pos(spot)} r=${SPOT}`).spot]));
}

/**
 * The hall with all six lit, drawn by the stand-in shader: the floor's strip stands in for a block of the faintest
 * game light, which changes next to nothing itself. Not played where no light stands in.
 */
function hallStandingIn(node, centre, strips, all) {
  if (!must(node, "luminel:status").stand_ins) {
    return;
  }
  const cell = centre.map(Math.floor).join(" ");
  try {
    fillBlocks(node, `${cell} ${cell}`, `light[level=${STAND_IN_LEVEL}]`);
    const standing = readHall(node, `${strips.floor.add.replace(" add ", " move ")} standin=on; `
      + `wait ${STAND_IN_SETTLE}`, centre, strips);
    const apart = Object.keys(strips).map((name) => Math.round(Math.max(...["r", "g", "b"].map((channel) =>
      Math.abs(standing[name][channel] - all[name][channel])))));
    expect(Math.max(...apart) <= STILL, "drawn by the shader of stand-ins, every surface reads as it did",
      `${must(node, "luminel:status").standing_in}; at most ${apart.join(", ")} apart`);
  } finally {
    send(node, `?server fill ${cell} ${cell} minecraft:air`);
  }
}

/**
 * The north wall under its magenta strip and the west wall's green alone, read along a line across where the two
 * balance, from a camera at the south wall: each sample's colour, west to east.
 */
function readBalance(node, centre, strips) {
  const [x, y, z] = centre;
  const north = z - HALL_HALF[1] - 0.5 + SURFACE;
  const count = Math.round(2 * BALANCE_HALF / BALANCE_STEP) + 1;
  const spots = Array.from({ length: count }, (_, at) => [x - BALANCE_HALF + at * BALANCE_STEP, y + HALL_EYE, north]);
  const regions = spots.map((spot, at) => `s${at}=@${pos(spot)}`).join(" ");
  const reach = (add) => add.replace(`reach=${HALL_REACH}`, `reach=${BALANCE_REACH}`);
  const read = must(node, `luminel:light clear; ${reach(strips.north.add)}; ${reach(strips.west.add)}; `
    + `camera at ${pos([x, y + HALL_EYE, z + HALL_HALF[1]])} look ${pos([x, y + HALL_EYE, north])}; wait ${SETTLE}; `
    + `pixels ${regions} r=${BALANCE_SPOT}`);
  return spots.map((_, at) => read[`s${at}`]);
}

/** The most the saturation changes between two samples of a line a block apart. */
function steepest(saturations) {
  const apart = Math.round(1 / BALANCE_STEP);
  return Math.max(...saturations.slice(apart).map((share, at) => Math.abs(share - saturations[at])));
}

function checkColours(node, start) {
  const centre = buildHall(node, start);
  const strips = hallStrips(centre);
  const names = Object.keys(strips);
  const alone = Object.fromEntries(names.map((name) =>
    [name, readHall(node, `luminel:light clear; ${strips[name].add}`, centre, strips)[name]]));
  const all = readHall(node, `luminel:light clear; ${names.map((name) => strips[name].add).join("; ")}`, centre,
    strips);
  const corner = [centre[0] - HALL_HALF[0], centre[1] + HALL_EYE, centre[2] + HALL_HALF[1]];
  must(node, `camera at ${pos(corner)} look ${pos([centre[0] + 2, centre[1] + 2, centre[2] - HALL_HALF[1]])}; `
    + `wait ${SETTLE}`);
  photograph(node, "colours");
  const kept = names.map((name) => saturation(all[name]) / saturation(alone[name]));
  const mean = kept.reduce((sum, share) => sum + share, 0) / kept.length;
  const brightest = Math.max(...names.flatMap((name) => [all[name].r, all[name].g, all[name].b]));
  const colour = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  const coloured = names.every((name) => saturation(alone[name]) >= PALE);
  expect(coloured && mean >= COLOUR_KEPT && Math.min(...kept) >= COLOUR_KEPT_EACH && brightest <= 255 - HEADROOM,
    `six strips of six colours leave the surfaces ${COLOUR_KEPT} of the saturation each one's own strip gives it on `
      + `average, none under ${COLOUR_KEPT_EACH}, every channel short of white`,
    `${mean.toFixed(2)} on average; ${names.map((name, at) => `${name} ${colour(alone[name])} alone `
      + `(${saturation(alone[name]).toFixed(2)}), ${colour(all[name])} (${saturation(all[name]).toFixed(2)}, `
      + `${kept[at].toFixed(2)} of it)`).join("; ")}`);
  hallStandingIn(node, centre, strips, all);
  const balance = readBalance(node, centre, strips).map(saturation);
  photograph(node, "colours-balance");
  const band = balance.filter((share) => share < PALE).length * BALANCE_STEP;
  expect(band >= PALE_BAND && band < balance.length * BALANCE_STEP && steepest(balance) <= STEEPEST,
    "where magenta and green balance on a wall they run into one another through a wide pale band, no seam",
    `the pale band ${band} blocks wide, saturation changing ${steepest(balance).toFixed(2)} a block at most; `
      + `a block apart ${balance.filter((_, at) => at % 4 === 0).map((share) => share.toFixed(2)).join(" ")}`);
}

/** A light's step for the steady check: so far east of the pad's centre, of that colour and intensity. */
function besideCentre(verb, name, centre, east, colour, intensity) {
  return `luminel:light ${verb} ${name} ${pos([centre[0] + east, centre[1] + STEADY_HEIGHT, centre[2]])} `
    + `colour=${colour} reach=${STEADY_REACH} intensity=${intensity}`;
}

/** In the closed room, shut from the moon, whose light would yield to the cyan on purpose, lowering what it gave. */
function checkSteady(node, start) {
  const centre = buildRoom(node, start);
  must(node, `camera at ${pos(over(centre, ROOM_CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`);
  const spots = { pad: centre };
  const alone = read(node, besideCentre("add", "steady", centre, -STEADY_OFF, "ff00ff", 1), spots).pad;
  const pulsed = STEADY_PHASES.map((intensity, at) =>
    read(node, besideCentre(at ? "move" : "add", "pulse", centre, STEADY_OFF, "00ffff", intensity), spots).pad);
  const rows = [alone, ...pulsed];
  const fell = Math.max(...rows.slice(1).flatMap((row, at) =>
    ["r", "g", "b"].map((channel) => rows[at][channel] - row[channel])));
  const colour = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  expect(alone.r - Math.min(...pulsed.map((row) => row.r)) <= STEADY_FALL && fell <= STEADY_FALL
    && pulsed.at(-1).g - alone.g >= LIT,
    "a cyan light brightening beside a steady magenta one lowers no channel of the pad between them",
    `magenta alone ${colour(alone)}; with cyan at ${STEADY_PHASES.join(", ")}: ${pulsed.map(colour).join(", ")}`);
}

/** A colour's hue, as its channels less the least of them: none for a grey. */
function chroma({ r, g, b }) {
  const least = Math.min(r, g, b);
  return [r - least, g - least, b - least];
}

/** The cosine between two hues, 0 where either is grey. */
function alike(one, other) {
  const length = (v) => Math.hypot(...v);
  const product = one[0] * other[0] + one[1] * other[1] + one[2] * other[2];
  return length(one) * length(other) > 0 ? product / (length(one) * length(other)) : 0;
}

/** The owner's room's walls, west, north and east, so high over the floor: where each is read. */
function ownersWalls([x, y, z]) {
  const [east, south] = HALL_HALF.map((half) => half + 0.5 - SURFACE);
  return { west: [x - east, y + OWNER_WALL_HIGH, z], north: [x, y + OWNER_WALL_HIGH, z - south],
    east: [x + east, y + OWNER_WALL_HIGH, z] };
}

/** A run of the owner's room by the wall it lies nearest: its cells, as a fill takes them, and the step adding it. */
function ownersRun([x, y, z], name) {
  const [colour, east] = OWNER_RUNS[name];
  const [column, north] = [Math.floor(x + east), Math.floor(z - OWNER_RUN_HALF)];
  const end = (off) => pos([x + east, y + 1 / 32, z + off]);
  return { cells: `${column} ${y} ${north} ${column} ${y} ${north + 2 * OWNER_RUN_HALF - 1}`,
    add: `luminel:light add ${name} ${end(-OWNER_RUN_HALF)} ${end(OWNER_RUN_HALF)} colour=${colour} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on` };
}

/** How far a wall's colour, less its grey, leans toward its own run's over the nearer of the other two, as a cosine. */
function leadOf(seen, wall) {
  const toward = (run) => alike(chroma(seen), chroma(channels(OWNER_RUNS[run][0])));
  const others = Object.keys(OWNER_RUNS).filter((run) => run !== wall).map(toward);
  return Math.round((toward(wall) - Math.max(...others)) * 100) / 100;
}

function checkOwnersRoom(node, start) {
  const centre = buildHall(node, start);
  const [x, y, z] = centre;
  const names = Object.keys(OWNER_RUNS);
  const runs = names.map((name) => ownersRun(centre, name));
  const walls = ownersWalls(centre);
  const eye = pos([x, y + OWNER_EYE[0], z + OWNER_EYE[1]]);
  const readWall = (wall) => must(node, `camera at ${eye} look ${pos(walls[wall])}; wait ${TURN}; `
    + `pixels spot=@${pos(walls[wall])} r=${SPOT}`).spot;
  try {
    runs.forEach((run) => fillBlocks(node, run.cells, `light[level=${STRIP_BLOCK_LIGHT}]`));
    must(node, `${runs.map((run) => run.add).join("; ")}; wait ${STAND_IN_SETTLE}`);
    const seen = Object.fromEntries(names.map((wall) => [wall, readWall(wall)]));
    must(node, `camera at ${eye} look ${pos([x, y + OWNER_WALL_HIGH, z - HALL_HALF[1]])}; wait ${TURN}`);
    photograph(node, "owners-room");
    const shown = ({ r, g, b }) => `${Math.round(r)},${Math.round(g)},${Math.round(b)}`;
    expect(names.every((wall) => leadOf(seen[wall], wall) >= OWNER_LEADS && saturation(seen[wall]) >= PALE),
      "in a room with a red, a cyan and an orange run on its floor standing in, each wall takes its nearest run's "
        + "colour",
      names.map((wall) => `${wall} ${shown(seen[wall])}, saturation ${saturation(seen[wall]).toFixed(2)}, leading `
        + `its run's hue by ${leadOf(seen[wall], wall)}`).join("; "));
  } finally {
    send(node, "?luminel:light clear");
    runs.forEach((run) => send(node, `?server fill ${run.cells} minecraft:air`));
  }
}

export const CHECKS = [
  { name: "colours", needs: ["drawing", "own-shading"], run: checkColours,
    about: "six strips of six colours in a closed hall keep their colours, and two run into one another seamlessly" },
  { name: "steady", needs: ["drawing", "own-shading"], run: checkSteady,
    about: "a light brightening beside a steady one of another colour lowers no channel between them" },
  { name: "owners-room", needs: ["drawing", "own-shading", "stand-ins"], run: checkOwnersRoom,
    about: "in a room with a red, a cyan and an orange run on its floor standing in, each wall takes its nearest run's "
      + "colour" },
];
