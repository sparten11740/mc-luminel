// The smoke checks that the game starts with Luminel, joins a world and draws light where it falls and nowhere else.
import { must } from "../blockpilot.mjs";
import { CLIENT_STARTED } from "../nodes.mjs";
import {
  addLight, change, CONTROL_OFF, layPad, LIGHT_HEIGHT, LIT, onPad, over, photograph, read, STILL, tellStatus,
} from "./pad.mjs";
import { expect, logLines, noBackend } from "./run.mjs";

function checkLoads(node, start, status) {
  const line = logLines(node).find((entry) => entry.includes(CLIENT_STARTED));
  expect(Boolean(line) && typeof status.backend === "string",
    "the game starts with Luminel, whose commands answer for Blockpilot",
    `${line ? line.slice(line.indexOf(CLIENT_STARTED)) : "no line in the log"}; backend ${status.backend}`);
}

function checkInWorld(node) {
  const status = must(node, "status");
  expect(Array.isArray(status.pos) && status.hp > 0, "a fresh world is joined, the player standing in it",
    status.pos ? status.pos.join(", ") : "");
}

/** A light of that color over the pad's center tints its spot, not one past its reach, and nothing once removed. */
function lightsAndGoes(node, color, center) {
  const channel = color === "red" ? "r" : "b";
  const spots = { lit: center, control: onPad(center, 0, CONTROL_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight(color, over(center, LIGHT_HEIGHT), color), spots);
  tellStatus(node);
  photograph(node, `pad-${color}`);
  const gone = read(node, `luminel:light remove ${color}`, spots);
  const [rise, control, back] = [change(before, lit, "lit", channel), change(before, lit, "control", channel),
    change(before, gone, "lit", channel)];
  expect(rise >= LIT && Math.abs(control) < STILL && Math.abs(back) < STILL,
    `a ${color} light over the white pad tints the spot under it ${color}, not one past its reach, `
      + "and leaves no tint once removed",
    `tint under it +${rise}, past its reach ${control}, once removed ${back}`);
}

/** With no backend, the status must say nothing draws and a red light change nothing; then it is skipped or failed. */
function nothingDrawn(node, center, status) {
  const spots = { lit: center };
  const before = read(node, "", spots);
  const after = read(node, addLight("red", over(center, LIGHT_HEIGHT), "red"), spots);
  const rise = change(before, after, "lit", "r");
  if (!status.drawing && Math.abs(rise) < STILL) {
    noBackend("lights", status);
    return;
  }
  expect(false, "with no backend to draw with, the status says nothing draws and nothing is drawn",
    `drawing ${status.drawing}, a red light moved its spot ${rise}`);
}

function checkLights(node, start, status) {
  const center = layPad(node, start);
  if (status.available === "none") {
    nothingDrawn(node, center, status);
    return;
  }
  lightsAndGoes(node, "red", center);
  lightsAndGoes(node, "blue", center);
}

export const CHECKS = [
  { name: "loads", smoke: true, run: checkLoads,
    about: "the game starts with Luminel, whose commands answer for Blockpilot" },
  { name: "in-world", smoke: true, run: checkInWorld, about: "a fresh flat world is made and joined" },
  { name: "lights", smoke: true, run: checkLights,
    about: "a red light, then a blue, tints the pad under it and nothing past its reach, and goes once removed" },
];
