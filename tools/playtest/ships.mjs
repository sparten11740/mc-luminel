// The checks of lights on things that move: Sable's ships, a light aboard and their shadows, and a lamp on a Create
// contraption.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, CAMERA_HEIGHT, change, fillBlocks, layPad, LIGHT_HEIGHT, LIGHT_REACH, LIT, onPad, over, photograph, pos,
  read, readPoints, SETTLE, SPOT, STILL, SURFACE,
} from "./pad.mjs";
import { expect, RUN } from "./run.mjs";

// The ship's deck: white concrete on the pad, its half width, its centre west of the pad's centre, and how far east
// the ship is then moved, so that its old place lies past the reach of a light over it, in blocks.
const DECK_HALF = 2;
const DECK_WEST = 4;
const SHIP_MOVE = 8;
// The deck's top over the pad it rests on, in blocks.
const DECK_HEIGHT = 1;
// How far from the player the ship just assembled is looked for, in blocks.
const SHIP_SEARCH = 64;
// The cabin round the deck: its height inside, its light's reach, the camera over its floor and the pad spot beyond
// its east wall, within that reach, in blocks; and the ship's turn, in degrees.
const CABIN_HIGH = 3;
const CABIN_REACH = 8;
const CABIN_CAMERA = 2.6;
const CABIN_OUTSIDE = 2.5;
const CABIN_TURN = 45;
// How far the floor's tint under the light posed by the ship may stray from that under the light given in the plot,
// as a share of it. Posed but not known to be aboard, it was lit as a light in the open world (+77 against +196).
const CABIN_POSED_LIKE = 0.1;
// The table: its top's half width and legs' height, its light's height over it and reach (32, keeping 0.55 to 0.63 of
// the strength 16 gave the spots before the falloff of 19 November), the spot past its edge, just past its shadow, how
// far west it is moved, and the camera looking under it, east of the light and over the pad, in blocks.
const TABLE_HALF = 2;
const TABLE_LEGS = 2;
const TABLE_LIGHT = 2;
const TABLE_REACH = 32;
const TABLE_EDGE = 7.5;
const TABLE_MOVE = 4;
const TABLE_CAMERA_EAST = 9.5;
const TABLE_CAMERA_HEIGHT = 1.2;
// The least the pad past the table's edge reddens: 20 before the falloff of 19 November, times the 0.63 of its strength
// the light keeps there.
const EDGE_LIT = 13;
// The arm a bearing turns: its smooth quartz's distance from the axis and height, in blocks; the motor's rpm (0.3
// degrees a tick each) and run, about a quarter turn; the bearing's mode never placing blocks back, so the arm rests.
const ARM = 3;
const ARM_HEIGHT = 2;
const MOTOR_RPM = 8;
const TURN_WAIT = "40t";
const NEVER_PLACE = 2;
// How far the arm's end must come to rest from one turn to the next for its places to be told apart, in blocks.
const ARM_MOVED = 1.5;

/** Assembles the blocks between two corners, x y z x y z, into a ship resting on the pad: its id and where it is. */
function assembleShip(node, corners) {
  must(node, `server sable assemble area ${corners}; wait 20t`);
  const nearest = must(node, `sable:list ${SHIP_SEARCH}`).rows?.[0];
  if (!nearest) {
    throw new Error(`no ship was assembled from the blocks between ${corners}`);
  }
  return { id: nearest.id, at: nearest.at_abs };
}

/** Lays a white deck on the pad round a point of its surface and assembles it into a ship. */
function buildShip(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const corners = `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y} ${z + DECK_HALF}`;
  fillBlocks(node, corners, "white_concrete");
  return assembleShip(node, corners);
}

/** Where a place in a ship's plot is in the world now, as Blockpilot's sable:world finds it. */
function inWorld(node, plot) {
  return must(node, `sable:world ${pos(plot)}`).world;
}

function checkShipLight(node, start) {
  const centre = layPad(node, start);
  const ship = buildShip(node, onPad(centre, -DECK_WEST));
  try {
    const spots = { west: over(onPad(centre, -DECK_WEST), DECK_HEIGHT),
      east: over(onPad(centre, SHIP_MOVE - DECK_WEST), DECK_HEIGHT) };
    const before = read(node, "", spots);
    const { plot } = must(node, `sable:plot ${ship.id} ${pos(over(spots.west, LIGHT_HEIGHT))}`);
    const lit = read(node, `luminel:light add aboard ${pos(plot)} colour=red reach=${LIGHT_REACH}`, spots);
    const [x, y, z] = ship.at;
    const moved = read(node, `server sable teleport ${ship.id} ${x + SHIP_MOVE} ${y} ${z}`, spots);
    const [westLit, eastLit, eastMoved, westMoved] = [change(before, lit, "west", "r"),
      change(before, lit, "east", "r"), change(before, moved, "east", "r"), change(before, moved, "west", "r")];
    expect(westLit >= LIT && Math.abs(eastLit) < STILL && eastMoved >= LIT && Math.abs(westMoved) < STILL,
      "a light at a block of a ship's plot lights the ship's deck where the ship is, and moves with it",
      `deck +${westLit}, pad ${SHIP_MOVE} blocks east ${eastLit}; ship moved east: deck there +${eastMoved}, `
        + `where it was ${westMoved}`);
  } finally {
    send(node, `?server sable remove ${ship.id}`);
  }
}

/**
 * Builds the cabin round a point of the pad and assembles it into a ship: the ship, and the places in its plot of the
 * light inside, the floor under it and the camera over it.
 */
function buildCabin(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const shell = `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y + CABIN_HIGH + 1} ${z + DECK_HALF}`;
  send(node, `?server fill ${shell} minecraft:gray_concrete hollow`);
  fillBlocks(node, `${x - DECK_HALF + 1} ${y} ${z - DECK_HALF + 1} ${x + DECK_HALF - 1} ${y} ${z + DECK_HALF - 1}`,
    "white_concrete");
  const ship = assembleShip(node, shell);
  const floor = [x + 0.5, y + 1, z + 0.5];
  const plot = (place) => must(node, `sable:plot ${ship.id} ${pos(place)}`).plot;
  return { ship, light: plot(over(floor, LIGHT_HEIGHT)), floor: plot(floor), eye: plot(over(floor, CABIN_CAMERA)) };
}

/** Runs steps, then reads the cabin's floor from inside it, where the ship shows it now, and the pad spot outside. */
function readCabin(node, steps, cabin, outside, centre) {
  if (steps) {
    must(node, steps);
  }
  const [eye, floor] = [inWorld(node, cabin.eye), inWorld(node, cabin.floor)];
  const inside = read(node, `camera at ${pos(eye)} look ${pos(floor)}`, { floor });
  const pad = read(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}`, { outside });
  return { ...inside, ...pad };
}

/** Keeps a screenshot of the lit cabin from a corner inside it, when the run keeps them. */
function photographCabin(node, cabin, scene) {
  if (!RUN.shots) {
    return;
  }
  const [eye, floor] = [inWorld(node, cabin.eye), inWorld(node, cabin.floor)];
  must(node, `camera at ${pos(eye)} look ${pos(onPad(floor, 0.9, 0.9))}; wait ${SETTLE}`);
  photograph(node, scene);
}

function checkShipCabin(node, start) {
  const centre = layPad(node, start);
  const deck = onPad(centre, -DECK_WEST);
  const cabin = buildCabin(node, deck);
  const outside = onPad(deck, DECK_HALF + 0.5 + CABIN_OUTSIDE);
  try {
    const before = readCabin(node, "", cabin, outside, centre);
    const lit = readCabin(node, `luminel:light add cabin ${pos(cabin.light)} colour=red reach=${CABIN_REACH}`, cabin,
      outside, centre);
    photographCabin(node, cabin, "cabin");
    const [x, y, z] = cabin.ship.at;
    const turnedLit = readCabin(node, `server sable teleport ${cabin.ship.id} ${x} ${y} ${z} ${CABIN_TURN} 0; `
      + `wait ${SETTLE}`, cabin, outside, centre);
    photographCabin(node, cabin, "cabin-turned");
    const turned = readCabin(node, "luminel:light remove cabin", cabin, outside, centre);
    const posedLit = readCabin(node, `luminel:pose ship ${pos(cabin.light)}; luminel:light add cabin `
      + `${pos(cabin.light)} colour=red reach=${CABIN_REACH}`, cabin, outside, centre);
    const [floor, pad] = [change(before, lit, "floor", "r"), change(before, lit, "outside", "r")];
    const [turnedFloor, turnedPad] = [change(turned, turnedLit, "floor", "r"),
      change(turned, turnedLit, "outside", "r")];
    const [posedFloor, posedPad] = [change(turned, posedLit, "floor", "r"), change(turned, posedLit, "outside", "r")];
    expect(floor >= LIT && Math.abs(pad) < STILL && turnedFloor >= LIT && Math.abs(turnedPad) < STILL,
      "a light in a closed cabin aboard a ship lights its floor and not the pad outside its wall, turned or not",
      `floor +${floor}, pad outside ${pad}; turned ${CABIN_TURN} degrees: floor +${turnedFloor}, pad outside `
        + `${turnedPad}`);
    expect(Math.abs(posedFloor - turnedFloor) <= turnedFloor * CABIN_POSED_LIKE && Math.abs(posedPad) < STILL,
      "posed by the ship in its plot's coordinates, as a mod's own pose may, the light is still aboard, lit alike",
      `floor +${posedFloor} against +${turnedFloor} given in the plot, pad outside ${posedPad}`);
  } finally {
    send(node, `?luminel:light clear; ?luminel:pose none; ?server sable remove ${cabin.ship.id}`);
  }
}

/** Builds the table on the pad, its top centred over a point of the pad's surface, and assembles it into a ship. */
function buildTable(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const top = y + TABLE_LEGS;
  for (const [legX, legZ] of [[-1, -1], [-1, 1], [1, -1], [1, 1]]) {
    const [lx, lz] = [x + legX * TABLE_HALF, z + legZ * TABLE_HALF];
    fillBlocks(node, `${lx} ${y} ${lz} ${lx} ${top - 1} ${lz}`, "gray_concrete");
  }
  fillBlocks(node, `${x - TABLE_HALF} ${top} ${z - TABLE_HALF} ${x + TABLE_HALF} ${top} ${z + TABLE_HALF}`,
    "gray_concrete");
  return assembleShip(node, `${x - TABLE_HALF} ${y} ${z - TABLE_HALF} ${x + TABLE_HALF} ${top} ${z + TABLE_HALF}`);
}

function checkShipRoof(node, start) {
  const centre = layPad(node, start);
  const middle = onPad(centre, -DECK_WEST);
  const ship = buildTable(node, middle);
  const light = over(middle, TABLE_LEGS + 1 + TABLE_LIGHT);
  const spots = { under: middle, edge: onPad(middle, TABLE_EDGE) };
  try {
    must(node, `camera at ${pos(over(onPad(middle, TABLE_CAMERA_EAST), TABLE_CAMERA_HEIGHT))} `
      + `look ${pos(middle)}; wait ${SETTLE}`);
    const before = read(node, "", spots);
    const lit = read(node, addLight("roof", light, "red", TABLE_REACH), spots);
    photograph(node, "roof");
    const [x, y, z] = ship.at;
    const moved = read(node, `server sable teleport ${ship.id} ${x - TABLE_MOVE} ${y} ${z}`, spots);
    photograph(node, "roof-moved");
    const bare = read(node, "luminel:light remove roof", spots);
    const [under, edge, uncovered] = [change(before, lit, "under", "r"), change(before, lit, "edge", "r"),
      change(bare, moved, "under", "r")];
    expect(Math.abs(under) < STILL && edge >= EDGE_LIT && uncovered >= LIT,
      "a ship's table keeps a light over it off the pad under it, and its shadow goes with the table",
      `under the light ${under}, past the table's edge +${edge}; table moved ${TABLE_MOVE} blocks west: under the `
        + `light +${uncovered}`);
  } finally {
    send(node, `?luminel:light clear; ?server sable remove ${ship.id}`);
  }
}

/** Builds the bearing and its arm, east of it, over the block of the pad's centre, without the motor. */
function buildArm(node, [x, y, z]) {
  const high = y + ARM_HEIGHT;
  must(node, `server setblock ${x} ${y + 1} ${z} create:mechanical_bearing[facing=up]{ScrollValue:${NEVER_PLACE}}; `
    + `server fill ${x} ${high} ${z} ${x + ARM - 1} ${high} ${z} minecraft:slime_block; `
    + `server setblock ${x + ARM} ${high} ${z} minecraft:smooth_quartz`);
}

/** Sets the motor under the bearing, lets it turn and takes it away; where Create puts the arm end's top then. */
function turnArm(node, [x, y, z]) {
  must(node, `server setblock ${x} ${y} ${z} create:creative_motor[facing=up]{ScrollValue:${MOTOR_RPM}}; `
    + `wait ${TURN_WAIT}; server setblock ${x} ${y} ${z} minecraft:air; wait ${SETTLE}`);
  const top = must(node, `luminel:contraption world ${x},${y + ARM_HEIGHT},${z} ${ARM + 0.5},1,0.5`).world;
  return over(top, SURFACE);
}

/** How far apart two places are, in blocks. */
function apart(one, other) {
  return Math.hypot(...one.map((coordinate, at) => coordinate - other[at]));
}

// The lamp is lit as docs/guide.md 5 has mods light theirs: a leased group following the contraption's pose.
function checkContraption(node, start) {
  const centre = layPad(node, start);
  const block = centre.map(Math.floor);
  const [x, y, z] = block;
  try {
    must(node, "luminel:contraption lamps off");
    buildArm(node, block);
    const first = turnArm(node, block);
    const before = readPoints(node, "", { first }, SPOT);
    const lit = readPoints(node, "luminel:contraption lamps on", { first }, SPOT);
    photograph(node, "contraption");
    const second = turnArm(node, block);
    const moved = readPoints(node, "", { first, second }, SPOT);
    photograph(node, "contraption-turned");
    const dark = readPoints(node, "luminel:contraption lamps off", { first, second }, SPOT);
    const [firstLit, secondLit, firstLeft] = [change(before, lit, "first", "r"), change(dark, moved, "second", "r"),
      change(dark, moved, "first", "r")];
    expect(apart(first, second) >= ARM_MOVED && firstLit >= LIT && secondLit >= LIT && Math.abs(firstLeft) < STILL,
      "a lamp on a Create contraption, lit by a pose of the contraption's, lights it where it is and moves with it",
      `arm's end +${firstLit}; arm turned on, its end ${apart(first, second).toFixed(1)} blocks off: `
        + `+${secondLit} there, where it was ${firstLeft}`);
  } finally {
    send(node, `?luminel:contraption lamps off; ?server setblock ${x} ${y} ${z} minecraft:air; `
      + `?server setblock ${x} ${y + 1} ${z} minecraft:air; ?wait 5t; ?server fill ${x - ARM} ${y} ${z - ARM} `
      + `${x + ARM} ${y + ARM_HEIGHT} ${z + ARM} minecraft:air`);
  }
}

export const CHECKS = [
  { name: "ship-light", needs: ["drawing", "sable"], run: checkShipLight,
    about: "a light at a block of a Sable ship's plot lights the ship's deck where it is, and moves with it" },
  { name: "ship-cabin", needs: ["drawing", "shadows", "sable"], run: checkShipCabin,
    about: "a light in a closed cabin aboard a Sable ship lights its floor and not the pad outside, turned or posed" },
  { name: "ship-roof", needs: ["drawing", "shadows", "sable"], run: checkShipRoof,
    about: "a Sable ship's table shadows the pad under a light over it, and its shadow goes with the table" },
  { name: "contraption", needs: ["drawing", "create"], run: checkContraption,
    about: "a lamp on a Create contraption, lit by a pose of the contraption's, lights it where it is and moves along",
  },
];
