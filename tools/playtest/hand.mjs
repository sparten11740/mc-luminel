// The check of light on the first-person hand: the player stands on the pad looking north with white wool in hand,
// seen through their own camera, and the wool is read where it shows in the frame.
import { must, send } from "../blockpilot.mjs";
import { layPad, LIGHT_REACH, LIT, onPad, over, photograph, pos, SETTLE, STILL, tint } from "./pad.mjs";
import { expect } from "./run.mjs";

// The player's eye over their feet, in blocks.
const EYE = 1.62;
// Where the top of the wool in the right hand shows, as shares of the frame: x0,y0,x1,y1.
const WOOL = "0.8,0.8,0.9,0.87";
// A light this far behind the player or before them, south or north of the eye, within its reach; one this far north
// over the pad, whose reach ends short of the eye.
const NEAR = 1.5;
const BEYOND = 5;
// The wait once the wool is in hand, the hand raising it over some ticks, and once a light block's light has spread.
const RAISED = "30t";
// The least the wool brightens in a light block of level 15 at the eye, by which it is seen to be drawn at full
// block light, as the game draws what glows.
const GLOWS = 40;
// A light-blue light at the eye standing in for a light block there: the block's level, the light's colour, the wait
// for it to take the block over, and how much more of the wool's three channels red may be than by the light alone.
const STAND_IN_LEVEL = 12;
const STAND_IN_COLOUR = "4090ff";
const STAND_IN_SETTLE = "80t";
const STAND_IN_RED_MORE = 0.05;

const holds = (item) => `server item replace entity @p weapon.mainhand with minecraft:${item}`;
const light = (at, colour) => `luminel:light add hand ${pos(at)} colour=${colour} reach=${LIGHT_REACH}`;
const reddens = (from, to) => Math.round(tint(to, "r") - tint(from, "r"));
/** A colour's red as a share of its three channels. */
const redShare = ({ r, g, b }) => r / Math.max(r + g + b, 1);
const told = ({ r, g, b }) => [r, g, b].map(Math.round).join(",");

/** How often the game took Luminel's lightmap for the hand last frame, as the status says. */
function lightmapSwaps(node) {
  const hand = String(must(node, "luminel:status").hand);
  return hand.startsWith("lit ") ? Number(hand.slice("lit ".length)) : 0;
}

/** Runs steps, if any, lets the picture settle and reads the wool in the hand. */
function readWool(node, steps) {
  return must(node, `${steps ? `${steps}; ` : ""}wait ${SETTLE}; pixels wool=${WOOL}`).wool;
}

function checkHand(node, start) {
  const centre = layPad(node, start);
  const eye = over(centre, EYE);
  const [x, y, z] = eye.map(Math.floor);
  const glowBlock = `${x} ${y} ${z}`;
  try {
    must(node, `camera reset; server tp @p ${pos(centre).replaceAll(",", " ")} 180 0; ${holds("white_wool")}; `
      + `wait ${RAISED}`);
    const dark = readWool(node, "");
    const lit = readWool(node, light(eye, "red"));
    const swapped = lightmapSwaps(node);
    photograph(node, "hand-red", true);
    const heldOff = readWool(node, "luminel:hand off");
    photograph(node, "hand-off", true);
    const before = readWool(node, `luminel:hand on; ${light(onPad(eye, 0, -NEAR), "red")}`);
    photograph(node, "hand-red-before", true);
    const behind = readWool(node, light(onPad(eye, 0, NEAR), "red"));
    photograph(node, "hand-red-behind", true);
    const beyond = readWool(node, light(over(onPad(centre, 0, -BEYOND), 1.5), "red"));
    expect(reddens(dark, lit) >= LIT && swapped > 0 && Math.abs(reddens(dark, heldOff)) <= STILL,
      "a red light at the eye reddens the white wool in the player's hand, drawn by Luminel's lightmap, and not with"
        + " luminel:hand off",
      `redness +${reddens(dark, lit)}, lightmap swaps ${swapped}, held off +${reddens(dark, heldOff)}`);
    expect(reddens(dark, before) >= LIT && Math.abs(reddens(dark, behind)) <= STILL,
      "a red light before the player reddens it, and one as near behind them, whose body shadows the hand, leaves it",
      `before +${reddens(dark, before)}, behind +${reddens(dark, behind)}`);
    expect(Math.abs(reddens(dark, beyond)) <= STILL, "a red light whose reach ends short of the eye leaves it",
      `+${reddens(dark, beyond)}`);
    const glow = readWool(node, `luminel:light remove hand; server setblock ${glowBlock} minecraft:light[level=15]; `
      + `wait ${RAISED}`);
    const glowLit = readWool(node, light(eye, "blue"));
    photograph(node, "hand-glow-blue", true);
    const moved = Math.round(tint(glowLit, "b") - tint(glow, "b"));
    expect(glow.luma - dark.luma >= GLOWS && Math.abs(moved) <= STILL,
      "drawn at full block light, as the game draws what glows, the wool keeps its colour by a blue light",
      `luma ${Math.round(dark.luma)} dark, ${Math.round(glow.luma)} at full block light; blueness ${moved}`);
    checkStandIn(node, eye, glowBlock);
  } finally {
    send(node, `?luminel:hand on; ?luminel:light remove hand; ?server setblock ${glowBlock} minecraft:air; `
      + `?${holds("air")}`);
  }
}

/**
 * White wool in hand by a light-blue light at the eye alone, then in a light block there, lit plainly and standing in
 * for the block.
 */
function checkStandIn(node, eye, block) {
  const blue = `luminel:light add hand ${pos(eye)} colour=${STAND_IN_COLOUR} reach=${LIGHT_REACH}`;
  const lone = readWool(node, `luminel:light remove hand; server setblock ${block} minecraft:air; wait ${RAISED}; `
    + blue);
  const plain = readWool(node, `server setblock ${block} minecraft:light[level=${STAND_IN_LEVEL}]; wait ${RAISED}`);
  photograph(node, "hand-stand-in-plain", true);
  const standing = readWool(node, `luminel:light remove hand; ${blue} standin=on; wait ${STAND_IN_SETTLE}`);
  photograph(node, "hand-stand-in", true);
  expect(redShare(standing) <= redShare(lone) + STAND_IN_RED_MORE && redShare(standing) < redShare(plain),
    `standing in for a light block of level ${STAND_IN_LEVEL} at the eye, a light-blue light turns the wool its own`
      + " hue as without the block, no warm white left",
    `red share ${redShare(standing).toFixed(3)} (${told(standing)}), without the block ${redShare(lone).toFixed(3)} `
      + `(${told(lone)}), lit plainly in it ${redShare(plain).toFixed(3)} (${told(plain)})`);
}

export const CHECKS = [
  { name: "hand", needs: ["drawing", "hand"], run: checkHand,
    about: "white wool in the player's hand reddens by a red light at the eye and before them, not by one behind"
      + " them or out of reach, keeps its colour at full block light and takes a light's hue standing in for a light"
      + " block at the eye" },
];
