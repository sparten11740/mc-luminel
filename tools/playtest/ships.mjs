// The checks of lights on things that move: Sable's ships, a light aboard, one standing in aboard and their shadows,
// and a lamp on a Create contraption.
import { must, send } from "../blockpilot.mjs";
import { median } from "../nodes.mjs";
import {
  addLight, apart as readingsApart, CAMERA_HEIGHT, change, fillBlocks, layPad, LIGHT_HEIGHT, LIGHT_REACH, LIT, onPad,
  over, photograph, pos, read, readPoints, readPointsSteady, SETTLE, shownRgb, SPOT, STILL, STRIP_BLOCK_LIGHT, SURFACE,
} from "./pad.mjs";
import { expect, RUN } from "./run.mjs";

// The ship's deck: white concrete on the pad, its half width, its center west of the pad's center, and how far east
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
// The run standing in on the deck: its light blocks' half length, the light's height over their floor and its color;
// the white wall south of it, left in the world, its distance, half width and height; the camera north of the run and
// its height over the deck, in blocks; and how long the game's light and the light standing in are given to settle.
const RUN_HALF = 2;
const RUN_OVER = 0.04;
const RUN_COLOR = "ff3030";
const RUN_WALL = 4;
const RUN_WALL_HALF = 3;
const RUN_WALL_HIGH = 3;
const RUN_CAMERA = [1.5, 0.6];
const RUN_SETTLE = "80t";
// The patch of deck read between the run and the wall: the blocks' middles from the run's middle, east and south, and
// the radius each is read over, in blocks, small enough that a spot seen this low takes in none of the wall behind it.
const RUN_DECK_EAST = [-2, -1, 0, 1, 2];
const RUN_DECK_SOUTH = [1, 2];
const RUN_DECK_SPOT = 0.03;
// How far the wall aboard may stray from the wall on the ground, 0-255 in any channel: as far as an unchanged spot
// may (STILL), as the light aboard is worked out from the levels the ground's flood gives.
const RUN_LIKE = STILL;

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
  const center = layPad(node, start);
  const ship = buildShip(node, onPad(center, -DECK_WEST));
  try {
    const spots = { west: over(onPad(center, -DECK_WEST), DECK_HEIGHT),
      east: over(onPad(center, SHIP_MOVE - DECK_WEST), DECK_HEIGHT) };
    const before = read(node, "", spots);
    const { plot } = must(node, `sable:plot ${ship.id} ${pos(over(spots.west, LIGHT_HEIGHT))}`);
    const lit = read(node, `luminel:light add aboard ${pos(plot)} color=red reach=${LIGHT_REACH}`, spots);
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
function readCabin(node, steps, cabin, outside, center) {
  if (steps) {
    must(node, steps);
  }
  const [eye, floor] = [inWorld(node, cabin.eye), inWorld(node, cabin.floor)];
  const inside = read(node, `camera at ${pos(eye)} look ${pos(floor)}`, { floor });
  const pad = read(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}`, { outside });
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
  const center = layPad(node, start);
  const deck = onPad(center, -DECK_WEST);
  const cabin = buildCabin(node, deck);
  const outside = onPad(deck, DECK_HALF + 0.5 + CABIN_OUTSIDE);
  try {
    const before = readCabin(node, "", cabin, outside, center);
    const lit = readCabin(node, `luminel:light add cabin ${pos(cabin.light)} color=red reach=${CABIN_REACH}`, cabin,
      outside, center);
    photographCabin(node, cabin, "cabin");
    const [x, y, z] = cabin.ship.at;
    const turnedLit = readCabin(node, `server sable teleport ${cabin.ship.id} ${x} ${y} ${z} ${CABIN_TURN} 0; `
      + `wait ${SETTLE}`, cabin, outside, center);
    photographCabin(node, cabin, "cabin-turned");
    const turned = readCabin(node, "luminel:light remove cabin", cabin, outside, center);
    const posedLit = readCabin(node, `luminel:pose ship ${pos(cabin.light)}; luminel:light add cabin `
      + `${pos(cabin.light)} color=red reach=${CABIN_REACH}`, cabin, outside, center);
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

/** Builds the table on the pad, its top centered over a point of the pad's surface, and assembles it into a ship. */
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
  const center = layPad(node, start);
  const middle = onPad(center, -DECK_WEST);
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

/**
 * A run of light blocks on a deck, a light standing in for them over it and a white wall in the world south of it: the
 * wall is read with the run on the ground, then with the deck and run assembled into a ship where they lie and the
 * light given at the run's place in the plot, which the world round the ship no longer holds the run's game light of,
 * and again with luminel:shipstandins off. The deck between the run and the wall aboard, whose blocks keep the game's
 * light, is read as a patch against the light placed not standing in. Aboard, ships' shadows are held off, as the
 * hull's grid shades the wall a little where the deck in the world does not; ship-roof and ship-cabin judge those.
 */
function checkShipStandIn(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = onPad(center, -DECK_WEST).map(Math.floor);
  const high = y + DECK_HEIGHT;
  const cells = `${x - RUN_HALF} ${high} ${z} ${x + RUN_HALF} ${high} ${z}`;
  const ends = [[x - RUN_HALF, high + RUN_OVER, z + 0.5], [x + RUN_HALF + 1, high + RUN_OVER, z + 0.5]];
  const wallCells = `${x - RUN_WALL_HALF} ${y} ${z + RUN_WALL} ${x + RUN_WALL_HALF} ${y + RUN_WALL_HIGH - 1} `
    + `${z + RUN_WALL}`;
  const wall = { wall: [x + 0.5, high + 0.5, z + RUN_WALL - SURFACE] };
  const deck = {};
  for (const east of RUN_DECK_EAST) {
    for (const south of RUN_DECK_SOUTH) {
      deck[`deck${Object.keys(deck).length}`] = over([x + east + 0.5, high, z + south + 0.5], SURFACE);
    }
  }
  const readBoth = (steps) => ({ ...readPointsSteady(node, steps, wall, SPOT),
    deck: deckOf(readPointsSteady(node, "", deck, RUN_DECK_SPOT)) });
  const addRun = (at, standIn = "on") => `luminel:light add run ${at.map(pos).join(" ")} color=${RUN_COLOR} `
    + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=${standIn}; wait ${RUN_SETTLE}`;
  let ship = null;
  try {
    fillBlocks(node, `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y} ${z + DECK_HALF}`, "white_concrete");
    fillBlocks(node, wallCells, "white_concrete");
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `camera at ${pos([x + 0.5, high + RUN_CAMERA[1], z - RUN_CAMERA[0]])} look ${pos(wall.wall)}; `
      + `wait ${SETTLE}`);
    const ground = readBoth(addRun(ends));
    photograph(node, "ship-stand-in-ground");
    must(node, "luminel:light remove run");
    ship = assembleShip(node, `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${high} ${z + DECK_HALF}`);
    const left = must(node, `block ${x},${high},${z}`).id;
    if (left !== "air") {
      throw new Error(`the run's blocks were left in the world as ${left}, not assembled into the ship`);
    }
    const plot = ends.map((end) => must(node, `sable:plot ${ship.id} ${pos(end)}`).plot);
    const aboard = readBoth(`luminel:shipshadows off; ${addRun(plot)}`);
    photograph(node, "ship-stand-in-aboard");
    expect(readingsApart(ground.wall, aboard.wall) <= RUN_LIKE,
      "a light standing in for its blocks aboard a ship lights the wall beside the ship as it did on the ground",
      `wall ${shownRgb(ground.wall)} on the ground, ${shownRgb(aboard.wall)} aboard`);
    const off = readPointsSteady(node, "luminel:shipstandins off", wall, SPOT);
    expect(readingsApart(ground.wall, off.wall) > RUN_LIKE, "and not with that switched off, the check's control",
      `wall ${shownRgb(off.wall)} switched off`);
    const plain = readBoth(`luminel:shipstandins on; luminel:light remove run; ${addRun(plot, "off")}`);
    expect(readingsApart(aboard.deck, plain.deck) <= STILL,
      "the ship's own deck between the run and the wall is lit as by the light not standing in",
      `deck ${shownRgb(ground.deck)} on the ground, ${shownRgb(aboard.deck)} aboard, ${shownRgb(plain.deck)} not `
        + "standing in");
  } finally {
    send(node, `?luminel:shipstandins on; ?luminel:shipshadows ${RUN.shipShadows}; ?luminel:light clear; `
      + `${ship ? `?server sable remove ${ship.id}; ` : ""}`
      + `?server fill ${wallCells} minecraft:air; ?server fill ${cells} minecraft:air; `
      + `?server fill ${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y} ${z + DECK_HALF} minecraft:air`);
  }
}

/** The median of each channel over a reading's spots (checkShipStandIn's deck). */
function deckOf(reading) {
  const spots = Object.values(reading);
  return Object.fromEntries(["r", "g", "b"].map((channel) => [channel, median(spots.map((spot) => spot[channel]))]));
}

/** Builds the bearing and its arm, east of it, over the block of the pad's center, without the motor. */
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
  const center = layPad(node, start);
  const block = center.map(Math.floor);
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
  { name: "ship-stand-in", needs: ["drawing", "stand-ins", "sable"], run: checkShipStandIn,
    about: "a light standing in for its blocks aboard a Sable ship lights the wall beside it as on the ground, and its"
      + " deck as a light not standing in" },
  { name: "contraption", needs: ["drawing", "create"], run: checkContraption,
    about: "a lamp on a Create contraption, lit by a pose of the contraption's, lights it where it is and moves along",
  },
];
